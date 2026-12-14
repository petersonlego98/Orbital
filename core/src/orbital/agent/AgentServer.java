package orbital.agent;

import arc.Core;
import arc.Events;
import arc.math.geom.Vec2;
import arc.struct.IntSeq;
import arc.struct.Seq;
import arc.util.Log;
import arc.util.serialization.JsonReader;
import arc.util.serialization.JsonValue;
import orbital.Vars;
import orbital.ai.UnitCommand;
import orbital.ai.types.CommandAI;
import orbital.content.Planets;
import orbital.entities.units.BuildPlan;
import orbital.game.EventType.Trigger;
import orbital.game.Team;
import orbital.gen.Call;
import orbital.gen.Groups;
import orbital.gen.Unit;
import orbital.input.InputHandler;
import orbital.input.TestFeaturesMoveControl;
import orbital.type.Sector;
import orbital.world.Block;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static orbital.Vars.*;

/**
 * Dev-only localhost protocol for an autonomous AI agent to play without screen input.
 * One JSON object per line in both directions over a plain TCP socket (no dependencies, works
 * anywhere a socket does). Disabled unless a port is configured (system property /
 * {@code ORBITAL_AGENT_PORT} env var on desktop, an {@code agent-port.txt} file in the data
 * directory on Android - push it over adb and connect through {@code adb forward}); binds
 * loopback only and every mutating command is marshalled onto the game thread, reusing the
 * same order paths as the command tablet.
 *
 * <p>Commands: {@code state} (last snapshot), {@code ping}, {@code playSector} (planet+id),
 * {@code move} / {@code attack} / {@code mine} / {@code defend} / {@code stop} (unit ids),
 * {@code control} (possess a unit), {@code build} (tile x/y + block name). Example client in
 * {@code tools/agent_client.py}.
 */
public class AgentServer{
    private static volatile String latestSnapshot = "{\"ok\":true,\"type\":\"state\",\"screen\":\"boot\"}";
    private static boolean watcherStarted;
    private static long tick;

    /**
     * Starts watching for an agent port configuration: a system property, the
     * {@code ORBITAL_AGENT_PORT} env var (desktop), or an {@code agent-port.txt} file in the game
     * data directory (Android over adb: {@code adb push} it into the app's external files dir,
     * then connect through {@code adb forward}). The watcher resolves lazily because this runs
     * before {@code Vars.init()} has set the data directory. No-ops in normal builds/runs.
     */
    public static synchronized void startIfEnabled(){
        if(watcherStarted) return;
        watcherStarted = true;

        new Thread(() -> {
            while(true){
                String portStr = resolvePort();
                if(portStr != null){
                    int port;
                    try{
                        port = Integer.parseInt(portStr.trim());
                    }catch(NumberFormatException e){
                        Log.warn("[agent] invalid agent port '@', agent disabled", portStr);
                        return;
                    }
                    Events.run(Trigger.update, () -> {
                        if(++tick % 15 == 0) latestSnapshot = buildSnapshot();
                    });
                    Log.info("[agent] listening on 127.0.0.1:@", port);
                    listen(port);
                    return;
                }
                try{
                    Thread.sleep(2000);
                }catch(InterruptedException e){
                    return;
                }
            }
        }, "orbital-agent").start();
    }

    private static String resolvePort(){
        String portStr = System.getProperty("orbital.agent.port", System.getenv("ORBITAL_AGENT_PORT"));
        if(portStr != null && !portStr.isBlank()) return portStr;

        try{
            if(dataDirectory != null){
                var file = dataDirectory.child("agent-port.txt");
                if(file.exists()){
                    String content = file.readString().trim();
                    if(!content.isBlank()) return content;
                }
            }
        }catch(Throwable ignored){
        }
        return null;
    }

    private static void listen(int port){
        try(ServerSocket server = new ServerSocket(port, 1, InetAddress.getLoopbackAddress())){
            while(true){
                try(Socket socket = server.accept()){
                    serve(socket);
                }
            }
        }catch(Exception e){
            Log.warn("[agent] listener stopped: @", e.getMessage());
        }
    }

    private static void serve(Socket socket) throws Exception{
        Log.info("[agent] client connected");
        var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        var writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));

        String line;
        while((line = reader.readLine()) != null){
            String response = dispatch(line);
            writer.write(response);
            writer.newLine();
            writer.flush();
        }
        Log.info("[agent] client disconnected");
    }

    /** Routes one request line; state/ping answer immediately, everything else runs on the game thread. */
    static String dispatch(String line){
        try{
            JsonValue obj = new JsonReader().parse(line);
            String cmd = str(obj, "cmd", "");
            return switch(cmd){
                case "state" -> latestSnapshot;
                case "ping" -> json(Map.of("ok", true));
                default -> {
                    CountDownLatch latch = new CountDownLatch(1);
                    String[] out = {json(Map.of("ok", false, "error", "timeout"))};
                    Core.app.post(() -> {
                        try{
                            out[0] = handleAction(obj);
                        }catch(Throwable t){
                            out[0] = json(Map.of("ok", false, "error", String.valueOf(t.getMessage())));
                        }finally{
                            latch.countDown();
                        }
                    });
                    latch.await(3, TimeUnit.SECONDS);
                    yield out[0];
                }
            };
        }catch(Exception e){
            return json(Map.of("ok", false, "error", String.valueOf(e.getMessage())));
        }
    }

    /** Executes one mutating command. Must run on the game thread (the socket thread posts here). */
    public static String handleAction(JsonValue obj){
        String cmd = str(obj, "cmd", "");
        return switch(cmd){
            case "playSector" -> playSector(obj);
            case "move" -> move(obj);
            case "attack" -> attack(obj);
            case "mine" -> mine(obj);
            case "defend" -> defend(obj);
            case "stop" -> stop(obj);
            case "control" -> control(obj);
            case "build" -> build(obj);
            default -> json(Map.of("ok", false, "error", "unknown cmd: " + cmd));
        };
    }

    private static String playSector(JsonValue obj){
        if(control == null) return err("no control (headless test?)");
        String planetName = str(obj, "planet", "qatia");
        orbital.type.Planet planet = content.getByName(orbital.ctype.ContentType.planet, planetName);
        if(planet == null){
            //Quatia's internal name is the generated world name, not "qatia": display names work too
            for(var p : content.planets()){
                if(p.localizedName.equalsIgnoreCase(planetName)){ planet = p; break; }
            }
            if(planet == null && planetName.equalsIgnoreCase("qatia")) planet = Planets.qatia;
        }
        if(planet == null) return err("unknown planet: " + planetName);

        int id = numInt(obj, "id", planet.startSector);
        if(id < 0 || id >= planet.sectors.size) return err("sector id out of range: " + id);

        control.playSector(planet.sectors.get(id));
        return ok();
    }

    private static String move(JsonValue obj){
        if(player == null) return err("no player");
        float x = num(obj, "x", 0f), y = num(obj, "y", 0f);
        IntSeq ids = ids(obj);
        if(ids.isEmpty()) return err("no unit ids");

        //the piloted hull ignores RTS orders; walk it with the same route order the touch MOVER uses
        Unit piloted = player.unit();
        if(piloted != null && ids.contains(piloted.id)) TestFeaturesMoveControl.order(piloted, new Vec2(x, y));

        IntSeq aiIds = withoutPiloted(ids);
        if(aiIds.size > 0) Call.commandUnits(player, aiIds.toArray(), null, null, new Vec2(x, y), false, true);
        return ok();
    }

    private static String attack(JsonValue obj){
        if(player == null) return err("no player");
        Unit target = Groups.unit.getByID(numInt(obj, "targetId", -1));
        if(target == null) return err("unknown targetId");
        IntSeq aiIds = withoutPiloted(ids(obj));
        if(aiIds.isEmpty()) return err("no AI unit ids");
        Call.commandUnits(player, aiIds.toArray(), null, target, new Vec2(target.x, target.y), false, true);
        return ok();
    }

    private static String mine(JsonValue obj){
        IntSeq ids = ids(obj);
        if(ids.isEmpty()) return err("no unit ids");

        Unit piloted = player == null ? null : player.unit();
        if(piloted != null && ids.contains(piloted.id)){
            orbital.type.Item item = null;
            String itemName = str(obj, "item", "");
            if(!itemName.isBlank()) item = content.item(itemName);
            InputHandler.commandLocalMine(piloted, item);
        }

        IntSeq aiIds = withoutPiloted(ids);
        if(aiIds.size > 0){
            InputHandler.setUnitCommandChunked(aiIds, UnitCommand.mineCommand);
            InputHandler.setUnitStanceChunked(aiIds, orbital.ai.UnitStance.mineAuto, true);
        }
        return ok();
    }

    private static String defend(JsonValue obj){
        IntSeq ids = ids(obj);
        if(ids.isEmpty() && player != null){
            //default: every allied combat hull except the piloted one (mirrors the DEFENDER button)
            for(Unit unit : Groups.unit){
                if(unit.team == player.team() && unit != player.unit() && !unit.dead && unit.type.canAttack) ids.add(unit.id);
            }
        }
        if(ids.isEmpty()) return err("no defending units");

        for(int i = 0; i < ids.size; i++){
            Unit unit = Groups.unit.getByID(ids.get(i));
            if(unit != null && !(unit.controller() instanceof CommandAI)) unit.controller(new CommandAI());
        }
        InputHandler.setUnitCommandChunked(ids, UnitCommand.defendCommand);
        return ok("units", ids.size);
    }

    private static String stop(JsonValue obj){
        IntSeq aiIds = withoutPiloted(ids(obj));
        for(int i = 0; i < aiIds.size; i++){
            Unit unit = Groups.unit.getByID(aiIds.get(i));
            if(unit != null && unit.controller() instanceof CommandAI ai) ai.clearCommands();
        }
        return ok();
    }

    private static String control(JsonValue obj){
        if(player == null) return err("no player");
        Unit unit = Groups.unit.getByID(numInt(obj, "id", -1));
        if(unit == null) return err("unknown unit id");
        Call.unitControl(player, unit);
        return ok();
    }

    private static String build(JsonValue obj){
        if(player == null) return err("no player");
        String blockName = str(obj, "block", "");
        Block block = content.block(blockName);
        if(block == null) return err("unknown block: " + blockName);

        int tx = numInt(obj, "x", 0), ty = numInt(obj, "y", 0);
        float wx = tx * tilesize + tilesize / 2f, wy = ty * tilesize + tilesize / 2f;

        //nearest allied builder (the piloted hull counts, exactly like human placement)
        Unit best = null;
        float bestDst = Float.MAX_VALUE;
        for(Unit unit : Groups.unit){
            if(unit.dead || !unit.isValid() || unit.team != player.team() || unit.type.buildSpeed <= 0f) continue;
            float dst = unit.dst2(wx, wy);
            if(dst < bestDst){
                bestDst = dst;
                best = unit;
            }
        }
        if(best == null) return err("no builder-capable allied unit");

        if(best != player.unit()){
            IntSeq one = new IntSeq();
            one.add(best.id);
            InputHandler.setUnitCommandChunked(one, UnitCommand.rebuildCommand);
        }
        best.addBuild(new BuildPlan(tx, ty, numInt(obj, "rotation", 0), block, block.nextConfig()));
        return ok("unit", best.id);
    }

    //region snapshot

    /** Builds the plain-data state snapshot an agent reasons over. Callable on the game thread. */
    public static String buildSnapshot(){
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("type", "state");
        out.put("tick", state == null ? 0 : state.tick);
        out.put("screen", state != null && state.isMenu() ? "menu" : "game");
        out.put("sector", state != null && state.rules != null && state.rules.sector != null
            ? state.rules.sector.planet.name + "#" + state.rules.sector.id : null);

        if(player != null && player.unit() != null){
            Unit unit = player.unit();
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("id", unit.id);
            p.put("type", unit.type.name);
            p.put("x", round(unit.x));
            p.put("y", round(unit.y));
            p.put("hp", round(unit.health));
            p.put("maxHp", round(unit.maxHealth));
            p.put("dead", player.dead());
            if(unit.stack.item != null){
                p.put("item", unit.stack.item.name);
                p.put("itemAmount", unit.stack.amount);
            }
            out.put("player", p);
        }

        var core = player == null || player.team() == null ? null : player.team().core();
        if(core != null && core.items != null){
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("x", round(core.x));
            c.put("y", round(core.y));
            Map<String, Object> items = new LinkedHashMap<>();
            for(var item : content.items()){
                int amount = core.items.get(item);
                if(amount > 0) items.put(item.name, amount);
            }
            c.put("items", items);
            out.put("core", c);
        }

        var units = new Seq<>();
        int allied = 0, enemy = 0, shown = 0;
        if(player != null){
            for(Unit unit : Groups.unit){
                if(unit.dead) continue;
                boolean mine = unit.team == player.team();
                if(mine) allied++; else if(unit.team != Team.derelict) enemy++;
                if(shown++ >= 200) continue;

                Map<String, Object> u = new LinkedHashMap<>();
                u.put("id", unit.id);
                u.put("type", unit.type.name);
                u.put("team", unit.team.name);
                u.put("x", round(unit.x));
                u.put("y", round(unit.y));
                u.put("hp", round(unit.health));
                u.put("flying", unit.type.flying);
                if(unit.controller() instanceof CommandAI ai) u.put("command", ai.currentCommand().name);
                units.add(u);
            }
        }
        out.put("units", units);
        out.put("alliedCount", allied);
        out.put("enemyCount", enemy);
        return json(out);
    }

    private static double round(float v){
        return Math.round(v * 10f) / 10.0;
    }

    //endregion

    //region helpers

    private static IntSeq ids(JsonValue obj){
        IntSeq ids = new IntSeq();
        JsonValue arr = obj.get("ids");
        if(arr != null && arr.isArray()){
            for(JsonValue child : arr) ids.add(child.asInt());
        }else if(obj.has("id")){
            ids.add(numInt(obj, "id", -1));
        }
        return ids;
    }

    private static IntSeq withoutPiloted(IntSeq ids){
        IntSeq out = new IntSeq(ids);
        Unit piloted = player == null ? null : player.unit();
        if(piloted != null) out.removeValue(piloted.id);
        return out;
    }

    private static String str(JsonValue obj, String key, String def){
        return obj.has(key) && !obj.get(key).isNull() ? obj.get(key).asString() : def;
    }

    private static float num(JsonValue obj, String key, float def){
        return obj.has(key) && !obj.get(key).isNull() ? obj.get(key).asFloat() : def;
    }

    private static int numInt(JsonValue obj, String key, int def){
        return obj.has(key) && !obj.get(key).isNull() ? obj.get(key).asInt() : def;
    }

    private static String json(Map<String, ?> map){
        StringBuilder sb = new StringBuilder();
        writeJson(sb, map);
        return sb.toString();
    }

    //hand-rolled on purpose: Arc's Json writes Maps as {class,value} bean wrappers, which no
    //standard JSON client (python json.loads) can read; our snapshots only hold plain data
    private static void writeJson(StringBuilder sb, Object value){
        if(value == null){
            sb.append("null");
        }else if(value instanceof Map<?, ?> map){
            sb.append('{');
            boolean first = true;
            for(var entry : map.entrySet()){
                if(!first) sb.append(',');
                first = false;
                writeJsonString(sb, String.valueOf(entry.getKey()));
                sb.append(':');
                writeJson(sb, entry.getValue());
            }
            sb.append('}');
        }else if(value instanceof Iterable<?> seq){
            sb.append('[');
            boolean first = true;
            for(Object element : seq){
                if(!first) sb.append(',');
                first = false;
                writeJson(sb, element);
            }
            sb.append(']');
        }else if(value instanceof String s){
            writeJsonString(sb, s);
        }else if(value instanceof Number || value instanceof Boolean){
            sb.append(value);
        }else{
            writeJsonString(sb, String.valueOf(value));
        }
    }

    private static void writeJsonString(StringBuilder sb, String s){
        sb.append('"');
        for(int i = 0; i < s.length(); i++){
            char c = s.charAt(i);
            switch(c){
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if(c < 0x20) sb.append(String.format("\\u%04x", (int)c));
                    else sb.append(c);
                }
            }
        }
        sb.append('"');
    }

    private static String ok(){
        return json(Map.of("ok", true));
    }

    private static String ok(String key, Object value){
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("ok", true);
        map.put(key, value);
        return json(map);
    }

    private static String err(String message){
        return json(Map.of("ok", false, "error", message));
    }

    //endregion
}

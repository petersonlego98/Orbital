package orbital.game.space;

import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import orbital.game.space.SpaceBattle.*;
import orbital.game.multiplayer.*;
import orbital.game.multiplayer.MpPackets.*;

import java.util.*;

/**
 * Host-authoritative battle replication over the P2P transport.
 * Host: applies client inputs to extra Oct ships and broadcasts compact snapshots at a configurable tick rate.
 * Client: sends dirty inputs and smoothly interpolates snapshots into its local SpaceBattle view.
 */
public final class MpMatch implements AutoCloseable{
    public enum Role{ HOST, CLIENT }

    private static class ReceivedSnapshot{
        final Snapshot snapshot;
        final long receivedAt;
        ReceivedSnapshot(Snapshot snapshot, long receivedAt){ this.snapshot = snapshot; this.receivedAt = receivedAt; }
    }

    public final Role role;
    public final long localId, hostId;
    public final String roomCode;
    public final long seed;
    private final Transport transport;
    private final LinkedHashMap<Long, PlayerInfo> players = new LinkedHashMap<>();
    private final LinkedHashMap<Long, Message> inputs = new LinkedHashMap<>();
    private final Map<Long, Long> lastSeen = new HashMap<>();
    private final Map<Integer, Snapshot> partialSnapshots = new HashMap<>();
    private final ArrayDeque<ReceivedSnapshot> snapshots = new ArrayDeque<>();
    private int assembling, expectedParts;
    private Runnable cleanup;
    public void onClose(Runnable cleanup){ this.cleanup = cleanup; }
    private Transport.Endpoint hostEndpoint;
    private int snapshotId;
    private long lastSnapshotSend, lastInputSend, lastInputChange;
    private float lastMoveX, lastMoveY, lastMoveZ;
    private boolean lastBoost;
    private volatile String failure = "";
    private long lastHostPacketAt;
    private boolean closed, started;

    public MpMatch(Role role, Transport transport, long localId, long hostId, String roomCode, long seed, List<PlayerInfo> roster){
        this.role = role;
        this.transport = transport;
        this.localId = localId;
        this.hostId = hostId;
        this.roomCode = roomCode;
        this.seed = seed;
        if(roster != null){
            for(PlayerInfo p : roster) players.put(p.id, copy(p));
        }
        if(!players.containsKey(localId)){
            players.put(localId, new PlayerInfo(localId, "Oct", PlayerColors.colorForIndex(0), role == Role.HOST));
        }
        lastHostPacketAt = System.currentTimeMillis();
        lastInputChange = lastInputSend = 0;
    }

    private static PlayerInfo copy(PlayerInfo p){
        PlayerInfo c = new PlayerInfo(p.id, p.name, p.color, p.host);
        c.route = p.route;
        c.latencyMs = p.latencyMs;
        return c;
    }

    public boolean isHost(){ return role == Role.HOST; }
    public String failure(){ return failure; }
    public int localColor(){ PlayerInfo p = players.get(localId); return p == null ? PlayerColors.colorForIndex(0) : p.color; }
    public List<PlayerInfo> players(){
        List<PlayerInfo> out = new ArrayList<>();
        for(PlayerInfo p : players.values()) out.add(copy(p));
        return out;
    }

    public void setRemoteEndpoint(Transport.Endpoint endpoint){
        this.hostEndpoint = endpoint;
    }

    /** Host only: takes the latest input state and identity of a player that entered the room before the start. */
    public void registerPeer(PlayerInfo info, Message input){
        if(info == null) return;
        players.put(info.id, copy(info));
        Message stored = new Message(MpPackets.Type.INPUT);
        stored.moveX = input.moveX; stored.moveY = input.moveY; stored.moveZ = input.moveZ; stored.boost = input.boost;
        inputs.put(info.id, stored);
        lastSeen.put(info.id, System.currentTimeMillis());
    }

    /** Called once per frame by the host battle dialog after SpaceBattle.update. */
    public void updateHost(SpaceBattle battle, float delta){
        if(closed) return;
        long now = System.currentTimeMillis();
        pollHostEvents(battle, now);
        battle.localColor = localColor();
        updateRemoteOcts(battle, delta, now);
        int rate = Math.max(5, MpConfig.snapshotRateHz);
        if(now - lastSnapshotSend >= 1000L / rate){
            lastSnapshotSend = now;
            sendSnapshot(battle);
        }
    }

    private void pollHostEvents(SpaceBattle battle, long now){
        for(Transport.Event event : transport.pollEvents()){
            lastHostPacketAt = now;
            Message message;
            try{ message = MpPackets.decode(event.payload); }catch(Exception e){ continue; }
            long peer = event.from.peerId;
            if(peer == hostId || !players.containsKey(peer)) continue;
            if(message.type == MpPackets.Type.INPUT && !(Math.abs(message.moveX) <= 1 && Math.abs(message.moveY) <= 1 && Math.abs(message.moveZ) <= 1)) continue;
            lastSeen.put(peer, now);
            if(message.type == MpPackets.Type.INPUT){
                Message stored = inputs.computeIfAbsent(peer, id -> new Message(MpPackets.Type.INPUT));
                stored.moveX = message.moveX;
                stored.moveY = message.moveY;
                stored.moveZ = message.moveZ;
                stored.boost = message.boost;
            }else if(message.type == MpPackets.Type.PLAYER_LEFT){
                removePeer(battle, peer, true);
            }
        }
        transport.pollProbeAnswers();
        long timeout = MpConfig.timeoutMs + MpConfig.reconnectGraceMs;
        List<Long> stale = new ArrayList<>();
        for(Long id : new ArrayList<>(players.keySet())){
            if(id == hostId) continue;
            long seen = Math.max(lastSeen.getOrDefault(id, 0L), transport.lastSeen(id));
            if(since(seen, now) > timeout) stale.add(id);
        }
        for(Long id : stale) removePeer(battle, id, true);
    }

    private static long since(long then, long now){
        return then <= 0 ? Long.MAX_VALUE / 2 : Math.max(0, now - then);
    }

    private void removePeer(SpaceBattle battle, long id, boolean notify){
        if(id == hostId) return;
        players.remove(id);
        inputs.remove(id);
        lastSeen.remove(id);
        battle.remoteOcts.removeAll(o -> o.playerId == id);
        if(notify){
            try{
                Message left = new Message(MpPackets.Type.PLAYER_LEFT);
                left.playerId = id;
                byte[] data = MpPackets.encode(left);
                for(Long peer : players.keySet()){
                    if(peer == hostId) continue;
                    Transport.Endpoint ep = endpointFor(peer);
                    if(ep != null) transport.send(ep, Transport.Delivery.RELIABLE, data);
                }
            }catch(Exception ignored){}
        }
    }

    private Transport.Endpoint endpointFor(long peerId){
        if(transport instanceof UdpTransport){
            Transport.Endpoint ep = ((UdpTransport)transport).endpointFor(peerId);
            if(ep != null) return ep;
        }
        if(role == Role.CLIENT && peerId == hostId) return hostEndpoint;
        return hostEndpoint;
    }

    private void updateRemoteOcts(SpaceBattle battle, float delta, long now){
        for(PlayerInfo info : players.values()){
            if(info.id == hostId) continue;
            RemoteOct oct = null;
            for(RemoteOct candidate : battle.remoteOcts){
                if(candidate.playerId == info.id){ oct = candidate; break; }
            }
            if(oct == null){
                oct = new RemoteOct();
                oct.playerId = info.id;
                oct.color = info.color;
                oct.pos.set(0f, 0f, SpaceBattle.portalZ - 32f);
                //spread spawn points around the portal so several Octs do not overlap exactly
                float angle = (info.id & 0xffff) * 0.37f;
                oct.pos.add(Mathf.cosDeg(angle) * 10f, 0f, Mathf.sinDeg(angle) * 10f);
                battle.remoteOcts.add(oct);
            }
            oct.color = info.color;
            Message input = inputs.get(info.id);
            if(input != null && since(lastSeen.getOrDefault(info.id, 0L), now) < 1200){
                oct.input.set(input.moveX, input.moveY, input.moveZ);
                oct.boost = input.boost;
            }else{
                oct.input.setZero();
                oct.boost = false;
            }
        }
        //remove octs whose player is gone
        battle.remoteOcts.removeAll(o -> !players.containsKey(o.playerId));
    }

    private void sendSnapshot(SpaceBattle battle){
        Snapshot full = new Snapshot();
        full.snapshotId = ++snapshotId;
        full.state = battle.state.ordinal();
        full.wave = battle.wave;
        full.kills = battle.kills;
        full.time = battle.time;
        PlayerInfo hostInfo = players.get(hostId);
        PlayerState hostState = playerState(battle.player, hostId, hostInfo == null ? localColor() : hostInfo.color, true);
        hostState.shield = battle.shield;
        hostState.fuel = battle.fuel;
        full.players.add(hostState);
        for(RemoteOct oct : battle.remoteOcts){
            PlayerInfo info = players.get(oct.playerId);
            full.players.add(playerState(oct, info == null ? oct.color : info.color));
        }
        for(Ship enemy : battle.enemies){
            EnemyState e = new EnemyState();
            e.kind = (byte)(enemy.kind == Kind.brood ? 1 : enemy.zenith ? 2 : 0);
            e.x = enemy.pos.x; e.y = enemy.pos.y; e.z = enemy.pos.z;
            e.vx = enemy.vel.x; e.vy = enemy.vel.y; e.vz = enemy.vel.z;
            e.yaw = enemy.yaw; e.roll = enemy.roll; e.health = enemy.health; e.flash = enemy.flash; e.age = enemy.age;
            if(enemy.arachnus != null){
                Arachnus a = enemy.arachnus;
                e.kind = 3;
                e.arachnusIndex = a.index;
                e.aimX = a.aim.x; e.aimY = a.aim.y; e.aimZ = a.aim.z;
                for(int j = 0; j < a.legs.length; j++) e.legs[j] = (byte)Math.ceil(a.legs[j].health / a.legHealth * 255f);
            }
            full.enemies.add(e);
        }
        for(Shot shot : battle.shots){
            ShotState s = new ShotState();
            s.x = shot.pos.x; s.y = shot.pos.y; s.z = shot.pos.z;
            s.vx = shot.vel.x; s.vy = shot.vel.y; s.vz = shot.vel.z;
            s.life = shot.life; s.size = shot.size;
            s.color = shot.color.rgb888();
            s.enemy = shot.enemy; s.missile = shot.missile;
            full.shots.add(s);
        }
        List<byte[]> parts;
        try{ parts = MpPackets.encodeSnapshotParts(full); }catch(Exception e){ return; }
        for(PlayerInfo info : players.values()){
            if(info.id == hostId) continue;
            Transport.Endpoint ep = endpointFor(info.id);
            if(ep == null) continue;
            for(byte[] part : parts) transport.send(ep, Transport.Delivery.UNRELIABLE_SEQUENCED, part);
        }
    }

    private static PlayerState playerState(Ship ship, long id, int color, boolean host){
        PlayerState p = new PlayerState();
        p.id = id; p.color = color; p.host = host;
        p.x = ship.pos.x; p.y = ship.pos.y; p.z = ship.pos.z;
        p.vx = ship.vel.x; p.vy = ship.vel.y; p.vz = ship.vel.z;
        p.yaw = ship.yaw; p.roll = ship.roll;
        p.health = ship.health; p.shield = ship.health; p.fuel = 0f;
        return p;
    }

    private static PlayerState playerState(RemoteOct oct, int color){
        PlayerState p = new PlayerState();
        p.id = oct.playerId; p.color = color;
        p.x = oct.pos.x; p.y = oct.pos.y; p.z = oct.pos.z;
        p.vx = oct.vel.x; p.vy = oct.vel.y; p.vz = oct.vel.z;
        p.yaw = oct.yaw; p.roll = oct.roll; p.health = oct.health;
        p.shield = oct.shield; p.fuel = oct.fuel; p.dead = oct.dead();
        return p;
    }

    /** Called once per frame by the client battle dialog instead of SpaceBattle.update. */
    public void updateClient(SpaceBattle battle, float delta){
        if(closed) return;
        long now = System.currentTimeMillis();
        pollClientEvents(battle, now);
        queueInput(battle);
        sendDirtyInput(now);
        applyInterpolatedSnapshot(battle, now);
        if(failure.isEmpty()){
            long last = Math.max(lastHostPacketAt, transport.lastSeen(hostId));
            if(since(last, now) > MpConfig.timeoutMs + MpConfig.reconnectGraceMs){
                failure = "Host desconectado";
            }
        }
    }

    private void pollClientEvents(SpaceBattle battle, long now){
        for(Transport.Event event : transport.pollEvents()){
            if(event.from.peerId != hostId) continue;
            lastHostPacketAt = now;
            Message message;
            try{ message = MpPackets.decode(event.payload); }catch(Exception e){ continue; }
            switch(message.type){
                case SNAPSHOT -> receiveSnapshotPart(event, message.snapshot, now);
                case PLAYER_JOINED -> {
                    PlayerInfo p = message.player;
                    if(p != null){ players.put(p.id, copy(p)); if(p.id == localId) battle.localColor = p.color; }
                }
                case PLAYER_LEFT -> {
                    players.remove(message.playerId);
                    battle.remoteOcts.removeAll(o -> o.playerId == message.playerId);
                }
                case HOST_CLOSED -> failure = "Host desconectado ou sala fechada";
                default -> {}
            }
        }
        transport.pollProbeAnswers();
    }

    private void receiveSnapshotPart(Transport.Event event, Snapshot part, long now){
        if(part == null || part.part < 0 || part.part >= part.parts || part.snapshotId <= snapshotId) return;
        if(part.snapshotId < assembling) return;
        if(part.snapshotId != assembling){
            assembling = part.snapshotId;
            expectedParts = part.parts;
            partialSnapshots.clear();
        }
        if(part.parts != expectedParts) return;
        if(part.parts == 1){
            snapshotId = assembling;
            snapshots.addLast(new ReceivedSnapshot(part, now));
            trimSnapshots();
            lastHostPacketAt = now;
            return;
        }
        partialSnapshots.put((int)part.part, part);
        if(partialSnapshots.size() != expectedParts) return;
        snapshotId = assembling;
        Snapshot merged = new Snapshot();
        Snapshot meta = partialSnapshots.get(0);
        merged.snapshotId = part.snapshotId;
        merged.state = meta.state;
        merged.wave = meta.wave;
        merged.kills = meta.kills;
        merged.time = meta.time;
        for(int i = 0; i < expectedParts; i++){
            Snapshot p = partialSnapshots.get(i);
            merged.players.addAll(p.players);
            merged.enemies.addAll(p.enemies);
            merged.shots.addAll(p.shots);
        }
        partialSnapshots.clear();
        snapshots.addLast(new ReceivedSnapshot(merged, now));
        trimSnapshots();
        lastHostPacketAt = now;
    }

    private void trimSnapshots(){
        while(snapshots.size() > 4) snapshots.removeFirst();
    }

    private void sendDirtyInput(long now){
        SpaceBattle battle; //input data is passed through apply/send fields
        int rate = Math.max(5, MpConfig.inputRateHz);
        long interval = 1000L / rate;
        if(now - lastInputSend < interval) return;
        //SpaceBattleDialog writes local input into battle.input before calling updateClient; see sendInput below
        //this method is completed by the overloaded call in SpaceBattleDialog via pendingInput fields
        if(pendingInput != null){
            Message message = pendingInput;
            pendingInput = null;
            byte[] data;
            try{ data = MpPackets.encode(message); }catch(Exception e){ return; }
            Transport.Endpoint ep = endpointFor(hostId);
            if(ep != null) transport.send(ep, Transport.Delivery.UNRELIABLE_SEQUENCED, data);
            lastInputSend = now;
        }
    }

    private Message pendingInput;

    /** Client copies its local input/boost here; only changes are sent, plus a low-rate keepalive repeat. */
    public void queueInput(SpaceBattle battle){
        float boost = battle.boost ? 1f : 0f;
        if(battle.input.x != lastMoveX || battle.input.y != lastMoveY || battle.input.z != lastMoveZ || (boost > 0.5f) != lastBoost || System.currentTimeMillis() - lastInputChange > 400){
            lastMoveX = battle.input.x; lastMoveY = battle.input.y; lastMoveZ = battle.input.z; lastBoost = boost > 0.5f;
            lastInputChange = System.currentTimeMillis();
            Message message = new Message(MpPackets.Type.INPUT);
            message.moveX = lastMoveX; message.moveY = lastMoveY; message.moveZ = lastMoveZ; message.boost = lastBoost;
            pendingInput = message;
        }
    }

    private void applyInterpolatedSnapshot(SpaceBattle battle, long now){
        if(snapshots.isEmpty()) return;
        long renderTime = now - Math.max(0, MpConfig.interpolationDelayMs);
        ReceivedSnapshot older = null, newer = null;
        for(ReceivedSnapshot rs : snapshots){
            if(rs.receivedAt <= renderTime){
                older = rs;
            }else{
                newer = rs;
                break;
            }
        }
        if(older == null){
            //renderTime is still before the oldest buffered snapshot; use the oldest directly
            newer = snapshots.peekFirst();
            older = newer;
        }
        if(newer == null){
            newer = snapshots.peekLast();
            if(older == null) older = newer;
        }
        float alpha = 1f;
        if(older != newer && newer.receivedAt > older.receivedAt){
            alpha = Mathf.clamp((renderTime - older.receivedAt) / (float)(newer.receivedAt - older.receivedAt), 0f, 1f);
        }
        Snapshot a = older.snapshot;
        Snapshot b = newer.snapshot;
        Snapshot latest = b;
        // A new wave needs at least the intermission, even after a gap in snapshots.
        if(latest.wave < 0 || latest.wave > battle.wave + 1 + Math.max(0f, latest.time - battle.time) / 4f) return;
        battle.state = State.values()[Mathf.clamp(latest.state, 0, State.values().length - 1)];
        battle.wave = latest.wave;
        battle.kills = latest.kills;
        battle.time = latest.time;
        int cleared = latest.enemies.isEmpty() && latest.state == State.fighting.ordinal() ? latest.wave : Math.max(0, latest.wave - 1);
        battle.wavesCleared = Math.max(battle.wavesCleared, cleared);

        //local player
        PlayerState pa = findPlayer(a, localId), pb = findPlayer(b, localId);
        if(pb != null){
            if(pa == null) pa = pb;
            Ship player = battle.player;
            Vec3 pos = interpolate(pa.x, pa.y, pa.z, pb.x, pb.y, pb.z, alpha);
            Vec3 vel = interpolateV(pa.vx, pa.vy, pa.vz, pb.vx, pb.vy, pb.vz, alpha);
            player.pos.set(pos); player.vel.set(vel);
            player.yaw = lerpAngle(pa.yaw, pb.yaw, alpha);
            player.roll = Mathf.lerp(pa.roll, pb.roll, alpha);
            player.health = Mathf.lerp(pa.health, pb.health, alpha);
            battle.shield = Mathf.lerp(pa.shield, pb.shield, alpha);
            battle.fuel = Mathf.lerp(pa.fuel, pb.fuel, alpha);
            battle.localColor = pb.color != 0 ? pb.color : localColor();
        }
        battle.localColor = localColor();

        //remote Octs
        Set<Long> seen = new HashSet<>();
        for(PlayerState p : b.players){
            if(p.id == localId) continue;
            seen.add(p.id);
            PlayerState prev = findPlayer(a, p.id);
            if(prev == null) prev = p;
            RemoteOct oct = null;
            for(RemoteOct candidate : battle.remoteOcts){ if(candidate.playerId == p.id){ oct = candidate; break; } }
            if(oct == null){ oct = new RemoteOct(); oct.playerId = p.id; battle.remoteOcts.add(oct); }
            PlayerInfo info = players.get(p.id);
            oct.color = info != null ? info.color : p.color;
            Vec3 pos = interpolate(prev.x, prev.y, prev.z, p.x, p.y, p.z, alpha);
            Vec3 vel = interpolateV(prev.vx, prev.vy, prev.vz, p.vx, p.vy, p.vz, alpha);
            oct.pos.set(pos); oct.vel.set(vel);
            oct.yaw = lerpAngle(prev.yaw, p.yaw, alpha);
            oct.roll = Mathf.lerp(prev.roll, p.roll, alpha);
            oct.health = p.health;
            oct.dead = p.dead || p.health <= 0f;
        }
        battle.remoteOcts.removeAll(o -> !seen.contains(o.playerId));

        //enemies (index-matched interpolation)
        List<EnemyState> ea = a.enemies, eb = b.enemies;
        battle.enemies.removeAll(e -> e.health <= 0f);
        int enemyCount = eb.size();
        for(int i = 0; i < enemyCount; i++){
            EnemyState cur = eb.get(i);
            EnemyState prev = i < ea.size() ? ea.get(i) : cur;
            Kind kind = cur.kind == 1 || cur.kind == 3 ? Kind.brood : Kind.drone;
            if(prev.kind != cur.kind || prev.arachnusIndex != cur.arachnusIndex) prev = cur;
            Ship ship;
            if(i < battle.enemies.size && battle.enemies.get(i).kind == kind){
                ship = battle.enemies.get(i);
            }else{
                ship = new Ship(kind);
                if(i < battle.enemies.size) battle.enemies.set(i, ship);
                else battle.enemies.add(ship);
            }
            Vec3 pos = interpolate(prev.x, prev.y, prev.z, cur.x, cur.y, cur.z, alpha);
            Vec3 vel = interpolateV(prev.vx, prev.vy, prev.vz, cur.vx, cur.vy, cur.vz, alpha);
            ship.pos.set(pos); ship.vel.set(vel);
            ship.yaw = lerpAngle(prev.yaw, cur.yaw, alpha);
            ship.roll = Mathf.lerp(prev.roll, cur.roll, alpha);
            ship.zenith = cur.kind == 2;
            ship.health = cur.health; ship.flash = cur.flash; ship.age = cur.age;
            if(cur.kind == 3){
                int scale = Arachnus.multiplier(battle.wave, cur.arachnusIndex);
                if(ship.arachnus == null || ship.arachnus.index != cur.arachnusIndex || ship.arachnus.scale != scale){
                    ship.arachnus = new Arachnus(scale, cur.arachnusIndex);
                }
                Arachnus boss = ship.arachnus;
                boss.aim.set(cur.aimX, cur.aimY, cur.aimZ);
                for(int j = 0; j < boss.legs.length; j++) boss.legs[j].health = (cur.legs[j] & 255) * boss.legHealth / 255f;
                boss.pose(ship);
            }else{
                ship.arachnus = null;
            }
        }
        while(battle.enemies.size > enemyCount) battle.enemies.remove(battle.enemies.size - 1);

        //shots: update existing slots to keep renderer "shown" state for continuous streaming
        List<ShotState> sa = a.shots, sb = b.shots;
        while(battle.shots.size < sb.size()) battle.shots.add(new Shot());
        while(battle.shots.size > sb.size()) battle.shots.remove(battle.shots.size - 1);
        for(int i = 0; i < sb.size(); i++){
            ShotState cur = sb.get(i);
            ShotState prev = i < sa.size() ? sa.get(i) : cur;
            Shot shot = battle.shots.get(i);
            Vec3 pos = interpolate(prev.x, prev.y, prev.z, cur.x, cur.y, cur.z, alpha);
            Vec3 vel = interpolateV(prev.vx, prev.vy, prev.vz, cur.vx, cur.vy, cur.vz, alpha);
            shot.pos.set(pos); shot.vel.set(vel);
            shot.life = cur.life; shot.size = cur.size;
            shot.color.set(PlayerColors.red(cur.color), PlayerColors.green(cur.color), PlayerColors.blue(cur.color), 1f);
            shot.enemy = cur.enemy; shot.missile = cur.missile;
        }
    }

    private static float lerpAngle(float a, float b, float t){
        float delta = ((b - a + 540f) % 360f) - 180f;
        return a + delta * t;
    }

    private static PlayerState findPlayer(Snapshot snapshot, long id){
        for(PlayerState p : snapshot.players) if(p.id == id) return p;
        return null;
    }

    private static Vec3 interpolate(float ax, float ay, float az, float bx, float by, float bz, float alpha){
        return new Vec3(Mathf.lerp(ax, bx, alpha), Mathf.lerp(ay, by, alpha), Mathf.lerp(az, bz, alpha));
    }

    private static Vec3 interpolateV(float ax, float ay, float az, float bx, float by, float bz, float alpha){
        return new Vec3(Mathf.lerp(ax, bx, alpha), Mathf.lerp(ay, by, alpha), Mathf.lerp(az, bz, alpha));
    }

    @Override
    public void close(){
        if(closed) return;
        closed = true;
        if(role == Role.HOST){
            try{
                Message closedMessage = new Message(MpPackets.Type.HOST_CLOSED);
                closedMessage.reason = MpPackets.RejectReason.ROOM_CLOSED;
                closedMessage.detail = "Host encerrou a partida";
                byte[] data = MpPackets.encode(closedMessage);
                for(Long peer : players.keySet()){
                    if(peer == hostId) continue;
                    Transport.Endpoint ep = endpointFor(peer);
                    if(ep != null) transport.send(ep, Transport.Delivery.RELIABLE, data);
                }
            }catch(Exception ignored){}
        }else if(hostEndpoint != null){
            try{
                Message left = new Message(MpPackets.Type.PLAYER_LEFT);
                left.playerId = localId;
                transport.send(hostEndpoint, Transport.Delivery.RELIABLE, MpPackets.encode(left));
            }catch(Exception ignored){}
        }
        transport.close();
        if(cleanup != null) cleanup.run();
    }
}

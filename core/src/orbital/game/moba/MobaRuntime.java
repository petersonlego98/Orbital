package orbital.game.moba;

import arc.*;
import arc.math.Mathf;
import arc.struct.ObjectMap;
import arc.util.*;
import orbital.content.Blocks;
import orbital.entities.units.UnitController;
import orbital.gen.Unit;
import orbital.game.EventType.*;
import orbital.game.Team;
import orbital.game.moba.MobaMatch.Camp;
import orbital.game.moba.MobaMatch.Champion;
import orbital.game.moba.MobaMatch.Entity;
import orbital.game.moba.MobaMatch.Minion;
import orbital.game.moba.MobaMatch.Monster;
import orbital.game.moba.MobaMatch.Reinforcement;
import orbital.game.moba.MobaMatch.Structure;
import orbital.type.UnitType;
import orbital.world.Tile;
import static orbital.Vars.*;

/**
 * Runs a {@link MobaMatch} inside the game world: starts a match when a MOBA sector begins, ticks
 * the rules engine with the frame time and mirrors the combat units into the world as real units
 * (the same ground unit types, with a passive controller so the world AI does not move them) and
 * the structures as team-coloured wall blocks. Only active while {@code rules.modeName} is
 * {@code "moba"}, so other modes are untouched.
 */
public final class MobaRuntime{
    /** Fixed step of the rules engine, in seconds. */
    public static final float step = 1f / 30f;
    public static final String seedKey = "orbital.moba-seed";
    private static final float syncInterval = 0.05f;

    private static MobaMatch match;
    private static boolean installed;
    private static float accumulator, syncTimer;
    private static final ObjectMap<Integer, Unit> bodies = new ObjectMap<>();
    private static final ObjectMap<Integer, Tile> structureTiles = new ObjectMap<>();
    private static final ObjectMap<Integer, Structure> structureById = new ObjectMap<>();

    private MobaRuntime(){
    }

    /** The match running in the world, or null. */
    public static MobaMatch match(){
        return match;
    }

    public static boolean active(){
        return state != null && state.rules != null && !state.isMenu() && MobaMode.rulesName.equals(state.rules.modeName);
    }

    /** Installs the world hooks once. Safe to call from several places. */
    public static void install(){
        if(installed) return;
        installed = true;
        Events.run(Trigger.newGame, MobaRuntime::onNewGame);
        Events.run(Trigger.update, MobaRuntime::update);
        Events.on(WorldLoadEvent.class, e -> {
            if(match != null || !bodies.isEmpty() || !structureTiles.isEmpty()) clearWorld();
        });
    }

    private static void onNewGame(){
        if(!active()){
            stop();
            return;
        }
        begin(defaultSeed());
    }

    public static long defaultSeed(){
        return Core.settings == null ? 42L : Core.settings.getLong(seedKey, 42L);
    }

    /** Starts a match in the current world: places the structures and spawns the first bodies. */
    public static MobaMatch begin(long seed){
        clearWorld();
        match = MobaMode.newMatch(seed);
        accumulator = 0f;
        syncTimer = 0f;
        placeStructures();
        syncBodies();
        return match;
    }

    /** Ends the match and removes everything it put in the world. */
    public static void stop(){
        clearWorld();
        match = null;
    }

    /** Ticked every frame by the game; does nothing outside a MOBA sector or without a match. */
    public static void update(){
        if(match == null || !active()) return;
        //same frame delta convention as BattleRoyaleMode: Time.delta does not advance while paused
        float frame = Core.graphics == null ? 0f : Core.graphics.getDeltaTime();
        float delta = frame <= 0f ? Time.delta : Math.min(frame * 60f, 10f);
        float dt = delta / 60f;
        accumulator += dt;
        int steps = 0;
        while(accumulator >= step && steps < 8 && !match.over){
            match.update(step);
            accumulator -= step;
            steps++;
        }
        if(accumulator > step * 8f) accumulator = 0f;
        syncTimer -= dt;
        if(syncTimer <= 0f){
            syncTimer = syncInterval;
            syncBodies();
        }
    }

    // ---- structures as wall blocks -------------------------------------------------------------
    private static orbital.world.Block blockFor(Structure s){
        if(s.isCore) return Blocks.phaseWall;
        if(s.isInhibitor) return Blocks.plastaniumWall;
        return switch(s.tier){
            case 1 -> Blocks.copperWall;
            case 2 -> Blocks.titaniumWall;
            default -> Blocks.surgeWall;
        };
    }

    private static Team teamFor(int team){
        return team == 0 ? Team.sharded : team == 1 ? Team.crux : Team.derelict;
    }

    private static void placeStructures(){
        structureTiles.clear();
        structureById.clear();
        if(world == null || world.tiles == null) return;
        for(Structure s : match.structures){
            structureById.put(s.id, s);
            if(!s.alive) continue;
            int tx = (int)Math.floor(s.x), ty = (int)Math.floor(s.y);
            Tile tile = world.tile(tx, ty);
            if(tile == null || tile.block().isStatic()) continue;
            tile.setBlock(blockFor(s), teamFor(s.team));
            structureTiles.put(s.id, tile);
        }
    }

    private static void syncStructures(){
        if(structureTiles.isEmpty()) return;
        for(ObjectMap.Entry<Integer, Tile> en : structureTiles.entries()){
            Structure s = structureById.get(en.key);
            if(s != null && s.alive) continue;
            Tile tile = en.value;
            if(tile != null && !tile.block().isStatic()) tile.setBlock(Blocks.air);
            en.value = null;
        }
    }

    // ---- combat units as world units -----------------------------------------------------------
    private static UnitType typeOf(Entity e){
        return content.unit(e.unit);
    }

    private static float facingOf(Entity e){
        if(e instanceof Minion || e instanceof Reinforcement){
            float[] t = match.map.lane((int)e.lane).tangent(e.p);
            float deg = Mathf.atan2(t[1], t[0]) * Mathf.radDeg;
            return e.team == 0 ? deg : deg + 180f;
        }
        if(e instanceof Camp || e instanceof Monster){
            //neutral jungle life looks at the middle of the map
            float mid = MobaMap.size * 0.5f;
            return Mathf.atan2(mid - e.y, mid - e.x) * Mathf.radDeg;
        }
        //champions look at the enemy core
        float[] core = MobaMap.corePos(1 - Math.max(0, e.team));
        return Mathf.atan2(core[1] - e.y, core[0] - e.x) * Mathf.radDeg;
    }

    private static void syncBodies(){
        if(match == null) return;
        syncStructures();
        for(int i = 0; i < match.entities.size(); i++){
            Entity e = match.entities.get(i);
            if(!(e instanceof Champion || e instanceof Minion || e instanceof Camp || e instanceof Monster || e instanceof Reinforcement)) continue;
            Unit u = bodies.get(e.id);
            if(e.alive){
                if(u == null || u.dead || !u.isAdded()){
                    UnitType type = typeOf(e);
                    if(type == null) continue;
                    u = type.spawn(teamFor(e.team), e.x * MobaMap.tileSize, e.y * MobaMap.tileSize, facingOf(e));
                    u.controller(new Passive());
                    bodies.put(e.id, u);
                }
                u.set(e.x * MobaMap.tileSize, e.y * MobaMap.tileSize);
                u.rotation = facingOf(e);
                float ratio = e.maxHp <= 0f ? 0f : Math.max(0.02f, e.hp / e.maxHp);
                u.health = u.maxHealth * ratio;
            }else if(u != null){
                if(u.isAdded()) u.remove();
                bodies.remove(e.id);
            }
        }
    }

    private static void clearWorld(){
        for(Unit u : bodies.values()){
            if(u != null && u.isAdded()) u.remove();
        }
        bodies.clear();
        if(world != null && world.tiles != null){
            for(Tile tile : structureTiles.values()){
                if(tile != null && !tile.block().isStatic()) tile.setBlock(Blocks.air);
            }
        }
        structureTiles.clear();
        structureById.clear();
    }

    /** World unit controller that does nothing: the match engine decides everything. */
    public static final class Passive implements UnitController{
        private Unit unit;

        @Override
        public void unit(Unit unit){
            this.unit = unit;
        }

        @Override
        public Unit unit(){
            return unit;
        }
    }
}

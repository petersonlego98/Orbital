package orbital.game.moba;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import orbital.game.moba.MobaMap.CampSpot;
import orbital.game.moba.MobaMap.MonsterSpot;
import orbital.game.moba.MobaMap.Slot;
import static orbital.game.moba.MobaRoster.*;

/**
 * Headless rules engine of the 5v5 MOBA mode: two teams of five champions (driven by bots here),
 * three lanes with periodic minion waves, towers, inhibitors and the Núcleo at each base, neutral
 * jungle camps, gold, experience, levels, ability ranks and a shop at the fountain.
 *
 * <p>Everything is deterministic for a given seed. Units walk along their lane by a progress
 * value measured from the blue base, so no path-finding is needed: they stop at the first living
 * enemy structure ahead of them, and every lane starts at the blue Núcleo and ends at the red one.
 * The Núcleo can only be damaged after at least one inhibitor of its team has fallen.</p>
 */
public final class MobaMatch{
    public static final float waveInterval = 30f;
    public static final float firstWaveDelay = 5f;
    public static final float goldPerSecond = 2f;
    public static final float respawnBase = 6f, respawnPerLevel = 2f;
    public static final float blockerMargin = 0.8f;
    public static final int maxEvents = 200;
    /** Spacing between consecutive minions of a wave, in tiles: twice the minion radius plus a small gap. */
    public static final float fileSpacing = 1.7f;
    /** Lane progress where a wave or a champion enters the lane: clear of the Núcleo (radius 3.0 tiles). */
    public static final float baseClearance = 4.6f;
    /** Lane progress where a reinforcement (radius 2.0) enters the lane. */
    public static final float reinforcementClearance = 5.4f;
    /**
     * Distance ahead (tiles) within which a structure keeps a lane walker on its detour line: the
     * column stays shifted while it passes a group of structures and only returns to the centre
     * line once the lane ahead is clear, so consecutive detours never cross the follower behind.
     */
    public static final float detourHold = 10f;
    public static final int maxProjectiles = 600;

    // ---- entities ------------------------------------------------------------------------------
    public static abstract class Entity{
        public int id;
        /** 0 azul, 1 vermelho, -1 neutro. */
        public int team;
        public String kind;
        /** Ground unit used as visual (one of the 28 units of units3d.json). */
        public String unit;
        public float x, y, hp, maxHp, armor, damage, range, interval, cooldown, speed, radius = 1f;
        public float shield, shieldTime;
        public float lane, p, lateral;
        /** Lateral line the unit returns to when the lane ahead is clear. */
        public float preferredLateral;
        public boolean alive = true;
        public float lastDamageTime = -999f;
        /** Last target a shot was fired at, for the renderer to aim and face the unit. */
        public float aimX, aimY;
        public boolean aiming;
        /** Match time of the last shot, for the recoil animation. */
        public float lastAttackTime = -99f;
        /** Side (+1 counter-clockwise, -1 clockwise) and time left of the current slide around an obstacle. */
        public int avoidDir;
        public float avoidTime;

        public boolean isChampion(){
            return this instanceof Champion;
        }
    }

    public static final class Champion extends Entity{
        public ChampionDef def;
        public String name;
        public Role role;
        public int slot, level = 1, skillPoints, kills, deaths, assists;
        public float xp;
        public float gold;
        public boolean human, retreating, jungling;
        public float respawnTimer, speedBuff, speedBuffTime, attackSpeedMult = 1f;
        public final int[] abilityRank = new int[4];
        public final float[] abilityCd = new float[4];
        public final List<ItemDef> items = new ArrayList<>();
        public final Map<Integer, Float> damageBy = new LinkedHashMap<>();
        public Camp campTarget;
        public Monster monsterTarget;

        public int xpNext(){
            return xpToNext(level);
        }
    }

    public static final class Minion extends Entity{
        public MinionDef def;
        public int wave;
        public float gold, xp;
        /** Lateral slot of this minion once it stops to fight; travel stays on the lane centre line. */
        public float formation;
    }

    public static final class Structure extends Entity{
        public int tier;
        public float gold, xp;
        public boolean isCore, isInhibitor, isTower;
    }

    public static final class Camp extends Entity{
        public CampDef def;
        public int spotIndex;
        public boolean aggro;
        public float respawnTimer, gold, xp;
    }

    /** Neutral T5 jungle monster. Defeating it hands the killer's team a lane reinforcement. */
    public static final class Monster extends Entity{
        public MonsterDef def;
        public int spotIndex;
        public boolean aggro;
        public float respawnTimer, gold, xp;
        /** Team that defeated it last, -1 while it has not been taken since it respawned. */
        public int capturedBy = -1;
    }

    /** A captured monster marching down a lane for its team. */
    public static final class Reinforcement extends Entity{
        public MonsterDef def;
        public int lane;
        public float gold, xp;
    }

    /** A defeated monster waiting for its team to send it down a lane. */
    public static final class Capture{
        public final MonsterDef def;
        public final int spotIndex;
        public final float x, y;

        Capture(MonsterDef def, int spotIndex, float x, float y){
            this.def = def;
            this.spotIndex = spotIndex;
            this.x = x;
            this.y = y;
        }
    }

    /**
     * A wave still leaving its base: the minions come out one at a time at the lane start, so the
     * column forms as they walk and the spawn point is never overlapped by another minion, a
     * champion or an own structure. The order is the column order: melee, ranged, siege, super.
     */
    private static final class PendingWave{
        final int team, lane;
        final List<MinionDef> defs = new ArrayList<>();
        int next;
        Minion last;

        PendingWave(int team, int lane){
            this.team = team;
            this.lane = lane;
        }
    }

    /**
     * A shot in flight: fired by {@code attack}, homes on its target and applies the damage when it
     * arrives. {@code unit}, {@code kind} and {@code tier} tell the renderer which shot to draw.
     */
    public static final class Projectile{
        public int id;
        public Entity source, target;
        public int team;
        public String kind;
        public String unit;
        public int tier;
        public float x, y, sx, sy, tx, ty, speed, damage, time, total;
    }

    // ---- state ---------------------------------------------------------------------------------
    public final MobaMap map;
    public final long seed;
    private final Random random;
    public final List<Entity> entities = new ArrayList<>();
    public final List<Champion> champions = new ArrayList<>();
    public final List<Minion> minions = new ArrayList<>();
    public final List<Structure> structures = new ArrayList<>();
    public final List<Camp> camps = new ArrayList<>();
    public final List<Monster> monsters = new ArrayList<>();
    public final List<Reinforcement> reinforcements = new ArrayList<>();
    /** Shots in flight; damage is applied when they reach their target. */
    public final List<Projectile> projectiles = new ArrayList<>();
    /** Defeated jungle monsters not sent to a lane yet, per team. */
    @SuppressWarnings("unchecked")
    public final List<Capture>[] captured = new List[]{new ArrayList<>(), new ArrayList<>()};
    /** Waves still coming out of the base (see {@link PendingWave}). */
    private final List<PendingWave> pendingWaves = new ArrayList<>();
    public final Champion[][] teams = new Champion[2][5];
    public final List<String> events = new ArrayList<>();
    public final List<String> feed = new ArrayList<>();
    public float time;
    public boolean over;
    public int winner = -1;
    public int waveNumber;
    public float waveTimer = firstWaveDelay;
    public float timeLimit = 3600f;
    /** Total lane reinforcements sent by both teams so far. */
    public int reinforcementsSent;
    /** Total shots fired by every unit and structure so far (tests and diagnostics). */
    public int shotsFired;
    /** When false the champions stand still (tests, or a match driven by a human input layer). */
    public boolean botsEnabled = true;
    private final boolean[] inhibitorDown = new boolean[2];
    private int nextId = 1;

    public MobaMatch(MobaMap map, long seed){
        this(map, seed, defaultBlue(), defaultRed());
    }

    public MobaMatch(MobaMap map, long seed, String[] blueUnits, String[] redUnits){
        this.map = map;
        this.seed = seed;
        this.random = new Random(seed);
        String[][] picks = {blueUnits, redUnits};
        for(int team = 0; team < 2; team++){
            for(int slot = 0; slot < 5; slot++){
                ChampionDef def = MobaRoster.champion(picks[team][slot]);
                if(def.role != composition[slot]) throw new IllegalArgumentException(picks[team][slot] + " nao e " + composition[slot]);
                Champion c = new Champion();
                c.id = nextId++;
                c.team = team;
                c.kind = "champion";
                c.unit = def.unit;
                c.def = def;
                c.name = def.label();
                c.role = def.role;
                c.slot = slot;
                c.human = false;
                c.lane = compositionLane[slot];
                c.jungling = c.role == Role.lutador;
                c.maxHp = c.hp = def.hp;
                c.damage = def.damage;
                c.armor = def.armor;
                c.range = MobaRanges.of(c.unit);
                c.interval = def.interval;
                c.speed = MobaRanges.moveSpeed(c.unit);
                c.radius = 1.2f;
                c.lateral = c.preferredLateral = (slot - 2) * 0.5f;
                float[] f = MobaMap.fountainSlot(team, slot);
                c.x = f[0];
                c.y = f[1];
                //p is measured from the blue base: red's own base is the end of the lane
                c.p = team == 0 ? baseClearance : map.lane((int)c.lane).length - baseClearance;
                teams[team][slot] = c;
                champions.add(c);
                entities.add(c);
            }
        }
        for(Slot slot : map.slots){
            StructureDef def = MobaRoster.structure(slot.kind);
            Structure s = new Structure();
            s.id = nextId++;
            s.team = slot.team;
            s.kind = slot.kind;
            s.isCore = slot.kind.equals("core");
            s.isInhibitor = slot.kind.equals("inhibitor");
            s.isTower = slot.kind.equals("tower");
            s.unit = null;
            s.tier = slot.tier;
            s.lane = slot.lane;
            s.p = slot.s;
            s.x = slot.x;
            s.y = slot.y;
            s.maxHp = s.hp = def.hp;
            s.damage = def.damage;
            s.armor = def.armor;
            s.range = s.isTower ? MobaRanges.tower(s.tier) : 0f;
            s.interval = def.interval;
            s.gold = def.gold;
            s.xp = def.xp;
            s.radius = s.isCore ? 3f : s.isTower ? 1.8f : 2.2f;
            structures.add(s);
            entities.add(s);
        }
        for(CampSpot spot : map.camps){
            CampDef[] pack = spot.big ? bigCamp : smallCamp;
            for(int i = 0; i < pack.length; i++){
                CampDef def = pack[i];
                Camp camp = new Camp();
                camp.id = nextId++;
                camp.team = -1;
                camp.kind = "camp";
                //jungle creeps are the T2 ground units, spread around the camp spot
                camp.unit = def.unit;
                camp.def = def;
                camp.spotIndex = spot.index;
                float ang = 90f + i * 360f / pack.length;
                camp.x = spot.x + (float)Math.cos(Math.toRadians(ang)) * 1.1f;
                camp.y = spot.y + (float)Math.sin(Math.toRadians(ang)) * 1.1f;
                camp.maxHp = camp.hp = def.hp;
                camp.damage = def.damage;
                camp.armor = def.armor;
                camp.range = MobaRanges.of(camp.unit);
                camp.interval = def.interval;
                camp.speed = 0f;
                camp.gold = def.gold;
                camp.xp = def.xp;
                camp.radius = 0.9f;
                camps.add(camp);
                entities.add(camp);
            }
        }
        for(MonsterSpot spot : map.monsters){
            MonsterDef def = MobaRoster.monsterAt(spot.index);
            Monster monster = new Monster();
            monster.id = nextId++;
            monster.team = -1;
            monster.kind = "monster";
            //jungle monsters are the T5 ground units
            monster.unit = def.unit;
            monster.def = def;
            monster.spotIndex = spot.index;
            monster.x = spot.x;
            monster.y = spot.y;
            monster.maxHp = monster.hp = def.hp;
            monster.damage = def.damage;
            monster.armor = def.armor;
            monster.range = MobaRanges.of(monster.unit);
            monster.interval = def.interval;
            monster.speed = MobaRanges.moveSpeed(monster.unit);
            monster.gold = def.gold;
            monster.xp = def.xp;
            monster.radius = 2.2f;
            monsters.add(monster);
            entities.add(monster);
        }
        recomputeInhibitors();
    }

    /** Five T4 ground units covering the five roles. */
    public static String[] defaultBlue(){
        return new String[]{"vanquish", "arkyid", "vela", "scepter", "tecta"};
    }

    public static String[] defaultRed(){
        return new String[]{"vanquish", "arkyid", "vela", "scepter", "tecta"};
    }

    public static int xpToNext(int level){
        return 100 + 55 * (level - 1);
    }

    public static float respawnTime(int level){
        return respawnBase + respawnPerLevel * level;
    }

    public static String teamName(int team){
        return team == 0 ? "azul" : team == 1 ? "vermelho" : "neutro";
    }

    // ---- queries -------------------------------------------------------------------------------
    public Champion champion(int team, int slot){
        return teams[team][slot];
    }

    public Champion championByName(String name){
        for(Champion c : champions) if(c.name.equalsIgnoreCase(name)) return c;
        return null;
    }

    public Structure structure(int team, int lane, String kind, int tier){
        for(Structure s : structures){
            if(s.team == team && s.lane == lane && s.kind.equals(kind) && s.tier == tier) return s;
        }
        return null;
    }

    public Structure core(int team){
        for(Structure s : structures) if(s.isCore && s.team == team) return s;
        return null;
    }

    public int towersAlive(int team){
        int n = 0;
        for(Structure s : structures) if(s.isTower && s.team == team && s.alive) n++;
        return n;
    }

    public int towersDestroyed(int team){
        return 9 - towersAlive(team);
    }

    public boolean inhibitorDestroyed(int team, int lane){
        Structure s = structure(team, lane, "inhibitor", 0);
        return s != null && !s.alive;
    }

    /** The Núcleo is vulnerable once at least one inhibitor of its team has fallen. */
    public boolean coreVulnerable(int team){
        return inhibitorDown[team];
    }

    private void recomputeInhibitors(){
        for(int team = 0; team < 2; team++){
            boolean down = false;
            for(Structure s : structures) if(s.isInhibitor && s.team == team && !s.alive) down = true;
            inhibitorDown[team] = down;
        }
    }

    public int aliveMinions(int team){
        int n = 0;
        for(Minion m : minions) if(m.alive && m.team == team) n++;
        return n;
    }

    public int aliveMonsters(){
        int n = 0;
        for(Monster m : monsters) if(m.alive) n++;
        return n;
    }

    /** Defeated monsters of a team that were not sent to a lane yet. */
    public int capturedCount(int team){
        return team < 0 || team > 1 ? 0 : captured[team].size();
    }

    /** Nearest lane to a point of the map, measured in tiles. */
    public int nearestLane(float x, float y){
        int best = 0;
        float bestD = Float.MAX_VALUE;
        for(int i = 0; i < map.lanes.length; i++){
            float d = map.lanes[i].distanceTo(x, y);
            if(d < bestD){
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * Sends the oldest captured jungle monster of {@code team} down {@code lane} as a lane
     * reinforcement. Bots do this right after the capture; a human control layer can choose the
     * lane by calling this method while {@code botsEnabled} is false.
     */
    public boolean deployReinforcement(int team, int lane){
        if(team < 0 || team > 1 || lane < 0 || lane >= map.lanes.length) return false;
        if(captured[team].isEmpty()) return false;
        Capture cap = captured[team].remove(0);
        Reinforcement r = new Reinforcement();
        r.id = nextId++;
        r.team = team;
        r.kind = "reinforcement";
        r.unit = cap.def.unit;
        r.def = cap.def;
        r.lane = lane;
        r.lateral = 0f;
        r.preferredLateral = 0f;
        r.radius = 2.0f;
        float L = map.lane(lane).length;
        r.p = freeLaneProgress(r, lane, team == 0 ? reinforcementClearance : L - reinforcementClearance, team == 0 ? 1 : -1, 0f);
        r.maxHp = r.hp = cap.def.hp;
        r.damage = cap.def.damage;
        r.armor = cap.def.armor;
        r.range = MobaRanges.of(r.unit);
        r.interval = cap.def.interval;
        r.speed = MobaRanges.moveSpeed(r.unit);
        r.gold = 150f;
        r.xp = 120f;
        placeOnLane(r);
        reinforcements.add(r);
        entities.add(r);
        reinforcementsSent++;
        event("Reforco " + cap.def.unit + " enviado pelo time " + teamName(team) + " na rota " + MobaMap.laneNames[lane]);
        return true;
    }

    private void autoDeploy(){
        for(int team = 0; team < 2; team++){
            while(!captured[team].isEmpty()){
                Capture cap = captured[team].get(0);
                if(!deployReinforcement(team, nearestLane(cap.x, cap.y))) break;
            }
        }
    }

    public float totalGold(int team){
        float g = 0f;
        for(Champion c : champions) if(c.team == team) g += c.gold;
        return g;
    }

    public boolean atFountain(Champion c){
        float[] f = MobaMap.fountainPos(c.team);
        return Math.hypot(c.x - f[0], c.y - f[1]) <= MobaMap.fountainRadius;
    }

    public static float dist(Entity a, Entity b){
        return (float)Math.hypot(a.x - b.x, a.y - b.y);
    }

    public static float dist(Entity a, float x, float y){
        return (float)Math.hypot(a.x - x, a.y - y);
    }

    private void event(String text){
        events.add(String.format("[%04.0fs] %s", time, text));
        if(events.size() > maxEvents) events.remove(0);
        feed.add(text);
    }

    // ---- main loop -----------------------------------------------------------------------------
    public void update(float dt){
        if(over || dt <= 0f) return;
        time += dt;

        waveTimer -= dt;
        if(waveTimer <= 0f){
            waveNumber++;
            spawnWave();
            waveTimer += waveInterval;
        }
        updateSpawnQueue();

        for(int i = 0; i < champions.size(); i++) thinkChampion(champions.get(i), dt);
        for(int i = 0; i < minions.size(); i++){
            Minion m = minions.get(i);
            if(m.alive) thinkMinion(m, dt);
        }
        for(int i = 0; i < reinforcements.size(); i++){
            Reinforcement r = reinforcements.get(i);
            if(r.alive) thinkReinforcement(r, dt);
        }
        for(int i = 0; i < structures.size(); i++){
            Structure s = structures.get(i);
            if(s.alive && s.isTower) thinkTower(s, dt);
        }
        for(int i = 0; i < camps.size(); i++) thinkCamp(camps.get(i), dt);
        for(int i = 0; i < monsters.size(); i++) thinkMonster(monsters.get(i), dt);
        if(botsEnabled) autoDeploy();
        updateProjectiles(dt);

        if(!minions.isEmpty()){
            for(Iterator<Minion> it = minions.iterator(); it.hasNext(); ){
                Minion m = it.next();
                if(!m.alive){
                    entities.remove(m);
                    it.remove();
                }
            }
        }
        if(!reinforcements.isEmpty()){
            for(Iterator<Reinforcement> it = reinforcements.iterator(); it.hasNext(); ){
                Reinforcement r = it.next();
                if(!r.alive){
                    entities.remove(r);
                    it.remove();
                }
            }
        }
        if(!over && time >= timeLimit) finishByScore();
    }

    /** Runs the whole match at a fixed step; returns the number of steps simulated. */
    public int run(float dt, float maxSeconds){
        int steps = 0;
        while(!over && time < maxSeconds){
            update(dt);
            steps++;
        }
        return steps;
    }

    private void finishByScore(){
        over = true;
        int[] score = new int[2];
        for(int team = 0; team < 2; team++){
            score[team] = towersDestroyed(1 - team) + (coreVulnerable(1 - team) ? 2 : 0);
            for(int lane = 0; lane < 3; lane++) if(inhibitorDestroyed(1 - team, lane)) score[team] += 2;
        }
        winner = score[0] == score[1] ? -1 : score[0] > score[1] ? 0 : 1;
        event("Tempo esgotado; vencedor: " + (winner < 0 ? "empate" : teamName(winner)));
    }

    // ---- waves ---------------------------------------------------------------------------------
    private float minionScale(){
        //late waves get tougher so the match converges instead of stalling forever
        return 1f + (time / 300f) * 0.08f;
    }

    private void spawnWave(){
        for(int lane = 0; lane < 3; lane++){
            for(int team = 0; team < 2; team++){
                boolean superWave = inhibitorDestroyed(1 - team, lane);
                PendingWave wave = new PendingWave(team, lane);
                //order from the front of the column to the tail: melee, ranged, siege, super
                for(int i = 0; i < 3; i++) wave.defs.add(MobaRoster.melee);
                for(int i = 0; i < 3; i++) wave.defs.add(MobaRoster.ranged);
                if(waveNumber % 3 == 0) wave.defs.add(MobaRoster.siege);
                if(superWave) wave.defs.add(MobaRoster.superMinion);
                pendingWaves.add(wave);
            }
        }
    }

    /**
     * Lets the pending waves out one minion at a time: the next one only leaves the spawn point
     * when the previous one has cleared {@link #fileSpacing} tiles ahead and nothing else overlaps
     * the spot. The column therefore forms as they walk, with no overlap at any moment.
     */
    private void updateSpawnQueue(){
        if(pendingWaves.isEmpty()) return;
        Minion probe = new Minion();
        probe.radius = 0.8f;
        probe.lateral = 0f;
        for(Iterator<PendingWave> it = pendingWaves.iterator(); it.hasNext(); ){
            PendingWave w = it.next();
            if(w.next >= w.defs.size()){
                it.remove();
                continue;
            }
            int dir = w.team == 0 ? 1 : -1;
            float L = map.lane(w.lane).length;
            float anchor = w.team == 0 ? baseClearance : L - baseClearance;
            Minion last = w.last;
            if(last != null && last.alive && dir * (last.p - anchor) < fileSpacing) continue;
            float[] pos = map.walkerPos(w.lane, anchor, 0f);
            if(blocked(probe, pos[0], pos[1])) continue;
            w.last = spawnMinion(w.team, w.lane, anchor, w.defs.get(w.next), w.next, w.next);
            w.next++;
        }
    }

    /** Nearest free lane progress to {@code p}, walking {@code dir} until no unit or structure overlaps the spot. */
    private float freeLaneProgress(Entity e, int lane, float p, int dir, float lateral){
        float L = map.lane(lane).length;
        float cur = Math.max(0f, Math.min(L, p));
        for(int k = 0; k < 40; k++){
            float[] pos = map.walkerPos(lane, cur, lateral);
            if(!blocked(e, pos[0], pos[1])) return cur;
            cur += dir * 1f;
            if(cur < 0f || cur > L) break;
        }
        return Math.max(0f, Math.min(L, cur));
    }

    /**
     * Lateral formation slot of a wave member: the three melee and the three ranged each walk
     * abreast (slots 1.8 tiles apart, wider than a minion diameter), siege and super take the
     * centre. The wave therefore fights as a line instead of a single file.
     */
    private static float formationLateral(int index){
        return index < 6 ? (index % 3 - 1) * 1.8f : 0f;
    }

    private Minion spawnMinion(int team, int lane, float p, MinionDef def, int index, int variant){
        Minion m = new Minion();
        m.id = nextId++;
        m.team = team;
        m.kind = "minion";
        m.unit = def.unitFor(variant);
        m.def = def;
        m.lane = lane;
        m.p = p;
        m.formation = formationLateral(index);
        //travel in single file (the column only opens into the formation when it stops to fight)
        m.lateral = m.preferredLateral = 0f;
        m.wave = waveNumber;
        float scale = minionScale();
        m.maxHp = m.hp = def.hp * scale;
        m.damage = def.damage * scale;
        m.armor = def.armor;
        m.range = MobaRanges.of(m.unit);
        m.interval = def.interval;
        m.speed = MobaRanges.moveSpeed(m.unit);
        m.gold = def.gold;
        m.xp = def.xp;
        m.radius = 0.8f;
        placeOnLane(m);
        minions.add(m);
        entities.add(m);
        return m;
    }

    private void placeOnLane(Entity e){
        float[] pos = map.walkerPos((int)e.lane, e.p, e.lateral);
        e.x = pos[0];
        e.y = pos[1];
    }

    // ---- rigid collision and lane movement -----------------------------------------------------

    private static boolean solid(Entity e){
        return e instanceof Structure || e instanceof Champion || e instanceof Minion || e instanceof Camp
            || e instanceof Monster || e instanceof Reinforcement;
    }

    /** First unit or structure that overlaps a unit of radius {@code self.radius} placed at (x, y). */
    private Entity blocker(Entity self, float x, float y){
        for(int i = 0; i < entities.size(); i++){
            Entity e = entities.get(i);
            if(e == self || !e.alive || !solid(e)) continue;
            float dx = e.x - x, dy = e.y - y;
            float min = e.radius + self.radius;
            if(dx > min || dx < -min || dy > min || dy < -min) continue;
            if(dx * dx + dy * dy < min * min - 1e-4f) return e;
        }
        return null;
    }

    /** Rigid blocking: true when (x, y) is off the map, inside a wall tile or overlaps another unit or a structure. */
    private boolean blocked(Entity self, float x, float y){
        if(x < 0f || y < 0f || x >= MobaMap.size || y >= MobaMap.size) return true;
        if(map.tileAt((int)x, (int)y) == MobaMap.Tile.wall) return true;
        return blocker(self, x, y) != null;
    }

    /**
     * Moves a lane walker to progress {@code np}, keeping its lateral line. When the way is blocked
     * the unit stops; a structure in the way makes it sidestep around it (to the nearest free side).
     * With {@code steerUnits} the unit also sidesteps around other units (champions overtaking, a
     * minion file spreading around its stopped front rank); if the first side is taken it tries the
     * other side of the blocker, and the lateral line never leaves {@link #laneLateralLimit}.
     * @return whether the unit advanced
     */
    private boolean laneMove(Entity e, float np, float dt, boolean steerUnits){
        if(e.avoidTime > 0f) e.avoidTime -= dt;
        int lane = (int)e.lane;
        float[] pos = map.walkerPos(lane, np, e.lateral);
        if(!blocked(e, pos[0], pos[1])){
            e.p = np;
            e.x = pos[0];
            e.y = pos[1];
            //drift back to the preferred line once the structures of the lane are behind
            float delta = e.preferredLateral - e.lateral;
            float[] ahead = map.walkerPos(lane, np + (e.team == 0 ? 1.4f : -1.4f), e.preferredLateral);
            if(Math.abs(delta) > 0.01f && !structureNear(e) && !blocked(e, ahead[0], ahead[1])){
                float s = Math.min(Math.abs(delta), 2.2f * dt);
                float nl = e.lateral + Math.signum(delta) * s;
                float[] p2 = map.walkerPos(lane, e.p, nl);
                if(!blocked(e, p2[0], p2[1])){
                    e.lateral = nl;
                    e.x = p2[0];
                    e.y = p2[1];
                }
            }
            return true;
        }
        Entity b = blocker(e, pos[0], pos[1]);
        if(b == null) return false;
        if(!steerUnits && !(b instanceof Structure) && !(b instanceof Champion)) return false;
        //queue behind allied units: sidestepping around the own file is what shoved the whole
        //wave sideways and back, in a loop. Champions still overtake their own troops.
        if(!(e instanceof Champion) && !(b instanceof Structure) && b.team == e.team) return false;
        //lateral coordinate of the blocker on this lane, then aim for a free side of it
        float bl = map.lane(lane).lateralOf(b.x, b.y);
        float need = b.radius + e.radius + 0.25f;
        float limit = lateralLimit(e);
        float side;
        if(e.avoidTime > 0f && e.avoidDir != 0) side = e.avoidDir; //committed side: no flip-flopping
        else if(e.lateral > bl + 0.01f) side = 1f;
        else if(e.lateral < bl - 0.01f) side = -1f;
        //exact tie head-on: each team passes on its own left, so the two files separate
        else side = e.team == 1 ? -1f : 1f;
        e.avoidDir = (int)side;
        e.avoidTime = 0.6f;
        for(int attempt = 0; attempt < 2; attempt++){
            float target = bl + side * need;
            if(target > limit) target = limit;
            if(target < -limit) target = -limit;
            float delta = target - e.lateral;
            if(Math.abs(delta) >= 0.02f){
                float s = Math.min(Math.abs(delta), 2.6f * dt);
                float nl = e.lateral + Math.signum(delta) * s;
                float[] p2 = map.walkerPos(lane, np, nl);
                if(!blocked(e, p2[0], p2[1])){
                    e.lateral = nl;
                    e.p = np;
                    e.x = p2[0];
                    e.y = p2[1];
                    return true;
                }
                //sidestep while holding the lane progress
                float[] p3 = map.walkerPos(lane, e.p, nl);
                if(!blocked(e, p3[0], p3[1])){
                    e.lateral = nl;
                    e.x = p3[0];
                    e.y = p3[1];
                    return false;
                }
            }
            //that side is taken too: try the other side of the blocker
            side = -side;
        }
        return false;
    }

    /**
     * Farthest lateral (tiles) a lane walker takes when sidestepping around a blocker: just enough to
     * clear an inhibitor (radius 2.2) with its own radius and a margin.
     */
    private static float lateralLimit(Entity e){
        return 2.2f + e.radius + 0.3f;
    }

    /** Whether a living structure of this lane is within {@link #detourHold} tiles of the unit's progress. */    private boolean structureNear(Entity e){
        int lane = (int)e.lane;
        for(Structure s : structures){
            if(!s.alive || s.isCore || s.lane != lane) continue;
            if(Math.abs(s.p - e.p) <= detourHold) return true;
        }
        return false;
    }

    /**
     * Rigid free movement (jungle, retreat). When the way is free it walks straight at the goal; when
     * it is blocked it slides around the blocker on one side, and keeps sliding for a short committed
     * stretch ({@link #avoidTime}) before probing the straight way again. A long obstacle such as a
     * minion file is thus walked around instead of being pushed against.
     */
    private boolean freeMove(Entity e, float dx, float dy){
        float len = (float)Math.hypot(dx, dy);
        if(len <= 1e-6f) return false;
        boolean sliding = e.avoidTime > 0f && e.avoidDir != 0;
        if(!sliding && !blocked(e, e.x + dx, e.y + dy)){
            e.x += dx;
            e.y += dy;
            return true;
        }
        Entity b = sliding ? nearestTouching(e) : blockerAhead(e, e.x + dx, e.y + dy, dx, dy);
        if(b == null){
            e.avoidDir = 0;
            e.avoidTime = 0f;
            if(!blocked(e, e.x + dx, e.y + dy)){
                e.x += dx;
                e.y += dy;
                return true;
            }
            b = blockerAhead(e, e.x + dx, e.y + dy, dx, dy);
        }
        if(b != null){
            float nx = e.x - b.x, ny = e.y - b.y;
            float nl = (float)Math.hypot(nx, ny);
            if(nl > 1e-4f){
                float ux = nx / nl, uy = ny / nl;
                int dir = e.avoidDir;
                if(dir == 0){
                    //rotation around the blocker: +1 counter-clockwise; a tie is broken by parity so it stays stable
                    float dot = -uy * dx + ux * dy;
                    dir = dot > 1e-3f ? 1 : dot < -1e-3f ? -1 : ((e.id & 1) == 0 ? 1 : -1);
                    e.avoidTime = 0.5f;
                }
                for(int attempt = 0; attempt < 2; attempt++){
                    float tx = -uy * dir, ty = ux * dir;
                    float sx = (tx * 0.85f + ux * 0.15f) * len, sy = (ty * 0.85f + uy * 0.15f) * len;
                    if(!blocked(e, e.x + sx, e.y + sy)){
                        e.avoidDir = dir;
                        e.x += sx;
                        e.y += sy;
                        return true;
                    }
                    if(!blocked(e, e.x + tx * len, e.y + ty * len)){
                        e.avoidDir = dir;
                        e.x += tx * len;
                        e.y += ty * len;
                        return true;
                    }
                    dir = -dir;
                }
            }
        }
        //wall tile or a corner of obstacles: turn the heading
        float base = (float)Math.atan2(dy, dx);
        float[] turns = {35f, -35f, 70f, -70f, 105f, -105f, 140f, -140f, 180f};
        for(float turn : turns){
            float a = base + (float)Math.toRadians(turn);
            float nx = e.x + (float)Math.cos(a) * len, ny = e.y + (float)Math.sin(a) * len;
            if(!blocked(e, nx, ny)){
                e.x = nx;
                e.y = ny;
                e.avoidDir = 0;
                e.avoidTime = 0f;
                return true;
            }
        }
        return false;
    }

    /** Nearest living unit or structure almost touching {@code e}, or null. */
    private Entity nearestTouching(Entity e){
        Entity best = null;
        float bestGap = 0.45f;
        for(int i = 0; i < entities.size(); i++){
            Entity o = entities.get(i);
            if(o == e || !o.alive || !solid(o)) continue;
            float gap = (float)Math.hypot(o.x - e.x, o.y - e.y) - o.radius - e.radius;
            if(gap < bestGap){
                bestGap = gap;
                best = o;
            }
        }
        return best;
    }

    /** Overlapping blocker that lies farthest ahead along the desired direction (the one to slide around). */
    private Entity blockerAhead(Entity self, float x, float y, float dx, float dy){
        Entity best = null;
        float bestScore = -Float.MAX_VALUE;
        for(int i = 0; i < entities.size(); i++){
            Entity e = entities.get(i);
            if(e == self || !e.alive || !solid(e)) continue;
            float ex = e.x - x, ey = e.y - y;
            float min = e.radius + self.radius;
            if(ex * ex + ey * ey >= min * min - 1e-4f) continue;
            float ahead = (e.x - self.x) * dx + (e.y - self.y) * dy;
            if(ahead > bestScore){
                bestScore = ahead;
                best = e;
            }
        }
        return best;
    }

    /** Distance from a unit's centre to the edge of the target: the range is measured from the shooter. */
    private static float edgeDist(Entity a, Entity b){
        return Math.max(0f, dist(a, b) - b.radius);
    }

    // ---- combat --------------------------------------------------------------------------------
    private boolean hostile(Entity a, Entity b){
        if(!b.alive || a.team == b.team) return false;
        return !(a.team == -1 && b.team == -1);
    }

    private boolean targetable(Entity e){
        if(!e.alive) return false;
        if(e instanceof Structure s && s.isCore && !coreVulnerable(s.team)) return false;
        return true;
    }

    private Champion championById(int id){
        for(Champion c : champions) if(c.id == id) return c;
        return null;
    }

    private Champion nearestChampion(int team, float x, float y, float maxDist){
        Champion best = null;
        float bestD = maxDist;
        for(Champion c : champions){
            if(!c.alive || (team >= 0 && c.team != team)) continue;
            float d = dist(c, x, y);
            if(d < bestD){
                bestD = d;
                best = c;
            }
        }
        return best;
    }

    /** Fires a shot at {@code target}; the damage is applied by {@link #updateProjectiles} on arrival. */
    private void attack(Entity attacker, Entity target){
        if(attacker.cooldown > 0f || !targetable(target) || attacker.damage <= 0f) return;
        float dmg = attacker.damage;
        if(attacker instanceof Minion m && target instanceof Structure) dmg *= m.def.structureBonus;
        Projectile p = new Projectile();
        p.id = nextId++;
        p.source = attacker;
        p.target = target;
        p.team = attacker.team;
        p.kind = attacker.kind;
        p.unit = attacker.unit;
        p.tier = attacker instanceof Structure s ? s.tier : 0;
        p.x = p.sx = attacker.x;
        p.y = p.sy = attacker.y;
        //the renderer orients the shot (tail, muzzle, sparks) by sx,sy -> tx,ty, like the 2D
        //bullet rotation; leaving these at 0,0 pointed every shot at the map origin
        p.tx = target.x;
        p.ty = target.y;
        p.speed = projectileSpeed(attacker);
        p.damage = dmg;
        p.total = dist(attacker, target) / Math.max(1f, p.speed);
        projectiles.add(p);
        if(projectiles.size() > maxProjectiles) projectiles.remove(0);
        shotsFired++;
        attacker.lastAttackTime = time;
        attacker.aiming = true;
        attacker.aimX = target.x;
        attacker.aimY = target.y;
        float iv = attacker.interval;
        if(attacker instanceof Champion c) iv /= Math.max(0.2f, c.attackSpeedMult);
        attacker.cooldown = Math.max(0.15f, iv);
    }

    /** Speed of a shot in tiles per second: the real 2D bullet speed of the attacker's weapon. */
    public static float projectileSpeed(Entity attacker){
        if(attacker instanceof Structure s) return MobaRanges.towerShotSpeed(s.tier);
        return MobaRanges.shotSpeed(attacker.unit);
    }

    private void updateProjectiles(float dt){
        if(projectiles.isEmpty()) return;
        for(Iterator<Projectile> it = projectiles.iterator(); it.hasNext(); ){
            Projectile p = it.next();
            p.time += dt;
            if(over || p.target == null || !p.target.alive || p.time > 5f){
                it.remove();
                continue;
            }
            if(p.target instanceof Structure s && s.isCore && !coreVulnerable(s.team)){
                it.remove();
                continue;
            }
            p.tx = p.target.x;
            p.ty = p.target.y;
            float dx = p.target.x - p.x, dy = p.target.y - p.y;
            float d = (float)Math.hypot(dx, dy);
            float step = p.speed * dt;
            float reach = Math.max(0.12f, p.target.radius * 0.55f);
            if(d <= step + reach){
                it.remove();
                dealDamage(p.target, p.damage, p.source);
            }else{
                p.x += dx / d * step;
                p.y += dy / d * step;
            }
        }
    }

    /** Applies one hit: armor mitigation, shield, kill credit. Returns the damage that went through. */
    public float dealDamage(Entity target, float raw, Entity source){
        if(over || !target.alive) return 0f;
        if(target instanceof Structure s && s.isCore && !coreVulnerable(s.team)) return 0f;
        float dmg = raw * 100f / (100f + Math.max(0f, target.armor));
        if(target.shield > 0f){
            float absorbed = Math.min(target.shield, dmg);
            target.shield -= absorbed;
            dmg -= absorbed;
            if(target.shield <= 0f){
                target.shield = 0f;
                target.shieldTime = 0f;
            }
        }
        if(dmg > 0f){
            target.hp -= dmg;
            target.lastDamageTime = time;
        }
        if(source instanceof Champion sc){
            if(target instanceof Champion victim) victim.damageBy.put(sc.id, time);
            if(target instanceof Camp camp && !camp.aggro){
                //the whole pack reacts when one of its creeps is attacked
                for(Camp o : camps) if(o.spotIndex == camp.spotIndex && o.alive) o.aggro = true;
            }
            if(target instanceof Monster monster && !monster.aggro) monster.aggro = true;
        }
        if(target.hp <= 0f) kill(target, source);
        return dmg;
    }

    private void kill(Entity dead, Entity source){
        if(!dead.alive) return;
        dead.alive = false;
        dead.hp = 0f;
        dead.shield = 0f;
        dead.shieldTime = 0f;

        if(dead instanceof Champion victim){
            victim.deaths++;
            victim.respawnTimer = respawnTime(victim.level);
            victim.retreating = false;
            victim.campTarget = null;
            victim.monsterTarget = null;
            victim.speedBuff = 0f;
            victim.speedBuffTime = 0f;
            Champion killer = source instanceof Champion kc && kc.team != victim.team ? kc : nearestChampion(1 - victim.team, victim.x, victim.y, 10f);
            if(killer != null && killer != victim){
                killer.kills++;
                killer.gold += 300f;
                addXp(killer, 160f + 20f * victim.level);
            }
            for(Map.Entry<Integer, Float> en : victim.damageBy.entrySet()){
                if(time - en.getValue() > 10f) continue;
                Champion helper = championById(en.getKey());
                if(helper == null || helper == killer || helper == victim || helper.team == victim.team) continue;
                helper.assists++;
                helper.gold += 150f;
                addXp(helper, 80f + 10f * victim.level);
            }
            victim.damageBy.clear();
            event((killer != null ? killer.name : "???") + " abateu " + victim.name + " (" + teamName(victim.team) + ")");
        }else if(dead instanceof Minion m){
            Champion killer = source instanceof Champion kc ? kc : null;
            for(Champion c : champions){
                if(!c.alive || c.team == m.team) continue;
                if(c == killer){
                    addXp(c, m.xp);
                    c.gold += m.gold;
                }else if(dist(c, m.x, m.y) <= Math.max(12f, c.range + 6f)){
                    //ranged champions share the wave XP from their real attack range
                    addXp(c, m.xp * 0.7f);
                }
            }
        }else if(dead instanceof Structure s){
            if(s.isCore){
                over = true;
                winner = 1 - s.team;
                event("Nucleo " + teamName(s.team) + " destruido");
                return;
            }
            if(s.isInhibitor){
                recomputeInhibitors();
                event("Inibidor " + teamName(s.team) + " (" + MobaMap.laneNames[(int)s.lane] + ") destruido");
            }else{
                event("Torre " + teamName(s.team) + " (" + MobaMap.laneNames[(int)s.lane] + ") destruida");
            }
            Champion killer = source instanceof Champion kc && kc.team != s.team ? kc : nearestChampion(1 - s.team, s.x, s.y, 12f);
            if(killer != null){
                killer.gold += s.gold;
                addXp(killer, s.xp);
            }
            for(Champion c : champions){
                if(!c.alive || c.team == s.team || c == killer) continue;
                if(dist(c, s.x, s.y) <= Math.max(14f, c.range + 6f)){
                    c.gold += s.gold * 0.4f;
                    addXp(c, s.xp * 0.8f);
                }
            }
        }else if(dead instanceof Camp camp){
            Champion killer = source instanceof Champion kc ? kc : nearestChampion(-1, dead.x, dead.y, 12f);
            if(killer != null){
                killer.gold += camp.gold;
                addXp(killer, camp.xp);
            }
            camp.aggro = false;
            camp.respawnTimer = camp.def.respawn;
            event("Acampamento " + (camp.def.big ? "grande" : "pequeno") + " limpo por " + (killer != null ? killer.name : "???"));
        }else if(dead instanceof Monster monster){
            Champion killer = source instanceof Champion kc ? kc : nearestChampion(-1, dead.x, dead.y, 12f);
            if(killer != null){
                killer.gold += monster.gold;
                addXp(killer, monster.xp);
                int team = Math.max(0, Math.min(1, killer.team));
                captured[team].add(new Capture(monster.def, monster.spotIndex, monster.x, monster.y));
                monster.capturedBy = team;
                event("Monstro " + monster.def.unit + " dominado por " + killer.name + " (" + teamName(team) + ")");
            }
            monster.aggro = false;
            monster.respawnTimer = monster.def.respawn;
        }else if(dead instanceof Reinforcement r){
            Champion killer = source instanceof Champion kc && kc.team != r.team ? kc : nearestChampion(1 - r.team, r.x, r.y, 12f);
            if(killer != null){
                killer.gold += r.gold;
                addXp(killer, r.xp);
            }
            event("Reforco " + r.def.unit + " (" + teamName(r.team) + ") destruido");
        }
    }

    // ---- progression ---------------------------------------------------------------------------
    public void addXp(Champion c, float amount){
        if(amount <= 0f || c.level >= maxLevel) return;
        c.xp += amount;
        while(c.level < maxLevel && c.xp >= xpToNext(c.level)){
            c.xp -= xpToNext(c.level);
            c.level++;
            c.skillPoints++;
            c.maxHp += 85f;
            c.hp = Math.min(c.maxHp, c.hp + 85f);
            c.damage += 7f;
            c.armor += 4.5f;
        }
        if(c.level >= maxLevel) c.xp = 0;
    }

    /** Spends one skill point on an ability; respects the rank cap and the level requirement. */
    public boolean spendSkillPoint(Champion c, int slot){
        if(c.skillPoints <= 0 || slot < 0 || slot >= abilitySlots) return false;
        if(c.abilityRank[slot] >= abilityMaxRank[slot]) return false;
        int next = c.abilityRank[slot] + 1;
        if(c.level < abilityLevel[slot][next - 1]) return false;
        c.abilityRank[slot] = next;
        c.skillPoints--;
        return true;
    }

    private void autoSpend(Champion c){
        for(int slot : new int[]{3, 0, 1, 2}){
            while(c.skillPoints > 0 && spendSkillPoint(c, slot)){ }
            if(c.skillPoints <= 0) break;
        }
    }

    /**
     * Casts ability {@code slot} (0 Q Golpe, 1 W Investida, 2 E Barreira/Curar, 3 R Fúria).
     * Returns whether the ability went off.
     */
    public boolean castAbility(Champion c, int slot, Entity target){
        if(!c.alive || slot < 0 || slot >= abilitySlots) return false;
        int r = c.abilityRank[slot];
        if(r <= 0 || c.abilityCd[slot] > 0f) return false;
        switch(slot){
            case 0 -> {
                Entity t = target != null && hostile(c, target) && targetable(target) ? target : pickChampionTarget(c);
                if(t == null || dist(c, t) > c.range + 1.5f) return false;
                dealDamage(t, 70f + 35f * r + 0.6f * c.damage, c);
                c.abilityCd[0] = 6f - 0.3f * r;
            }
            case 1 -> {
                c.shield = Math.max(c.shield, 60f + 35f * r);
                c.shieldTime = 3f;
                c.speedBuff = 0.45f;
                c.speedBuffTime = 2.5f;
                c.abilityCd[1] = 14f - 0.5f * r;
            }
            case 2 -> {
                if(c.role == Role.suporte){
                    float heal = 90f + 55f * r;
                    heal(c, heal);
                    Champion ally = null;
                    float worst = 1f;
                    for(Champion o : champions){
                        if(!o.alive || o.team != c.team || o == c) continue;
                        if(dist(c, o) > 8f) continue;
                        float ratio = o.hp / o.maxHp;
                        if(ratio < worst){
                            worst = ratio;
                            ally = o;
                        }
                    }
                    if(ally != null) heal(ally, heal);
                }else{
                    c.shield = Math.max(c.shield, 100f + 60f * r);
                    c.shieldTime = 4f;
                }
                c.abilityCd[2] = 16f - 0.5f * r;
            }
            case 3 -> {
                float dmg = 170f + 110f * r + 0.5f * c.damage;
                List<Entity> hit = new ArrayList<>();
                for(Entity e : entities){
                    if(!hostile(c, e) || !targetable(e)) continue;
                    if(e instanceof Camp || e instanceof Monster) continue;
                    if(dist(c, e) <= 5f) hit.add(e);
                }
                if(hit.isEmpty()) return false;
                for(Entity e : hit) dealDamage(e, dmg, c);
                c.abilityCd[3] = 90f - 10f * r;
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void heal(Champion c, float amount){
        c.hp = Math.min(c.maxHp, c.hp + amount);
    }

    /** Buys an item; only at the fountain, with a free slot and enough gold. */
    public boolean buyItem(Champion c, int index){
        if(index < 0 || index >= items.length) return false;
        if(!c.alive || !atFountain(c)) return false;
        if(c.items.size() >= itemSlots) return false;
        ItemDef it = items[index];
        if(c.gold < it.cost) return false;
        c.gold -= it.cost;
        c.items.add(it);
        c.maxHp += it.hp;
        c.hp += it.hp;
        c.damage += it.damage;
        c.armor += it.armor;
        c.attackSpeedMult += it.attackSpeed;
        return true;
    }

    private boolean canBuySomething(Champion c){
        if(c.items.size() >= itemSlots) return false;
        for(ItemDef it : items) if(c.gold >= it.cost) return true;
        return false;
    }

    private void shop(Champion c){
        while(c.items.size() < itemSlots){
            int best = -1;
            float bestScore = -1f;
            for(int i = 0; i < items.length; i++){
                ItemDef it = items[i];
                if(c.gold < it.cost) continue;
                //value per gold, with a small role bias
                float value = (it.hp * 0.5f + it.damage * 6f + it.armor * 5f + it.attackSpeed * 700f) / it.cost;
                if(c.role == Role.tanque || c.role == Role.suporte) value += it.hp * 0.0004f + it.armor * 0.004f;
                if(c.role == Role.atirador || c.role == Role.mago) value += it.damage * 0.002f + it.attackSpeed * 0.2f;
                if(value > bestScore){
                    bestScore = value;
                    best = i;
                }
            }
            if(best < 0 || !buyItem(c, best)) break;
        }
    }

    // ---- bot brain -----------------------------------------------------------------------------
    private Entity pickChampionTarget(Champion c){
        Entity best = null;
        float bestScore = Float.MAX_VALUE;
        for(int i = 0; i < entities.size(); i++){
            Entity e = entities.get(i);
            if(!hostile(c, e) || !targetable(e)) continue;
            //jungle monsters are only hunted on purpose (the jungler), never picked as a lane target
            if(e instanceof Monster) continue;
            float d = dist(c, e);
            //engage from the champion's real weapon range (the old 7-tile cap predates MobaRanges)
            if(d > c.range + e.radius + 2f) continue;
            float score = d;
            if(e instanceof Champion) score -= 2.5f;
            else if(e instanceof Minion) score -= 0.5f;
            else if(e instanceof Reinforcement) score -= 0.8f;
            else if(e instanceof Structure) score += 1.5f;
            else if(e instanceof Camp) score += 6f;
            if(score < bestScore){
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    private void thinkChampion(Champion c, float dt){
        c.cooldown = Math.max(0f, c.cooldown - dt);
        if(c.avoidTime > 0f) c.avoidTime = Math.max(0f, c.avoidTime - dt);
        for(int i = 0; i < abilitySlots; i++) c.abilityCd[i] = Math.max(0f, c.abilityCd[i] - dt);
        if(c.speedBuffTime > 0f){
            c.speedBuffTime -= dt;
            if(c.speedBuffTime <= 0f) c.speedBuff = 0f;
        }
        if(c.shieldTime > 0f){
            c.shieldTime -= dt;
            if(c.shieldTime <= 0f) c.shield = 0f;
        }

        if(!c.alive){
            c.respawnTimer -= dt;
            if(c.respawnTimer <= 0f){
                float[] f = MobaMap.fountainSlot(c.team, c.slot);
                //if another champion is standing on the slot, take the next free one
                for(int k = 0; k < 5; k++){
                    float[] s = MobaMap.fountainSlot(c.team, c.slot + k);
                    if(!blocked(c, s[0], s[1])){
                        f = s;
                        break;
                    }
                }
                c.alive = true;
                c.hp = c.maxHp;
                c.x = f[0];
                c.y = f[1];
                c.p = c.team == 0 ? baseClearance : map.lane((int)c.lane).length - baseClearance;
                c.lateral = c.preferredLateral = (c.slot - 2) * 0.5f;
                c.retreating = false;
                c.aiming = false;
                c.avoidDir = 0;
                c.avoidTime = 0f;
                c.jungling = c.role == Role.lutador && (anyCampAlive() || anyMonsterAlive());
                c.campTarget = null;
                c.monsterTarget = null;
                c.damageBy.clear();
            }
            return;
        }
        if(!botsEnabled) return;

        c.gold += goldPerSecond * dt;
        boolean fountain = atFountain(c);
        if(fountain){
            c.hp = Math.min(c.maxHp, c.hp + c.maxHp * 0.12f * dt);
        }else if(time - c.lastDamageTime > 6f){
            c.hp = Math.min(c.maxHp, c.hp + c.maxHp * 0.012f * dt);
        }
        if(c.skillPoints > 0) autoSpend(c);
        if(fountain) shop(c);

        if(c.retreating){
            c.aiming = false;
            if(fountain){
                if(c.hp >= c.maxHp * 0.85f && !canBuySomething(c)) leaveFountain(c);
            }else{
                moveToBase(c, dt);
            }
            return;
        }
        if(c.hp < c.maxHp * 0.22f){
            c.retreating = true;
            c.aiming = false;
            c.campTarget = null;
            c.monsterTarget = null;
            return;
        }
        if(c.role == Role.lutador && c.jungling){
            thinkJungler(c, dt);
            return;
        }

        Entity target = pickChampionTarget(c);
        float d = target == null ? Float.MAX_VALUE : edgeDist(c, target);
        useAbilities(c, target, target == null ? Float.MAX_VALUE : dist(c, target));
        if(target != null){
            c.aiming = true;
            c.aimX = target.x;
            c.aimY = target.y;
        }else{
            c.aiming = false;
        }
        if(target != null && d <= c.range + 0.25f){
            attack(c, target);
        }else{
            advance(c, dt);
        }
    }

    private void useAbilities(Champion c, Entity target, float d){
        if(c.abilityRank[3] > 0 && c.abilityCd[3] <= 0f){
            int near = 0;
            boolean champNear = false;
            for(int i = 0; i < entities.size(); i++){
                Entity e = entities.get(i);
                if(e instanceof Camp || e instanceof Monster || !hostile(c, e) || !targetable(e)) continue;
                if(dist(c, e) <= 4.5f){
                    near++;
                    if(e instanceof Champion) champNear = true;
                }
            }
            if(champNear || near >= 3) castAbility(c, 3, null);
        }
        if(target != null && c.abilityRank[0] > 0 && c.abilityCd[0] <= 0f && d <= c.range + 1.5f) castAbility(c, 0, target);
        if(target != null && c.abilityRank[1] > 0 && c.abilityCd[1] <= 0f && d <= 6f) castAbility(c, 1, null);
        if(c.abilityRank[2] > 0 && c.abilityCd[2] <= 0f && c.hp < c.maxHp * 0.65f) castAbility(c, 2, null);
    }

    private void leaveFountain(Champion c){
        c.retreating = false;
        c.jungling = c.role == Role.lutador && (anyCampAlive() || anyMonsterAlive());
        c.campTarget = null;
        c.monsterTarget = null;
        if(!c.jungling){
            float L = map.lane((int)c.lane).length;
            c.lateral = c.preferredLateral;
            c.p = freeLaneProgress(c, (int)c.lane, c.team == 0 ? baseClearance : L - baseClearance, c.team == 0 ? 1 : -1, c.lateral);
            placeOnLane(c);
        }
    }

    private void moveToBase(Champion c, float dt){
        float[] f = MobaMap.fountainSlot(c.team, c.slot);
        float dx = f[0] - c.x, dy = f[1] - c.y;
        float d = (float)Math.hypot(dx, dy);
        float step = c.speed * 1.3f * dt;
        if(d <= step + 0.2f){
            c.x = f[0];
            c.y = f[1];
            c.p = c.team == 0 ? baseClearance : map.lane((int)c.lane).length - baseClearance;
            c.lateral = c.preferredLateral;
        }else{
            freeMove(c, dx / d * step, dy / d * step);
        }
    }

    /** Progress limit imposed by the first living enemy structure ahead (core excluded: it sits at the lane end). */
    private float blockerLimit(Entity self, int team, int lane, float p, int dir){
        float limit = dir > 0 ? Float.MAX_VALUE : -Float.MAX_VALUE;
        for(Structure s : structures){
            if(!s.alive || s.team == team || s.isCore || s.lane != lane) continue;
            float gap = s.radius + self.radius + 0.25f;
            if(dir > 0 && s.p > p) limit = Math.min(limit, s.p - gap);
            if(dir < 0 && s.p < p) limit = Math.max(limit, s.p + gap);
        }
        if(dir > 0 && limit == Float.MAX_VALUE) limit = map.lane(lane).length;
        if(dir < 0 && limit == -Float.MAX_VALUE) limit = 0f;
        return limit;
    }

    private void advance(Champion c, float dt){
        int dir = c.team == 0 ? 1 : -1;
        float step = c.speed * (1f + c.speedBuff) * dt;
        float np = c.p + dir * step;
        float limit = blockerLimit(c, c.team, (int)c.lane, c.p, dir);
        np = dir > 0 ? Math.max(c.p, Math.min(np, limit)) : Math.min(c.p, Math.max(np, limit));
        np = Math.max(0f, Math.min(map.lane((int)c.lane).length, np));
        if(np == c.p) return;
        laneMove(c, np, dt, true);
    }

    private boolean anyCampAlive(){
        for(Camp camp : camps) if(camp.alive) return true;
        return false;
    }

    private boolean anyMonsterAlive(){
        for(Monster monster : monsters) if(monster.alive) return true;
        return false;
    }

    private Camp nextCamp(Champion c){
        int[] order = c.team == 0 ? new int[]{0, 1, 2, 3} : new int[]{2, 3, 0, 1};
        for(int idx : order){
            for(Camp camp : camps) if(camp.spotIndex == idx && camp.alive) return camp;
        }
        return null;
    }

    private Monster nextMonster(Champion c){
        Monster best = null;
        float bestD = Float.MAX_VALUE;
        for(Monster monster : monsters){
            if(!monster.alive) continue;
            float d = dist(c, monster);
            if(d < bestD){
                bestD = d;
                best = monster;
            }
        }
        return best;
    }

    private void thinkJungler(Champion c, float dt){
        if(c.campTarget != null && !c.campTarget.alive) c.campTarget = null;
        if(c.monsterTarget != null && !c.monsterTarget.alive) c.monsterTarget = null;
        if(c.monsterTarget == null && c.campTarget == null){
            //a T5 monster hands the team a lane reinforcement: hunt one once strong enough, else clear camps
            if(anyMonsterAlive() && (c.level >= 9 || !anyCampAlive())){
                c.monsterTarget = nextMonster(c);
            }else{
                c.campTarget = nextCamp(c);
            }
        }
        if(c.monsterTarget != null){
            thinkHunt(c, c.monsterTarget, dt);
            return;
        }
        if(c.campTarget != null){
            thinkHunt(c, c.campTarget, dt);
            return;
        }
        //nothing left in the jungle: join the mid lane
        c.jungling = false;
        c.lane = 1;
        float L = map.lane(1).length;
        c.lateral = 0f;
        c.p = freeLaneProgress(c, 1, c.team == 0 ? L * 0.34f : L * 0.66f, c.team == 0 ? 1 : -1, 0f);
        placeOnLane(c);
    }

    /** Walks to a neutral prey (a jungle camp or a monster), fights nearby champions and attacks it. */
    private void thinkHunt(Champion c, Entity prey, float dt){
        Entity target = pickChampionTarget(c);
        float d = dist(c, prey);
        if(c.hp < c.maxHp * 0.85f){
            //keep the shields up while fighting the prey
            castAbility(c, 2, null);
            castAbility(c, 1, null);
        }
        if(target != null){
            c.aiming = true;
            c.aimX = target.x;
            c.aimY = target.y;
            useAbilities(c, target, dist(c, target));
            if(edgeDist(c, target) <= c.range + 0.25f){
                attack(c, target);
                return;
            }
        }else{
            c.aiming = true;
            c.aimX = prey.x;
            c.aimY = prey.y;
        }
        if(d - prey.radius > c.range * 0.9f){
            float step = c.speed * (1f + c.speedBuff) * dt;
            if(d > 0.0001f){
                freeMove(c, (prey.x - c.x) / d * step, (prey.y - c.y) / d * step);
            }
        }else{
            attack(c, prey);
            if(c.abilityRank[0] > 0 && c.abilityCd[0] <= 0f) castAbility(c, 0, prey);
        }
    }

    private void thinkMinion(Minion m, float dt){
        m.cooldown = Math.max(0f, m.cooldown - dt);
        Entity target = null;
        float best = Float.MAX_VALUE;
        for(int i = 0; i < minions.size(); i++){
            Minion o = minions.get(i);
            if(!o.alive || o.team == m.team || o.lane != m.lane) continue;
            float d = dist(m, o);
            if(d <= m.range + o.radius && d < best){
                best = d;
                target = o;
            }
        }
        for(int i = 0; i < reinforcements.size(); i++){
            Reinforcement r = reinforcements.get(i);
            if(!r.alive || r.team == m.team) continue;
            float d = dist(m, r);
            if(d <= m.range + r.radius && d < best){
                best = d;
                target = r;
            }
        }
        for(int i = 0; i < champions.size(); i++){
            Champion c = champions.get(i);
            if(!c.alive || c.team == m.team) continue;
            float d = dist(m, c);
            if(d <= m.range + c.radius && d - 1.0f < best){
                best = d - 1.0f;
                target = c;
            }
        }
        if(target == null){
            for(int i = 0; i < structures.size(); i++){
                Structure s = structures.get(i);
                if(!s.alive || s.team == m.team) continue;
                if(s.isCore && !coreVulnerable(s.team)) continue;
                if(!s.isCore && s.lane != m.lane) continue;
                float d = dist(m, s);
                if(d <= m.range + s.radius && d < best){
                    best = d;
                    target = s;
                }
            }
        }
        if(target != null){
            m.aiming = true;
            m.aimX = target.x;
            m.aimY = target.y;
            //engaging opens the column into its fighting line (melee and ranged abreast)
            m.preferredLateral = m.formation;
        }else{
            m.aiming = false;
            //marching closes the file back to the lane centre so it can pass structures
            m.preferredLateral = 0f;
        }
        if(target != null && edgeDist(m, target) <= m.range + 0.25f){
            attack(m, target);
            float delta = m.preferredLateral - m.lateral;
            if(Math.abs(delta) > 0.05f){
                float nl = m.lateral + Math.signum(delta) * Math.min(Math.abs(delta), 2.2f * dt);
                float[] pos = map.walkerPos((int)m.lane, m.p, nl);
                if(!blocked(m, pos[0], pos[1])){
                    m.lateral = nl;
                    m.x = pos[0];
                    m.y = pos[1];
                }
            }
            return;
        }
        int dir = m.team == 0 ? 1 : -1;
        float np = m.p + dir * m.speed * dt;
        float limit = blockerLimit(m, m.team, (int)m.lane, m.p, dir);
        np = dir > 0 ? Math.max(m.p, Math.min(np, limit)) : Math.min(m.p, Math.max(np, limit));
        np = Math.max(0f, Math.min(map.lane((int)m.lane).length, np));
        if(np != m.p){
            laneMove(m, np, dt, true);
        }else if(target instanceof Structure s && edgeDist(m, s) > m.range + 0.25f){
            //held at the structure's limit on a detour line: close in on its line to get in range
            closeInOnStructure(m, s, dt);
        }
    }

    /** Moves a lane walker sideways towards the lateral line of a structure it cannot reach from where it stopped. */
    private void closeInOnStructure(Entity e, Structure s, float dt){
        int lane = (int)e.lane;
        float tl = map.lane(lane).lateralOf(s.x, s.y);
        float d = tl - e.lateral;
        if(Math.abs(d) < 0.02f) return;
        float step = Math.min(Math.abs(d), 2.6f * dt);
        float nl = e.lateral + Math.signum(d) * step;
        float[] pos = map.walkerPos(lane, e.p, nl);
        if(!blocked(e, pos[0], pos[1])){
            e.lateral = nl;
            e.x = pos[0];
            e.y = pos[1];
        }
    }

    private void thinkTower(Structure s, float dt){
        s.cooldown = Math.max(0f, s.cooldown - dt);
        if(s.cooldown > 0f) return;
        Entity target = null;
        float best = Float.MAX_VALUE;
        for(int i = 0; i < minions.size(); i++){
            Minion m = minions.get(i);
            if(!m.alive || m.team == s.team || m.lane != s.lane) continue;
            float d = dist(s, m);
            if(d <= s.range && d < best){
                best = d;
                target = m;
            }
        }
        for(int i = 0; i < reinforcements.size(); i++){
            Reinforcement r = reinforcements.get(i);
            if(!r.alive || r.team == s.team) continue;
            float d = dist(s, r);
            if(d <= s.range && d < best){
                best = d;
                target = r;
            }
        }
        if(target == null){
            for(int i = 0; i < champions.size(); i++){
                Champion c = champions.get(i);
                if(!c.alive || c.team == s.team) continue;
                float d = dist(s, c);
                if(d <= s.range && d < best){
                    best = d;
                    target = c;
                }
            }
        }
        if(target != null){
            s.aiming = true;
            s.aimX = target.x;
            s.aimY = target.y;
            attack(s, target);
        }else{
            s.aiming = false;
        }
    }

    private void thinkCamp(Camp camp, float dt){
        if(!camp.alive){
            camp.respawnTimer -= dt;
            if(camp.respawnTimer <= 0f){
                camp.alive = true;
                camp.hp = camp.maxHp;
                camp.aggro = false;
                camp.cooldown = 0f;
            }
            return;
        }
        camp.cooldown = Math.max(0f, camp.cooldown - dt);
        if(!camp.aggro){
            if(camp.hp < camp.maxHp) camp.hp = Math.min(camp.maxHp, camp.hp + camp.maxHp * 0.05f * dt);
            return;
        }
        Champion target = null;
        float best = Float.MAX_VALUE;
        for(int i = 0; i < champions.size(); i++){
            Champion c = champions.get(i);
            if(!c.alive) continue;
            float d = dist(camp, c);
            if(d - c.radius <= camp.range + 0.5f && d < best){
                best = d;
                target = c;
            }
        }
        if(target == null){
            camp.aiming = false;
            boolean near = false;
            for(int i = 0; i < champions.size(); i++){
                Champion c = champions.get(i);
                if(c.alive && dist(camp, c) <= camp.range + 2f){
                    near = true;
                    break;
                }
            }
            //a ranged attacker can keep shooting from beyond the pack's reach: do not heal while
            //the pack is still being hit, only once the fight really stopped
            if(!near && time - camp.lastDamageTime > 4f){
                camp.aggro = false;
                camp.hp = camp.maxHp;
            }
            return;
        }
        camp.aiming = true;
        camp.aimX = target.x;
        camp.aimY = target.y;
        attack(camp, target);
    }

    /** A captured T5 monster walking down its lane: fights lane units, champions and structures. */
    private void thinkReinforcement(Reinforcement r, float dt){
        r.cooldown = Math.max(0f, r.cooldown - dt);
        Entity target = null;
        float best = Float.MAX_VALUE;
        for(int i = 0; i < minions.size(); i++){
            Minion o = minions.get(i);
            if(!o.alive || o.team == r.team || o.lane != r.lane) continue;
            float d = dist(r, o);
            if(d <= r.range + o.radius && d < best){
                best = d;
                target = o;
            }
        }
        for(int i = 0; i < reinforcements.size(); i++){
            Reinforcement o = reinforcements.get(i);
            if(o == r || !o.alive || o.team == r.team) continue;
            float d = dist(r, o);
            if(d <= r.range + o.radius && d < best){
                best = d;
                target = o;
            }
        }
        for(int i = 0; i < champions.size(); i++){
            Champion c = champions.get(i);
            if(!c.alive || c.team == r.team) continue;
            float d = dist(r, c);
            if(d <= 6.5f && d - 1.0f < best){
                best = d - 1.0f;
                target = c;
            }
        }
        if(target == null){
            for(int i = 0; i < structures.size(); i++){
                Structure s = structures.get(i);
                if(!s.alive || s.team == r.team) continue;
                if(s.isCore && !coreVulnerable(s.team)) continue;
                if(!s.isCore && s.lane != r.lane) continue;
                float d = dist(r, s);
                if(d <= r.range + s.radius && d < best){
                    best = d;
                    target = s;
                }
            }
        }
        if(target != null){
            r.aiming = true;
            r.aimX = target.x;
            r.aimY = target.y;
        }else{
            r.aiming = false;
        }
        if(target != null && edgeDist(r, target) <= r.range + 0.25f){
            attack(r, target);
            return;
        }
        int dir = r.team == 0 ? 1 : -1;
        float np = r.p + dir * r.speed * dt;
        float limit = blockerLimit(r, r.team, r.lane, r.p, dir);
        np = dir > 0 ? Math.max(r.p, Math.min(np, limit)) : Math.min(r.p, Math.max(np, limit));
        np = Math.max(0f, Math.min(map.lane(r.lane).length, np));
        if(np != r.p){
            laneMove(r, np, dt, true);
        }else if(target instanceof Structure s && edgeDist(r, s) > r.range + 0.25f){
            closeInOnStructure(r, s, dt);
        }
    }

    private void thinkMonster(Monster monster, float dt){
        if(!monster.alive){
            monster.respawnTimer -= dt;
            if(monster.respawnTimer <= 0f){
                monster.alive = true;
                monster.hp = monster.maxHp;
                monster.aggro = false;
                monster.cooldown = 0f;
                monster.capturedBy = -1;
                monster.lastDamageTime = -999f;
            }
            return;
        }
        monster.cooldown = Math.max(0f, monster.cooldown - dt);
        if(!monster.aggro){
            if(monster.hp < monster.maxHp) monster.hp = Math.min(monster.maxHp, monster.hp + monster.maxHp * 0.05f * dt);
            return;
        }
        Champion target = null;
        float best = Float.MAX_VALUE;
        for(int i = 0; i < champions.size(); i++){
            Champion c = champions.get(i);
            if(!c.alive) continue;
            float d = dist(monster, c);
            if(d - c.radius <= monster.range + 0.5f && d < best){
                best = d;
                target = c;
            }
        }
        if(target == null){
            monster.aiming = false;
            boolean near = false;
            for(int i = 0; i < champions.size(); i++){
                Champion c = champions.get(i);
                if(c.alive && dist(monster, c) <= monster.range + 2f){
                    near = true;
                    break;
                }
            }
            if(!near && time - monster.lastDamageTime > 4f){
                monster.aggro = false;
                monster.hp = monster.maxHp;
            }
            return;
        }
        monster.aiming = true;
        monster.aimX = target.x;
        monster.aimY = target.y;
        attack(monster, target);
    }
}

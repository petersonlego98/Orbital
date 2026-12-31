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
    public static final float stepSeconds = 1f / 30f;
    public final MobaMetrics metrics = new MobaMetrics();
    private final MobaLaneIndex laneIndex = new MobaLaneIndex();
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
    /** HUD battle controls: recall channel, regen heal and the dash battle spell. */
    public static final float recallChannel = 5f;
    public static final float regenCooldown = 60f, regenDuration = 5f, regenFraction = 0.25f;
    public static final float spellCooldown = 90f, spellDash = 4.5f;

    // ---- entities ------------------------------------------------------------------------------
    public static abstract class Entity{
        public int id;
        /** 0 azul, 1 vermelho, -1 neutro. */
        public int team;
        public String kind;
        /** Ground unit used as visual (one of the 28 units of units3d.json). */
        public String unit;
        public float x, y, hp, maxHp, armor, range, engageRange, speed, radius = 1f;
        /** Damage multiplier from levels, items and wave scaling; weapons carry the base damage. */
        public float damageMult = 1f;
        /** Seconds until a main weapon can fire again (mirror of the weapon cooldowns). */
        public float cooldown;
        public float shield, shieldTime, fieldShield;
        /** Real stat sheet and weapons of this entity (MobaStats). */
        public MobaStats.Unit stats;
        public MobaStats.Weapon[] weapons = new MobaStats.Weapon[0];
        public float[] weaponCd = new float[0];
        public float[] weaponCharge = new float[0];
        public float[] weaponActive = new float[0];
        public float[] weaponTick = new float[0];
        public int[] weaponSide = new int[0];
        /** Passive ability timer (repair/shield field) and tecta shield arc state. */
        public float abilityTimer, arcShield, arcCooldown;
        /** Hull facing in degrees, for weapon mounts and the shield arc. */
        public float facing;
        public float prevX = Float.NaN, prevY = Float.NaN;
        /** Active status effects, seconds left per MobaStats.Status ordinal. */
        public final float[] statusTime = new float[MobaStats.Status.values().length];
        public float healthMultApplied = 1f;
        /** Repair beam endpoint while a repair weapon or the nexus turret is mending an ally. */
        public float repairX, repairY, repairUntil;

        /** Movement speed with status multipliers applied. */
        public float effSpeed(){
            float mult = 1f;
            for(MobaStats.Status status : MobaStats.Status.values()){
                if(statusTime[status.ordinal()] > 0f) mult *= status.speedMult;
            }
            return speed * mult;
        }

        public boolean hasStatus(MobaStats.Status status){
            return statusTime[status.ordinal()] > 0f;
        }
        public float lane, p, lateral;
        /** Lateral line the unit returns to when the lane ahead is clear. */
        public float preferredLateral;
        public boolean alive = true;
        public float lastDamageTime = -999f;
        /** Last target a shot was fired at, for the renderer to aim and face the unit. */
        public float aimX, aimY;
        public boolean aiming;
        boolean flanking;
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
        public final MobaBot bot = new MobaBot();
        public final MobaControl control = new MobaControl();
        public ChampionDef def;
        public String name;
        public Role role;
        public int slot, level = 1, skillPoints, kills, deaths, assists;
        public float baseMaxHp;
        public float xp;
        public float gold;
        public boolean human, retreating, jungling;
        public float respawnTimer, speedBuff, speedBuffTime, attackSpeedMult = 1f;
        /** Seconds left of the recall channel (0 = not recalling), regen heal and battle spell. */
        public float recallTime, regenTime, regenCd, spellCd;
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
     * A shot in flight with a straight trajectory: it collides with enemies in its path, splashes,
     * pierces, fragments and applies status like the real bullet. Instant weapons (sap, rail,
     * laser, lightning, continuous beam) also leave a short-lived visual projectile so the
     * renderer can draw the beam. {@code unit}, {@code kind} and {@code tier} tell the renderer
     * which shot to draw.
     */
    public static final class Projectile{
        public int id;
        public Entity source, target;
        public int team;
        public String kind;
        public String unit;
        public int tier;
        public int weaponIndex = -1;
        public MobaStats.Bullet bullet;
        public float x, y, sx, sy, tx, ty, vx, vy, speed, damage, time, total;
        public float life, hp, damageMult = 1f;
        public int pierceLeft;
        public boolean visual, fragDone;
        public float intervalTimer;
        public final List<Integer> hitIds = new ArrayList<>();
    }

    /** A shot of a burst still waiting for its shot delay. */
    private static final class PendingShot{
        Entity attacker, target;
        int weaponIndex, shotIndex;
        float timeLeft, tx, ty;
    }

    /**
     * Presentation event for the renderer: a shot fired, a hit, a death or a heal, with the sound
     * clip name from the real definition. The rules stay pure; MobaRuntime plays the sounds and
     * spawns the effects, so headless simulation just drops them.
     */
    public static final class FxEvent{
        public static final int shoot = 0, hit = 1, death = 2, heal = 3, beam = 4;
        public int type;
        public float x, y, tx, ty, angle, splash;
        public String unit, kind, sound;
        public int tier, sourceId = -1, weaponIndex = -1;
    }

    // ---- state ---------------------------------------------------------------------------------
    public final MobaMap map;
    public final long seed;
    public final List<Entity> entities = new ArrayList<>();
    public final List<Champion> champions = new ArrayList<>();
    public final List<Minion> minions = new ArrayList<>();
    public final List<Structure> structures = new ArrayList<>();
    public final List<Camp> camps = new ArrayList<>();
    public final List<Monster> monsters = new ArrayList<>();
    public final List<Reinforcement> reinforcements = new ArrayList<>();
    /** Shots in flight; damage is applied when they reach their target. */
    public final List<Projectile> projectiles = new ArrayList<>();
    /** Presentation events waiting for the renderer (sounds and hit effects). */
    public final List<FxEvent> fxEvents = new ArrayList<>();
    private final List<PendingShot> pendingShots = new ArrayList<>();
    /** Projectiles spawned while the flight list is being iterated (fragments, reflections). */
    private final List<Projectile> pendingProjectiles = new ArrayList<>();
    private final Random rng;
    /** Defeated jungle monsters not sent to a lane yet, per team. */
    @SuppressWarnings("unchecked")
    public final List<Capture>[] captured = new List[]{new ArrayList<>(), new ArrayList<>()};
    /** Waves still coming out of the base (see {@link PendingWave}). */
    private final List<PendingWave> pendingWaves = new ArrayList<>();

    public int waitingMinions(int team, int lane){
        int count = 0;
        for(PendingWave wave : pendingWaves){
            if(wave.team == team && wave.lane == lane) count += wave.defs.size() - wave.next;
        }
        return count;
    }
    public final Champion[][] teams = new Champion[2][5];
    public final List<String> events = new ArrayList<>();
    public final List<String> feed = new ArrayList<>();
    public float time;
    public boolean over;
    public int winner = -1;
    public int waveNumber;
    public float waveTimer = firstWaveDelay;
    /** Total lane reinforcements sent by both teams so far. */
    public int reinforcementsSent;
    /** Total shots fired by every unit and structure so far (tests and diagnostics). */
    public int shotsFired;
    /** When false the champions stand still (tests, or a match driven by a human input layer). */
    public boolean botsEnabled = true;
    private int nextId = 1;

    public MobaMatch(MobaMap map, long seed){
        this(map, seed, defaultBlue(), defaultRed());
    }

    public MobaMatch(MobaMap map, long seed, String[] blueUnits, String[] redUnits){
        this.map = map;
        this.seed = seed;
        this.rng = new Random(seed ^ 0x5deece66dL);
        int openingCamp = new Random(seed).nextInt() & 1;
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
                c.bot.openingCamp = openingCamp;
                c.lane = compositionLane[slot];
                c.jungling = c.role == Role.lutador;
                setupUnit(c, c.unit);
                c.baseMaxHp = c.maxHp;
                c.lateral = c.preferredLateral = MobaBot.shoulder(c);
                float[] f = MobaMap.fountainSlot(team, slot);
                c.x = f[0];
                c.y = f[1];
                c.prevX = c.x;
                c.prevY = c.y;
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
            MobaStats.Structure sheet = s.isTower ? MobaStats.tower(s.tier)
                : s.isInhibitor ? MobaStats.inhibitor : MobaStats.core;
            s.maxHp = s.hp = sheet.health;
            s.armor = sheet.armor;
            s.weapons = sheet.weapons;
            s.weaponCd = new float[s.weapons.length];
            s.weaponCharge = new float[s.weapons.length];
            s.weaponActive = new float[s.weapons.length];
            s.weaponTick = new float[s.weapons.length];
            s.weaponSide = new int[s.weapons.length];
            s.range = s.isTower ? MobaRanges.tower(s.tier) : 0f;
            s.engageRange = s.range;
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
                camp.x = spot.x + (float)Math.cos(Math.toRadians(ang)) * 1.3f;
                camp.y = spot.y + (float)Math.sin(Math.toRadians(ang)) * 1.3f;
                setupUnit(camp, camp.unit);
                camp.speed = 0f;
                camp.gold = def.gold;
                camp.xp = def.xp;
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
            setupUnit(monster, monster.unit);
            monster.gold = def.gold;
            monster.xp = def.xp;
            monsters.add(monster);
            entities.add(monster);
        }
    }

    /** Applies the real stat sheet of a ground unit: health, armor, radius, range and weapons. */
    private void setupUnit(Entity e, String unit){
        e.stats = MobaStats.unit(unit);
        e.maxHp = e.hp = e.stats.health;
        e.armor = e.stats.armor;
        e.radius = e.stats.radius();
        e.range = e.stats.range();
        e.engageRange = e.stats.engageRange();
        e.speed = MobaRanges.moveSpeed(unit);
        e.weapons = e.stats.weapons;
        e.weaponCd = new float[e.weapons.length];
        e.weaponCharge = new float[e.weapons.length];
        e.weaponActive = new float[e.weapons.length];
        e.weaponTick = new float[e.weapons.length];
        e.weaponSide = new int[e.weapons.length];
        e.arcShield = e.stats.shieldArcMax;
        e.prevX = e.x;
        e.prevY = e.y;
    }

    /** Queues a presentation event for the renderer; capped so headless runs stay cheap. */
    FxEvent fx(int type, Entity source, float x, float y, float tx, float ty, float angle,
            String sound, float splash){
        if(fxEvents.size() > 512) fxEvents.remove(0);
        FxEvent event = new FxEvent();
        event.type = type;
        event.x = x;
        event.y = y;
        event.tx = tx;
        event.ty = ty;
        event.angle = angle;
        event.splash = splash;
        event.sound = sound;
        if(source != null){
            event.unit = source.unit;
            event.kind = source.kind;
            event.sourceId = source.id;
            event.tier = source instanceof Structure s ? s.tier : 0;
        }
        fxEvents.add(event);
        return event;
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

    /** All lanes must be cleared of towers before the Núcleo can take damage. */
    public boolean coreVulnerable(int team){
        return towersAlive(team) == 0;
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
        setupUnit(r, r.unit);
        float L = map.lane(lane).length;
        r.p = freeLaneProgress(r, lane, team == 0 ? reinforcementClearance : L - reinforcementClearance, team == 0 ? 1 : -1, 0f);
        r.gold = 150f;
        r.xp = 120f;
        placeOnLane(r);
        r.prevX = r.x;
        r.prevY = r.y;
        reinforcements.add(r);
        entities.add(r);
        reinforcementsSent++;
        event("Reforco " + cap.def.unit + " enviado pelo time " + teamName(team) + " na rota " + MobaMap.laneNames[lane]);
        return true;
    }

    private void autoDeploy(){
        for(int team = 0; team < 2; team++){
            boolean manual = false;
            for(Champion c : teams[team]) if(c.human) manual = true;
            if(manual) continue;
            while(!captured[team].isEmpty()){
                Capture cap = captured[team].get(0);
                int lane = MobaBot.objectiveLane(this, team, nearestLane(cap.x, cap.y));
                if(!deployReinforcement(team, lane)) break;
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
        return dist(a, b.x, b.y);
    }

    public static float dist(Entity a, float x, float y){
        // Coordinates stay within the map. Double intermediates avoid extra float rounding.
        double dx = a.x - x, dy = a.y - y;
        return (float)Math.sqrt(dx * dx + dy * dy);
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
        tickStatuses(dt);
        tickAbilities(dt);
        tickRepairTurrets(dt);
        tickWeapons(dt);

        for(int i = 0; i < champions.size(); i++) thinkChampion(champions.get(i), dt);
        laneIndex.rebuild(minions);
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

    // ---- waves ---------------------------------------------------------------------------------
    private float minionScale(){
        //late waves get tougher so the match converges instead of stalling forever
        return 1f + (time / 300f) * 0.08f;
    }

    private void spawnWave(){
        // Each lane has one departure window. Never drain old waves after a blockage.
        pendingWaves.clear();
        for(int lane = 0; lane < 3; lane++){
            for(int team = 0; team < 2; team++){
                boolean superWave = inhibitorDestroyed(1 - team, lane);
                PendingWave wave = new PendingWave(team, lane);
                //order from the front of the column to the tail: melee, ranged, siege, super
                for(int i = 0; i < 3; i++) wave.defs.add(MobaRoster.melee);
                for(int i = 0; i < 3; i++) wave.defs.add(MobaRoster.ranged);
                if(waveNumber % 3 == 0) wave.defs.add(MobaRoster.siege);
                if(superWave) wave.defs.add(MobaRoster.superMinion);
                if(MobaLaneCapacity.fits(this, team, lane, wave.defs.size())) pendingWaves.add(wave);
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
        metrics.born[team][lane]++;
        setupUnit(m, m.unit);
        float scale = minionScale();
        m.maxHp = m.hp = m.maxHp * scale;
        m.damageMult = scale;
        m.gold = def.gold;
        m.xp = def.xp;
        placeOnLane(m);
        m.prevX = m.x;
        m.prevY = m.y;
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
    Entity blocker(Entity self, float x, float y){
        for(int i = 0; i < entities.size(); i++){
            Entity e = entities.get(i);
            if(e == self || !e.alive) continue;
            float dx = e.x - x, dy = e.y - y;
            float min = e.radius + self.radius;
            if(dx > min || dx < -min || dy > min || dy < -min) continue;
            if(dx * dx + dy * dy < min * min - 1e-4f && solid(e)) return e;
        }
        return null;
    }

    /** Rigid blocking: true when (x, y) is off the map, inside a wall tile or overlaps another unit or a structure. */
    boolean blocked(Entity self, float x, float y){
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
        if(e instanceof Minion m){
            float offset = MobaMinionRoute.offset(m, np, structures);
            if(offset != 0f) return MobaMinionRoute.detour(this, m, np, dt, offset);
        }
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
        if(!(e instanceof Champion) && !(b instanceof Structure) && b.team == e.team
            && !(e instanceof Minion && (b instanceof Reinforcement || b instanceof Champion))) return false;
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
    static float lateralLimit(Entity e){
        if(e instanceof Champion) return 6f;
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
    boolean freeMove(Entity e, float dx, float dy){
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

    boolean targetable(Entity e){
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

    /**
     * Fires every ready main weapon of {@code attacker} that reaches {@code target}, each with its
     * real reload, burst, inaccuracy and bullet. Secondary mounts, repair beams and point defense
     * fire on their own in {@link #tickWeapons}.
     */
    void attack(Entity attacker, Entity target){
        if(!attacker.alive || !targetable(target)) return;
        boolean fired = false;
        for(int i = 0; i < attacker.weapons.length; i++){
            MobaStats.Weapon w = attacker.weapons[i];
            if(!w.main || attacker.weaponCd[i] > 0f || attacker.weaponCharge[i] > 0f
                || attacker.weaponActive[i] > 0f) continue;
            if(dist(attacker, target) - target.radius > w.range + 0.25f) continue;
            startWeapon(attacker, i, target);
            fired = true;
        }
        if(fired){
            attacker.cooldown = mainCooldown(attacker);
            if(attacker instanceof Champion c) c.recallTime = 0f;
            attacker.lastAttackTime = time;
            attacker.aiming = true;
            attacker.aimX = target.x;
            attacker.aimY = target.y;
        }
    }

    /** Seconds until the next main weapon is ready, for the HUD attack button. */
    private float mainCooldown(Entity e){
        float best = Float.MAX_VALUE;
        for(int i = 0; i < e.weapons.length; i++){
            if(!e.weapons[i].main) continue;
            float ready = Math.max(e.weaponCd[i], Math.max(e.weaponCharge[i], e.weaponActive[i]));
            best = Math.min(best, ready);
        }
        return best == Float.MAX_VALUE ? 0f : best;
    }

    /** Starts a weapon volley: charge first when the real weapon charges, else fire now. */
    private void startWeapon(Entity attacker, int index, Entity target){
        MobaStats.Weapon w = attacker.weapons[index];
        attacker.weaponCd[index] = w.reload;
        if(w.shootStatus != MobaStats.Status.none){
            applyStatus(attacker, w.shootStatus, w.shootStatusDuration);
        }
        if(w.charge > 0f){
            attacker.weaponCharge[index] = w.charge;
            String chargeSound = "vela".equals(attacker.unit) ? "chargeVela"
                : "corvus".equals(attacker.unit) ? "chargeCorvus" : null;
            fx(FxEvent.shoot, attacker, attacker.x, attacker.y, target.x, target.y,
                angleDeg(attacker.x, attacker.y, target.x, target.y), chargeSound, 0f).weaponIndex = index;
            return;
        }
        fireVolley(attacker, index, target);
    }

    /** Fires the shots of a volley, spacing the burst by the real shot delay. */
    private void fireVolley(Entity attacker, int index, Entity target){
        MobaStats.Weapon w = attacker.weapons[index];
        if(w.kind == MobaStats.Kind.continuous){
            attacker.weaponActive[index] = w.continuousTime;
            attacker.weaponTick[index] = 0f;
            spawnBeamVisual(attacker, index, target, w.continuousTime);
            fx(FxEvent.shoot, attacker, attacker.x, attacker.y, target.x, target.y,
                angleDeg(attacker.x, attacker.y, target.x, target.y), w.sound, 0f).weaponIndex = index;
            return;
        }
        for(int shot = 0; shot < w.shots; shot++){
            if(shot == 0 || w.shotDelay <= 0f){
                fireShot(attacker, index, target, shot, target.x, target.y);
            }else{
                PendingShot pending = new PendingShot();
                pending.attacker = attacker;
                pending.target = target;
                pending.weaponIndex = index;
                pending.shotIndex = shot;
                pending.timeLeft = w.shotDelay * shot;
                pending.tx = target.x;
                pending.ty = target.y;
                pendingShots.add(pending);
            }
        }
    }

    private static float angleDeg(float x, float y, float tx, float ty){
        return (float)Math.toDegrees(Math.atan2(ty - y, tx - x));
    }

    /** Muzzle position of a mount: hull offset rotated by the facing, then the shoot offset. */
    private float[] muzzle(Entity e, MobaStats.Weapon w, float aimDeg, int side){
        float facingRad = (float)Math.toRadians(e instanceof Structure ? aimDeg : e.facing);
        float cos = (float)Math.cos(facingRad), sin = (float)Math.sin(facingRad);
        //mount x is lateral (right of the hull), y is forward
        float mx = e.x + w.x * sin + w.y * cos;
        float my = e.y - w.x * cos + w.y * sin;
        float barrel = w.barrelSpread == 0f ? 0f : (side % 2 == 0 ? -0.5f : 0.5f) * w.barrelSpread;
        float aimRad = (float)Math.toRadians(aimDeg);
        float acos = (float)Math.cos(aimRad), asin = (float)Math.sin(aimRad);
        float lateral = w.shootX + barrel;
        return new float[]{mx + lateral * asin + w.shootY * acos, my - lateral * acos + w.shootY * asin};
    }

    /** Fires one shot of a weapon at the target point, with spread, inaccuracy and muzzle offset. */
    private void fireShot(Entity attacker, int index, Entity target, int shotIndex, float tx, float ty){
        MobaStats.Weapon w = attacker.weapons[index];
        MobaStats.Bullet bullet = w.bullet;
        float aim = angleDeg(attacker.x, attacker.y, tx, ty);
        float spreadOffset = w.shots > 1 && w.spread > 0f
            ? shotIndex * w.spread - (w.shots - 1) * w.spread / 2f : 0f;
        float error = w.inaccuracy > 0f ? (rng.nextFloat() * 2f - 1f) * w.inaccuracy : 0f;
        float angle = aim + spreadOffset + error;
        int side = attacker.weaponSide[index]++;
        float[] muzzle = muzzle(attacker, w, aim, side);
        shotsFired++;
        fx(FxEvent.shoot, attacker, muzzle[0], muzzle[1], tx, ty, angle, w.sound, 0f).weaponIndex = index;
        switch(w.kind){
            case suicide -> {
                explode(attacker, bullet, attacker.x, attacker.y, attacker.damageMult);
                kill(attacker, attacker);
            }
            case sap -> sapHit(attacker, w, muzzle, angle);
            case line -> lineHit(attacker, w, muzzle, angle, bullet.damage * attacker.damageMult);
            case lightning -> lightningHit(attacker, w, muzzle, angle);
            case pointDefense -> pointDefenseHit(attacker, w, target);
            case repair -> { }
            default -> spawnProjectile(attacker, index, bullet, muzzle[0], muzzle[1], angle, target,
                attacker.damageMult, 1f, 1f);
        }
    }

    /** Creates a travelling projectile (and the conquer spawn bullets that come with it). */
    private Projectile spawnProjectile(Entity attacker, int weaponIndex, MobaStats.Bullet bullet,
                                       float x, float y, float angleDeg, Entity target,
                                       float damageMult, float velMult, float lifeMult){
        MobaStats.Weapon w = weaponIndex >= 0 ? attacker.weapons[weaponIndex] : null;
        Projectile p = new Projectile();
        p.id = nextId++;
        p.source = attacker;
        p.target = target;
        p.team = attacker.team;
        p.kind = attacker.kind;
        p.unit = attacker.unit;
        p.tier = attacker instanceof Structure s ? s.tier : 0;
        p.weaponIndex = weaponIndex;
        p.bullet = bullet;
        p.x = p.sx = x;
        p.y = p.sy = y;
        p.tx = target != null ? target.x : x + (float)Math.cos(Math.toRadians(angleDeg)) * bullet.speed;
        p.ty = target != null ? target.y : y + (float)Math.sin(Math.toRadians(angleDeg)) * bullet.speed;
        float speed = bullet.speed * velMult;
        if(w != null && w.velocityRnd > 0f){
            speed *= 1f + (rng.nextFloat() * 2f - 1f) * w.velocityRnd;
        }
        p.speed = speed;
        p.vx = (float)Math.cos(Math.toRadians(angleDeg)) * speed;
        p.vy = (float)Math.sin(Math.toRadians(angleDeg)) * speed;
        p.damage = bullet.damage * damageMult;
        p.damageMult = damageMult;
        p.hp = Math.max(1f, bullet.damage);
        p.pierceLeft = bullet.pierceCap;
        p.life = bullet.lifetime * lifeMult;
        if(w != null && w.kind == MobaStats.Kind.artillery && target != null){
            //scaleLife: the shell lands on the target point instead of flying its full lifetime
            float dist = (float)Math.hypot(target.x - x, target.y - y);
            p.life = Math.min(p.life, dist / Math.max(0.1f, speed));
            p.tx = target.x;
            p.ty = target.y;
        }
        p.total = p.life;
        pendingProjectiles.add(p);
        if(bullet.spawn != null){
            for(MobaStats.Bullet spawn : bullet.spawn){
                spawnProjectile(attacker, -1, spawn, x, y, angleDeg, target, damageMult, 1f, 1f);
            }
        }
        return p;
    }

    /** Short-lived beam projectile the renderer draws for instant and continuous weapons. */
    private void spawnBeamVisual(Entity attacker, int weaponIndex, Entity target, float life){
        MobaStats.Weapon w = attacker.weapons[weaponIndex];
        float aim = angleDeg(attacker.x, attacker.y, target.x, target.y);
        float[] muzzle = muzzle(attacker, w, aim, attacker.weaponSide[weaponIndex]);
        Projectile p = new Projectile();
        p.id = nextId++;
        p.source = attacker;
        p.target = target;
        p.team = attacker.team;
        p.kind = attacker.kind;
        p.unit = attacker.unit;
        p.tier = attacker instanceof Structure s ? s.tier : 0;
        p.weaponIndex = weaponIndex;
        p.bullet = w.bullet;
        p.visual = true;
        p.x = p.sx = muzzle[0];
        p.y = p.sy = muzzle[1];
        float length = Math.min(w.bullet.length, dist(attacker, target));
        p.tx = muzzle[0] + (float)Math.cos(Math.toRadians(aim)) * length;
        p.ty = muzzle[1] + (float)Math.sin(Math.toRadians(aim)) * length;
        p.life = life;
        p.total = life;
        pendingProjectiles.add(p);
    }

    /** Moves queued projectiles into flight, dropping the oldest past the cap. */
    private void flushProjectiles(){
        if(!pendingProjectiles.isEmpty()){
            projectiles.addAll(pendingProjectiles);
            pendingProjectiles.clear();
        }
        while(projectiles.size() > maxProjectiles) projectiles.remove(0);
    }

    /** Sap beam: first enemy in line takes the damage and heals the shooter, pulling it closer. */
    private void sapHit(Entity attacker, MobaStats.Weapon w, float[] muzzle, float angle){
        Entity hit = firstInLine(attacker, muzzle, angle, w.bullet.length, 0.3f);
        float endX = muzzle[0] + (float)Math.cos(Math.toRadians(angle)) * w.bullet.length;
        float endY = muzzle[1] + (float)Math.sin(Math.toRadians(angle)) * w.bullet.length;
        if(hit != null){
            endX = hit.x;
            endY = hit.y;
            float healed = Math.min(hit.hp, w.bullet.damage) * w.bullet.sapStrength;
            dealDamage(hit, w.bullet.damage * attacker.damageMult, attacker,
                w.bullet.armorMult, w.bullet.buildingMult);
            if(attacker.alive) attacker.hp = Math.min(attacker.maxHp, attacker.hp + healed);
            applyStatus(hit, w.bullet.status, w.bullet.statusDuration);
            knockback(hit, angle, w.bullet.knockback);
            fx(FxEvent.hit, attacker, hit.x, hit.y, hit.x, hit.y, angle, null, 0f);
        }
        fx(FxEvent.beam, attacker, muzzle[0], muzzle[1], endX, endY, angle, null, 0f);
    }

    /** Piercing line (rail, shrapnel, laser, continuous tick): everything in the corridor. */
    private void lineHit(Entity attacker, MobaStats.Weapon w, float[] muzzle, float angle, float damage){
        MobaStats.Bullet bullet = w.bullet;
        float rad = (float)Math.toRadians(angle);
        float dx = (float)Math.cos(rad), dy = (float)Math.sin(rad);
        float halfWidth = bullet.width / 16f;
        List<Entity> hits = new ArrayList<>();
        for(Entity e : entities){
            if(e == attacker || !e.alive) continue;
            float relX = e.x - muzzle[0], relY = e.y - muzzle[1];
            float t = relX * dx + relY * dy;
            if(t < 0f || t > bullet.length) continue;
            float perp = Math.abs(relX * dy - relY * dx);
            if(perp > e.radius + halfWidth) continue;
            hits.add(e);
        }
        for(Entity e : hits){
            if(hostile(attacker, e) && targetable(e)){
                float relX = e.x - muzzle[0], relY = e.y - muzzle[1];
                float t = relX * dx + relY * dy;
                float dmg = damage * (1f - bullet.lengthFalloff * t / Math.max(0.1f, bullet.length));
                dealDamage(e, dmg, attacker, bullet.armorMult, bullet.buildingMult);
                applyStatus(e, bullet.status, bullet.statusDuration);
                fx(FxEvent.hit, attacker, e.x, e.y, e.x, e.y, angle, null, 0f);
            }else if(bullet.collidesTeam && e.team == attacker.team && bullet.healPercent > 0f){
                healEntity(e, bullet.healPercent / 100f * e.maxHp, attacker);
            }
        }
        if(bullet.lightning > 0){
            //corvus side lightning along the beam
            for(Entity e : entities){
                if(!hostile(attacker, e) || !targetable(e)) continue;
                float relX = e.x - muzzle[0], relY = e.y - muzzle[1];
                float t = Math.max(0f, Math.min(bullet.length, relX * dx + relY * dy));
                float px = muzzle[0] + dx * t, py = muzzle[1] + dy * t;
                if(Math.hypot(e.x - px, e.y - py) <= bullet.lightningLength + e.radius){
                    dealDamage(e, bullet.lightningDamage * attacker.damageMult, attacker, 1f, 1f);
                }
            }
        }
        float endX = muzzle[0] + dx * bullet.length, endY = muzzle[1] + dy * bullet.length;
        //the continuous beam already has a visual projectile tracking the shooter
        if(w.kind != MobaStats.Kind.continuous){
            fx(FxEvent.beam, attacker, muzzle[0], muzzle[1], endX, endY, angle, null, 0f);
        }
    }

    /** Lightning bolt: nearest enemy in the corridor takes the damage, allies in it are mended. */
    private void lightningHit(Entity attacker, MobaStats.Weapon w, float[] muzzle, float angle){
        MobaStats.Bullet bullet = w.bullet;
        Entity hit = firstInLine(attacker, muzzle, angle, bullet.length, 1.5f);
        float endX = muzzle[0] + (float)Math.cos(Math.toRadians(angle)) * bullet.length;
        float endY = muzzle[1] + (float)Math.sin(Math.toRadians(angle)) * bullet.length;
        if(hit != null){
            endX = hit.x;
            endY = hit.y;
            dealDamage(hit, bullet.damage * attacker.damageMult, attacker,
                bullet.armorMult, bullet.buildingMult);
            applyStatus(hit, bullet.status, bullet.statusDuration);
            fx(FxEvent.hit, attacker, hit.x, hit.y, hit.x, hit.y, angle, null, 0f);
        }
        if(bullet.collidesTeam && bullet.healPercent > 0f){
            for(Entity e : entities){
                if(e == attacker || !e.alive || e.team != attacker.team) continue;
                if(dist(e, muzzle[0], muzzle[1]) <= bullet.length){
                    healEntity(e, bullet.healPercent / 100f * e.maxHp, attacker);
                }
            }
        }
        fx(FxEvent.beam, attacker, muzzle[0], muzzle[1], endX, endY, angle, null, 0f);
    }

    /** First hostile entity whose circle crosses the ray, or null. */
    private Entity firstInLine(Entity attacker, float[] from, float angle, float length, float slack){
        float rad = (float)Math.toRadians(angle);
        float dx = (float)Math.cos(rad), dy = (float)Math.sin(rad);
        Entity best = null;
        float bestT = Float.MAX_VALUE;
        for(Entity e : entities){
            if(e == attacker || !hostile(attacker, e) || !targetable(e)) continue;
            float relX = e.x - from[0], relY = e.y - from[1];
            float t = relX * dx + relY * dy;
            if(t < 0f || t > length + e.radius) continue;
            float perp = Math.abs(relX * dy - relY * dx);
            if(perp <= e.radius + slack && t < bestT){
                bestT = t;
                best = e;
            }
        }
        return best;
    }

    /** Point defense: subtracts its damage from an enemy projectile's health. */
    private void pointDefenseHit(Entity attacker, MobaStats.Weapon w, Entity target){
        Projectile best = null;
        float bestD = w.range;
        for(Projectile p : projectiles){
            if(p.visual || p.team == attacker.team || !p.bullet.hittable) continue;
            float d = (float)Math.hypot(p.x - attacker.x, p.y - attacker.y);
            if(d < bestD){
                bestD = d;
                best = p;
            }
        }
        if(best == null) return;
        best.hp -= w.bullet.damage;
        fx(FxEvent.beam, attacker, attacker.x, attacker.y, best.x, best.y,
            angleDeg(attacker.x, attacker.y, best.x, best.y), null, 0f);
        if(best.hp <= 0f) projectiles.remove(best);
    }

    /** Splash explosion at a point: damage, status, lightning and heal like the real bullet. */
    private void explode(Entity source, MobaStats.Bullet bullet, float x, float y, float damageMult){
        if(bullet.splash > 0f){
            for(Entity e : new ArrayList<>(entities)){
                if(e == source || !e.alive) continue;
                float d = dist(e, x, y);
                if(d > bullet.splashRadius + e.radius) continue;
                if(hostile(source, e) && targetable(e)){
                    dealDamage(e, bullet.splash * damageMult, source,
                        bullet.armorMult, bullet.buildingMult);
                    applyStatus(e, bullet.status, bullet.statusDuration);
                }else if(bullet.collidesTeam && e.team == source.team && bullet.healPercent > 0f){
                    healEntity(e, bullet.healPercent / 100f * e.maxHp, source);
                }
            }
        }
        if(bullet.lightning > 0){
            List<Entity> struck = new ArrayList<>();
            for(Entity e : entities){
                if(!hostile(source, e) || !targetable(e)) continue;
                if(dist(e, x, y) <= bullet.lightningLength + e.radius) struck.add(e);
            }
            struck.sort((a, b) -> Float.compare(dist(a, x, y), dist(b, x, y)));
            for(int i = 0; i < Math.min(bullet.lightning, struck.size()); i++){
                Entity best = struck.get(i);
                dealDamage(best, bullet.lightningDamage * damageMult, source, 1f, 1f);
                applyStatus(best, MobaStats.Status.shocked, 8f);
                fx(FxEvent.beam, source, x, y, best.x, best.y,
                    angleDeg(x, y, best.x, best.y), null, 0f);
            }
        }
        fx(FxEvent.hit, source, x, y, x, y, 0f, null, bullet.splashRadius);
    }

    /** Fragmentation: frag bullets leave the impact point in a fan. */
    private void fragment(Projectile p){
        MobaStats.Bullet bullet = p.bullet;
        if(bullet.frag == null || p.fragDone) return;
        p.fragDone = true;
        float base = (float)Math.toDegrees(Math.atan2(p.vy, p.vx));
        for(int i = 0; i < bullet.fragCount; i++){
            float angle = base + (rng.nextFloat() * 2f - 1f) * bullet.fragRandomSpread / 2f
                + i * bullet.fragSpread - (bullet.fragCount - 1) * bullet.fragSpread / 2f;
            float vel = bullet.fragVelMin + rng.nextFloat() * (bullet.fragVelMax - bullet.fragVelMin);
            float life = bullet.fragLifeMin + rng.nextFloat() * (bullet.fragLifeMax - bullet.fragLifeMin);
            spawnProjectile(p.source, -1, bullet.frag, p.x, p.y, angle, null, p.damageMult, vel, life);
        }
    }

    /** Pushes a unit along (or against, for sap) the shot direction, respecting rigid blocking. */
    private void knockback(Entity target, float angleDeg, float amount){
        if(amount == 0f || target instanceof Structure || !target.alive) return;
        float step = amount * 0.08f;
        float nx = target.x + (float)Math.cos(Math.toRadians(angleDeg)) * step;
        float ny = target.y + (float)Math.sin(Math.toRadians(angleDeg)) * step;
        if(!blocked(target, nx, ny)){
            target.x = nx;
            target.y = ny;
        }
    }

    void applyStatus(Entity target, MobaStats.Status status, float duration){
        if(status == MobaStats.Status.none || duration <= 0f || !target.alive) return;
        if(target.stats != null && target.stats.immune(status)) return;
        int i = status.ordinal();
        target.statusTime[i] = Math.max(target.statusTime[i], duration);
    }

    private void healEntity(Entity target, float amount, Entity source){
        if(!target.alive || amount <= 0f || target.hp >= target.maxHp) return;
        target.hp = Math.min(target.maxHp, target.hp + amount);
        fx(FxEvent.heal, source, target.x, target.y, target.x, target.y, 0f, null, 0f);
    }

    /** Weapon cooldowns, charges, continuous beams, burst delays and autonomous mounts. */
    private void tickWeapons(float dt){
        for(int i = pendingShots.size() - 1; i >= 0; i--){
            PendingShot pending = pendingShots.get(i);
            pending.timeLeft -= dt;
            if(pending.timeLeft > 0f) continue;
            pendingShots.remove(i);
            if(pending.attacker.alive){
                Entity target = pending.target;
                float tx = target != null && target.alive ? target.x : pending.tx;
                float ty = target != null && target.alive ? target.y : pending.ty;
                fireShot(pending.attacker, pending.weaponIndex, target, pending.shotIndex, tx, ty);
            }
        }
        for(Entity e : entities){
            if(!e.alive || e.weapons.length == 0) continue;
            float rate = e instanceof Champion c ? Math.max(0.2f, c.attackSpeedMult) : 1f;
            float mainCd = Float.MAX_VALUE;
            for(int i = 0; i < e.weapons.length; i++){
                MobaStats.Weapon w = e.weapons[i];
                if(e.weaponCd[i] > 0f) e.weaponCd[i] = Math.max(0f, e.weaponCd[i] - dt * rate);
                if(e.weaponCharge[i] > 0f){
                    e.weaponCharge[i] -= dt;
                    if(e.weaponCharge[i] <= 0f){
                        e.weaponCharge[i] = 0f;
                        Entity target = chargeTarget(e, w);
                        if(target != null) fireVolley(e, i, target);
                    }
                }
                if(e.weaponActive[i] > 0f){
                    e.weaponActive[i] -= dt;
                    e.weaponTick[i] -= dt;
                    while(e.weaponTick[i] <= 0f && e.alive){
                        e.weaponTick[i] += 5f / 60f;
                        float angle = e.aiming ? angleDeg(e.x, e.y, e.aimX, e.aimY) : e.facing;
                        float[] muzzle = muzzle(e, w, angle, e.weaponSide[i]);
                        lineHit(e, w, muzzle, angle, w.bullet.damage * e.damageMult);
                    }
                }
                if(w.main){
                    float ready = Math.max(e.weaponCd[i],
                        Math.max(e.weaponCharge[i], e.weaponActive[i]));
                    mainCd = Math.min(mainCd, ready);
                }else if(w.auto && e.weaponCd[i] <= 0f){
                    tickAutoWeapon(e, i, w, dt);
                }
            }
            e.cooldown = mainCd == Float.MAX_VALUE ? 0f : mainCd;
        }
    }

    /** Target a charged weapon fires at when the charge ends: the aim point's nearest enemy. */
    private Entity chargeTarget(Entity e, MobaStats.Weapon w){
        Entity best = null;
        float bestD = Float.MAX_VALUE;
        for(Entity o : entities){
            if(!hostile(e, o) || !targetable(o)) continue;
            if(dist(e, o) - o.radius > w.range + 0.25f) continue;
            float d = dist(o, e.aimX, e.aimY);
            if(d < bestD){
                bestD = d;
                best = o;
            }
        }
        return best;
    }

    /** Autonomous mount: secondary guns pick their own enemy, repair mends, point defense intercepts. */
    private void tickAutoWeapon(Entity e, int index, MobaStats.Weapon w, float dt){
        if(w.kind == MobaStats.Kind.repair){
            Entity best = null;
            float worst = 1f;
            for(Entity o : entities){
                if(o == e || !o.alive || o.team != e.team || o.hp >= o.maxHp) continue;
                if(!(o instanceof Champion) && !(o instanceof Minion) && !(o instanceof Reinforcement)) continue;
                if(dist(e, o) > w.range) continue;
                float ratio = o.hp / o.maxHp;
                if(ratio < worst){
                    worst = ratio;
                    best = o;
                }
            }
            if(best != null){
                //healPercent of the repair bullet carries the real repair speed, hp per second
                best.hp = Math.min(best.maxHp, best.hp + w.bullet.healPercent * dt);
                e.repairX = best.x;
                e.repairY = best.y;
                e.repairUntil = time + 0.1f;
            }
            return;
        }
        if(w.kind == MobaStats.Kind.pointDefense){
            boolean any = false;
            for(Projectile p : projectiles){
                if(!p.visual && p.team != e.team && p.bullet.hittable
                    && Math.hypot(p.x - e.x, p.y - e.y) <= w.range){
                    any = true;
                    break;
                }
            }
            if(any){
                e.weaponCd[index] = w.reload;
                fireShot(e, index, null, 0, e.x + 1f, e.y);
            }
            return;
        }
        Entity best = null;
        float bestD = Float.MAX_VALUE;
        for(Entity o : entities){
            if(!hostile(e, o) || !targetable(o)) continue;
            if(o instanceof Camp || o instanceof Monster) continue;
            float d = dist(e, o);
            if(d - o.radius <= w.range && d < bestD){
                bestD = d;
                best = o;
            }
        }
        if(best != null){
            e.weaponCd[index] = w.reload;
            fireVolley(e, index, best);
        }
    }

    /** Status durations, damage over time and health multiplier changes. */
    private void tickStatuses(float dt){
        for(Entity e : new ArrayList<>(entities)){
            if(!e.alive) continue;
            float healthMult = 1f;
            for(MobaStats.Status status : MobaStats.Status.values()){
                int i = status.ordinal();
                if(e.statusTime[i] <= 0f) continue;
                e.statusTime[i] -= dt;
                if(e.statusTime[i] > 0f){
                    healthMult *= status.healthMult;
                    if(status.dps > 0f) dealTrueDamage(e, status.dps * dt, null);
                }
            }
            if(e.alive && Math.abs(healthMult - e.healthMultApplied) > 0.001f){
                float ratio = healthMult / e.healthMultApplied;
                e.maxHp *= ratio;
                e.hp = Math.min(e.maxHp, e.hp * ratio);
                e.healthMultApplied = healthMult;
            }
            //hull facing follows the aim while shooting and the movement otherwise
            if(e.aiming){
                e.facing = angleDeg(e.x, e.y, e.aimX, e.aimY);
            }else if(!Float.isNaN(e.prevX)){
                float dx = e.x - e.prevX, dy = e.y - e.prevY;
                if(dx * dx + dy * dy > 0.0001f) e.facing = angleDeg(0f, 0f, dx, dy);
            }
            e.prevX = e.x;
            e.prevY = e.y;
        }
    }

    /** Passive abilities of the real units: repair field, shield field and the tecta shield arc. */
    private void tickAbilities(float dt){
        for(Entity e : entities){
            if(!e.alive || e.stats == null) continue;
            if(e.stats.shieldArcMax > 0f){
                if(e.arcCooldown > 0f) e.arcCooldown -= dt;
                else if(e.arcShield < e.stats.shieldArcMax){
                    e.arcShield = Math.min(e.stats.shieldArcMax, e.arcShield + e.stats.shieldArcRegen * dt);
                }
            }
            boolean field = e.stats.repairFieldAmount > 0f || e.stats.shieldFieldAmount > 0f;
            if(!field) continue;
            e.abilityTimer -= dt;
            if(e.abilityTimer > 0f) continue;
            if(e.stats.repairFieldAmount > 0f){
                e.abilityTimer = e.stats.repairFieldPeriod;
                List<Entity> allies = new ArrayList<>();
                for(Entity o : entities){
                    if(o.alive && o.team == e.team && o.hp < o.maxHp
                        && dist(e, o) <= e.stats.repairFieldRadius) allies.add(o);
                }
                allies.sort((a, b) -> Float.compare(a.hp / a.maxHp, b.hp / b.maxHp));
                for(int i = 0; i < Math.min(e.stats.repairFieldTargets, allies.size()); i++){
                    Entity ally = allies.get(i);
                    float amount = e.stats.repairFieldAmount
                        * (ally.unit != null && ally.unit.equals(e.unit) && ally != e ? 0.15f : 1f);
                    healEntity(ally, amount, e);
                }
            }else{
                e.abilityTimer = e.stats.shieldFieldPeriod;
                for(Entity o : entities){
                    if(o.alive && o.team == e.team && dist(e, o) <= e.stats.shieldFieldRadius
                        && o.fieldShield < e.stats.shieldFieldMax){
                        o.fieldShield = Math.min(e.stats.shieldFieldMax,
                            o.fieldShield + e.stats.shieldFieldAmount);
                    }
                }
            }
        }
    }

    /** The repair turret on each nexus mends the most damaged ally in its real radius. */
    private void tickRepairTurrets(float dt){
        for(Structure core : structures){
            if(!core.isCore || !core.alive) continue;
            Entity best = null;
            float worst = 1f;
            for(Entity o : entities){
                if(!o.alive || o.team != core.team || o.hp >= o.maxHp) continue;
                if(!(o instanceof Champion) && !(o instanceof Minion) && !(o instanceof Reinforcement)) continue;
                if(dist(core, o) - o.radius > MobaStats.repairTurretRadius) continue;
                float ratio = o.hp / o.maxHp;
                if(ratio < worst){
                    worst = ratio;
                    best = o;
                }
            }
            if(best != null){
                best.hp = Math.min(best.maxHp, best.hp + MobaStats.repairTurretHeal * dt);
                core.repairX = best.x;
                core.repairY = best.y;
                core.repairUntil = time + 0.1f;
            }
        }
    }

    private void updateProjectiles(float dt){
        flushProjectiles();
        if(projectiles.isEmpty()) return;
        for(Iterator<Projectile> it = projectiles.iterator(); it.hasNext(); ){
            Projectile p = it.next();
            p.time += dt;
            p.life -= dt;
            if(p.visual){
                //beam visuals track the shooter while a continuous weapon stays on
                if(p.source != null && p.source.alive && p.weaponIndex >= 0
                    && p.source.weaponActive[p.weaponIndex] > 0f){
                    MobaStats.Weapon w = p.source.weapons[p.weaponIndex];
                    float angle = p.source.aiming
                        ? angleDeg(p.source.x, p.source.y, p.source.aimX, p.source.aimY)
                        : p.source.facing;
                    float[] muzzle = muzzle(p.source, w, angle, p.source.weaponSide[p.weaponIndex]);
                    p.x = p.sx = muzzle[0];
                    p.y = p.sy = muzzle[1];
                    p.tx = muzzle[0] + (float)Math.cos(Math.toRadians(angle)) * w.bullet.length;
                    p.ty = muzzle[1] + (float)Math.sin(Math.toRadians(angle)) * w.bullet.length;
                }
                if(p.life <= 0f || over) it.remove();
                continue;
            }
            if(over || p.hp <= 0f){
                it.remove();
                continue;
            }
            MobaStats.Bullet bullet = p.bullet;
            //homing only where the real bullet has it, steering towards the nearest enemy
            if(bullet.homingPower > 0f && p.time >= bullet.homingDelay){
                Entity best = null;
                float bestD = bullet.homingRange;
                for(Entity e : entities){
                    if(e.team == p.team || !e.alive || !targetable(e)) continue;
                    if(e.team == -1 && p.team == -1) continue;
                    float d = dist(e, p.x, p.y);
                    if(d < bestD){
                        bestD = d;
                        best = e;
                    }
                }
                if(best != null){
                    float current = (float)Math.toDegrees(Math.atan2(p.vy, p.vx));
                    float wanted = angleDeg(p.x, p.y, best.x, best.y);
                    float turn = bullet.homingPower * 50f * 60f * dt;
                    float diff = ((wanted - current + 540f) % 360f) - 180f;
                    float next = current + Math.max(-turn, Math.min(turn, diff));
                    float speed = (float)Math.hypot(p.vx, p.vy);
                    p.vx = (float)Math.cos(Math.toRadians(next)) * speed;
                    p.vy = (float)Math.sin(Math.toRadians(next)) * speed;
                    p.target = best;
                }
            }
            if(bullet.drag > 0f){
                float factor = (float)Math.pow(1f - bullet.drag, dt * 60f);
                p.vx *= factor;
                p.vy *= factor;
            }
            if(bullet.intervalTime > 0f){
                p.intervalTimer -= dt;
                if(p.intervalTimer <= 0f){
                    p.intervalTimer = bullet.intervalTime;
                    Entity best = null;
                    float bestD = bullet.intervalLength;
                    for(Entity e : entities){
                        if(e.team == p.team || !e.alive || !targetable(e)) continue;
                        float d = dist(e, p.x, p.y);
                        if(d < bestD){
                            bestD = d;
                            best = e;
                        }
                    }
                    if(best != null){
                        dealDamage(best, bullet.intervalDamage * p.damageMult, p.source, 1f, 1f);
                        applyStatus(best, MobaStats.Status.shocked, 8f);
                        fx(FxEvent.beam, p.source, p.x, p.y, best.x, best.y,
                            angleDeg(p.x, p.y, best.x, best.y), null, 0f);
                    }
                }
            }
            float oldX = p.x, oldY = p.y;
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.tx = p.x + p.vx * 0.1f;
            p.ty = p.y + p.vy * 0.1f;
            boolean artillery = bullet.artillery;
            boolean dead = false;
            if(!artillery){
                dead = collideProjectile(p, oldX, oldY);
            }
            if(!dead && p.life <= 0f){
                dead = true;
                if(artillery || bullet.splash > 0f || bullet.lightning > 0){
                    explode(p.source, bullet, p.x, p.y, p.damageMult);
                }
                fragment(p);
            }
            if(dead) it.remove();
        }
        flushProjectiles();
    }

    /**
     * Radius collision along the flight segment: the first enemies in the path take the hit,
     * piercing while the bullet still has pierce left. Returns whether the bullet is spent.
     */
    private boolean collideProjectile(Projectile p, float oldX, float oldY){
        MobaStats.Bullet bullet = p.bullet;
        float dx = p.x - oldX, dy = p.y - oldY;
        float len2 = dx * dx + dy * dy;
        List<Entity> hits = new ArrayList<>();
        List<Float> times = new ArrayList<>();
        for(Entity e : entities){
            if(!e.alive || e == p.source || p.hitIds.contains(e.id)) continue;
            boolean enemy = e.team != p.team && !(e.team == -1 && p.team == -1);
            boolean ally = bullet.collidesTeam && e.team == p.team;
            if(!enemy && !ally) continue;
            if(enemy && !targetable(e)) continue;
            float t = len2 <= 1e-8f ? 0f
                : Math.max(0f, Math.min(1f, ((e.x - oldX) * dx + (e.y - oldY) * dy) / len2));
            float px = oldX + dx * t, py = oldY + dy * t;
            float reach = e.radius + bullet.width / 16f;
            if(Math.hypot(e.x - px, e.y - py) <= reach){
                hits.add(e);
                times.add(t);
            }
        }
        if(hits.isEmpty()) return false;
        //nearest first along the path
        for(int i = 0; i < hits.size(); i++){
            for(int j = i + 1; j < hits.size(); j++){
                if(times.get(j) < times.get(i)){
                    Entity te = hits.get(i);
                    hits.set(i, hits.get(j));
                    hits.set(j, te);
                    float tt = times.get(i);
                    times.set(i, times.get(j));
                    times.set(j, tt);
                }
            }
        }
        for(Entity e : hits){
            if(!e.alive) continue;
            p.hitIds.add(e.id);
            float angle = (float)Math.toDegrees(Math.atan2(p.vy, p.vx));
            if(e.team == p.team){
                healEntity(e, bullet.healPercent / 100f * e.maxHp, p.source);
                if(p.pierceLeft == 0) return true;
                if(p.pierceLeft > 0) p.pierceLeft--;
            }else if(shieldArcBlocks(e, p)){
                //the tecta arc absorbs (and reflects) the shot
                e.arcShield -= p.damage;
                if(e.arcShield <= 0f){
                    e.arcShield = 0f;
                    e.arcCooldown = e.stats.shieldArcCooldown;
                }
                fx(FxEvent.hit, p.source, p.x, p.y, p.x, p.y, angle, null, 0f);
                reflectProjectile(p, e);
                return true;
            }else{
                float dmg = p.damage;
                dealDamage(e, dmg, p.source, bullet.armorMult, bullet.buildingMult);
                applyStatus(e, bullet.status, bullet.statusDuration);
                knockback(e, angle, bullet.knockback);
                if(bullet.splash <= 0f && bullet.lightning <= 0){
                    fx(FxEvent.hit, p.source, e.x, e.y, e.x, e.y, angle, null, 0f);
                }
                if(bullet.splash > 0f || bullet.lightning > 0){
                    explode(p.source, bullet, p.x, p.y, p.damageMult);
                }
                if(bullet.fragOnHit) fragment(p);
                if(p.pierceLeft == 0){
                    if(!bullet.fragOnHit) fragment(p);
                    return true;
                }
                if(p.pierceLeft > 0){
                    p.pierceLeft--;
                    if(bullet.pierceDamageFactor > 0f){
                        p.damage = Math.max(0f, p.damage - e.maxHp * bullet.pierceDamageFactor);
                        if(p.damage <= 0f) return true;
                    }
                }
            }
        }
        return false;
    }

    /** Whether the tecta shield arc faces this projectile and still has charge. */
    private boolean shieldArcBlocks(Entity e, Projectile p){
        if(e.stats == null || e.stats.shieldArcMax <= 0f || e.arcShield <= 0f) return false;
        if(Math.hypot(p.x - e.x, p.y - e.y) > e.stats.shieldArcRadius + e.radius) return false;
        float toShot = angleDeg(e.x, e.y, p.x, p.y);
        float diff = Math.abs(((toShot - e.facing + 540f) % 360f) - 180f);
        return diff <= e.stats.shieldArcAngle / 2f;
    }

    /** Reflected shot: same bullet, reversed, now owned by the arc's team. */
    private void reflectProjectile(Projectile p, Entity owner){
        Projectile reflected = new Projectile();
        reflected.id = nextId++;
        reflected.source = owner;
        reflected.team = owner.team;
        reflected.kind = owner.kind;
        reflected.unit = owner.unit;
        reflected.bullet = p.bullet;
        reflected.x = reflected.sx = p.x;
        reflected.y = reflected.sy = p.y;
        reflected.vx = -p.vx;
        reflected.vy = -p.vy;
        reflected.speed = p.speed;
        reflected.damage = p.damage;
        reflected.damageMult = p.damageMult;
        reflected.hp = p.hp;
        reflected.pierceLeft = p.pierceLeft;
        reflected.life = Math.max(0.2f, p.life);
        reflected.total = reflected.life;
        pendingProjectiles.add(reflected);
    }

    /** Applies one hit with the real flat armor: max(damage x 0.1, damage - armor x multiplier). */
    public float dealDamage(Entity target, float raw, Entity source){
        return dealDamage(target, raw, source, 1f, 1f);
    }

    public float dealDamage(Entity target, float raw, Entity source, float armorMult, float buildingMult){
        if(over || !target.alive || raw <= 0f) return 0f;
        if(target instanceof Structure s && s.isCore && !coreVulnerable(s.team)) return 0f;
        if(target instanceof Champion victim) victim.recallTime = 0f;
        float scaled = target instanceof Structure ? raw * buildingMult : raw;
        float dmg = Math.max(scaled * 0.1f, scaled - target.armor * armorMult);
        return applyDamage(target, dmg, source);
    }

    /** Damage over time from status effects, which ignores armor like the real game. */
    private float dealTrueDamage(Entity target, float raw, Entity source){
        if(over || !target.alive || raw <= 0f) return 0f;
        return applyDamage(target, raw, source);
    }

    private float applyDamage(Entity target, float dmg, Entity source){
        if(dmg > 0f) target.lastDamageTime = time;
        if(target.fieldShield > 0f){
            float absorbed = Math.min(target.fieldShield, dmg);
            target.fieldShield -= absorbed;
            dmg -= absorbed;
        }
        if(dmg > 0f && target.shield > 0f){
            float absorbed = Math.min(target.shield, dmg);
            target.shield -= absorbed;
            dmg -= absorbed;
            if(target.shield <= 0f){
                target.shield = 0f;
                target.shieldTime = 0f;
            }
        }
        if(dmg > 0f){
            if(source instanceof Champion && target instanceof Champion && metrics.firstFight < 0) metrics.firstFight = time;
            target.hp -= dmg;
        }
        if(source instanceof Champion sc){
            if(target instanceof Champion) sc.bot.championDamage += Math.min(dmg, target.hp + dmg);
            if(target instanceof Camp || target instanceof Monster) sc.bot.jungleDamage += Math.min(dmg, target.hp + dmg);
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
        metrics.death(dead, time);
        dead.alive = false;
        dead.hp = 0f;
        dead.shield = 0f;
        dead.shieldTime = 0f;
        dead.fieldShield = 0f;
        for(int i = 0; i < dead.statusTime.length; i++) dead.statusTime[i] = 0f;
        fx(FxEvent.death, dead, dead.x, dead.y, dead.x, dead.y, dead.facing, null, dead.radius);

        if(dead instanceof Champion victim){
            victim.control.stop();
            victim.recallTime = 0f;
            victim.regenTime = 0f;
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
                event("Inibidor " + teamName(s.team) + " (" + MobaMap.laneNames[(int)s.lane] + ") destruido");
            }else{
                event("Torre " + teamName(s.team) + " (" + MobaMap.laneNames[(int)s.lane] + ") destruida");
                if(coreVulnerable(s.team)) event("Núcleo " + teamName(s.team) + " vulnerável");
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
                killer.bot.captures++;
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
            //growth rescaled to the real sheet: +7% of base health, +2% damage, +0.3 flat armor
            float gain = c.baseMaxHp * 0.07f;
            c.maxHp += gain;
            c.hp = Math.min(c.maxHp, c.hp + gain);
            c.damageMult += 0.02f;
            c.armor += 0.3f;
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
        c.recallTime = 0f;
        switch(slot){
            case 0 -> {
                Entity t = target != null && hostile(c, target) && targetable(target) ? target : pickChampionTarget(c);
                if(t == null || dist(c, t) > c.range + 1.5f) return false;
                dealDamage(t, (840f + 420f * r) * c.damageMult, c);
                c.abilityCd[0] = 6f - 0.3f * r;
            }
            case 1 -> {
                c.shield = Math.max(c.shield, 720f + 420f * r);
                c.shieldTime = 3f;
                c.speedBuff = 0.45f;
                c.speedBuffTime = 2.5f;
                c.abilityCd[1] = 14f - 0.5f * r;
            }
            case 2 -> {
                if(c.role == Role.suporte){
                    float heal = 1080f + 660f * r;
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
                    c.shield = Math.max(c.shield, 1200f + 720f * r);
                    c.shieldTime = 4f;
                }
                c.abilityCd[2] = 16f - 0.5f * r;
            }
            case 3 -> {
                float dmg = (2040f + 1320f * r) * c.damageMult;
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
        c.damageMult += it.damage / 100f;
        c.armor += it.armor;
        c.attackSpeedMult += it.attackSpeed;
        return true;
    }

    /** Starts the recall channel; damage, movement, attacking or casting interrupt it. */
    public boolean startRecall(Champion c){
        if(!c.alive || c.recallTime > 0f || atFountain(c)) return false;
        c.recallTime = recallChannel;
        c.aiming = false;
        c.control.stop();
        return true;
    }

    private void finishRecall(Champion c){
        float[] f = MobaMap.fountainSlot(c.team, c.slot);
        for(int k = 0; k < 5; k++){
            float[] slot = MobaMap.fountainSlot(c.team, c.slot + k);
            if(!blocked(c, slot[0], slot[1])){
                f = slot;
                break;
            }
        }
        c.x = f[0];
        c.y = f[1];
        c.p = c.team == 0 ? baseClearance : map.lane((int)c.lane).length - baseClearance;
        c.lateral = c.preferredLateral = MobaBot.shoulder(c);
        c.retreating = false;
        c.bot.rotating = false;
        c.aiming = false;
        c.control.stop();
    }

    /** Regen battle control: heals a quarter of max health over a few seconds. */
    public boolean useRegen(Champion c){
        if(!c.alive || c.regenCd > 0f || c.hp >= c.maxHp) return false;
        c.regenTime = regenDuration;
        c.regenCd = regenCooldown;
        return true;
    }

    /**
     * Battle spell: a short dash towards (dx, dy) — the joystick direction, or the enemy core
     * when the vector is zero. Walls and bodies stop the dash early instead of cancelling it.
     */
    public boolean useSpell(Champion c, float dx, float dy){
        if(!c.alive || c.spellCd > 0f) return false;
        if(!Float.isFinite(dx) || !Float.isFinite(dy)) return false;
        float len = (float)Math.hypot(dx, dy);
        if(len < 0.1f){
            float[] core = MobaMap.corePos(1 - c.team);
            dx = core[0] - c.x;
            dy = core[1] - c.y;
            len = (float)Math.hypot(dx, dy);
            if(len < 0.1f) return false;
        }
        dx /= len;
        dy /= len;
        c.recallTime = 0f;
        float moved = 0f;
        while(moved < spellDash){
            float step = Math.min(0.25f, spellDash - moved);
            float nx = c.x + dx * step, ny = c.y + dy * step;
            if(blocked(c, nx, ny)) break;
            c.x = nx;
            c.y = ny;
            moved += step;
        }
        c.spellCd = spellCooldown;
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
                float value = (it.hp / 100f + it.damage * 1.5f + it.armor * 8f + it.attackSpeed * 200f) / it.cost;
                if(c.role == Role.tanque || c.role == Role.suporte) value += it.hp * 0.000004f + it.armor * 0.004f;
                if(c.role == Role.atirador || c.role == Role.mago) value += it.damage * 0.002f + it.attackSpeed * 0.2f;
                if(c.role == Role.lutador && c.items.size() % 2 == 0) value += it.hp * 0.00001f;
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
            if(e instanceof Monster || e instanceof Camp) continue;
            float d = dist(c, e);
            //engage from the champion's real weapon range (the old 7-tile cap predates MobaRanges)
            if(d > c.range + e.radius + 0.25f) continue;
            float score = d;
            if(e instanceof Champion) score -= 2.5f;
            else if(e instanceof Minion) score -= 0.5f;
            else if(e instanceof Reinforcement) score -= 0.8f;
            else if(e instanceof Structure) score += 1.5f;
            if(score < bestScore){
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    private void thinkChampion(Champion c, float dt){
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
        c.regenCd = Math.max(0f, c.regenCd - dt);
        c.spellCd = Math.max(0f, c.spellCd - dt);
        if(c.alive && c.regenTime > 0f){
            c.regenTime -= dt;
            c.hp = Math.min(c.maxHp, c.hp + c.maxHp * regenFraction / regenDuration * dt);
        }
        if(c.alive && c.recallTime > 0f){
            c.recallTime -= dt;
            if(c.recallTime <= 0f) finishRecall(c);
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
                c.lateral = c.preferredLateral = MobaBot.shoulder(c);
                c.retreating = false;
                c.bot.rotating = false;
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
        if(!botsEnabled && !c.human) return;

        c.gold += goldPerSecond * dt;
        boolean fountain = atFountain(c);
        if(fountain){
            c.bot.fountainSeconds += dt;
            c.hp = Math.min(c.maxHp, c.hp + c.maxHp * 0.12f * dt);
        }else if(time - c.lastDamageTime > 6f){
            c.hp = Math.min(c.maxHp, c.hp + c.maxHp * 0.012f * dt);
        }
        if(c.human){
            c.control.update(this, c, dt);
            return;
        }
        if(c.skillPoints > 0) autoSpend(c);
        if(fountain) shop(c);

        if(c.retreating){
            c.aiming = false;
            if(fountain){
                if(c.hp >= c.maxHp * 0.85f && !canBuySomething(c)){
                    if(c.role == Role.suporte && c.bot.rotation(this, c, true) != null) c.retreating = false;
                    else leaveFountain(c);
                }
            }else{
                moveToBase(c, dt);
            }
            return;
        }
        boolean towerRisk = c.hp < c.maxHp * 0.55f && c.bot.exposed(this, c);
        if(c.hp < c.maxHp * 0.22f || towerRisk){
            c.bot.retreats++;
            c.bot.homeDelay = 0f;
            c.bot.rotating = false;
            if(towerRisk) c.bot.towerRetreats++;
            c.bot.focus(null);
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

        if(c.role == Role.suporte){
            Entity prey = c.bot.rotation(this, c, fountain);
            if(prey != null){
                thinkHunt(c, prey, dt);
                return;
            }
            if(c.bot.rotating){
                c.bot.rotating = false;
                c.bot.homeDelay = 0f;
                c.retreating = true;
                c.bot.focus(null);
                return;
            }
        }
        if(fountain) leaveFountain(c);
        Entity target = c.bot.priority(this, c, dt);
        if(target == null) target = c.bot.assistHunt(this, c);
        if(target == null) target = pickChampionTarget(c);
        c.bot.focus(target);
        float d = target == null ? Float.MAX_VALUE : edgeDist(c, target);
        useAbilities(c, target, target == null ? Float.MAX_VALUE : dist(c, target));
        if(target != null){
            c.aiming = true;
            c.aimX = target.x;
            c.aimY = target.y;
        }else{
            c.aiming = false;
        }
        if(target != null && d <= c.engageRange + 0.25f){
            attack(c, target);
        }else{
            //walk into range of the shortest main weapon (arkyid sap, toxopid shotgun);
            //longer weapons already fire from farther away through attack()
            if(target != null) attack(c, target);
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
            c.lane = MobaBot.objectiveLane(this, c.team, compositionLane[c.slot]);
            float L = map.lane((int)c.lane).length;
            c.lateral = c.preferredLateral;
            c.p = freeLaneProgress(c, (int)c.lane, c.team == 0 ? baseClearance : L - baseClearance, c.team == 0 ? 1 : -1, c.lateral);
            placeOnLane(c);
        }
    }

    private void moveToBase(Champion c, float dt){
        if(c.bot.readyAtBase(c, dt)){
            leaveFountain(c);
            return;
        }
        float[] f = MobaMap.fountainSlot(c.team, c.slot);
        // Approach the fountain around the core instead of pushing into its centre.
        float x = c.team == 0 ? c.x : MobaMap.size - c.x;
        float y = c.team == 0 ? c.y : MobaMap.size - c.y;
        if(x >= 11f && y >= 11f && x < 26f && y < 26f){
            float wx = x > y ? 18f : 8f, wy = x > y ? 8f : 18f;
            f[0] = c.team == 0 ? wx : MobaMap.size - wx;
            f[1] = c.team == 0 ? wy : MobaMap.size - wy;
        }
        float dx = f[0] - c.x, dy = f[1] - c.y;
        float d = (float)Math.hypot(dx, dy);
        float step = c.effSpeed() * 1.3f * dt;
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
        float step = c.effSpeed() * (1f + c.speedBuff) * dt;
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

    private Monster nextMonster(Champion c){
        Monster best = null;
        float bestD = Float.MAX_VALUE;
        for(Monster monster : monsters){
            if(!monster.alive) continue;
            // Prefer an already wounded objective over a slightly closer fresh one.
            float d = dist(c, monster) - 30f * (1f - monster.hp / monster.maxHp);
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
            c.campTarget = c.bot.camp(this, c);
            if(anyMonsterAlive() && (c.level >= 9 || c.campTarget == null)){
                c.campTarget = null;
                c.monsterTarget = nextMonster(c);
                c.bot.hunts++;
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
        Entity target = c.bot.priority(this, c, dt);
        if(target != null && edgeDist(c, target) > c.range + 0.25f) target = null;
        c.bot.focus(target == null ? prey : target);
        float d = dist(c, prey);
        if(c.hp < c.maxHp * 0.85f){
            //keep the shields up while fighting the prey
            castAbility(c, 2, null);
            if(c.shield <= 0f) castAbility(c, 1, null);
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
        if(d > Math.min(c.engageRange * 0.9f + prey.radius, c.engageRange + 1.4f)){
            float step = c.effSpeed() * (1f + c.speedBuff) * dt;
            if(d > 0.0001f){
                freeMove(c, (prey.x - c.x) / d * step, (prey.y - c.y) / d * step);
            }
        }else{
            attack(c, prey);
            if(c.abilityRank[0] > 0 && c.abilityCd[0] <= 0f) castAbility(c, 0, prey);
        }
    }

    private void thinkMinion(Minion m, float dt){
        if(MobaSiege.advance(this, m, (int)m.lane, dt)) return;
        Entity target = null;
        float best = Float.MAX_VALUE;
        List<Minion> enemies = laneIndex.enemies(m.team, (int)m.lane);
        for(int i = 0; i < enemies.size(); i++){
            Minion o = enemies.get(i);
            if(!o.alive) continue;
            if(Math.abs(m.x - o.x) > m.range + o.radius || Math.abs(m.y - o.y) > m.range + o.radius) continue;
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
        if(target != null && edgeDist(m, target) <= m.engageRange + 0.25f){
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
        float np = m.p + dir * m.effSpeed() * dt;
        float limit = blockerLimit(m, m.team, (int)m.lane, m.p, dir);
        np = dir > 0 ? Math.max(m.p, Math.min(np, limit)) : Math.min(m.p, Math.max(np, limit));
        np = Math.max(0f, Math.min(map.lane((int)m.lane).length, np));
        if(np != m.p){
            laneMove(m, np, dt, true);
        }else if(target instanceof Structure s && edgeDist(m, s) > m.engageRange + 0.25f){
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
        Entity target = null;
        float best = Float.MAX_VALUE;
        for(int i = 0; i < minions.size(); i++){
            Minion m = minions.get(i);
            if(!m.alive || m.team == s.team || (!m.flanking && m.lane != s.lane)) continue;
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
            }
            return;
        }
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
        int lane = (int)r.lane;
        if(MobaSiege.advance(this, r, lane, dt)) return;
        Entity target = null;
        float best = Float.MAX_VALUE;
        List<Minion> enemies = laneIndex.enemies(r.team, lane);
        for(int i = 0; i < enemies.size(); i++){
            Minion o = enemies.get(i);
            if(!o.alive) continue;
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
            if(d <= r.range + c.radius && d - 1.0f < best){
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
        if(target != null && edgeDist(r, target) <= r.engageRange + 0.25f){
            attack(r, target);
            return;
        }
        int dir = r.team == 0 ? 1 : -1;
        float np = r.p + dir * r.effSpeed() * dt;
        float limit = blockerLimit(r, r.team, lane, r.p, dir);
        np = dir > 0 ? Math.max(r.p, Math.min(np, limit)) : Math.min(r.p, Math.max(np, limit));
        np = Math.max(0f, Math.min(map.lane(lane).length, np));
        if(np != r.p){
            laneMove(r, np, dt, true);
        }else if(target instanceof Structure s && edgeDist(r, s) > r.engageRange + 0.25f){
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
                monster.capturedBy = -1;
                monster.lastDamageTime = -999f;
            }
            return;
        }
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
                for(Champion c : champions) if(c.monsterTarget == monster) c.bot.resets++;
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

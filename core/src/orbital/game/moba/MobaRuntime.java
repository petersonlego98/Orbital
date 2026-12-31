package orbital.game.moba;

import arc.*;
import arc.math.Angles;
import arc.math.Mathf;
import arc.struct.ObjectMap;
import arc.util.*;
import arc.audio.Sound;
import arc.graphics.Color;
import orbital.content.Blocks;
import orbital.content.Fx;
import orbital.entities.Effect;
import orbital.entities.units.UnitController;
import orbital.entities.units.WeaponMount;
import orbital.gen.Sounds;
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
import orbital.world.blocks.defense.turrets.BaseTurret;
import static orbital.Vars.*;

/**
 * Runs a {@link MobaMatch} inside the game world: starts a match when a MOBA sector begins, ticks
 * the rules engine with the frame time and mirrors the combat units into the world as real units
 * (the same ground unit types) and the lane towers as the real turret blocks (swarmer outside,
 * salvo in the middle, spectre next to the core; without ammo they never fire on their own, the
 * rules engine owns every shot). The nexus keeps a solid placeholder tile here and is drawn by
 * the HUD as a core with a repair turret on top, so no real core block spawns a player unit.
 * Only active while {@code rules.modeName} is {@code "moba"}, so other modes are untouched.
 *
 * <p>The rules engine decides what every unit does and where it should be; the world bodies walk
 * there with the original 2D game physics — {@link Unit#movePref} for acceleration, speed limit
 * and drag, {@link Unit#lookAt} for the unit's own turn rate, {@code VelComp} for solid-tile
 * sliding and the engine's collision pass for unit-to-unit separation ({@link Follower}). The HUD,
 * the camera and the aim marker read the bodies' real positions ({@link #worldX(Entity)},
 * {@link #worldY(Entity)}).</p>
 *
 * <p>The 2D MOBA screen arms the match of the session with {@link #expect(MobaMatch, MobaRoom)}
 * before loading the sector, so the sector opens straight into that match (with the player's
 * champion or the online room timeline) instead of a new default one.</p>
 */
public final class MobaRuntime{
    /** Fixed step of the rules engine, in seconds. */
    public static final float step = MobaMatch.stepSeconds;
    public static final String seedKey = "orbital.moba-seed";
    private static final float syncInterval = 0.05f;
    /** Beyond this distance (world units, 4 tiles) the body is put back where the rules say. */
    private static final float snapDistance = 4f * MobaMap.tileSize;
    /** Below this distance (world units) the body stops pushing towards the rules position. */
    private static final float followStop = 0.5f;

    private static MobaMatch match;
    private static MobaRoom room;
    /** Match and room armed by the HUD for the next {@link Trigger#newGame}. */
    private static MobaMatch pending;
    private static MobaRoom pendingRoom;
    /** The armed start was abandoned before the sector finished loading: do not begin a match. */
    private static boolean cancelled;
    private static boolean installed;
    private static float accumulator, syncTimer;
    private static final ObjectMap<Integer, Unit> bodies = new ObjectMap<>();
    private static final ObjectMap<Integer, Tile> structureTiles = new ObjectMap<>();
    private static final ObjectMap<Integer, Structure> structureById = new ObjectMap<>();

    /** Beam flash the HUD draws for instant weapons (sap, lightning, point defense). */
    public static final class BeamFx{
        public float x, y, tx, ty;
        public String unit, kind;
        public int tier;
        public long expires;
    }

    private static final java.util.List<BeamFx> beams = new java.util.ArrayList<>();

    /** Beam flashes still on screen, in tiles. */
    public static java.util.List<BeamFx> beams(){
        long now = Time.millis();
        beams.removeIf(b -> now > b.expires);
        return beams;
    }

    private MobaRuntime(){
    }

    /** The match running in the world, or null. */
    public static MobaMatch match(){
        return match;
    }

    /** The online room driving the match, or null for a local match. */
    public static MobaRoom room(){
        return room;
    }

    /** World unit mirroring the entity, or null when it has none (dead, structure or not spawned). */
    public static Unit body(Entity e){
        return e == null ? null : bodies.get(e.id);
    }

    /** World x (game units) of the entity's body, or the rules position when there is no body. */
    public static float worldX(Entity e){
        Unit u = body(e);
        return u != null && u.isAdded() ? u.x : e.x * MobaMap.tileSize;
    }

    /** World y (game units) of the entity's body, or the rules position when there is no body. */
    public static float worldY(Entity e){
        Unit u = body(e);
        return u != null && u.isAdded() ? u.y : e.y * MobaMap.tileSize;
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

    /**
     * Arms the match that the next MOBA sector must adopt: the player's champion, the online room
     * timeline or a custom seed. Call it right before loading the sector.
     */
    public static void expect(MobaMatch next, MobaRoom nextRoom){
        pending = next;
        pendingRoom = nextRoom;
        cancelled = false;
    }

    private static void onNewGame(){
        if(!active()){
            stop();
            return;
        }
        if(cancelled){
            //the HUD left before the sector finished loading: close the sector instead of
            //leaving an empty MOBA map running behind the menu
            cancelled = false;
            Core.app.post(() -> {
                if(state != null && state.isGame()) logic.reset();
            });
            return;
        }
        MobaMatch adopt = pending;
        MobaRoom adoptRoom = pendingRoom;
        pending = null;
        pendingRoom = null;
        if(adopt != null) begin(adopt, adoptRoom);
        else begin(defaultSeed());
    }

    public static long defaultSeed(){
        return Core.settings == null ? 42L : Core.settings.getLong(seedKey, 42L);
    }

    /** Starts a match in the current world: places the structures and spawns the first bodies. */
    public static MobaMatch begin(long seed){
        return begin(MobaMode.newMatch(seed), null);
    }

    /** Adopts {@code next} in the current world: structures placed, bodies spawned, timeline set. */
    public static MobaMatch begin(MobaMatch next, MobaRoom nextRoom){
        clearWorld();
        match = next;
        room = nextRoom;
        accumulator = 0f;
        syncTimer = 0f;
        placeStructures();
        syncBodies();
        return match;
    }

    /** Ends the match and removes everything it put in the world. */
    public static void stop(){
        if(match == null && (pending != null || pendingRoom != null)) cancelled = true;
        pending = null;
        pendingRoom = null;
        clearWorld();
        match = null;
        room = null;
    }

    /** Ticked every frame by the game; does nothing outside a MOBA sector or without a match. */
    public static void update(){
        if(match == null || !active() || state.isPaused()) return;
        //same clock as the world simulation (Time.delta, clamped by the client delta provider),
        //so the rules and the bodies advance at the same pace on slow frames
        float dt = Time.delta / 60f;
        accumulator += dt;
        int steps = 0;
        while(accumulator >= step && steps < 8 && !match.over){
            if(room != null) room.step();
            else match.update(step);
            accumulator -= step;
            steps++;
        }
        if(accumulator > step * 8f) accumulator = 0f;
        consumeFx();
        syncTimer -= dt;
        if(syncTimer <= 0f){
            syncTimer = syncInterval;
            syncBodies();
        }
    }

    // ---- sounds and effects from the rules ------------------------------------------------------
    /**
     * Plays the presentation events of the rules engine: the real shoot/hit/death sounds of each
     * weapon and unit from {@link MobaShots}, hit effects, death explosions and beam flashes.
     */
    private static void consumeFx(){
        if(match == null || match.fxEvents.isEmpty()) return;
        int shootSounds = 0, hitSounds = 0;
        for(MobaMatch.FxEvent event : match.fxEvents){
            float wx = event.x * MobaMap.tileSize, wy = event.y * MobaMap.tileSize;
            MobaShots.Style style = styleOf(event);
            switch(event.type){
                case MobaMatch.FxEvent.shoot -> {
                    if(event.sound != null && shootSounds < 12){
                        playSound(event.sound, wx, wy);
                        shootSounds++;
                    }
                    if(!headless) Fx.shootSmallColor.at(wx, wy, event.angle, colorOf(style, true));
                    Unit body = bodies.get(event.sourceId);
                    if(body != null && body.mounts != null && body.mounts.length > 0){
                        int mountIndex = event.weaponIndex >= 0
                            ? Math.min(event.weaponIndex, body.mounts.length - 1) : 0;
                        body.mounts[mountIndex].recoil = 1f;
                        body.mounts[mountIndex].heat = 1f;
                    }
                }
                case MobaMatch.FxEvent.hit -> {
                    if(hitSounds < 12){
                        if(event.sound != null) playSound(event.sound, wx, wy);
                        else if(style != null && style.hitSound != null) playSound(style.hitSound, wx, wy);
                        hitSounds++;
                    }
                    if(!headless) hitEffect(style).at(wx, wy, event.angle, colorOf(style, false));
                }
                case MobaMatch.FxEvent.death -> {
                    if(style != null && style.deathSound != null) playSound(style.deathSound, wx, wy);
                    if(!headless){
                        Effect explosion = event.splash > 1.6f ? Fx.massiveExplosion : Fx.blastExplosion;
                        explosion.at(wx, wy, event.angle);
                        Fx.shockwave.at(wx, wy);
                    }
                }
                case MobaMatch.FxEvent.heal -> {
                    if(!headless) Fx.heal.at(wx, wy);
                }
                case MobaMatch.FxEvent.beam -> {
                    BeamFx beam = new BeamFx();
                    beam.x = event.x;
                    beam.y = event.y;
                    beam.tx = event.tx;
                    beam.ty = event.ty;
                    beam.unit = event.unit;
                    beam.kind = event.kind;
                    beam.tier = event.tier;
                    beam.expires = Time.millis() + 140;
                    beams.add(beam);
                    if(beams.size() > 128) beams.remove(0);
                }
                default -> { }
            }
        }
        match.fxEvents.clear();
    }

    private static MobaShots.Style styleOf(MobaMatch.FxEvent event){
        if("tower".equals(event.kind)){
            return event.tier >= 3 ? MobaShots.towerTier3
                : event.tier == 2 ? MobaShots.towerTier2 : MobaShots.towerTier1;
        }
        MobaShots.Style style = MobaShots.styleFor(event.unit);
        return style != null ? style : MobaShots.fallback;
    }

    private static final Color fxColor = new Color();

    private static Color colorOf(MobaShots.Style style, boolean front){
        if(style == null) return Color.white;
        return front ? fxColor.set(style.fr, style.fg, style.fb, 1f)
            : fxColor.set(style.r, style.g, style.b, 1f);
    }

    private static Effect hitEffect(MobaShots.Style style){
        if(style == null) return Fx.hitBulletColor;
        return switch(style.hit){
            case blast -> Fx.blastExplosion;
            case massive -> Fx.massiveExplosion;
            case sap -> Fx.sapExplosion;
            case wave -> Fx.flakExplosion;
            case flame -> Fx.hitFlameSmall;
            case melt -> Fx.hitMeltHeal;
            case inst -> Fx.hitLaser;
            default -> Fx.hitBulletColor;
        };
    }

    private static void playSound(String name, float x, float y){
        if(headless || name == null) return;
        Sound sound = soundOf(name);
        if(sound != null) sound.at(x, y, 1f, 1f);
    }

    /** Real sound clip by the name stored in the weapon and shot tables. */
    private static Sound soundOf(String name){
        return switch(name){
            case "shoot" -> Sounds.shoot;
            case "shootMissile" -> Sounds.shootMissile;
            case "shootSalvo" -> Sounds.shootSalvo;
            case "shootSpectre" -> Sounds.shootSpectre;
            case "explosion" -> Sounds.explosion;
            case "explosionTitan" -> Sounds.explosionTitan;
            case "explosionCrawler" -> Sounds.explosionCrawler;
            case "explosionCleroi" -> Sounds.explosionCleroi;
            case "explosionDull" -> Sounds.explosionDull;
            case "explosionArtilleryShock" -> Sounds.explosionArtilleryShock;
            case "explosionArtilleryShockBig" -> Sounds.explosionArtilleryShockBig;
            case "unitExplode1" -> Sounds.unitExplode1;
            case "unitExplode2" -> Sounds.unitExplode2;
            case "unitExplode3" -> Sounds.unitExplode3;
            case "shootStell" -> Sounds.shootStell;
            case "shootLaser" -> Sounds.shootLaser;
            case "shootMerui" -> Sounds.shootMerui;
            case "shootElude" -> Sounds.shootElude;
            case "shootFlame" -> Sounds.shootFlame;
            case "shootPulsar" -> Sounds.shootPulsar;
            case "shootAtrax" -> Sounds.shootAtrax;
            case "shootLocus" -> Sounds.shootLocus;
            case "shootCleroi" -> Sounds.shootCleroi;
            case "shootTank" -> Sounds.shootTank;
            case "shootSap" -> Sounds.shootSap;
            case "shootArtillerySap" -> Sounds.shootArtillerySap;
            case "shootArtillerySapBig" -> Sounds.shootArtillerySapBig;
            case "shootBeamPlasma" -> Sounds.shootBeamPlasma;
            case "beamHeal" -> Sounds.beamHeal;
            case "chargeVela" -> Sounds.chargeVela;
            case "chargeCorvus" -> Sounds.chargeCorvus;
            case "shootScepter" -> Sounds.shootScepter;
            case "shootScepterSecondary" -> Sounds.shootScepterSecondary;
            case "shockBullet" -> Sounds.shockBullet;
            case "shootMalign" -> Sounds.shootMalign;
            case "shootReign" -> Sounds.shootReign;
            case "shootCorvus" -> Sounds.shootCorvus;
            case "shootConquer" -> Sounds.shootConquer;
            case "shootCollaris" -> Sounds.shootCollaris;
            case "shootToxopidShotgun" -> Sounds.shootToxopidShotgun;
            default -> null;
        };
    }

    // ---- structures as blocks ------------------------------------------------------------------
    /**
     * World block of a structure: the lane towers are the real turrets, tier 1 swarmer on the
     * outside, tier 2 salvo and tier 3 spectre next to the core, on all three lanes. The nexus
     * is a solid placeholder under the core the HUD draws (a real core block would respawn a
     * player unit into the match) and the inhibitor stays a team-coloured wall.
     */
    private static orbital.world.Block blockFor(Structure s){
        if(s.isCore) return Blocks.phaseWall;
        if(s.isInhibitor) return Blocks.plastaniumWall;
        return switch(s.tier){
            case 1 -> Blocks.swarmer;
            case 2 -> Blocks.salvo;
            default -> Blocks.spectre;
        };
    }

    /** Barrel direction of a lane tower in degrees: its target while shooting, else down the lane. */
    private static float towerFacing(Structure s){
        if(s.aiming) return Angles.angle(s.aimX - s.x, s.aimY - s.y);
        float[] t = match.map.lane((int)s.lane).tangent(s.p);
        float deg = Angles.angle(t[0], t[1]);
        return s.team == 0 ? deg : deg + 180f;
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
            orbital.world.Block block = blockFor(s);
            //centre the footprint on the rules position: even sizes sit half a tile off the tile
            int tx = Math.round(s.x - (block.size % 2 == 0 ? 1f : 0.5f));
            int ty = Math.round(s.y - (block.size % 2 == 0 ? 1f : 0.5f));
            Tile tile = world.tile(tx, ty);
            if(tile == null || tile.block().isStatic()) continue;
            tile.setBlock(block, teamFor(s.team));
            if(tile.build instanceof BaseTurret.BaseTurretBuild turret) turret.rotation = towerFacing(s);
            structureTiles.put(s.id, tile);
        }
    }

    private static void syncStructures(){
        if(structureTiles.isEmpty()) return;
        for(ObjectMap.Entry<Integer, Tile> en : structureTiles.entries()){
            Structure s = structureById.get(en.key);
            Tile tile = en.value;
            if(s != null && s.alive){
                //the turret blocks carry no ammo, so the barrel only turns where the rules aim it
                if(s.isTower && tile != null && tile.build instanceof BaseTurret.BaseTurretBuild turret){
                    float speed = ((BaseTurret)turret.block).rotateSpeed * syncInterval * 60f;
                    turret.rotation = Angles.moveToward(turret.rotation, towerFacing(s), speed);
                }
                continue;
            }
            if(tile != null && !tile.block().isStatic()) tile.setBlock(Blocks.air);
            en.value = null;
        }
    }

    // ---- combat units as world units -----------------------------------------------------------
    private static UnitType typeOf(Entity e){
        return content.unit(e.unit);
    }

    /**
     * Facing of a unit standing still: its target while shooting, the lane ahead for troops
     * and the map centre for jungle life. Champions keep the last direction they walked in
     * (see {@link Follower}), only the spawn facing points at the enemy core. While the unit moves the
     * hull faces the movement instead ({@link #hullFacing}), like the 2D game: facing the lane
     * or the core while marching, sidestepping into formation or retreating is what made troops
     * walk sideways and the player's champion never turn around.
     */
    private static float facingOf(Entity e){
        //a unit that is shooting faces its target, like the 2D weapons aim
        if(e.aiming) return Angles.angle(e.aimX - e.x, e.aimY - e.y);
        if(e instanceof Minion || e instanceof Reinforcement){
            float[] t = match.map.lane((int)e.lane).tangent(e.p);
            float deg = Angles.angle(t[0], t[1]);
            return e.team == 0 ? deg : deg + 180f;
        }
        if(e instanceof Camp || e instanceof Monster){
            //neutral jungle life looks at the middle of the map
            float mid = MobaMap.size * 0.5f;
            return Angles.angle(mid - e.x, mid - e.y);
        }
        //champions look at the enemy core
        float[] core = MobaMap.corePos(1 - Math.max(0, e.team));
        return Angles.angle(core[0] - e.x, core[1] - e.y);
    }

    /**
     * Hull facing in degrees: the direction the rules are moving the entity while it moves
     * (marching, opening into formation, sidestepping around a blocker, retreating or following
     * the player's joystick), and {@code idleFacing} once it stops.
     */
    public static float hullFacing(boolean moving, float dirX, float dirY, float idleFacing){
        return moving && (dirX != 0f || dirY != 0f) ? Angles.angle(dirX, dirY) : idleFacing;
    }

    private static boolean isBody(Entity e){
        return e instanceof Champion || e instanceof Minion || e instanceof Camp || e instanceof Monster || e instanceof Reinforcement;
    }

    private static void syncBodies(){
        if(match == null) return;
        syncStructures();
        for(int i = 0; i < match.entities.size(); i++){
            Entity e = match.entities.get(i);
            if(!isBody(e)) continue;
            Unit u = bodies.get(e.id);
            if(e.alive){
                if(u == null || u.dead || !u.isAdded()){
                    UnitType type = typeOf(e);
                    if(type == null) continue;
                    u = type.spawn(teamFor(e.team), e.x * MobaMap.tileSize, e.y * MobaMap.tileSize, facingOf(e));
                    u.controller(new Follower(e));
                    bodies.put(e.id, u);
                }
                float ratio = e.maxHp <= 0f ? 0f : Math.max(0.02f, e.hp / e.maxHp);
                u.health = u.maxHealth * ratio;
                u.shield = e.maxHp <= 0f ? 0f
                    : u.maxHealth * (e.shield + e.fieldShield) / e.maxHp;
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

    /** Speed the rules move the entity at, in world units per tick of the 2D game (60 fps). */
    private static float matchSpeed(Entity e){
        float tilesPerSecond = e.effSpeed();
        if(e instanceof Champion c) tilesPerSecond *= 1f + c.speedBuff;
        return tilesPerSecond * MobaMap.tileSize / 60f;
    }

    /**
     * World unit controller of the MOBA bodies: moves the real 2D unit with the game's own
     * movement — acceleration and drag ({@link Unit#movePref}), the unit type's turn rate
     * ({@link Unit#lookAt}), solid-tile sliding and unit collision from the physics pass — towards
     * the position the rules engine gives the entity. The rules decide the target and the facing;
     * the body walks there like any unit of the 2D game.
     */
    public static final class Follower implements UnitController{
        private final Entity entity;
        private Unit unit;
        /** Unit vector of the movement the rules are applying to the entity (tiles). */
        private float dirX = 1f, dirY = 0f;
        /** Last hull direction while walking: a champion standing still keeps facing it. */
        private float lastFacing = Float.NaN;
        private float lastTileX = Float.NaN, lastTileY = Float.NaN;
        private long lastMoveMillis;

        Follower(Entity entity){
            this.entity = entity;
        }

        @Override
        public void unit(Unit unit){
            this.unit = unit;
        }

        @Override
        public Unit unit(){
            return unit;
        }

        @Override
        public void updateUnit(){
            if(unit == null || entity == null || !entity.alive || unit.dead) return;
            float ts = MobaMap.tileSize;
            float ex = entity.x, ey = entity.y;
            if(!Float.isNaN(lastTileX)){
                float mvx = ex - lastTileX, mvy = ey - lastTileY;
                float mlen = (float)Math.hypot(mvx, mvy);
                //ignore micro-nudges: only a real step of the rules sets the hull direction
                if(mlen > 0.01f){
                    dirX = mvx / mlen;
                    dirY = mvy / mlen;
                    lastMoveMillis = Time.millis();
                }
            }
            lastTileX = ex;
            lastTileY = ey;
            //the rules move in 30 Hz steps; a short window keeps the direction across the frames between steps
            boolean moving = Time.timeSinceMillis(lastMoveMillis) < 200;

            float wx = ex * ts, wy = ey * ts;
            float errX = wx - unit.x, errY = wy - unit.y;
            float dist = (float)Math.hypot(errX, errY);
            if(dist > snapDistance){
                //respawn or a jump of the rules: put the body back in place
                unit.set(wx, wy);
                unit.vel.setZero();
                return;
            }
            boolean omni = unit.type.omniMovement;
            //desired velocity in world units per tick: the pace the rules gave the entity
            float speed = matchSpeed(entity);
            if(moving && omni){
                //omni units walk straight to the rules position, never overshooting it, with
                //the hull turned to where they actually walk, as in the 2D game
                float cap = dist / Math.max(Time.delta, 0.001f);
                unit.movePref(Tmp.v1.set(errX, errY).setLength(Math.min(speed, cap)));
                unit.lookAt(hullFacing(true, dirX, dirY, facingOf(entity)));
            }else if(moving){
                //hull units steer where they drive: follow the direction the rules move the
                //entity and only blend towards the position error when it grows, never enough
                //for a lateral error alone to turn the hull sideways
                float w = Math.min(0.5f, Mathf.clamp(dist / (3f * ts), 0f, 1f));
                float nx = dist > 1e-3f ? errX / dist : 0f, ny = dist > 1e-3f ? errY / dist : 0f;
                float sx = dirX * (1f - w) + nx * w, sy = dirY * (1f - w) + ny * w;
                unit.movePref(Tmp.v1.set(sx, sy).setLength(speed));
                //rotateMove turns the hull where it drives, as in the original game
            }else if(dist > followStop){
                //the rules stopped the entity away from the body: close the gap facing it
                float cap = dist / Math.max(Time.delta, 0.001f);
                unit.movePref(Tmp.v1.set(errX, errY).setLength(Math.min(speed, cap)));
                if(omni) unit.lookAt(hullFacing(true, errX, errY, facingOf(entity)));
            }else{
                //standing still: troops and jungle life turn to the facing the rules gave;
                //a champion keeps the last direction it walked in instead of always
                //turning back towards the enemy core, unless it is shooting at a target
                unit.lookAt(entity instanceof Champion && !entity.aiming && !Float.isNaN(lastFacing)
                    ? lastFacing : facingOf(entity));
            }
            if(moving) lastFacing = unit.rotation;
            aimMounts();
        }

        /**
         * Weapon mounts turn to the rules target like the 2D game: rotating mounts track the aim
         * point within their rotation limit, fixed mounts keep their base rotation. The rules
         * engine fires every shot, so the mounts never shoot on their own.
         */
        private void aimMounts(){
            if(unit.mounts == null) return;
            float ts = MobaMap.tileSize;
            float aimX = entity.aiming ? entity.aimX * ts
                : unit.x + (float)Math.cos(Math.toRadians(unit.rotation)) * 80f;
            float aimY = entity.aiming ? entity.aimY * ts
                : unit.y + (float)Math.sin(Math.toRadians(unit.rotation)) * 80f;
            for(WeaponMount mount : unit.mounts){
                mount.shoot = false;
                mount.aimX = aimX;
                mount.aimY = aimY;
                if(mount.weapon.rotate){
                    float facingRad = (float)Math.toRadians(unit.rotation);
                    float cos = (float)Math.cos(facingRad), sin = (float)Math.sin(facingRad);
                    float mountX = unit.x + mount.weapon.x * sin + mount.weapon.y * cos;
                    float mountY = unit.y - mount.weapon.x * cos + mount.weapon.y * sin;
                    float desired = Angles.angle(aimX - mountX, aimY - mountY) - unit.rotation;
                    desired = ((desired + 540f) % 360f) - 180f;
                    float limit = mount.weapon.rotationLimit / 2f;
                    if(limit < 180f) desired = Math.max(-limit, Math.min(limit, desired));
                    mount.rotation = Angles.moveToward(mount.rotation, desired,
                        mount.weapon.rotateSpeed * Time.delta);
                    mount.rotate = true;
                }else{
                    mount.rotation = mount.weapon.baseRotation;
                }
            }
        }
    }
}

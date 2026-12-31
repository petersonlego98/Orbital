package orbital.game.space;

import arc.func.*;
import arc.graphics.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;

/**
 * Simulation of the 3D battlefield behind the portal: the player's Oct, its five automatic
 * turrets and the enemy waves, in free 3D space. Holds no graphics state, so it runs in tests.
 * Distances are in arena units (the Oct is {@link Kind#oct}.size long) and time in seconds.
 */
public class SpaceBattle{
    /** The playable battlefield now spans the whole celestial field, with every body inside it. */
    public static final float arenaRadius = 1400f, ceiling = 360f, portalZ = 52f, portalRadius = 6f;
    public static final float artifactRadius = 5f, artifactRange = 12f, artifactHeal = 30f;
    public static final int bossInterval = 6;
    /** Ice moonlet that refills the propellant burnt by boosting. */
    public static final float iceX = -40f, iceZ = 12f, iceRadius = 6f, iceRange = 14f;
    public static final float maxFuel = 100f;
    /** Solar storms: every period ends with a blind phase, announced by a short warning. */
    public static final float stormPeriod = 34f, stormLength = 8f, stormWarning = 4f, stormRange = 0.5f;

    private static final Color enemyColor = Color.valueOf("ff5a4a"), droneColor = Color.valueOf("ffb27f"), shieldColor = Color.valueOf("84f491");
    private static final float waveDelay = 4f, playerSpeed = 18f, playerAccel = 30f;
    private static final float shieldDelay = 4f, shieldRegen = 45f;
    private static final float boostScale = 1.9f, boostCost = 28f, fuelRegen = 2.5f, iceRegen = 40f;
    private static final int rockCount = 32;
    private static final float beltRadius = 300f;

    public enum State{fighting, won, lost}

    public enum Kind{
        oct(11f, 1000f), drone(4.2f, 130f), brood(12f, 1600f);

        /** Length of the hull and its hit points. */
        public final float size, health;

        Kind(float size, float health){
            this.size = size;
            this.health = health;
        }

        public float radius(){
            return size * 0.42f;
        }
    }

    /** The turrets mounted on the Oct. Damage and range are tuned for the arena, not for the 2D game. */
    public enum Gun{
        malign(0.447f, 0.24f, 9f, 38f, 55f, "d370d3"),
        foreshadow(0.345f, 3.3f, 150f, 60f, 0f, "f3e979"),
        disperse(0.335f, 0.2f, 7f, 30f, 60f, "a6cdec"),
        swarmer(0.156f, 0.9f, 24f, 40f, 26f, "ffb27f"),
        segment(0.156f, 0.35f, 0f, 18f, 0f, "ff8e60");

        /** Length relative to the Oct's hull, as in the sprites. */
        public final float size;
        public final float reload, damage, range, speed;
        public final Color color;

        Gun(float size, float reload, float damage, float range, float speed, String color){
            this.size = size;
            this.reload = reload;
            this.damage = damage;
            this.range = range;
            this.speed = speed;
            this.color = Color.valueOf(color);
        }
    }

    public static class Turret{
        public final Gun gun;
        /** Position on the hull, relative to its length; forward is -Z. */
        public final float x, z;
        /** Absolute heading in degrees. */
        public float yaw;
        float cooldown;

        Turret(Gun gun, float slotX, float slotY){
            this.gun = gun;
            //TurretLoadouts offsets are world units (4 px each) from the sprite centre; the model is
            //centred on the visible hull instead: 358 px long and 4 px above that centre
            x = slotX * 4f / 358f;
            z = -(slotY * 4f + 4f) / 358f;
        }
    }

    private int nextEnemyId;
    public static class Ship{
        public int enemyId;
        public final Kind kind;
        /** Visual variant only. Both fighters use the same drone physics. */
        public boolean zenith;
        public Arachnus arachnus;

        public float size(){
            return arachnus == null ? kind.size : arachnus.size;
        }

        public float radius(){
            return size() * 0.42f;
        }

        public float maxHealth(){
            return arachnus == null ? kind.health : arachnus.hull;
        }
        public final Vec3 pos = new Vec3(), vel = new Vec3();
        public float health, yaw, roll;
        /** 1 right after a hit, fading to 0. */
        public float flash;
        /** Seconds since it arrived in the arena. */
        public float age;
        float cooldown, missileCooldown, phase;

        Ship(Kind kind){
            this.kind = kind;
            health = kind.health;
        }

        public boolean dead(){
            return health <= 0f;
        }
    }

    public static class Shot{
        public final Vec3 pos = new Vec3(), vel = new Vec3();
        public final Color color = new Color();
        public float damage, life, size;
        public boolean enemy, missile;
        @Nullable RemoteOct shooter;
        /** Set by the renderer once its muzzle flash was drawn. */
        public boolean shown;
        @Nullable Ship target;
        int leg = -1;
    }

    /** Something to draw for a moment: a beam when {@link #beam} is set, otherwise an explosion. */
    public static class Effect{
        public final Vec3 from = new Vec3(), to = new Vec3();
        public final Color color = new Color();
        public boolean beam;
        /** Set by the renderer once its particles were released. */
        public boolean shown;
        public float size, time, life;

        public float fin(){
            return Mathf.clamp(time / life);
        }
    }

    /** Asteroid: solid for ships and shots of both sides, so it works as cover. */
    public static class Rock{
        public final Vec3 pos = new Vec3(), axis = new Vec3();
        public float radius, spin;
    }

    /** Another player's Oct in a multiplayer battle, rendered with its own dominant colour. */
    public static class RemoteOct extends Ship{
        public RemoteOct(){ super(Kind.oct); }
        public long playerId;
        public final Vec3 sight = new Vec3();
        public boolean firing;
        public int focusLeg = -1, hits;
        @Nullable Ship focus;
        public float shield = maxShield, fuel = maxFuel, sinceHit;
        public final Seq<Turret> turrets = loadout();
        public final Vec3 input = new Vec3();
        public boolean boost;
        public int color = 0x84f491;
        public boolean dead;
    }

    /** Solid celestial body of the expanded battlefield, filled in by the renderer's layout. */
    public static class Body{
        public final Vec3 pos = new Vec3();
        public float radius;
    }

    public enum Cue{
        shootMalign, shootForeshadow, shootDisperse, shootSwarmer, shootSegment, enemyShoot, enemyMissile, impact, rockHit,
        hit, hullHit, shieldDown, shieldUp, arrive, kill, bossKill, wave, bossWave, storm, won, lost
    }

    public final Ship player = new Ship(Kind.oct);
    public final Seq<Turret> turrets = loadout();
    private static Seq<Turret> loadout(){
        return Seq.with(
        //the hull's real dorsal slots, see TurretLoadouts
        new Turret(Gun.malign, -29.5f, -10f), new Turret(Gun.foreshadow, 26.25f, 0f),
        new Turret(Gun.disperse, 0f, 33.5f), new Turret(Gun.swarmer, -14.73f, 14.73f),
        new Turret(Gun.segment, 23.92f, -23.92f)
        );
    }
    public final Seq<Ship> enemies = new Seq<>();
    public final Seq<Shot> shots = new Seq<>();
    public final Seq<Rock> rocks = new Seq<>();
    public final Seq<Body> bodies = new Seq<>();
    public final Seq<RemoteOct> remoteOcts = new Seq<>();
    public final Seq<Effect> effects = new Seq<>();
    /** Dominant colour of the local Oct in multiplayer; -1 keeps the offline default look. */
    public int localColor = -1;
    public static final float maxShield = 400f;

    public State state = State.fighting;
    public int wave, kills, wavesCleared;
    public float shield = maxShield, fuel = maxFuel, time;
    /** Where the last shot struck the Oct, and how long ago. */
    public final Vec3 lastHit = new Vec3();
    public float sinceHit = 99f;
    /** Whether the player is asking for more thrust. */
    public boolean boost;
    /** Desired movement in world axes; each component within [-1, 1]. */
    public final Vec3 input = new Vec3();
    /** Enemy every gun prefers while it is in range. */
    public @Nullable Ship focus;
    /** World point on the sight ray, active only while the local trigger is held. */
    public final Vec3 sight = new Vec3();
    public boolean firing;
    /** Seconds remaining on the local hit confirmation. */
    static final float hitDuration = 0.22f;
    public float hitTime;
    public int focusLeg = -1;
    /** Receives sound cues and where they happened. */
    public Cons2<Cue, Vec3> cues = (cue, pos) -> {};

    private final Rand rand;
    private final Vec3 tmp = new Vec3(), tmp2 = new Vec3(), aim = new Vec3();
    private float waveTimer = 2f;

    void syncCountdown(float seconds){
        if(Float.isFinite(seconds) && seconds >= 0f) waveTimer = Math.min(seconds, waveDelay);
    }

    public SpaceBattle(long seed){
        rand = new Rand(seed);
        player.pos.set(0f, 0f, portalZ - 32f);
        createBelt();
    }

    /** Scatters the asteroid belt between the artifact and the border, clear of everything that matters. */
    private void createBelt(){
        for(int attempt = 0; attempt < 1200 && rocks.size < rockCount; attempt++){
            int index = rocks.size;
            Rock rock = new Rock();
            float angle = rand.random(360f), dst = rand.random(24f, index < 16 ? 80f : beltRadius);
            rock.radius = rand.random(2.2f, index < 16 ? 5f : 8f);
            rock.pos.set(Mathf.cosDeg(angle) * dst, rand.random(-7f, 7f), Mathf.sinDeg(angle) * dst);
            rock.axis.set(rand.range(1f), 1f, rand.range(1f)).nor();
            rock.spin = rand.range(12f);
            float space = rock.radius + player.kind.size;
            if(rock.pos.dst(player.pos) < space + 4f || rock.pos.dst(0f, 0f, portalZ) < space + portalRadius
                || rock.pos.dst(iceX, 0f, iceZ) < space + iceRadius || rocks.contains(r -> r.pos.dst(rock.pos) < r.radius + space)) continue;
            rocks.add(rock);
        }
    }

    /** @return whether a solar storm is blinding every sensor, the enemy's included. */
    public boolean storm(){
        return time % stormPeriod > stormPeriod - stormLength;
    }

    /** Seconds until the next storm while it is being announced, otherwise 0. */
    public float stormCountdown(){
        float left = stormPeriod - stormLength - time % stormPeriod;
        return left > 0f && left < stormWarning ? left : 0f;
    }

    public boolean nearIce(){
        return player.pos.dst(iceX, 0f, iceZ) < iceRange;
    }

    public boolean boosting(){
        return boost && fuel > 0f && input.len2() > 0.01f;
    }

    private float sensors(){
        return storm() ? stormRange : 1f;
    }

    /** @return whether an asteroid or the ice moonlet stands between two points. */
    public boolean blocked(Vec3 from, Vec3 to){
        for(Rock rock : rocks){
            if(crosses(from, to, rock.pos.x, rock.pos.y, rock.pos.z, rock.radius)) return true;
        }
        return crosses(from, to, iceX, 0f, iceZ, iceRadius);
    }

    /** @return whether the segment between two points passes through a sphere. */
    public static boolean crosses(Vec3 from, Vec3 to, float x, float y, float z, float radius){
        float dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        float len2 = dx * dx + dy * dy + dz * dz;
        float along = len2 < 0.0001f ? 0f : Mathf.clamp(((x - from.x) * dx + (y - from.y) * dy + (z - from.z) * dz) / len2);
        return Vec3.dst2(from.x + dx * along, from.y + dy * along, from.z + dz * along, x, y, z) < radius * radius;
    }

    /** @return whether the Oct is flying through the portal ring, which leaves the battlefield. */
    public boolean atPortal(){
        return player.pos.dst(0f, 0f, portalZ) < portalRadius;
    }

    public boolean nearArtifact(){
        return player.pos.len() < artifactRange;
    }

    /** Seconds until the next wave, or 0 while enemies are alive. */
    public float waveCountdown(){
        return state == State.fighting && enemies.isEmpty() ? Math.max(waveTimer, 0f) : 0f;
    }

    public void update(float delta){
        //long frames are split so fast shots cannot skip over a hull
        delta = Math.min(delta, 0.25f);
        while(delta > 0.0001f){
            float step = Math.min(delta, 1f / 60f);
            step(step);
            delta -= step;
        }
    }

    private void step(float delta){
        boolean calm = !storm();
        hitTime = Math.max(0f, hitTime - delta);
        time += delta;
        if(calm && storm() && state == State.fighting) cues.get(Cue.storm, player.pos);
        if(state != State.lost){
            if(!player.dead()) updatePlayer(delta);
            for(RemoteOct oct : remoteOcts){
                if(!oct.dead()) moveRemoteOct(oct, delta);
            }
        }
        if(state == State.fighting) updateWaves(delta);
        for(Ship enemy : enemies) updateEnemy(enemy, delta);
        updateShots(delta);

        enemies.removeAll(e -> {
            if(!e.dead()) return false;
            kills++;
            boolean boss = e.kind == Kind.brood;
            explode(e.pos, e.size() * 1.6f, boss ? enemyColor : droneColor);
            cues.get(boss ? Cue.bossKill : Cue.kill, e.pos);
            if(focus == e) focus = null;
            return true;
        });

        for(Effect effect : effects) effect.time += delta;
        effects.removeAll(e -> e.time >= e.life);

        if(state == State.fighting && player.dead() && !remoteOcts.contains(o -> !o.dead())){
            state = State.lost;
            explode(player.pos, player.kind.size * 2.4f, shieldColor);
            cues.get(Cue.lost, player.pos);
        }
    }

    private void updateWaves(float delta){
        if(enemies.any()) return;
        if(wave > wavesCleared) wavesCleared = wave;
        waveTimer -= delta;
        if(waveTimer > 0f) return;

        wave++;
        waveTimer = waveDelay;
        int stage = wave % bossInterval;
        int drones = stage == 0 ? 0 : 2 + stage * 2;
        int bosses = stage == 0 ? 1 + Arachnus.copies(wave) : stage == 5 ? 2 : stage == 3 ? 1 : 0;
        //waves arrive from beyond the player wherever the battle happens in the universe
        for(int i = 0; i < drones + bosses; i++){
            Ship ship = new Ship(i < bosses ? Kind.brood : Kind.drone);
            ship.zenith = i >= bosses && (i - bosses) % 2 == 1;
            float angle = rand.random(360f), dst = rand.random(55f, 90f);
            if(stage == 0){
                ship.arachnus = new Arachnus(Arachnus.multiplier(wave, i), i);
                ship.health = ship.maxHealth();
                angle = wave * 17f + i * 360f / bosses;
                dst = 55f + ship.radius();
            }
            float x = player.pos.x + Mathf.cosDeg(angle) * dst, z = player.pos.z + Mathf.sinDeg(angle) * dst;
            float flat = Mathf.len(x, z);
            if(flat > arenaRadius - 3f){
                x *= (arenaRadius - 3f) / flat;
                z *= (arenaRadius - 3f) / flat;
            }
            ship.pos.set(x, Mathf.clamp(player.pos.y + rand.random(-7f, 7f), -ceiling, ceiling), z);
            ship.phase = rand.random(360f);
            ship.cooldown = rand.random(1f, 2.5f);
            ship.missileCooldown = 4f;
            ship.yaw = 180f;
            if(ship.arachnus != null) ship.arachnus.pose(ship);
            ship.enemyId = ++nextEnemyId;
            enemies.add(ship);
            cues.get(Cue.arrive, ship.pos);
        }
        cues.get(bosses > 0 ? Cue.bossWave : Cue.wave, player.pos);
    }

    private void updatePlayer(float delta){
        boolean boosting = boosting();
        fuel = Mathf.clamp(fuel + ((nearIce() ? iceRegen : fuelRegen) - (boosting ? boostCost : 0f)) * delta, 0f, maxFuel);
        tmp.set(input).limit(1f).scl(boosting ? playerSpeed * boostScale : playerSpeed);
        approach(player.vel, tmp, playerAccel * (boosting ? 2f : 1f) * delta);
        player.pos.add(player.vel, delta);

        player.pos.y = Mathf.clamp(player.pos.y, -ceiling, ceiling);
        float flat = Mathf.len(player.pos.x, player.pos.z);
        if(flat > arenaRadius){
            player.pos.x *= arenaRadius / flat;
            player.pos.z *= arenaRadius / flat;
        }
        avoidTerrain(player);

        turnTowards(player, player.vel, 110f, delta);
        player.flash = Math.max(0f, player.flash - delta * 5f);

        sinceHit += delta;
        if(sinceHit > shieldDelay && shield < maxShield){
            shield = Math.min(maxShield, shield + shieldRegen * delta);
            if(shield >= maxShield) cues.get(Cue.shieldUp, player.pos);
        }
        if(nearArtifact()) player.health = Math.min(player.kind.health, player.health + artifactHeal * delta);

        for(Turret turret : turrets) updateTurret(player, turret, delta);
    }

    /** World position of a turret's muzzle. */
    public Vec3 turretPos(Turret turret, Vec3 out){
        return turretPos(player, turret, out);
    }

    private Vec3 turretPos(Ship player, Turret turret, Vec3 out){
        float size = player.kind.size;
        out.set(turret.x * size, size * 0.2f, turret.z * size);
        return turn(out, player.yaw).add(player.pos);
    }

    private void updateTurret(Ship player, Turret turret, float delta){
        Gun gun = turret.gun;
        turret.cooldown -= delta;
        Vec3 from = turretPos(player, turret, tmp);

        if(gun == Gun.segment){
            Shot closest = null;
            float best = gun.range * sensors();
            for(Shot shot : shots){
                float dst = shot.pos.dst(from);
                if(shot.enemy && dst < best){
                    best = dst;
                    closest = shot;
                }
            }
            if(closest == null) return;
            turret.yaw = heading(closest.pos.x - from.x, closest.pos.z - from.z);
            if(turret.cooldown > 0f) return;
            turret.cooldown = gun.reload;
            beam(from, closest.pos, gun.color, 0.12f, 0.12f);
            explode(closest.pos, 1.2f, gun.color);
            cues.get(Cue.shootSegment, from);
            shots.remove(closest);
            return;
        }

        RemoteOct remote = player instanceof RemoteOct oct ? oct : null;
        boolean manual = remote == null ? firing : remote.firing;
        Ship focus = remote == null ? this.focus : remote.focus;
        Vec3 sight = remote == null ? this.sight : remote.sight;
        Ship target = manual ? focus : target(from, gun, remote);
        if(manual && target != null && (target.dead() || distanceTo(target, from, remote) > gun.range * sensors())) target = null;
        int leg = -1;
        Vec3 destination = sight;
        if(target == null){
            if(!manual){
                turret.yaw = Angles.moveToward(turret.yaw, player.yaw, 120f * delta);
                return;
            }
            aim.set(sight).sub(from).limit(gun.range * sensors()).add(from);
            destination = aim;
        }else{
            leg = targetLeg(target, from, remote);
            destination = leg < 0 ? target.pos : target.arachnus.legs[leg].foot;
            aim.set(destination);
            if(gun.speed > 0f) aim.add(target.vel, from.dst(destination) / gun.speed);
        }
        float wanted = heading(aim.x - from.x, aim.z - from.z);
        turret.yaw = Angles.moveToward(turret.yaw, wanted, 260f * delta);
        if(turret.cooldown > 0f || Angles.angleDist(turret.yaw, wanted) > 12f) return;
        turret.cooldown = gun.reload;

        switch(gun){
            case foreshadow -> {
                beam(from, destination, gun.color, 0.45f, 0.4f);
                explode(destination, 3.5f, gun.color);
                if(target != null) damage(target, leg, gun.damage, remote);
                cues.get(Cue.shootForeshadow, from);
            }
            case swarmer -> {
                Shot shot = shoot(from, aim, gun.speed, gun.damage, gun.color, 0.55f, gun.range * 1.5f);
                shot.missile = true;
                shot.shooter = remote;
                shot.target = target;
                shot.leg = leg;
                cues.get(Cue.shootSwarmer, from);
            }
            case disperse -> {
                aim.add(rand.range(1.2f), rand.range(1.2f), rand.range(1.2f));
                shoot(from, aim, gun.speed, gun.damage, gun.color, 0.3f, gun.range * 1.2f).shooter = remote;
                cues.get(Cue.shootDisperse, from);
            }
            default -> {
                shoot(from, aim, gun.speed, gun.damage, gun.color, 0.45f, gun.range * 1.2f).shooter = remote;
                cues.get(Cue.shootMalign, from);
            }
        }
    }

    private int targetLeg(Ship ship, Vec3 from, RemoteOct remote){
        Ship focus = remote == null ? this.focus : remote.focus;
        int focusLeg = remote == null ? this.focusLeg : remote.focusLeg;
        if(ship.arachnus == null) return -1;
        if(ship == focus){
            if(focusLeg < 0) return -1;
            if(ship.arachnus.legs[focusLeg].alive()) return focusLeg;
        }
        int leg = ship.arachnus.nearest(from);
        if(leg < 0) return -1;
        Vec3 foot = ship.arachnus.legs[leg].foot;
        if(from.dst(foot) > 38f || blocked(from, foot)) return -1;
        return leg;
    }

    private float distanceTo(Ship ship, Vec3 from, RemoteOct remote){
        int leg = targetLeg(ship, from, remote);
        Vec3 destination = leg >= 0 ? ship.arachnus.legs[leg].foot : ship.pos;
        if(blocked(from, destination)) return Float.MAX_VALUE;
        return from.dst(destination) - (leg < 0 && ship.arachnus != null ? ship.radius() : 0f);
    }

    /** The focused enemy if in range; otherwise the toughest one for the railgun and the nearest for the rest. */
    private @Nullable Ship target(Vec3 from, Gun gun, RemoteOct remote){
        Ship focus = remote == null ? this.focus : remote.focus;
        float range = gun.range * sensors();
        if(focus != null && !focus.dead() && distanceTo(focus, from, remote) < range) return focus;
        Ship result = null;
        float best = Float.MAX_VALUE;
        for(Ship enemy : enemies){
            float dst = distanceTo(enemy, from, remote);
            if(enemy.dead() || dst > range) continue;
            float score = gun == Gun.foreshadow ? -enemy.health : dst;
            if(score < best){
                best = score;
                result = enemy;
            }
        }
        return result;
    }

    private void updateEnemy(Ship ship, float delta){
        Ship player = this.player;
        for(RemoteOct oct : remoteOcts){
            if(!oct.dead() && (player.dead() || oct.pos.dst2(ship.pos) < player.pos.dst2(ship.pos))) player = oct;
        }
        boolean boss = ship.kind == Kind.brood;
        ship.flash = Math.max(0f, ship.flash - delta * 5f);
        ship.age += delta;
        ship.phase += delta * (boss ? 10f : 26f);

        //circle the player at firing distance, each ship on its own arc and altitude
        float keep = ship.arachnus != null ? ship.radius() + 14f : boss ? 26f : 17f;
        tmp.set(player.pos).add(Mathf.sinDeg(ship.phase) * keep, Mathf.sinDeg(ship.phase * 1.7f) * (boss ? 4f : 8f), Mathf.cosDeg(ship.phase) * keep);
        tmp.y = Mathf.clamp(tmp.y, -ceiling, ceiling);
        tmp.sub(ship.pos);
        for(Ship other : enemies){
            float space = ship.radius() + other.radius() + 2f;
            if(other != ship && other.pos.dst(ship.pos) < space) tmp.add(tmp2.set(ship.pos).sub(other.pos).scl(3f));
        }
        tmp.limit(boss ? 9f : 15f);
        approach(ship.vel, tmp, (boss ? 9f : 24f) * delta);
        ship.pos.add(ship.vel, delta);
        avoidTerrain(ship);

        tmp.set(player.pos).sub(ship.pos);
        float dst = tmp.len();
        turnTowards(ship, tmp, boss ? 60f : 160f, delta);

        if(state != State.fighting) return;
        if(ship.arachnus != null){
            ship.roll = 0f;
            ship.arachnus.pose(ship);
            ArachnusWeapons.update(this, ship, player, delta);
            return;
        }
        //storms and cover protect the player exactly as they protect the enemy
        float sensors = sensors();
        boolean sees = !blocked(ship.pos, player.pos);
        ship.cooldown -= delta;
        ship.missileCooldown -= delta;
        if(sees && ship.cooldown <= 0f && dst < (boss ? 42f : 30f) * sensors){
            ship.cooldown = boss ? 1.6f : 1.5f;
            float speed = boss ? 30f : 26f;
            for(int i = boss ? -1 : 0; i <= (boss ? 1 : 0); i++){
                aim.set(player.pos).add(player.vel, dst / speed * 0.35f).sub(ship.pos).rotate(Vec3.Y, i * 9f).add(ship.pos);
                shoot(ship.pos, aim, speed, boss ? 22f : 14f, enemyColor, boss ? 0.7f : 0.45f, 60f).enemy = true;
            }
            cues.get(Cue.enemyShoot, ship.pos);
        }
        if(boss && sees && ship.missileCooldown <= 0f && dst < 55f * sensors){
            ship.missileCooldown = 5f;
            Shot shot = shoot(ship.pos, player.pos, 14f, 60f, enemyColor, 0.9f, 80f);
            shot.enemy = shot.missile = true;
            shot.target = player;
            cues.get(Cue.enemyMissile, ship.pos);
        }
    }

    private void updateShots(float delta){
        for(Shot shot : shots){
            shot.life -= delta;
            if(shot.missile && shot.target != null && !shot.target.dead()){
                float speed = shot.vel.len();
                Vec3 destination = shot.target.pos;
                if(shot.leg >= 0 && shot.target.arachnus.legs[shot.leg].alive()) destination = shot.target.arachnus.legs[shot.leg].foot;
                tmp.set(destination).sub(shot.pos).setLength(speed);
                approach(shot.vel, tmp, speed * 2.2f * delta);
                shot.vel.setLength(speed);
            }
            tmp.set(shot.pos);
            shot.pos.add(shot.vel, delta);

            if(blocked(tmp, shot.pos)){
                explode(shot.pos, shot.missile ? 2.4f : 0.9f, shot.color);
                cues.get(Cue.rockHit, shot.pos);
                shot.life = 0f;
                continue;
            }

            if(shot.enemy){
                if(state != State.fighting) continue;
                if(!player.dead() && shot.pos.dst(player.pos) < player.kind.radius()){
                    hitPlayer(shot);
                }else for(RemoteOct oct : remoteOcts){
                    if(oct.dead() || shot.pos.dst(oct.pos) >= oct.kind.radius()) continue;
                    float absorbed = Math.min(oct.shield, shot.damage);
                    oct.shield -= absorbed;
                    oct.health -= shot.damage - absorbed;
                    oct.sinceHit = shot.life = 0f;
                    oct.dead = oct.dead();
                    explode(shot.pos, oct.dead ? oct.kind.size * 2.4f : 1.8f, absorbed > 0f ? shieldColor : shot.color);
                    break;
                }
            }else{
                for(Ship enemy : enemies){
                    int leg = enemy.arachnus == null ? -1 : enemy.arachnus.hit(shot.pos, shot.size);
                    if(!enemy.dead() && (leg >= 0 || shot.pos.dst(enemy.pos) < enemy.radius() + shot.size)){
                        damage(enemy, leg, shot.damage, shot.shooter);
                        explode(shot.pos, shot.missile ? 2.6f : 1.1f, shot.color);
                        cues.get(Cue.impact, shot.pos);
                        shot.life = 0f;
                        break;
                    }
                }
            }
        }
        shots.removeAll(s -> s.life <= 0f);
    }

    private void hitPlayer(Shot shot){
        shot.life = 0f;
        sinceHit = 0f;
        float blocked = Math.min(shield, shot.damage);
        shield -= blocked;
        player.health -= shot.damage - blocked;
        player.flash = 1f;
        explode(shot.pos, 1.8f, blocked > 0f ? shieldColor : shot.color);
        lastHit.set(shot.pos);
        cues.get(blocked > 0f ? Cue.hit : Cue.hullHit, shot.pos);
        if(blocked > 0f && shield <= 0f) cues.get(Cue.shieldDown, shot.pos);
    }

    void strike(Ship target, float amount, Vec3 from){
        if(target instanceof RemoteOct remote){
            float absorbed = Math.min(remote.shield, amount);
            remote.shield -= absorbed;
            remote.health -= amount - absorbed;
            remote.sinceHit = 0;
            remote.dead = remote.dead();
        }else{
            float absorbed = Math.min(shield, amount);
            shield -= absorbed;
            sinceHit = 0;
            player.health -= amount - absorbed;
            lastHit.set(from);
        }
        target.flash = 1f;
    }

    void damage(Ship ship, int index, float amount){
        damage(ship, index, amount, null);
    }

    private void confirmHit(RemoteOct shooter){
        if(shooter == null) hitTime = hitDuration;
        else shooter.hits++;
    }

    private void damage(Ship ship, int index, float amount, RemoteOct shooter){
        if(index >= 0){
            Arachnus.Leg leg = ship.arachnus.legs[index];
            if(!leg.alive()) return;
            confirmHit(shooter);
            leg.health = Math.max(0, leg.health - amount);
            if(!leg.alive()){
                explode(leg.foot, ship.size() * 0.2f, enemyColor);
                cues.get(Cue.kill, leg.foot);
                if(ship == focus && focusLeg == index) focusLeg = -1;
            }
            return;
        }
        confirmHit(shooter);
        ship.health -= amount;
        ship.flash = 1f;
    }

    Shot shoot(Vec3 from, Vec3 to, float speed, float damage, Color color, float size, float range){
        Shot shot = new Shot();
        shot.pos.set(from);
        shot.vel.set(to).sub(from).setLength(speed);
        shot.damage = damage;
        shot.color.set(color);
        shot.size = size;
        shot.life = range / speed;
        shots.add(shot);
        return shot;
    }

    void beam(Vec3 from, Vec3 to, Color color, float size, float life){
        Effect effect = effect(from, color, size, life);
        effect.to.set(to);
        effect.beam = true;
    }

    private void explode(Vec3 pos, float size, Color color){
        effect(pos, color, size, 0.25f + size * 0.04f);
    }

    private Effect effect(Vec3 pos, Color color, float size, float life){
        Effect effect = new Effect();
        effect.from.set(pos);
        effect.color.set(color);
        effect.size = size;
        effect.life = life;
        effects.add(effect);
        return effect;
    }

    /** Turns a vector by a heading. Vec3.rotate goes the other way round from Mat3D.rotate, which draws the models. */
    public static Vec3 turn(Vec3 vector, float yaw){
        return vector.rotate(Vec3.Y, -yaw);
    }

    /** Heading in degrees whose forward vector is (dx, dz); 0 looks at -Z. */
    public static float heading(float dx, float dz){
        return Mathf.atan2(-dz, -dx) * Mathf.radDeg;
    }

    private static void turnTowards(Ship ship, Vec3 dir, float speed, float delta){
        float before = ship.yaw;
        if(Mathf.len(dir.x, dir.z) > 0.5f){
            ship.yaw = Angles.moveToward(ship.yaw, heading(dir.x, dir.z), speed * delta);
        }
        //bank into the turn
        float turned = Mathf.mod(ship.yaw - before + 180f, 360f) - 180f;
        ship.roll = Mathf.lerp(ship.roll, Mathf.clamp(turned / (speed * delta), -1f, 1f) * 16f, Math.min(1f, delta * 4f));
    }

    private void avoidTerrain(Ship ship){
        pushOut(ship, 0f, 0f, 0f, artifactRadius);
        pushOut(ship, iceX, 0f, iceZ, iceRadius);
        for(Rock rock : rocks) pushOut(ship, rock.pos.x, rock.pos.y, rock.pos.z, rock.radius);
        for(Body body : bodies) pushOut(ship, body.pos.x, body.pos.y, body.pos.z, body.radius);
    }

    private void pushOut(Ship ship, float x, float y, float z, float radius){
        pushOutPos(ship.pos, ship.radius(), x, y, z, radius);
    }

    private void pushOutPos(Vec3 pos, float bodyRadius, float x, float y, float z, float radius){
        radius += bodyRadius;
        tmp2.set(pos).sub(x, y, z);
        float len = tmp2.len();
        if(len >= radius) return;
        if(len < 0.01f) tmp2.set(0f, 0f, 1f);
        pos.set(x, y, z).add(tmp2.setLength(radius));
    }

    /** Applies a remote player's input on the authoritative host without touching the offline player path. */
    private void moveRemoteOct(RemoteOct oct, float delta){
        boolean speeding = oct.boost && oct.fuel > 0f && oct.input.len2() > 0.01f;
        float regen = oct.pos.dst(iceX, 0f, iceZ) < iceRange ? iceRegen : fuelRegen;
        oct.fuel = Mathf.clamp(oct.fuel + (regen - (speeding ? boostCost : 0f)) * delta, 0f, maxFuel);
        tmp.set(oct.input).limit(1f).scl(speeding ? playerSpeed * boostScale : playerSpeed);
        approach(oct.vel, tmp, playerAccel * (speeding ? 2f : 1f) * delta);
        oct.pos.add(oct.vel, delta);
        oct.pos.y = Mathf.clamp(oct.pos.y, -ceiling, ceiling);
        float flat = Mathf.len(oct.pos.x, oct.pos.z);
        if(flat > arenaRadius){
            oct.pos.x *= arenaRadius / flat;
            oct.pos.z *= arenaRadius / flat;
        }
        avoidTerrain(oct);
        turnTowards(oct, oct.vel, 110f, delta);
        oct.sinceHit += delta;
        if(oct.sinceHit > shieldDelay) oct.shield = Math.min(maxShield, oct.shield + shieldRegen * delta);
        if(oct.pos.len() < artifactRange) oct.health = Math.min(oct.kind.health, oct.health + artifactHeal * delta);
        for(Turret turret : oct.turrets) updateTurret(oct, turret, delta);
    }

    private static void approach(Vec3 value, Vec3 target, float amount){
        float dst = value.dst(target);
        if(dst <= amount) value.set(target);
        else value.lerp(target, amount / dst);
    }
}

package orbital.game.moba;

import java.util.HashMap;
import java.util.Map;

/**
 * Real 2D stat sheet of every MOBA shooter, copied from the game definitions in
 * {@code UnitTypes.java} and {@code Blocks.java} the same way {@link MobaRanges} copies range and
 * {@link MobaShots} copies the shot look: health, armor, hit size and every weapon of the unit
 * (main, secondary mounts, point defense, repair and sap beams), with reload, burst, inaccuracy
 * and the full bullet (damage, splash, pierce, fragmentation, status, homing, knockback, drag,
 * heal and sap). Towers use the reference ammunition of the audit (blast compound on the swarmer,
 * thorium on the salvo and the spectre) with infinite ammo, which is a mode design choice.
 *
 * <p>Values are stored in MOBA units: tiles for distance (the MOBA tile is the 2D tile of 8 world
 * units), seconds for time (60 ticks = 1 second) and tiles per second for speed. The raw game
 * values are kept in the comments. Kept pure Java so headless tests stay independent of graphics,
 * like {@link MobaShots}.</p>
 */
public final class MobaStats{
    private MobaStats(){
    }

    /** Status effects the roster can apply, with the real per-second damage and multipliers. */
    public enum Status{
        none(0f, 1f, 1f),
        burning(0.167f * 60f, 1f, 1f),
        melting(0.3f * 60f, 0.8f, 0.8f),
        sapped(0f, 0.7f, 0.8f),
        slow(0f, 0.4f, 1f),
        unmoving(0f, 0f, 1f),
        shocked(0f, 1f, 1f),
        blasted(0f, 1f, 1f);

        public final float dps, speedMult, healthMult;

        Status(float dps, float speedMult, float healthMult){
            this.dps = dps;
            this.speedMult = speedMult;
            this.healthMult = healthMult;
        }
    }

    /** How a weapon delivers its bullet. */
    public enum Kind{
        /** Travelling projectile with straight flight and radius collision. */
        projectile,
        /** Artillery shell: no direct collision, explodes where it lands. */
        artillery,
        /** Instant sap beam: one target in line, heals the shooter. */
        sap,
        /** Instant piercing line (rail, shrapnel, laser). */
        line,
        /** Instant lightning bolts. */
        lightning,
        /** Continuous beam that stays on while it lasts (vela). */
        continuous,
        /** Repair beam on the most damaged ally in range. */
        repair,
        /** Point defense: shoots enemy projectiles down. */
        pointDefense,
        /** Suicide blast around the shooter, which dies (crawler). */
        suicide
    }

    /** One bullet definition, in MOBA units. */
    public static final class Bullet{
        public float damage, splash, splashRadius;
        /** Flight speed in tiles per second; 0 for instant weapons. */
        public float speed, lifetime;
        /** Draw size in world units, as in the 2D definition. */
        public float width = 5f, height = 7f;
        /** -1 = pierces everything, 0 = stops at the first hit. */
        public int pierceCap;
        public float pierceDamageFactor;
        public Bullet frag;
        public int fragCount;
        public float fragSpread, fragRandomSpread = 360f, fragVelMin = 0.2f, fragVelMax = 1f;
        public float fragLifeMin = 1f, fragLifeMax = 1f;
        public boolean fragOnHit = true;
        public Status status = Status.none;
        public float statusDuration = 8f;
        public float homingPower, homingRange = 50f / 8f, homingDelay;
        public float knockback, drag;
        /** Percent of the ally's max health healed on hit / in the splash. */
        public float healPercent;
        public boolean collidesTeam;
        public float sapStrength;
        public int lightning;
        public float lightningDamage, lightningLength;
        /** Beam length in tiles for line/continuous/sap/lightning weapons. */
        public float length;
        public float armorMult = 1f, buildingMult = 1f;
        public float weaveMag, weaveScale = 1f;
        /** Laser damage falloff along the beam (corvus). */
        public float lengthFalloff;
        /** Scepter main bullet: a lightning bolt every this many seconds of flight. */
        public float intervalTime, intervalDamage, intervalLength;
        /** Conquer main bullet: side projectiles spawned with it. */
        public Bullet[] spawn;
        /** Whether point defense can shoot this bullet down. */
        public boolean hittable = true;
        /** Artillery shell: no direct collision, explodes where it lands. */
        public boolean artillery;

        Bullet(float damage, float speedWu, float lifetimeTicks){
            this.damage = damage;
            this.speed = speedWu * 60f / 8f;
            this.lifetime = lifetimeTicks / 60f;
        }

        Bullet splash(float splash, float radiusWu){
            this.splash = splash;
            this.splashRadius = radiusWu / 8f;
            return this;
        }

        Bullet size(float width, float height){
            this.width = width;
            this.height = height;
            return this;
        }

        Bullet pierce(int cap){
            this.pierceCap = cap;
            return this;
        }

        Bullet status(Status status, float durationTicks){
            this.status = status;
            this.statusDuration = durationTicks / 60f;
            return this;
        }

        Bullet homing(float power, float rangeWu, float delayTicks){
            this.homingPower = power;
            this.homingRange = rangeWu / 8f;
            this.homingDelay = delayTicks / 60f;
            return this;
        }

        Bullet frag(Bullet frag, int count){
            this.frag = frag;
            this.fragCount = count;
            return this;
        }

        Bullet lightning(int count, float damage, float lengthWu){
            this.lightning = count;
            this.lightningDamage = damage;
            this.lightningLength = lengthWu / 8f;
            return this;
        }
    }

    /** One weapon mount of a unit or tower. Mirrored weapons are expanded into two mounts. */
    public static final class Weapon{
        public final Kind kind;
        public final Bullet bullet;
        /** Mount offset on the hull and muzzle offset on the mount, in tiles. */
        public float x, y, shootX, shootY = 3f / 8f;
        /** Seconds between volleys of this mount (mirrored alternating mounts: doubled). */
        public float reload = 1f;
        public int shots = 1;
        public float shotDelay;
        /** Total spread in degrees between the shots of a volley (ShootSpread). */
        public float spread;
        /** Lateral barrel offset in tiles, alternating sign per volley (ShootAlternate). */
        public float barrelSpread;
        public float inaccuracy, velocityRnd;
        public boolean rotate, main = true, auto;
        public float baseRotation, rotationLimit = 361f;
        /** Charge time before the volley, in seconds (vela, corvus). */
        public float charge;
        /** How long a continuous beam stays on, in seconds. */
        public float continuousTime;
        /** Status applied to the shooter itself when firing. */
        public Status shootStatus = Status.none;
        public float shootStatusDuration;
        public String sound = "shoot";
        /** Firing range in tiles. */
        public float range;

        Weapon(Kind kind, Bullet bullet){
            this.kind = kind;
            this.bullet = bullet;
        }

        Weapon mount(float xWu, float yWu, float shootYWu){
            this.x = xWu / 8f;
            this.y = yWu / 8f;
            this.shootY = shootYWu / 8f;
            return this;
        }

        Weapon reload(float ticks){
            this.reload = ticks / 60f;
            return this;
        }

        Weapon range(float rangeWu){
            this.range = rangeWu / 8f;
            return this;
        }

        Weapon sound(String sound){
            this.sound = sound;
            return this;
        }

        Weapon secondary(){
            this.main = false;
            this.auto = true;
            return this;
        }

        Weapon copy(){
            Weapon w = new Weapon(kind, bullet);
            w.x = x; w.y = y; w.shootX = shootX; w.shootY = shootY;
            w.reload = reload; w.shots = shots; w.shotDelay = shotDelay; w.spread = spread;
            w.barrelSpread = barrelSpread; w.inaccuracy = inaccuracy; w.velocityRnd = velocityRnd;
            w.rotate = rotate; w.main = main; w.auto = auto; w.baseRotation = baseRotation;
            w.rotationLimit = rotationLimit; w.charge = charge; w.continuousTime = continuousTime;
            w.shootStatus = shootStatus; w.shootStatusDuration = shootStatusDuration;
            w.sound = sound; w.range = range;
            return w;
        }
    }

    /**
     * Mirrored weapon expanded to its two mounts: with {@code alternate} each mount reloads in
     * twice the written time and they take turns, so the combined interval is the written reload;
     * without it both mounts fire together every reload.
     */
    private static Weapon[] mirror(Weapon w, boolean alternate){
        Weapon a = w.copy(), b = w.copy();
        b.x = -b.x;
        b.shootX = -b.shootX;
        b.baseRotation = -b.baseRotation;
        if(alternate){
            a.reload *= 2f;
            b.reload *= 2f;
        }
        return new Weapon[]{a, b};
    }

    private static Weapon[] join(Weapon[]... groups){
        int n = 0;
        for(Weapon[] g : groups) n += g.length;
        Weapon[] out = new Weapon[n];
        int i = 0;
        for(Weapon[] g : groups) for(Weapon w : g) out[i++] = w;
        return out;
    }

    /** Real stat sheet of a ground unit. */
    public static final class Unit{
        public final float health, armor, hitSize;
        public final Weapon[] weapons;
        public final Status[] immunities;
        //passive abilities of the real unit, 0 when it has none
        public float repairFieldAmount, repairFieldPeriod, repairFieldRadius;
        public int repairFieldTargets;
        public float shieldFieldAmount, shieldFieldMax, shieldFieldPeriod, shieldFieldRadius;
        public float shieldArcMax, shieldArcRegen, shieldArcRadius, shieldArcAngle, shieldArcCooldown;

        Unit(float health, float armor, float hitSize, Weapon[] weapons, Status... immunities){
            this.health = health;
            this.armor = armor;
            this.hitSize = hitSize;
            this.weapons = weapons;
            this.immunities = immunities;
        }

        /** Collision radius in tiles: half the real hit size. */
        public float radius(){
            return hitSize / 16f;
        }

        /** Farthest main weapon range in tiles (what the unit can engage from). */
        public float range(){
            float best = 0f;
            for(Weapon w : weapons) if(w.main) best = Math.max(best, w.range);
            return best;
        }

        /** Nearest main weapon range in tiles (how close the unit walks to use everything). */
        public float engageRange(){
            float best = Float.MAX_VALUE;
            for(Weapon w : weapons) if(w.main) best = Math.min(best, w.range);
            return best == Float.MAX_VALUE ? 0f : best;
        }

        public boolean immune(Status status){
            for(Status s : immunities) if(s == status) return true;
            return false;
        }
    }

    /** Real stat sheet of a structure. */
    public static final class Structure{
        public final float health, armor;
        public final int size;
        public final Weapon[] weapons;

        Structure(float health, float armor, int size, Weapon... weapons){
            this.health = health;
            this.armor = armor;
            this.size = size;
            this.weapons = weapons;
        }
    }

    private static Bullet b(float damage, float speedWu, float lifetimeTicks){
        return new Bullet(damage, speedWu, lifetimeTicks);
    }

    private static Weapon w(Kind kind, Bullet bullet){
        return new Weapon(kind, bullet);
    }

    private static final Map<String, Unit> units = new HashMap<>();
    private static final Map<Integer, Structure> towers = new HashMap<>();

    /** Stat sheet of a ground unit by name, or null outside the roster. */
    public static Unit unit(String name){
        return name == null ? null : units.get(name);
    }

    /** Stat sheet of a lane tower tier: 1 swarmer, 2 salvo, 3 spectre. */
    public static Structure tower(int tier){
        return towers.get(tier);
    }

    /** Inhibitor: plastanium wall. */
    public static final Structure inhibitor = new Structure(500f, 0f, 1);
    /** Nexus: core nucleus. The repair turret on top heals 180/s in 145/8 tiles. */
    public static final Structure core = new Structure(6000f, 0f, 5);
    public static final float repairTurretHeal = 3f * 60f;
    public static final float repairTurretRadius = 145f / 8f;

    static{
        // ---- T1 lane minions -------------------------------------------------------------------
        //dagger: 150 hp, mirrored basic bullet 9 at 2.5 wu/tick, reload 13
        units.put("dagger", new Unit(150f, 0f, 8f, mirror(
            w(Kind.projectile, b(9f, 2.5f, 60f).size(7f, 9f))
                .mount(4f, 2f, 3f).reload(13f).range(150f).sound("shoot"), true)));
        //crawler: suicide splash 80 in 44 wu, building multiplier 0.68, dies attacking
        Bullet crawlerBlast = b(1f, 0f, 1f).splash(80f, 44f);
        crawlerBlast.buildingMult = 0.68f;
        crawlerBlast.hittable = false;
        units.put("crawler", new Unit(150f, 0f, 8f, new Weapon[]{
            w(Kind.suicide, crawlerBlast).mount(0f, 0f, 0f).reload(24f).range(40f).sound("explosionCrawler")}));
        //stell: 850 hp armor 6, rotating turret bullet 40 at 4, reload 50
        units.put("stell", new Unit(850f, 6f, 12f, new Weapon[]{
            w(Kind.projectile, b(40f, 4f, 40f).size(5f, 7f))
                .mount(0f, -0.75f, 4.5f).reload(50f).range(160f).sound("shootStell")}));
        units.get("stell").weapons[0].rotate = true;
        //nova: 200 hp, two laser bolts together 13 pierce 2 heal 5%, reload 30, repair field
        Bullet novaBolt = b(13f, 5.2f, 30f).size(2f, 7f).pierce(2);
        novaBolt.healPercent = 5f;
        novaBolt.collidesTeam = true;
        novaBolt.hittable = false;
        Unit nova = new Unit(200f, 1f, 8f, mirror(
            w(Kind.projectile, novaBolt).mount(4.5f, 0f, 2f).reload(30f).range(156f).sound("shootLaser"), false));
        nova.repairFieldAmount = 20f;
        nova.repairFieldPeriod = 2f;
        nova.repairFieldRadius = 100f / 8f;
        nova.repairFieldTargets = 6;
        units.put("nova", nova);
        //merui: 680 hp armor 4, artillery 40 splash 30/19 knockback 0.8, reload 63
        Bullet meruiShell = b(40f, 3f, 46f).size(9f, 9f).splash(30f, 19f);
        meruiShell.artillery = true;
        meruiShell.knockback = 0.8f;
        units.put("merui", new Unit(680f, 4f, 9f, new Weapon[]{
            w(Kind.artillery, meruiShell).mount(0f, 1f, 4f).reload(63f).range(138f).sound("shootMerui")}));
        //elude: 600 hp, spread of 2 homing bullets 16, reload 40
        Bullet eludeBolt = b(16f, 5f, 30f).size(7f, 12f).homing(0.19f, 50f, 4f);
        Weapon eludeWeapon = w(Kind.projectile, eludeBolt)
            .mount(4f, -2f, 3f).reload(40f).range(150f).sound("shootElude");
        eludeWeapon.shots = 2;
        eludeWeapon.spread = 11f;
        eludeWeapon.baseRotation = -35f;
        units.put("elude", new Unit(600f, 1f, 11f, mirror(eludeWeapon, true)));

        // ---- T2 jungle creeps ------------------------------------------------------------------
        //mace: 550 hp armor 4, flamethrower 74 pierce 2 burning 5s, reload 22
        Bullet maceFlame = b(74f, 4.2f, 13f).pierce(2).status(Status.burning, 300f);
        maceFlame.hittable = false;
        units.put("mace", new Unit(550f, 4f, 10f, mirror(
            w(Kind.projectile, maceFlame).mount(5f, 0f, 2f).reload(22f).range(54.6f).sound("shootFlame"), true),
            Status.burning));
        //pulsar: 320 hp armor 4, 3 lightning bolts 15 shocked, reload 36, shield field
        Bullet pulsarBolt = b(15f, 0f, 1f).status(Status.shocked, 10f);
        pulsarBolt.length = 69f / 8f;
        pulsarBolt.healPercent = 1.6f;
        pulsarBolt.collidesTeam = true;
        pulsarBolt.hittable = false;
        Weapon pulsarWeapon = w(Kind.lightning, pulsarBolt)
            .mount(5f, 0.5f, 2.5f).reload(36f).range(69f).sound("shootPulsar");
        pulsarWeapon.shots = 3;
        pulsarWeapon.shotDelay = 0.5f / 60f;
        pulsarWeapon.inaccuracy = 35f;
        Unit pulsar = new Unit(320f, 4f, 11f, mirror(pulsarWeapon, true));
        pulsar.shieldFieldAmount = 20f;
        pulsar.shieldFieldMax = 40f;
        pulsar.shieldFieldPeriod = 5f;
        pulsar.shieldFieldRadius = 60f / 8f;
        units.put("pulsar", pulsar);
        //atrax: 600 hp armor 3, slag 13 drag 0.009 melting, reload 9
        Bullet atraxSlag = b(13f, 2.5f, 57f).status(Status.melting, 120f);
        atraxSlag.drag = 0.009f;
        atraxSlag.knockback = 0.55f;
        units.put("atrax", new Unit(600f, 3f, 13f, mirror(
            w(Kind.projectile, atraxSlag).mount(7f, 0f, 3f).reload(9f).range(111.9f).sound("shootAtrax"), true),
            Status.burning, Status.melting));
        //locus: 2100 hp armor 8, rail 48 pierce factor 0.8 length 160, reload 18, alternating barrels
        Bullet locusRail = b(48f, 0f, 1f).pierce(-1);
        locusRail.length = 160f / 8f;
        locusRail.pierceDamageFactor = 0.8f;
        locusRail.hittable = false;
        Weapon locusWeapon = w(Kind.line, locusRail)
            .mount(0f, 0f, 10f).reload(18f).range(160f).sound("shootLocus");
        locusWeapon.rotate = true;
        locusWeapon.barrelSpread = 3.5f / 8f;
        units.put("locus", new Unit(2100f, 8f, 18f, new Weapon[]{locusWeapon}));
        //cleroi: 1100 hp armor 5, two missiles together 30 splash 43/30, reload 33, point defense
        Bullet cleroiMissile = b(30f, 3.5f, 40f).size(7.5f, 10f).splash(43f, 30f);
        Bullet cleroiPoint = b(38f, 0f, 1f);
        cleroiPoint.length = 100f / 8f;
        Weapon cleroiDefense = w(Kind.pointDefense, cleroiPoint)
            .mount(4f, -5f, 3f).reload(9f).range(100f).sound("shootLaser").secondary();
        cleroiDefense.rotate = true;
        units.put("cleroi", new Unit(1100f, 5f, 14f, join(
            mirror(w(Kind.projectile, cleroiMissile)
                .mount(3.5f, 8.25f, 3f).reload(33f).range(140f).sound("shootCleroi"), false),
            mirror(cleroiDefense, true))));

        // ---- T4 champions ----------------------------------------------------------------------
        //vanquish: 11000 hp armor 20, cannon 150 pierce 2 splash 50/20 frag 5x35, reload 80,
        //plus 4 secondary mounts 50 at 12 wu/tick, reload 22/27
        Bullet vanquishFrag = b(35f, 8f, 10f).size(8f, 16f).splash(20f, 10f);
        Bullet vanquishShell = b(150f, 8f, 16f).size(9.5f, 18f).pierce(2).splash(50f, 20f)
            .frag(vanquishFrag, 5);
        vanquishShell.fragOnHit = false;
        vanquishShell.fragSpread = 10f;
        vanquishShell.fragRandomSpread = 0f;
        vanquishShell.fragVelMin = 1f;
        Weapon vanquishCannon = w(Kind.projectile, vanquishShell)
            .mount(0f, 0f, 17.75f).reload(80f).range(128f).sound("shootTank");
        vanquishCannon.rotate = true;
        Bullet vanquishPoint = b(50f, 12f, 15f).size(6.5f, 11f);
        Weapon vanquishMountA = w(Kind.projectile, vanquishPoint)
            .mount(12f, 8.5f, 5.5f).reload(22f).range(180f).sound("shootStell").secondary();
        vanquishMountA.rotate = true;
        Weapon vanquishMountB = w(Kind.projectile, vanquishPoint)
            .mount(12f, -9f, 5.5f).reload(27f).range(180f).sound("shootStell").secondary();
        vanquishMountB.rotate = true;
        units.put("vanquish", new Unit(11000f, 20f, 28f,
            join(new Weapon[]{vanquishCannon}, mirror(vanquishMountA, true), mirror(vanquishMountB, true)),
            Status.burning, Status.melting));
        //arkyid: 8000 hp armor 14, 3 sap beam pairs 40 length 55 reload 9/14/22,
        //artillery 12 splash 65/70 lightning 3x10 sapped 10s, reload 45
        Bullet arkyidSap = b(40f, 0f, 30f).status(Status.sapped, 180f);
        arkyidSap.length = 55f / 8f;
        arkyidSap.sapStrength = 0.85f;
        arkyidSap.knockback = -1f;
        arkyidSap.hittable = false;
        Bullet arkyidShell = b(12f, 2f, 70f).size(19f, 19f).splash(65f, 70f)
            .status(Status.sapped, 600f).lightning(3, 12f, 10f);
        arkyidShell.artillery = true;
        arkyidShell.knockback = 0.8f;
        Weapon[] arkyidWeapons = join(
            mirror(w(Kind.sap, arkyidSap).mount(4f, 8f, 3f).reload(9f).range(55f).sound("shootSap"), true),
            mirror(w(Kind.sap, arkyidSap).mount(9f, 6f, 3f).reload(14f).range(55f).sound("shootSap"), true),
            mirror(w(Kind.sap, arkyidSap).mount(14f, 0f, 3f).reload(22f).range(55f).sound("shootSap"), true),
            mirror(w(Kind.artillery, arkyidShell).mount(9f, -7f, 7f).reload(45f).range(140f)
                .sound("shootArtillerySap"), true));
        for(Weapon weapon : arkyidWeapons) weapon.rotate = true;
        units.put("arkyid", new Unit(8000f, 14f, 23f, arkyidWeapons));
        //vela: 8200 hp armor 16, continuous laser 35 every 5 ticks length 180 for 160 ticks
        //after 39 ticks of charge, heal 1%, plus 2 repair beams 84/s in 120 wu
        Bullet velaLaser = b(35f, 0f, 160f).size(9f, 9f).pierce(-1);
        velaLaser.length = 180f / 8f;
        velaLaser.healPercent = 1f;
        velaLaser.collidesTeam = true;
        velaLaser.hittable = false;
        Weapon velaWeapon = w(Kind.continuous, velaLaser)
            .mount(0f, 0f, 14f).reload(155f).range(180f).sound("shootBeamPlasma");
        velaWeapon.charge = 39f / 60f;
        velaWeapon.continuousTime = 160f / 60f;
        velaWeapon.shootStatus = Status.slow;
        velaWeapon.shootStatusDuration = 199f / 60f;
        Bullet velaRepair = b(0f, 0f, 1f);
        velaRepair.length = 120f / 8f;
        velaRepair.healPercent = 84f;
        Weapon velaRepairMount = w(Kind.repair, velaRepair)
            .mount(11f, -7.5f, 6f).reload(1f).range(120f).sound("beamHeal").secondary();
        velaRepairMount.rotate = true;
        units.put("vela", new Unit(8200f, 16f, 24f,
            join(new Weapon[]{velaWeapon}, mirror(velaRepairMount, true)), Status.burning));
        //scepter: 9000 hp armor 20, burst of 3 bullets 70 lightning 2x20 shocked, reload 45,
        //4 secondary mounts 20 at 12 wu/tick reload 12/15, shield field 25/250
        Bullet scepterShell = b(70f, 8f, 27f).size(11f, 20f)
            .status(Status.shocked, 480f).lightning(2, 20f, 6f);
        scepterShell.intervalTime = 4f / 60f;
        scepterShell.intervalDamage = 5f;
        scepterShell.intervalLength = 30f / 8f;
        Weapon scepterMain = w(Kind.projectile, scepterShell)
            .mount(16f, 1f, 8f).reload(45f).range(216f).sound("shootScepter");
        scepterMain.shots = 3;
        scepterMain.shotDelay = 4f / 60f;
        scepterMain.inaccuracy = 3f;
        Bullet scepterPoint = b(20f, 12f, 17.333f).size(4.5f, 35f);
        Weapon scepterMountA = w(Kind.projectile, scepterPoint)
            .mount(8.5f, 6f, 3f).reload(12f).range(208f).sound("shootScepterSecondary").secondary();
        scepterMountA.rotate = true;
        Weapon scepterMountB = w(Kind.projectile, scepterPoint)
            .mount(8.5f, -7f, 3f).reload(15f).range(208f).sound("shootScepterSecondary").secondary();
        scepterMountB.rotate = true;
        Unit scepter = new Unit(9000f, 20f, 22f,
            join(mirror(scepterMain, true), mirror(scepterMountA, true), mirror(scepterMountB, true)));
        scepter.shieldFieldAmount = 25f;
        scepter.shieldFieldMax = 250f;
        scepter.shieldFieldPeriod = 1f;
        scepter.shieldFieldRadius = 60f / 8f;
        units.put("scepter", scepter);
        //tecta: 6500 hp armor 5, 3 homing missiles 51 splash 60/30 weave, reload 40, shield arc
        Bullet tectaMissile = b(51f, 4.2f, 55f).size(10f, 10f).splash(60f, 30f)
            .homing(0.2f, 50f, 0f);
        tectaMissile.weaveMag = 4f;
        tectaMissile.weaveScale = 4f;
        Weapon tectaWeapon = w(Kind.projectile, tectaMissile)
            .mount(15.5f, 1f, 11.75f).reload(40f).range(231f).sound("shootMalign");
        tectaWeapon.shots = 3;
        tectaWeapon.inaccuracy = 3f;
        tectaWeapon.velocityRnd = 0.33f;
        Unit tecta = new Unit(6500f, 5f, 30f, mirror(tectaWeapon, true));
        tecta.shieldArcMax = 2500f;
        tecta.shieldArcRegen = 45f;
        tecta.shieldArcRadius = 45f / 8f;
        tecta.shieldArcAngle = 82f;
        tecta.shieldArcCooldown = 8f;
        units.put("tecta", tecta);

        // ---- T5 jungle monsters / reinforcements ------------------------------------------------
        //reign: 24000 hp armor 30, bullet 80 pierce 10 splash 18/13 frag 3x20, reload 9
        Bullet reignFrag = b(20f, 9f, 20f).size(10f, 10f).pierce(3).splash(15f, 10f);
        Bullet reignShell = b(80f, 13f, 15f).size(14f, 33f).pierce(10).splash(18f, 13f)
            .frag(reignFrag, 3);
        reignShell.fragRandomSpread = 30f;
        reignShell.fragVelMin = 0.4f;
        reignShell.fragLifeMin = 0f;
        units.put("reign", new Unit(24000f, 30f, 30f, mirror(
            w(Kind.projectile, reignShell).mount(21.5f, 1f, 11f).reload(9f).range(195f)
                .sound("shootReign"), true)));
        //corvus: 18000 hp armor 14, laser 560 length 460 width 75 heal 25%, charge 80, reload 350
        Bullet corvusLaser = b(560f, 0f, 65f).size(75f, 75f).pierce(-1)
            .lightning(26, 50f, 75f);
        corvusLaser.length = 460f / 8f;
        corvusLaser.lengthFalloff = 0.5f;
        corvusLaser.healPercent = 25f;
        corvusLaser.collidesTeam = true;
        corvusLaser.hittable = false;
        Weapon corvusWeapon = w(Kind.line, corvusLaser)
            .mount(0f, 0f, 5f).reload(350f).range(460f).sound("shootCorvus");
        corvusWeapon.charge = 80f / 60f;
        corvusWeapon.shootStatus = Status.unmoving;
        corvusWeapon.shootStatusDuration = 2f;
        units.put("corvus", new Unit(18000f, 14f, 29f, new Weapon[]{corvusWeapon}));
        //conquer: 22000 hp armor 26, cannon 360 pierce 3 with 12 spawn bullets 60 splash 65/30,
        //reload 100
        Bullet conquerShell = b(360f, 8f, 35f).size(12f, 20f).pierce(3);
        conquerShell.spawn = new Bullet[12];
        for(int j = 0; j < 6; j++){
            float fin = 0.05f + (j + 1) / 6f;
            for(int i = 0; i < 2; i++){
                Bullet spawn = b(60f, 8f * fin, 35f / (fin * 0.5f + 0.5f) + 5f)
                    .size(12f, 11f).pierce(2).splash(65f, 30f);
                spawn.drag = 0.002f;
                spawn.weaveScale = (3f + j / 2f) / 1.2f;
                spawn.weaveMag = (i == 0 ? 1f : -1f) * (4f - 2f * fin);
                conquerShell.spawn[j * 2 + i] = spawn;
            }
        }
        Weapon conquerWeapon = w(Kind.projectile, conquerShell)
            .mount(0f, -2f, 32.5f).reload(100f).range(280f).sound("shootConquer");
        conquerWeapon.rotate = true;
        units.put("conquer", new Unit(22000f, 26f, 46f, new Weapon[]{conquerWeapon},
            Status.burning, Status.melting));
        //collaris: 18000 hp armor 9, artillery 260 splash 120/36 frag 15 homing 37, reload 130,
        //flight 330 wu even though the aiming range is 385
        Bullet collarisFrag = b(37f, 5.5f, 40f).size(12f, 20f).pierce(2).splash(35f, 30f)
            .homing(0.09f, 150f, 0f);
        Bullet collarisShell = b(260f, 5.5f, 60f).size(18f, 24f).splash(120f, 36f)
            .frag(collarisFrag, 15);
        collarisShell.artillery = true;
        collarisShell.fragRandomSpread = 130f;
        collarisShell.fragVelMin = 0.5f;
        collarisShell.fragLifeMin = 0.3f;
        Weapon collarisWeapon = w(Kind.artillery, collarisShell)
            .mount(12f, -7f, 16f).reload(130f).range(330f).sound("shootCollaris");
        collarisWeapon.rotate = true;
        collarisWeapon.rotationLimit = 30f;
        collarisWeapon.shootStatus = Status.slow;
        collarisWeapon.shootStatusDuration = 5f;
        units.put("collaris", new Unit(18000f, 9f, 44f, mirror(collarisWeapon, true)));
        //toxopid: 22000 hp armor 22, shotgun 2 shrapnel 110 length 90 reload 30,
        //cannon artillery 50 splash 75/80 lightning 5x50 sapped frag 9, reload 210
        Bullet toxopidShrapnel = b(110f, 0f, 10f).size(25f, 25f).pierce(-1);
        toxopidShrapnel.length = 90f / 8f;
        toxopidShrapnel.hittable = false;
        Weapon toxopidShotgun = w(Kind.line, toxopidShrapnel)
            .mount(11f, -5f, 7f).reload(30f).range(90f).sound("shootToxopidShotgun");
        toxopidShotgun.rotate = true;
        toxopidShotgun.shots = 2;
        toxopidShotgun.spread = 17f;
        Bullet toxopidFrag = b(30f, 2.3f, 90f).size(20f, 20f).splash(40f, 70f)
            .status(Status.sapped, 600f).lightning(2, 30f, 5f);
        toxopidFrag.artillery = true;
        toxopidFrag.knockback = 0.8f;
        Bullet toxopidShell = b(50f, 3f, 80f).size(25f, 25f).splash(75f, 80f)
            .status(Status.sapped, 600f).lightning(5, 50f, 20f).frag(toxopidFrag, 9);
        toxopidShell.artillery = true;
        toxopidShell.knockback = 0.8f;
        toxopidShell.fragLifeMin = 0.3f;
        Weapon toxopidCannon = w(Kind.artillery, toxopidShell)
            .mount(0f, -14f, 22f).reload(210f).range(240f).sound("shootArtillerySapBig");
        toxopidCannon.rotate = true;
        toxopidCannon.rotationLimit = 80f;
        units.put("toxopid", new Unit(22000f, 22f, 26f,
            join(mirror(toxopidShotgun, true), new Weapon[]{toxopidCannon})));

        // ---- lane towers, reference ammunition, infinite ammo ----------------------------------
        //swarmer: 1200 hp, 4 blast missiles 10 splash 45/30 blasted homing 0.08,
        //reload 34.29 ticks, inaccuracy 10, barrels (-4,-1.25) (0,0) (4,-1.25)
        Bullet swarmerMissile = b(10f, 3.7f, 68.9189f).size(8f, 8f).splash(45f, 30f)
            .status(Status.blasted, 480f).homing(0.08f, 50f, 0f);
        Weapon swarmer = w(Kind.projectile, swarmerMissile)
            .mount(0f, 0f, 4.5f).reload(60f * 4f / 7f).range(240f).sound("shootMissile");
        swarmer.shots = 4;
        swarmer.shotDelay = 5f / 60f;
        swarmer.inaccuracy = 10f;
        swarmer.barrelSpread = 4f / 8f;
        towers.put(1, new Structure(1200f, 0f, 2, swarmer));
        //salvo: 960 hp, 4 thorium bullets 28 armor multiplier 0.8, reload 29, shot delay 3
        Bullet salvoBullet = b(28f, 4f, 52.25f).size(8f, 13f);
        salvoBullet.armorMult = 0.8f;
        Weapon salvo = w(Kind.projectile, salvoBullet)
            .mount(0f, 0f, 8f).reload(29f).range(190f).sound("shootSalvo");
        salvo.shots = 4;
        salvo.shotDelay = 3f / 60f;
        towers.put(2, new Structure(960f, 0f, 2, salvo));
        //spectre: 2560 hp, thorium bullet 80 pierce 2 knockback 0.7, reload 7, inaccuracy 3,
        //alternating barrels at +-4 wu
        Bullet spectreBullet = b(80f, 8f, 34.875f).size(16f, 23f).pierce(2);
        spectreBullet.knockback = 0.7f;
        Weapon spectre = w(Kind.projectile, spectreBullet)
            .mount(0f, 0f, 16f).reload(7f).range(260f).sound("shootSpectre");
        spectre.inaccuracy = 3f;
        spectre.barrelSpread = 8f / 8f;
        towers.put(3, new Structure(2560f, 0f, 4, spectre));
    }
}

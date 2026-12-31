package orbital.game.moba;

import java.util.HashMap;
import java.util.Map;

/**
 * Look, visual effects and sound effects of the shots fired in the MOBA scene, matching the real
 * 2D definitions in {@code UnitTypes.java} and {@code Blocks.java}.
 *
 * <p>The rules engine only stores who fired, from where and at whom ({@link MobaMatch.Projectile});
 * the renderer asks this table which bolt, beam, laser, rail, lightning, flame, missile or
 * artillery shell to draw, which hit/explosion effect to spawn and which {@code Sounds.*} clip to
 * play.</p>
 *
 * <p>Kept pure Java (no {@code arc.*}) so headless simulation tests stay independent of graphics
 * and audio.</p>
 */
public final class MobaShots{
    private MobaShots(){
    }

    /** Visual projectile archetype mirroring the 2D {@code BulletType} subclasses. */
    public enum Kind{
        bolt,
        beam,
        laser,
        rail,
        lightning,
        flame,
        liquid,
        missile,
        artillery,
        blast
    }

    /** Impact / despawn VFX archetype mirroring the 2D {@code hitEffect} / {@code despawnEffect}. */
    public enum Hit{
        spark,
        blast,
        massive,
        sap,
        wave,
        flame,
        melt,
        inst
    }

    /**
     * Exact 2D shot definition: back/trail colour ({@code r,g,b}), bright front/core colour
     * ({@code fr,fg,fb}), size in tiles, visual archetype, impact effect, splash ring radius,
     * lightning arcs and {@code orbital.gen.Sounds} clip names.
     */
    public static final class Style{
        public final String unit;
        public final float r, g, b;
        public final float fr, fg, fb;
        public final float width, length;
        public final boolean beam;
        public final Kind kind;
        public final Hit hit;
        public final float splash;
        public final boolean lightning;
        public final String shootSound, hitSound, deathSound;

        Style(String unit, String backHex, String frontHex, float width, float length,
              Kind kind, Hit hit, float splash, boolean lightning,
              String shootSound, String hitSound, String deathSound){
            this.unit = unit;
            int bc = Integer.parseInt(backHex, 16);
            this.r = ((bc >> 16) & 0xff) / 255f;
            this.g = ((bc >> 8) & 0xff) / 255f;
            this.b = (bc & 0xff) / 255f;
            int fc = Integer.parseInt(frontHex, 16);
            this.fr = ((fc >> 16) & 0xff) / 255f;
            this.fg = ((fc >> 8) & 0xff) / 255f;
            this.fb = (fc & 0xff) / 255f;
            this.width = width;
            this.length = length;
            this.kind = kind;
            this.beam = kind == Kind.beam || kind == Kind.laser || kind == Kind.rail || kind == Kind.lightning;
            this.hit = hit;
            this.splash = splash;
            this.lightning = lightning;
            this.shootSound = shootSound;
            this.hitSound = hitSound;
            this.deathSound = deathSound;
        }
    }

    // Palette hexes copied verbatim from Pal.java and UnitTypes.java / Blocks.java:
    // Pal.bulletYellow = fff8e8, Pal.bulletYellowBack = f9c27a
    // Pal.heal         = 98ffa9
    // Pal.sapBullet    = bf92f9, Pal.sapBulletBack = 6d56bf
    // Pal.suppress     = bf92f9 (sap.mul(1.6) clamped)
    // Pal.surge        = f3e979
    // Pal.techBlue     = 8ca9e8
    // Pal.lightOrange  = f68021, Pal.lightishOrange = f8ad42
    // Erekir amber     = feb380
    // Pal.blastAmmo    = front eeab89, back e9665b
    // Pal.thoriumAmmo  = front ffffff, back f595be

    public static final Style fallback = new Style(
        null, "f9c27a", "fff8e8", 0.16f, 0.9f,
        Kind.bolt, Hit.spark, 0f, false,
        "shoot", null, "unitExplode1");

    // Towers from Blocks.java: swarmer (T1, outer), salvo (T2), spectre (T3, next to the core)
    public static final Style towerTier1 = new Style(
        "tower1", "e9665b", "eeab89", 0.22f, 1.15f,
        Kind.missile, Hit.blast, 3.75f, false,
        "shootMissile", "explosion", "explosionTitan");
    public static final Style towerTier2 = new Style(
        "tower2", "f595be", "ffffff", 0.20f, 1.10f,
        Kind.bolt, Hit.spark, 0f, false,
        "shootSalvo", null, "explosionTitan");
    public static final Style towerTier3 = new Style(
        "tower3", "f595be", "ffffff", 0.26f, 1.45f,
        Kind.bolt, Hit.spark, 0f, false,
        "shootSpectre", null, "explosionTitan");

    private static final Map<String, Style> styles = new HashMap<>();

    private static void put(String unit, String backHex, String frontHex, float width, float length,
                            Kind kind, Hit hit, float splash, boolean lightning,
                            String shootSound, String hitSound, String deathSound){
        styles.put(unit, new Style(unit, backHex, frontHex, width, length, kind, hit, splash, lightning, shootSound, hitSound, deathSound));
    }

    static{
        // T1 — lane minions (UnitTypes.java)
        put("dagger",  "f9c27a", "fff8e8", 0.14f, 0.80f, Kind.bolt,      Hit.spark,   0f,   false, "shoot",            null,                "unitExplode1");
        put("crawler", "f68021", "fff8e8", 0.22f, 0.65f, Kind.blast,     Hit.blast,   2.4f, false, "explosionCrawler", "explosion",         "explosionCrawler");
        put("stell",   "feb380", "ffffff", 0.15f, 0.90f, Kind.bolt,      Hit.spark,   0f,   false, "shootStell",       null,                "unitExplode1");
        put("nova",    "98ffa9", "ffffff", 0.15f, 1.00f, Kind.bolt,      Hit.melt,    0f,   false, "shootLaser",       null,                "unitExplode1");
        put("merui",   "8ca9e8", "ffffff", 0.24f, 1.15f, Kind.artillery, Hit.wave,    2.1f, false, "shootMerui",       null,                "unitExplode1");
        put("elude",   "bf92f9", "ffffff", 0.18f, 1.05f, Kind.bolt,      Hit.spark,   0f,   false, "shootElude",       null,                "unitExplode1");

        // T2 — jungle creeps (UnitTypes.java)
        put("mace",    "f68021", "f8ad42", 0.24f, 1.10f, Kind.flame,     Hit.flame,   1.0f, false, "shootFlame",       null,                "unitExplode1");
        put("pulsar",  "98ffa9", "ffffff", 0.14f, 1.00f, Kind.lightning, Hit.spark,   0f,   true,  "shootPulsar",      null,                "unitExplode1");
        put("atrax",   "f68021", "ffcf5a", 0.18f, 0.85f, Kind.liquid,    Hit.flame,   1.0f, false, "shootAtrax",       null,                "unitExplode1");
        put("locus",   "feb380", "ffffff", 0.18f, 1.50f, Kind.rail,      Hit.spark,   0f,   false, "shootLocus",       null,                "unitExplode2");
        put("cleroi",  "8ca9e8", "ffffff", 0.20f, 1.05f, Kind.missile,   Hit.wave,    2.2f, false, "shootCleroi",      "explosionCleroi",   "unitExplode2");

        // T4 — champions (UnitTypes.java)
        put("vanquish","feb380", "ffffff", 0.24f, 1.35f, Kind.bolt,      Hit.blast,   2.1f, false, "shootTank",        "explosionDull",     "unitExplode3");
        put("arkyid",  "6d56bf", "bf92f9", 0.22f, 1.15f, Kind.artillery, Hit.sap,     2.6f, true,  "shootArtillerySap","explosionArtilleryShock", "unitExplode3");
        put("vela",    "98ffa9", "ffffff", 0.22f, 1.80f, Kind.beam,      Hit.melt,    0f,   false, "shootBeamPlasma",  null,                "unitExplode3");
        put("scepter", "f9c27a", "fff8e8", 0.22f, 1.35f, Kind.bolt,      Hit.blast,   1.8f, true,  "shootScepter",     "shockBullet",       "unitExplode3");
        put("tecta",   "8ca9e8", "ffffff", 0.22f, 1.25f, Kind.missile,   Hit.blast,   2.2f, false, "shootMalign",      "explosionDull",     "unitExplode3");

        // T5 — jungle monsters / reinforcements (UnitTypes.java)
        put("reign",   "f9c27a", "fff8e8", 0.30f, 1.65f, Kind.bolt,      Hit.blast,   2.6f, false, "shootReign",       "explosion",         "explosionTitan");
        put("corvus",  "98ffa9", "ffffff", 0.36f, 2.20f, Kind.laser,     Hit.melt,    2.4f, true,  "shootCorvus",      null,                "explosionTitan");
        put("conquer", "feb380", "ffffff", 0.32f, 1.75f, Kind.bolt,      Hit.massive, 3.2f, false, "shootConquer",     "explosionTitan",    "explosionTitan");
        put("collaris","8ca9e8", "ffffff", 0.32f, 1.75f, Kind.artillery, Hit.blast,   3.0f, false, "shootCollaris",    "explosionDull",     "explosionTitan");
        put("toxopid", "6d56bf", "bf92f9", 0.34f, 1.65f, Kind.artillery, Hit.sap,     3.4f, true,  "shootArtillerySapBig","explosionArtilleryShockBig", "explosionTitan");
    }

    /** Shot look of a ground unit, or null when the unit has no entry. */
    public static Style styleFor(String unit){
        return unit == null ? null : styles.get(unit);
    }

    /** Shot look for a projectile: towers by tier, units by name, fallback otherwise. */
    public static Style of(MobaMatch.Projectile p){
        if("tower".equals(p.kind)){
            return p.tier >= 3 ? towerTier3 : p.tier == 2 ? towerTier2 : towerTier1;
        }
        Style s = styleFor(p.unit);
        return s != null ? s : fallback;
    }

    /** Every unit with its own entry (used by the coverage test). */
    public static java.util.Set<String> units(){
        return styles.keySet();
    }
}

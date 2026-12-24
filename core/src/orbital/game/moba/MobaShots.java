package orbital.game.moba;

import java.util.HashMap;
import java.util.Map;

/**
 * Look of the shots fired in the MOBA scene. The rules engine only stores who fired, from where and
 * at whom ({@link MobaMatch.Projectile}); the renderer asks this table which bolt or beam to draw.
 * Every ground unit of the roster (T1 minions, T2 creeps, T4 champions, T5 monsters) has its own
 * entry; towers are chosen by tier and anything else falls back to a neutral bolt.
 */
public final class MobaShots{
    private MobaShots(){
    }

    /** A shot look: colour, size in tiles and whether it is a beam instead of a bolt. */
    public static final class Style{
        public final String unit;
        public final float r, g, b, width, length;
        public final boolean beam;

        Style(String unit, String hex, float width, float length, boolean beam){
            this.unit = unit;
            int c = Integer.parseInt(hex, 16);
            this.r = ((c >> 16) & 0xff) / 255f;
            this.g = ((c >> 8) & 0xff) / 255f;
            this.b = (c & 0xff) / 255f;
            this.width = width;
            this.length = length;
            this.beam = beam;
        }
    }

    public static final Style fallback = new Style(null, "fff2a8", 0.16f, 0.9f, false);
    public static final Style towerTier1 = new Style("tower1", "ffe9a8", 0.24f, 1.2f, false);
    public static final Style towerTier2 = new Style("tower2", "ffd37f", 0.28f, 1.4f, false);
    public static final Style towerTier3 = new Style("tower3", "ffb347", 0.34f, 1.7f, false);

    private static final Map<String, Style> styles = new HashMap<>();

    private static void put(String unit, String hex, float width, float length, boolean beam){
        styles.put(unit, new Style(unit, hex, width, length, beam));
    }

    static{
        // T1 — lane minions
        put("dagger", "dfe8ff", 0.14f, 0.80f, false);
        put("crawler", "b6ff6a", 0.13f, 0.70f, false);
        put("stell", "7fe3ff", 0.15f, 0.90f, false);
        put("nova", "ff9ad5", 0.15f, 0.90f, false);
        put("merui", "ffb347", 0.26f, 1.30f, false);
        put("elude", "c58cff", 0.28f, 1.60f, true);
        // T2 — jungle creeps
        put("mace", "ffcf5a", 0.16f, 0.80f, false);
        put("pulsar", "fff07a", 0.14f, 0.80f, false);
        put("atrax", "8cff9e", 0.16f, 0.80f, false);
        put("locus", "5ce8d0", 0.14f, 0.90f, false);
        put("cleroi", "a8ff5c", 0.20f, 1.00f, false);
        // T4 — champions
        put("vanquish", "9fd0ff", 0.24f, 1.20f, false);
        put("arkyid", "7dff8a", 0.20f, 1.10f, false);
        put("vela", "ff7ae0", 0.22f, 1.40f, true);
        put("scepter", "ffe08a", 0.20f, 1.20f, false);
        put("tecta", "8ff0ff", 0.18f, 1.00f, true);
        // T5 — jungle monsters (and the reinforcements they become)
        put("reign", "ff8a4a", 0.30f, 1.50f, false);
        put("corvus", "c07dff", 0.30f, 1.50f, true);
        put("conquer", "ff5a4a", 0.34f, 1.60f, false);
        put("collaris", "ffd24a", 0.30f, 1.50f, false);
        put("toxopid", "a0ff4a", 0.30f, 1.50f, false);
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

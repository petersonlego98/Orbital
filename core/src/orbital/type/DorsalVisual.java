package orbital.type;

import static orbital.Vars.tilesize;

/**
 * Drawing proportions for dorsal modules.
 *
 * <p>The size a module occupies on the hull is now <b>exactly</b> its block size: a 1x1 module is
 * drawn one tile wide, a 2x2 module two tiles wide, and so on. The same value is used by
 * {@link DorsalGeometry#footprint(int)} for the silhouette and dorsal budget, so the drawing and
 * the docking space agree.</p>
 *
 * <p>Blocks whose atlas sprite is trimmed are scaled up to fill their declared footprint; blocks
 * whose sprite is exactly {@code size * pxTile} draw at native size. The optional per-hull
 * {@link UnitType#dorsalVisualTuning} and per-anchor {@link SupportAnchor#visualScale} knobs remain
 * only for modded content that deliberately wants a different drawing; the shipped hulls leave
 * both at their defaults.</p>
 */
public final class DorsalVisual{
    /** Measured side of the smallest hulls, in atlas pixels: mono/flare/alpha. */
    public static final float smallestHullPx = 48f;
    /** Measured side of the largest hull, in atlas pixels: oct. */
    public static final float largestHullPx = 400f;

    /** Target width as a fraction of the hull, kept for reporting and tooling. */
    public static final float minWidthFraction = 0.05f;
    /** Upper bound of the same reporting band. */
    public static final float maxWidthFraction = 1f;

    private DorsalVisual(){}

    /** @return the measured, untrimmed side of this hull's sprite, in atlas pixels. */
    public static float hullPx(UnitType type){
        return type == null ? 0f : (float)Math.sqrt(type.spriteArea());
    }

    /** @return the number of dorsal positions configured on this hull (turret slots + support anchors). */
    public static int positions(UnitType type){
        return type == null ? 1 : Math.max(1, type.turretSlots.size + type.supportAnchors.size);
    }

    /**
     * @return the fraction of the hull width a module of this size covers when drawn at its
     *         declared footprint; used for reporting, never to shrink the sprite
     */
    public static float targetFraction(UnitType type, int size){
        float hull = hullPx(type);
        if(hull <= 0f) return 1f;
        return Math.max(minWidthFraction, Math.min(maxWidthFraction,
            DorsalGeometry.footprint(size) * DorsalGeometry.pixelsPerWorldUnit() / hull));
    }

    /**
     * Resolves the drawing scale of one dorsal module.
     *
     * @param modulePx the module sprite's longest side in atlas pixels
     * @return a scale that makes the drawn side equal {@code size * tilesize} world units
     */
    public static float scale(UnitType type, int size, float modulePx){
        if(type == null || size <= 0 || modulePx <= 0f) return 1f;

        float exact = DorsalGeometry.footprint(size) * DorsalGeometry.pixelsPerWorldUnit() / modulePx;
        float tuning = type.dorsalVisualTuning > 0f ? type.dorsalVisualTuning : 1f;
        return Math.max(0.01f, exact * tuning);
    }

    /** @return the scale for one support module, honoring an optional per-anchor override. */
    public static float supportScale(UnitType type, SupportAnchor anchor, int size, float modulePx){
        float derived = scale(type, size, modulePx);
        if(anchor == null || anchor.visualScale <= 0f) return derived;
        return Math.max(0.01f, anchor.visualScale);
    }

    /** @return the scale for one removable dorsal turret module. */
    public static float turretScale(UnitType type, int size, float modulePx){
        return scale(type, size, modulePx);
    }

    /** @return the world-space side of one tile, for tooling that works in tile units. */
    public static float tileWorldSize(){
        return tilesize;
    }
}

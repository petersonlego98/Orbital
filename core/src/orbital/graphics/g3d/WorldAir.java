package orbital.graphics.g3d;

import arc.graphics.*;
import arc.util.*;
import orbital.content.*;

/** Cloud layer of a world: ash over volcanoes, dust over deserts, cyclones over seas. */
final class WorldAir{
    final Color bright, shade;
    /** Size of the clouds, stretch along the parallels, strength of the cyclones. */
    final float frequency, stretch, swirl;
    /** Where clouds start, how soft they are, opacity and lightning. */
    final float cover, soft, opacity, storms;
    /** Degrees per second over the ground, and height in radii. */
    final float speed, height;

    private WorldAir(Color bright, Color shade, float frequency, float stretch, float swirl, float cover, float soft, float opacity, float storms, float speed, float height){
        this.bright = bright;
        this.shade = shade;
        this.frequency = frequency;
        this.stretch = stretch;
        this.swirl = swirl;
        this.cover = cover;
        this.soft = soft;
        this.opacity = opacity;
        this.storms = storms;
        this.speed = speed;
        //above the highest ridges of the ground, which rise up to 3.7% of the radius
        this.height = height + 0.018f;
    }

    static @Nullable WorldAir of(@Nullable WorldBiome biome, Color low, Color mid, Color high, float feature){
        if(biome == null) return null;
        return switch(biome){
            case ocean, forest -> new WorldAir(Color.valueOf("ffffff"), Color.valueOf("5d6f8c"), 2.5f, 2.1f, 3.4f, 0.47f + feature * 0.08f, 0.17f, 0.95f, 0.8f, 0.35f, 0.020f);
            case magma -> new WorldAir(Color.valueOf("7a665f"), Color.valueOf("1c1416"), 2.9f, 1.7f, 2.4f, 0.52f, 0.20f, 0.82f, 1.5f, 0.5f, 0.026f);
            case storm -> new WorldAir(mix(high, Color.white, 0.35f), mix(mid, low, 0.4f), 2.1f, 7f, 1.6f, 0.50f, 0.22f, 0.5f, 1.6f, 1.1f, 0.014f);
            case sandsea -> new WorldAir(mix(high, mid, 0.35f), mix(mid, low, 0.5f), 2.2f, 4.2f, 2.8f, 0.49f, 0.22f, 0.74f, 0.35f, 0.9f, 0.018f);
            case frost -> new WorldAir(Color.valueOf("f4fbff"), mix(mid, Color.white, 0.25f), 3.1f, 3.4f, 2.2f, 0.54f, 0.20f, 0.68f, 0f, 0.45f, 0.016f);
            case scarlet -> new WorldAir(mix(high, Color.white, 0.3f), mix(mid, low, 0.3f), 2.8f, 2.8f, 2.6f, 0.53f, 0.20f, 0.66f, 0.5f, 0.5f, 0.018f);
            case dusk -> new WorldAir(mix(high, Color.white, 0.2f), low, 2.6f, 3f, 3f, 0.55f, 0.22f, 0.55f, 1f, 0.6f, 0.020f);
            case jade, prism -> new WorldAir(mix(high, Color.white, 0.35f), mid, 3f, 2.4f, 2f, 0.58f, 0.22f, 0.5f, 0.4f, 0.4f, 0.016f);
            case iron -> new WorldAir(mix(high, Color.gray, 0.35f), low, 2.7f, 3.6f, 2f, 0.58f, 0.20f, 0.5f, 0.6f, 0.6f, 0.016f);
            case ash -> new WorldAir(mix(high, Color.gray, 0.5f), low, 2.8f, 2f, 2.4f, 0.54f, 0.20f, 0.7f, 1f, 0.5f, 0.022f);
        };
    }

    private static Color mix(Color a, Color b, float f){
        return a.cpy().lerp(b, f);
    }

    /** Turn of the layer over the ground right now, in degrees. */
    float turn(){
        return Time.globalTime / 60f * speed % 360f;
    }
}

package orbital.graphics.g3d;

import arc.graphics.*;
import arc.util.noise.*;
import orbital.content.*;

/** Store terrain masks alongside the relief so the material follows the ridges. */
final class WorldRelief implements LunarGeometry.Surface{
    private final int seed;
    private final WorldBiome biome;
    private final boolean rock;
    private final float frequency, feature, coast;
    private final Color masks = new Color();

    WorldRelief(int seed, WorldBiome biome, boolean rock){
        this(seed, biome, rock, 1f, .5f, .49f);
    }

    WorldRelief(int seed, WorldBiome biome, boolean rock, float frequency, float feature, float coast){
        this.frequency = frequency;
        this.feature = feature;
        this.coast = coast;
        this.seed = seed;
        this.biome = biome;
        this.rock = rock;
    }

    WorldRelief copy(){
        return new WorldRelief(seed, biome, rock, frequency, feature, coast);
    }

    @Override public void sample(float x, float y, float z, float radius, float[] data, int i){
        float h = 0f, land = 0.5f, folds = 0.5f;
        if(biome != null && biome != WorldBiome.storm){
            land = Simplex.noise3d(seed, 5, 0.53, 1.63 * frequency, x, y, z);
            folds = Simplex.noise3d(seed + 47, 4, 0.54, 6.3 * frequency, x, y, z);
            float ridge = 1f - Math.abs(folds - 0.5f) * 2f;
            h = (land - 0.5f) * 0.055f + ridge * ridge * ridge * 0.012f;
            if(biome == WorldBiome.ocean || biome == WorldBiome.forest)
                h *= Math.min(1f, Math.max(0f, (land - coast) * 20f));
            if(rock){
                float shape = Simplex.noise3d(seed, 3, 0.45, 1.1, x, y, z);
                h = (shape - 0.5f) * 0.38f + (folds - 0.5f) * 0.045f;
            }
        }
        float r = radius * (1f + h);
        data[i] = x * r * (rock ? 1.32f - feature * .32f : 1f);
        data[i+1] = y * r * (rock ? .58f + feature * .36f : 1f);
        data[i+2] = z * r * (rock ? 0.89f : 1f);
        data[i+6] = masks.set(land, folds, 0f, 1f).toFloatBits();
    }
}

package orbital.graphics.g3d;

import arc.graphics.*;
import arc.math.*;
import arc.util.noise.*;

/** Samples the same rock, impact basins and ejecta at every viewing distance. */
final class LunarRelief implements LunarGeometry.Surface{
    private final int seed;
    private final float irregularity;
    private final Color low, high;
    private final Color sample = new Color();
    private final float[] impacts = new float[144 * 4];

    LunarRelief(LunarRelief original){
        seed = original.seed;
        irregularity = original.irregularity;
        low = original.low.cpy();
        high = original.high.cpy();
        System.arraycopy(original.impacts, 0, impacts, 0, impacts.length);
    }

    LunarRelief(int seed, float radius, Color tint){
        this.seed = seed;
        irregularity = Mathf.clamp((0.43f - radius) / 0.1f);
        low = Color.valueOf("484751").lerp(tint, 0.16f);
        high = Color.valueOf("d9d5cf").lerp(tint, 0.25f);
        Rand rng = new Rand(10391L * seed);
        for(int i = 0; i < impacts.length; i += 4){
            float y = rng.random(-1f, 1f), angle = rng.random(2f * Mathf.pi);
            float horizontal = Mathf.sqrt(1f - y * y);
            impacts[i] = horizontal * Mathf.cos(angle);
            impacts[i+1] = y;
            impacts[i+2] = horizontal * Mathf.sin(angle);
            impacts[i+3] = i < 24 ? rng.random(0.16f, 0.29f) :
                i < 128 ? rng.random(0.065f, 0.15f) : rng.random(0.027f, 0.066f);
        }
    }

    @Override public void sample(float x, float y, float z, float radius, float[] data, int offset){
        float basin = Simplex.noise3d(seed, 4, 0.53, 1.85, x, y, z);
        float grain = Simplex.noise3d(seed + 59, 3, 0.58, 15.7, x, y, z) - 0.5f;
        float height = (basin - 0.5f) * (0.026f + irregularity * 0.038f) + grain * 0.011f;
        float tone = 0.28f + 0.48f * Mathf.clamp((basin - 0.38f) * 5.5f) + grain * 0.46f;
        for(int i = 0; i < impacts.length; i += 4){
            float r = impacts[i+3];
            float d2 = 2f - 2f * (x * impacts[i] + y * impacts[i+1] + z * impacts[i+2]);
            if(d2 > r * r * 2.56f) continue;
            float d = Mathf.sqrt(Math.max(0f, d2)) / r * (1f + grain * 0.09f);
            float bowl = Mathf.clamp((1f - d * d) * 1.25f);
            float rim = Mathf.clamp(1f - Math.abs(d - 1f) * 4.2f);
            float peak = r > 0.12f ? Mathf.clamp(1f - d * 4f) : 0f;
            height += r * (0.052f * rim * rim - 0.14f * bowl + 0.065f * peak);
            tone += rim * 0.34f - bowl * 0.21f + peak * 0.23f + Mathf.clamp(1.6f - d) * 0.055f;
        }
        float scale = radius * (1f + height);
        data[offset] = scale * x * (1f + irregularity * 0.058f);
        data[offset+1] = scale * y * (0.995f - irregularity * 0.042f);
        data[offset+2] = scale * z;
        data[offset+6] = sample.set(low).lerp(high, Mathf.clamp(tone)).toFloatBits();
    }
}

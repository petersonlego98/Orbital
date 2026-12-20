package orbital.graphics.g3d;

import arc.graphics.Color;
import arc.math.*;
import arc.math.geom.Vec3;
import arc.util.noise.Simplex;
import orbital.content.WorldBiome;
import orbital.type.Planet;
import static orbital.graphics.g3d.VoyageGeometry.*;
import static orbital.graphics.g3d.VoyageGround.reach;

/** Immutable inputs. All scratch data belongs to one CPU build. */
final class VoyageTerrain{
    private static final float first = 5f;
    final WorldBiome biome;
    final boolean air;
    final int seed;
    final float relief, sea;

    VoyageTerrain(Planet world){
        this(world.name.hashCode() % 997, select(world), world.hasAtmosphere);
    }

    private static WorldBiome select(Planet world){
        WorldBiome found = BodyEffects.biome(world);
        return found != null ? found : world.parent == null ? WorldBiome.magma : WorldBiome.ash;
    }

    VoyageTerrain(int seed, WorldBiome biome, boolean air){
        this.seed = seed;
        this.biome = biome;
        this.air = air;
        relief = switch(biome){
            case magma, frost, scarlet -> 34f;
            case sandsea, storm -> 15f;
            case ocean -> 14f;
            case forest -> 20f;
            default -> 26f;
        };
        sea = air && (biome == WorldBiome.ocean || biome == WorldBiome.forest) ? (biome == WorldBiome.ocean ? 0.6f : -1.6f) : -1000f;
    }

    private float noise(int salt, int octaves, float scale, float x, float z){
        return Simplex.noise3d(seed + salt, octaves, 0.5, scale, x, 7.3f + salt, z);
    }

    private float height(float x, float z){
        float r = Mathf.len(x, z), open = Interp.smooth.apply(Mathf.clamp((r - 19f) / 46f));
        if(open <= 0f) return 0f;
        float land = noise(0, 4, 0.012f, x, z), ridge = 1f - Math.abs(noise(3, 4, 0.017f, x, z) - 0.5f) * 2f;
        float h = switch(biome){
            //long dunes with a sharp crest
            case sandsea -> (1f - Math.abs(Mathf.sin(x * 0.045f + z * 0.02f + land * 7f))) * 0.65f + land * 0.4f - 0.25f;
            case ocean -> (land - 0.47f) * 2.3f;
            default -> (land - 0.42f) * 0.9f + ridge * ridge * ridge * 0.85f - 0.12f;
        };
        if(!air){
            //craters instead of valleys
            float bowl = noise(9, 1, 0.034f, x, z);
            h = h * 0.55f + Mathf.clamp((bowl - 0.62f) * 5f) * (bowl > 0.72f ? -0.35f : 0.35f);
        }
        return h * relief * open * (0.5f + 0.75f * Mathf.clamp(r / 190f));
    }

    float[] buildVertices(){
        float[] vertices = new float[(1 + rings * spokes) * stride];
        Vec3 a = new Vec3(), b = new Vec3();
        Color masks = new Color();
        for(int i = 0; i < vertices.length / stride; i++){
            int ring = (i - 1) / spokes;
            float r = i == 0 ? 0f : first * Mathf.pow(reach / first, ring / (rings - 1f)), angle = (i - 1) % spokes * Mathf.PI2 / spokes;
            float x = Mathf.cos(angle) * r, z = Mathf.sin(angle) * r, step = 0.6f + r * 0.02f, h = height(x, z);
            a.set(step * 2f, height(x + step, z) - height(x - step, z), 0f);
            b.set(0f, height(x, z + step) - height(x, z - step), step * 2f);
            b.crs(a).nor();
            int o = i * stride;
            vertices[o] = x;
            //the sea covers whatever is below it
            vertices[o + 1] = Math.max(h, sea);
            vertices[o + 2] = z;
            vertices[o + 3] = b.x;
            vertices[o + 4] = b.y;
            vertices[o + 5] = b.z;
            float cleared = 1f - Interp.smooth.apply(Mathf.clamp((r - 13f) / 16f));
            vertices[o + 6] = masks.set(Mathf.clamp(0.42f + h / relief * 0.55f), noise(21, 3, 0.05f, x, z), cleared, 1f).toFloatBits();
        }
        return vertices;
    }
}

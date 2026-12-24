package orbital.graphics.g3d;

import arc.func.Prov;
import arc.graphics.*;
import orbital.content.WorldBiome;

/** Render thread only. Keep CPU data for the last pair of landscapes, never GL handles. */
final class VoyageGeometry{
    static final int rings = 62, spokes = 112, stride = 7;
    static final short[] indices = topology();
    private static final VoyageGeometry cache = new VoyageGeometry();
    private Entry recent, previous;

    private record Entry(int seed, WorldBiome biome, boolean air, float[] vertices){
        boolean matches(int seed, WorldBiome biome, boolean air){
            return this.seed == seed && this.biome == biome && this.air == air;
        }
    }

    float[] vertices(int seed, WorldBiome biome, boolean air, Prov<float[]> generate){
        if(recent == null || !recent.matches(seed, biome, air)){
            Entry next = previous != null && previous.matches(seed, biome, air) ?
                previous : new Entry(seed, biome, air, generate.get());
            previous = recent;
            recent = next;
        }
        return recent.vertices;
    }

    boolean contains(VoyageTerrain terrain){
        return (recent != null && recent.matches(terrain.seed, terrain.biome, terrain.air)) ||
            (previous != null && previous.matches(terrain.seed, terrain.biome, terrain.air));
    }

    static boolean ready(VoyageTerrain terrain){
        return cache.contains(terrain);
    }

    static void remember(VoyageTerrain terrain, float[] vertices){
        cache.vertices(terrain.seed, terrain.biome, terrain.air, () -> vertices);
    }

    static Mesh mesh(int seed, WorldBiome biome, boolean air, Prov<float[]> generate){
        float[] vertices = cache.vertices(seed, biome, air, generate);
        Mesh result = new Mesh(true, vertices.length / stride, indices.length, VertexAttribute.position3, VertexAttribute.normal, VertexAttribute.color);
        result.setVertices(vertices);
        result.getIndicesBuffer().clear();
        result.getIndicesBuffer().put(indices).flip();
        return result;
    }

    private static short[] topology(){
        short[] indices = new short[spokes * 3 + (rings - 1) * spokes * 6];
        int cursor = 0;
        for(int s = 0; s < spokes; s++){
            int next = (s + 1) % spokes;
            indices[cursor++] = 0;
            indices[cursor++] = (short)(1 + next);
            indices[cursor++] = (short)(1 + s);
            for(int ring = 0; ring < rings - 1; ring++){
                int p = 1 + ring * spokes + s, q = 1 + ring * spokes + next;
                indices[cursor++] = (short)(p);
                indices[cursor++] = (short)(q);
                indices[cursor++] = (short)(p + spokes);
                indices[cursor++] = (short)(q);
                indices[cursor++] = (short)(q + spokes);
                indices[cursor++] = (short)(p + spokes);
            }
        }
        return indices;
    }
}

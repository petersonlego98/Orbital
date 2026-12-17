package orbital.graphics.g3d;

import orbital.content.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WorldReliefTest{
    @Test void rockIsIrregularAndGasIsRound(){
        for(boolean rock : new boolean[]{false, true}){
            var surface = new WorldRelief(42, rock ? WorldBiome.ash : WorldBiome.storm, rock);
            for(int rows : new int[]{30, 112}){
                float[] v = new LunarGeometry(surface, 1f, rows).vertices;
                float min = 2f, max = 0f;
                for(int i = 0; i < v.length; i += LunarGeometry.stride){
                    float r = (float)Math.sqrt(v[i]*v[i] + v[i+1]*v[i+1] + v[i+2]*v[i+2]);
                    assertTrue(v[i]*v[i+3] + v[i+1]*v[i+4] + v[i+2]*v[i+5] > 0f);
                    min = Math.min(min, r);
                    max = Math.max(max, r);
                }
                if(rock) assertTrue(max - min > 0.3f && min > 0.46f && max < 1.65f);
                else assertEquals(0f, max - min, 0.001f);
            }
        }
    }

    @Test void terrainIsStableAtMatchingCoordinatesAcrossDetailLevels(){
        for(WorldBiome biome : WorldBiome.values()){
            var surface = new WorldRelief(76, biome, false);
            var coarse = new LunarGeometry(surface, 1f, 30);
            var fine = new LunarGeometry(surface, 1f, 112);
            for(int k : new int[]{0, 1, 2, 6}){
                int stride = LunarGeometry.stride;
                assertEquals(coarse.vertices[(1 + 14 * 60) * stride + k],
                    fine.vertices[(1 + 55 * 224) * stride + k], 0.0001f);
            }
        }
    }
}

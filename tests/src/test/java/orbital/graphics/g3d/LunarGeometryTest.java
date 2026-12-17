package orbital.graphics.g3d;

import arc.graphics.Color;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LunarGeometryTest{
    @Test void detailAndOrbitHaveValidSurfaces(){
        for(int rows : new int[]{24, 128}){
            LunarGeometry model = new LunarGeometry(new LunarRelief(7, 0.42f, Color.gray), 0.42f, rows);
            float[] v = model.vertices;
            int stride = LunarGeometry.stride;
            assertEquals(12 * rows * (rows - 1), model.indices.length);
            for(short index : model.indices) assertTrue(index >= 0 && index < v.length / stride);
            float min = 1f, max = 0;
            for(int i = 0; i < v.length; i += stride){
                float r = (float)Math.sqrt(v[i]*v[i] + v[i+1]*v[i+1] + v[i+2]*v[i+2]);
                min = Math.min(min, r);
                max = Math.max(max, r);
                assertEquals(1f, v[i+3]*v[i+3] + v[i+4]*v[i+4] + v[i+5]*v[i+5], 0.001f);
                assertTrue(v[i]*v[i+3] + v[i+1]*v[i+4] + v[i+2]*v[i+5] > 0);
            }
            assertTrue(min > 0.36f && max < 0.46f && max - min > 0.01f);
        }
    }

    @Test void stablePerMoon(){
        float[] a = new LunarGeometry(new LunarRelief(7, 0.33f, Color.gray), 0.33f, 24).vertices;
        float[] b = new LunarGeometry(new LunarRelief(7, 0.33f, Color.gray), 0.33f, 24).vertices;
        assertArrayEquals(a, b);
        float[] c = new LunarGeometry(new LunarRelief(88, 0.33f, Color.gray), 0.33f, 24).vertices;
        assertFalse(java.util.Arrays.equals(a, c));
    }
}

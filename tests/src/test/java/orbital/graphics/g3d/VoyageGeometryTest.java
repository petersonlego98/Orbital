package orbital.graphics.g3d;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static orbital.graphics.g3d.VoyageGeometry.*;

class VoyageGeometryTest{
    @Test void boundedCacheReusesRoundTripAndEvictsOlderTerrain(){
        var cache = new VoyageGeometry();
        float[] a = cache.vertices(1, null, true, () -> new float[1]);
        float[] b = cache.vertices(2, null, true, () -> new float[1]);
        assertSame(a, cache.vertices(1, null, true, () -> fail()));
        assertNotSame(a, cache.vertices(1, null, false, () -> new float[1]));
        assertNotSame(b, cache.vertices(2, null, true, () -> new float[1]));
    }

    @Test void topologyClosesTheLastSpokeWithinVertexBounds(){
        assertEquals(spokes * (2 * rings - 1) * 3, indices.length);
        for(short index : indices) assertTrue(index >= 0 && index <= rings * spokes);
        assertEquals(1 + (rings - 1) * spokes, indices[indices.length - 2]);
        assertEquals(rings * spokes, indices[indices.length - 1]);
    }
}

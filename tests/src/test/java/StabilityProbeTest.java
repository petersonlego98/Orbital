import orbital.diagnostics.StabilityProbe;
import orbital.graphics.g3d.VoyageScene;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class StabilityProbeTest{
    @Test void budgetsAndLongHitches(){
        var t = new StabilityProbe.Timing();
        t.record(-1);
        assertEquals(0, t.mean());
        assertEquals(0, t.percentile(95));
        for(long n : new long[]{16666666, 16666667, 33333333, 33333334, 99999999, 100000000, 2400000000L}) t.record(n);
        assertEquals(7, t.count);
        assertEquals(6, t.over60);
        assertEquals(4, t.over30);
        assertEquals(2, t.stalls);
        assertEquals(2400000000L, t.max);
        assertEquals(1000, t.percentile(99));
    }

    @Test void nearestRankAndIndependentStages(){
        var p = new StabilityProbe();
        for(int i = 100; i >= 1; i--) p.frames.record(i * 1000000L);
        assertEquals(95, p.frames.percentile(95));
        assertEquals(99, p.frames.percentile(99));
        assertEquals(50.5, p.frames.mean());
        assertThrows(IllegalArgumentException.class, () -> p.frames.percentile(0));
        assertEquals(0, p.scan.count);
    }

    @Test void closingFramesCannotRecreateGraphics(){
        var scene = new VoyageScene();
        scene.dispose();
        scene.dispose();
        scene.renderAt(1f, 16f, 0.016f);
    }
}

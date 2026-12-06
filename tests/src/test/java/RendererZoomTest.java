import orbital.core.Renderer;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/** The zoom-out limit must be able to fit a whole sector, not just the default view. */
public class RendererZoomTest{

    @Test
    void sectorFitUsesTheTighterScreenAxis(){
        float portrait = Renderer.sectorFitScale(720f, 1600f, 256, 256);
        assertEquals(720f / (256f * 8f), portrait, 0.0001f, "the narrow width limits a square sector");

        float wide = Renderer.sectorFitScale(1600f, 720f, 512, 128);
        assertEquals(Math.min(1600f / (512f * 8f), 720f / (128f * 8f)), wide, 0.0001f);
    }

    @Test
    void unknownDimensionsDoNotChangeTheLimit(){
        assertEquals(0f, Renderer.sectorFitScale(0f, 720f, 256, 256));
        assertEquals(0f, Renderer.sectorFitScale(720f, 720f, 0, 256));
    }
}

import orbital.input.CameraGestures;
import org.junit.jupiter.api.*;

import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The touch camera and the map tap: the pure math in {@link CameraGestures} (hit test, pinch
 * anchor, inertia, bounds, follow box) and the input wiring that uses it.
 */
public class CameraGesturesTest{
    private static final float tile = 8f;

    @Test
    void aTapHitsABuildingOnlyOnItsOwnTiles(){
        //3x3 block centred at (100, 100): its tiles span 88..112
        assertTrue(CameraGestures.onFootprint(100f, 100f, 3, tile, 100f, 100f));
        assertTrue(CameraGestures.onFootprint(100f, 100f, 3, tile, 88.5f, 111.5f));
        //one pixel past the edge is the empty map: the old margin answered up to a tile away
        assertFalse(CameraGestures.onFootprint(100f, 100f, 3, tile, 113f, 100f));
        assertFalse(CameraGestures.onFootprint(100f, 100f, 3, tile, 100f, 87f));
        //the old planetary drill margin (7 tiles) answered here; now it is empty map
        assertFalse(CameraGestures.onFootprint(100f, 100f, 3, tile, 100f + 5 * tile, 100f));
        //1x1 block
        assertTrue(CameraGestures.onFootprint(4f, 4f, 1, tile, 0.5f, 7.5f));
        assertFalse(CameraGestures.onFootprint(4f, 4f, 1, tile, 9f, 4f));
    }

    @Test
    void screenAndWorldRoundTrip(){
        float camera = 500f, screen = 1000f, scale = 4f;
        float world = CameraGestures.screenToWorld(camera, 700f, screen, scale);
        assertEquals(500f + (700f - 500f) / 4f, world, 1e-4f);
        assertEquals(camera, CameraGestures.cameraForAnchor(world, 700f, screen, scale), 1e-4f);
        //the middle of the screen is the camera position
        assertEquals(camera, CameraGestures.screenToWorld(camera, 500f, screen, scale), 1e-4f);
    }

    @Test
    void pinchKeepsThePointBetweenTheFingersInPlace(){
        float screen = 720f, startScale = 3f, camera = 1000f;
        float mid = 600f; //fingers to the right of centre
        float anchor = CameraGestures.screenToWorld(camera, mid, screen, startScale);

        //spread the fingers to twice the distance: twice the scale
        float scale = CameraGestures.pinchScale(startScale, 100f, 200f, 0.5f, 10f);
        assertEquals(6f, scale, 1e-4f);
        float next = CameraGestures.cameraForAnchor(anchor, mid, screen, scale);
        //the anchored world point is still under the fingers' midpoint
        assertEquals(anchor, CameraGestures.screenToWorld(next, mid, screen, scale), 1e-3f);
        //and the camera moved towards it (zooming in to the right moves the view right)
        assertTrue(next > camera);

        //moving both fingers together pans by the same screen amount, 1:1
        float panned = CameraGestures.cameraForAnchor(anchor, mid + 60f, screen, scale);
        assertEquals(-60f / scale, panned - next, 1e-3f);
    }

    @Test
    void pinchRespectsTheZoomLimits(){
        assertEquals(10f, CameraGestures.pinchScale(4f, 100f, 1000f, 0.5f, 10f), 1e-4f);
        assertEquals(0.5f, CameraGestures.pinchScale(4f, 1000f, 10f, 0.5f, 10f), 1e-4f);
        //degenerate distances keep the starting scale instead of dividing by zero
        assertEquals(4f, CameraGestures.pinchScale(4f, 0f, 100f, 0.5f, 10f), 1e-4f);
    }

    @Test
    void inertiaIsLightAndStopsQuickly(){
        //a quick flick: 1500 px/s on a 720 px wide screen, at 0.25 world units per pixel
        float velocity = CameraGestures.flingVelocity(1500f, 0.25f, 720f);
        //moves against the finger, with only part of the release speed
        assertTrue(velocity < 0f);
        assertEquals(-1500f * CameraGestures.flingShare * 0.25f, velocity, 1e-3f);

        //an absurd flick is capped
        assertEquals(-CameraGestures.maxFlingScreens * 720f * CameraGestures.flingShare * 0.25f,
            CameraGestures.flingVelocity(1e7f, 0.25f, 720f), 1e-2f);

        //simulate 60 fps: the glide must be over in under half a second, and short
        float v = velocity, travelled = 0f, time = 0f;
        while(v != 0f && time < 5f){
            travelled += Math.abs(v) / 60f;
            v = CameraGestures.inertiaStep(v, 1f / 60f);
            time += 1f / 60f;
        }
        assertEquals(0f, v, "the glide must come to a full stop");
        assertTrue(time < 0.5f, "glide lasted " + time + "s");
        //total travel ~ v0 * tau: a few screens of world at most
        assertTrue(travelled < Math.abs(velocity) * CameraGestures.inertiaSeconds * 1.25f, "travelled " + travelled);
    }

    @Test
    void cameraStaysOverTheMap(){
        //quarter-view margin past each edge, as the drag always allowed
        assertEquals(-50f, CameraGestures.clampAxis(-500f, 200f, 1000f), 1e-4f);
        assertEquals(1050f, CameraGestures.clampAxis(5000f, 200f, 1000f), 1e-4f);
        assertEquals(400f, CameraGestures.clampAxis(400f, 200f, 1000f), 1e-4f);
    }

    @Test
    void followBoxMovesByTheOvershootWithoutLag(){
        //inside the box the camera does not move
        assertEquals(100f, CameraGestures.followBox(100f, 120f, 50f), 1e-4f);
        //past it the ship stays exactly on the box edge, in the same frame
        assertEquals(130f, CameraGestures.followBox(100f, 180f, 50f), 1e-4f);
        assertEquals(70f, CameraGestures.followBox(100f, 20f, 50f), 1e-4f);
    }

    /** The tap path: one hit test, no margin, no "nearest configurable" search. */
    @Test
    void buildingTapsResolveInOnePlace() throws Exception{
        String handler = read("core/src/orbital/input/InputHandler.java");
        String mobile = read("core/src/orbital/input/MobileInput.java");
        String desktop = read("core/src/orbital/input/DesktopInput.java");
        assumeTrue(handler != null && mobile != null && desktop != null, "sources not reachable from this working directory");

        assertTrue(handler.contains("public @Nullable Building tapBuilding(float worldx, float worldy)"));
        assertFalse(handler.contains("nearbyConfigurable"), "no search for a building near the tap");
        assertFalse(handler.contains("buildingAtVisual"), "no sprite-overflow margin around buildings");
        assertTrue(mobile.contains("Building visual = tapBuilding(worldx, worldy);"));
        assertTrue(mobile.contains("ui.hudfrag.awaitingMapOrder()"), "a tablet order owns the next map tap");
        //BlueStacks: the building answers the release, not the touch-down that may start a drag
        assertTrue(desktop.contains("tileTapped(tapBuilding(world.x, world.y));"));
        assertTrue(desktop.contains("(touchscreen() || !tileTapped(selected.build))"));
    }

    /** Pan, pinch and fling go through the shared, lag-free camera code on both layouts. */
    @Test
    void cameraGesturesHaveNoEasing() throws Exception{
        String handler = read("core/src/orbital/input/InputHandler.java");
        String mobile = read("core/src/orbital/input/MobileInput.java");
        String desktop = read("core/src/orbital/input/DesktopInput.java");
        String renderer = read("core/src/orbital/core/Renderer.java");
        assumeTrue(handler != null && mobile != null && desktop != null && renderer != null, "sources not reachable from this working directory");

        assertTrue(renderer.contains("public void setScaleImmediate(float scl)"));
        assertTrue(handler.contains("renderer.setScaleImmediate(CameraGestures.pinchScale("), "pinch zoom is applied at once");
        assertTrue(handler.contains("public void zoomAt(float screenX, float screenY, float newScale)"), "wheel zooms towards the cursor");
        assertTrue(mobile.contains("dragDelta(x, y, deltaX, deltaY, panDelta)") && desktop.contains("dragDelta(x, y, deltaX, deltaY, panDelta)"),
            "both layouts drag 1:1 from the touch-down point");
        assertFalse(mobile.contains("lerp(Tmp.v3.set(targetX, targetY), 0.25f)"), "the follow box has no easing");
        assertFalse(mobile.contains("Core.camera.position.lerp(Tmp.v3.set(unit.getX(), unit.getY()), 0.25f)"), "8x8 follow has no easing");
        assertTrue(mobile.contains("if(analogActive && !was) cameraHeld = false;"), "steering again resumes the follow camera");
    }

    private static String read(String relative) throws Exception{
        for(Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()){
            Path candidate = dir.resolve(relative);
            if(Files.isRegularFile(candidate)) return Files.readString(candidate);
        }
        return null;
    }
}

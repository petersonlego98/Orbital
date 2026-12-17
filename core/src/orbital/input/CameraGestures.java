package orbital.input;

/**
 * Pure math behind the touch camera and the map tap, kept free of engine state so it can be
 * tested headlessly. Screen coordinates are the input ones (origin bottom-left, Y up, the same
 * values {@code Core.input.mouseWorld(x, y)} takes); {@code scale} is screen pixels per world
 * unit, i.e. {@code graphics.getWidth() / camera.width}.
 */
public final class CameraGestures{
    /** Share of the finger's release speed the camera keeps gliding with. */
    public static final float flingShare = 0.6f;
    /** Time constant of the glide decay, in seconds: the glide is gone in about 3x this. */
    public static final float inertiaSeconds = 0.1f;
    /** Below this speed (world units per second) the glide stops outright. */
    public static final float inertiaStopSpeed = 8f;
    /** Upper bound of the glide speed, in screen widths per second, so a wild flick stays readable. */
    public static final float maxFlingScreens = 2.5f;

    private CameraGestures(){
    }

    /** @return the world coordinate under a screen coordinate, on one axis. */
    public static float screenToWorld(float camera, float screen, float screenSize, float scale){
        return camera + (screen - screenSize / 2f) / scale;
    }

    /** @return the camera coordinate that puts {@code anchorWorld} under {@code screen}, on one axis. */
    public static float cameraForAnchor(float anchorWorld, float screen, float screenSize, float scale){
        return anchorWorld - (screen - screenSize / 2f) / scale;
    }

    /**
     * Keeps the camera centre within the map plus a quarter of the view on each side, the same
     * margin the drag has always used, so the edge of the map can be brought to mid-screen but the
     * map can never be lost off screen.
     */
    public static float clampAxis(float camera, float viewSize, float worldSize){
        float min = -viewSize / 4f, max = worldSize + viewSize / 4f;
        if(min > max) return worldSize / 2f;
        return Math.max(min, Math.min(max, camera));
    }

    /** @return the pinch scale: the starting scale times the finger spread ratio, inside the limits. */
    public static float pinchScale(float startScale, float startDistance, float distance, float minScale, float maxScale){
        if(startDistance <= 0f || distance <= 0f) return Math.max(minScale, Math.min(maxScale, startScale));
        return Math.max(minScale, Math.min(maxScale, startScale * distance / startDistance));
    }

    /**
     * @return the camera glide speed (world units per second) for a fling of {@code screenVelocity}
     * pixels per second; the camera moves against the finger, like the drag.
     */
    public static float flingVelocity(float screenVelocity, float worldPerPixel, float screenSize){
        float limit = maxFlingScreens * screenSize;
        float clamped = Math.max(-limit, Math.min(limit, screenVelocity));
        return -clamped * flingShare * worldPerPixel;
    }

    /** @return the glide speed after {@code seconds}: exponential decay, zero once it is negligible. */
    public static float inertiaStep(float velocity, float seconds){
        if(seconds <= 0f) return velocity;
        float next = velocity * (float)Math.exp(-seconds / inertiaSeconds);
        return Math.abs(next) < inertiaStopSpeed ? 0f : next;
    }

    /**
     * @return whether a world point falls on a building's own tiles: a square of
     * {@code size} tiles centred on the building. Taps beside the footprint never select it.
     */
    public static boolean onFootprint(float buildX, float buildY, int size, float tileSize, float worldX, float worldY){
        float half = size * tileSize / 2f;
        return Math.abs(worldX - buildX) <= half && Math.abs(worldY - buildY) <= half;
    }

    /**
     * Camera that keeps a ship inside a box in the middle of the view, without lag: when the
     * ship leaves the box the camera moves by exactly the overshoot, so the ship stays on the box
     * edge instead of being chased by an easing curve.
     */
    public static float followBox(float camera, float target, float limit){
        float offset = target - camera;
        if(offset > limit) return target - limit;
        if(offset < -limit) return target + limit;
        return camera;
    }
}

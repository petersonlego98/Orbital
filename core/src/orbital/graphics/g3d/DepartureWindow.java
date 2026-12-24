package orbital.graphics.g3d;

/** Only the opening fade can borrow frames, even if the trip clock stops or rewinds. */
final class DepartureWindow{
    static final float fade = 0.05f;
    private long start;
    private boolean started, closed;

    boolean allows(float seconds, float launchDuration, long now){
        if(!started){
            start = now;
            started = true;
        }
        float limit = Math.min(0.25f, launchDuration * fade);
        if(seconds < 0 || seconds >= limit || now - start >= limit * 1_000_000_000d) closed = true;
        return !closed;
    }
}

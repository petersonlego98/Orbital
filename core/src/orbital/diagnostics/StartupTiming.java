package orbital.diagnostics;

/** Elapsed time from activity creation, enabled only in the isolated startup test. */
public final class StartupTiming{
    private static long origin;
    private static final StringBuilder stages = new StringBuilder();

    public static void start(){
        stages.setLength(0);
        origin = System.nanoTime();
    }

    public static synchronized void mark(String stage){
        if(origin != 0) stages.append(' ').append(stage).append('=').append((System.nanoTime() - origin) / 1_000_000);
    }

    public static synchronized void previews(int bundled, int missing){
        if(origin != 0) stages.append(" bundled=").append(bundled).append(" missing=").append(missing);
    }

    public static boolean enabled(){
        return origin != 0;
    }

    public static synchronized void page(String name, long nanos, boolean storage){
        if(origin != 0) stages.append(storage ? " rows_" : " arc_").append(name).append('=').append(nanos / 1_000_000);
    }

    public static synchronized void atlas(long elapsed, long async, long upload, int pages, int hits){
        if(origin == 0) return;
        stages.append(" atlasMs=").append(elapsed / 1_000_000)
            .append(" pageWaitMs=").append(async / 1_000_000)
            .append(" uploadMs=").append(upload / 1_000_000)
            .append(" pages=").append(pages).append(" hits=").append(hits);
    }

    public static synchronized String finish(){
        origin = 0;
        return stages.toString();
    }
}

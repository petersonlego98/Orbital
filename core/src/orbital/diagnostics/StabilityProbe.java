package orbital.diagnostics;

/** Render-thread diagnostics. Disabled unless a local benchmark explicitly installs a probe. */
public final class StabilityProbe{
    public static StabilityProbe active;
    public final Timing frames = new Timing(), scan = new Timing(), transition = new Timing(), scene = new Timing();
    public final long[] prepTimes = new long[9];
    public int prepSteps, statusFormats, countdownFormats;
    public long frameScene, frameScan;
    public String scenePhase;
    public boolean changing;
    public long prepMax;
    public long sendTime, dialogTime, peakTime, firstFrame, firstDraw;
    public boolean coronaDecoded, preparedFx, preparedGround;
    public long mapClouds, mapGrid, mapAtmosphere, mapEffects;
    public long mapRequest, firstDetail;
    public int previewFrames;

    public static void mapDetail(boolean detailed){
        var p = active;
        if(p == null || p.mapRequest == 0 || p.firstDetail != 0) return;
        if(detailed) p.firstDetail = System.nanoTime() - p.mapRequest;
        else p.previewFrames++;
    }

    public long mapOpen, mapStart, mapOpaque, mapAir, mapPortal, mapEnd, models, ground, fx;
    public int sectors, pending, opened, released;

    /** Fixed memory, 0.1 ms buckets up to 1 second. Max and budget counters remain exact. */
    public static final class Timing{
        private final int[] histogram = new int[10001];
        public long total, max;
        public int count, over30, over60, stalls;

        public void record(long nanos){
            if(nanos < 0) return;
            histogram[(int)(Math.min(nanos, 1000000000L) / 100000L)]++;
            count++;
            total += nanos;
            max = Math.max(max, nanos);
            if(nanos > 33333333L) over30++;
            if(nanos > 16666666L) over60++;
            if(nanos >= 100000000L) stalls++;
        }

        public double percentile(int percent){
            if(percent < 1 || percent > 100) throw new IllegalArgumentException("percent");
            long rank = (count * (long)percent + 99) / 100;
            for(int i = 0; i < histogram.length; i++){
                rank -= histogram[i];
                if(rank <= 0) return i / 10.0;
            }
            return 0;
        }

        public double mean(){
            return count == 0 ? 0 : total / 1000000.0 / count;
        }
    }
}

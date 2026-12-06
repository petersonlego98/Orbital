package orbital.diagnostics;

import arc.*;
import arc.util.*;
import orbital.core.*;

/**
 * Opt-in periodic record of frame timing and every {@link PerfCounter}, used to compare
 * engine changes on real hardware. Enable with {@code -Dorbital.perfrecord=1}; pass an integer
 * to change the sampling interval in frames (default 30).
 *
 * <p>The recorder registers an {@link arc.ApplicationListener} like {@link CpuProfiler}, so it
 * also samples while a sector loads or the player stays in the menu, where gameplay events do
 * not fire. With the property absent it is a complete no-op: normal clients and headless tests
 * keep their current behaviour.</p>
 */
public final class PerfRecorder{
    private static final int defaultIntervalFrames = 30;

    private PerfRecorder(){
    }

    /** Starts the sampling listener when the {@code orbital.perfrecord} system property is set. */
    public static void maybeStart(){
        String prop = System.getProperty("orbital.perfrecord");
        if(prop == null) return;

        int parsedInterval = defaultIntervalFrames;
        try{
            int parsed = Integer.parseInt(prop);
            if(parsed > 0) parsedInterval = parsed;
        }catch(NumberFormatException ignored){
        }
        final int intervalFrames = parsedInterval;

        final long[] lastTime = {0};
        final long[] frame = {0};
        Core.app.addListener(new arc.ApplicationListener(){
            @Override public void update(){
                long now = Time.millis();
                if(++frame[0] % intervalFrames != 0) return;

                long delta = lastTime[0] == 0 ? 0L : now - lastTime[0];
                lastTime[0] = now;

                StringBuilder line = new StringBuilder("[perfrecord] frame=")
                    .append(Core.graphics.getFrameId()).append(" dt_ms=").append(delta)
                    .append(" fps=").append(Core.graphics.getFramesPerSecond());
                for(PerfCounter counter : PerfCounter.all){
                    line.append(' ').append(counter.name()).append('=')
                        .append(String.format("%.2f", counter.valueMs()));
                }
                Log.info(line.toString());
            }
        });
        Log.info("[perfrecord] enabled, sampling every ~@ frames", intervalFrames);
    }
}

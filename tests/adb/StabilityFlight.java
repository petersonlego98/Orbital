package orbital.ui.dialogs;

import android.os.Debug;
import android.util.Log;
import orbital.diagnostics.StabilityProbe;
import java.util.Locale;

/** Keep only two samples per trip. Format and log after the measurement. */
final class StabilityFlight{
    private long cpu = Debug.threadCpuTimeNanos();
    private final Peak middle = new Peak(), moving = new Peak();

    void record(long at, long duration, StabilityProbe p){
        long now = Debug.threadCpuTimeNanos();
        if(at >= 1_000_000_000L && p.frameScene > 0) moving.sample(at, duration, now - cpu, p);
        if(at >= 10_000_000_000L && at <= 12_000_000_000L) middle.sample(at, duration, now - cpu, p);
        cpu = now;
        p.frameScene = p.frameScan = 0;
        p.scenePhase = null;
        p.changing = false;
    }

    void report(String phase, StabilityProbe p){
        Log.i(StabilityReport.tag, "countdown=" + phase + " formats=" + p.countdownFormats);
        if(p.countdownFormats == 0 || p.countdownFormats > 21) throw new IllegalStateException("Countdown refresh " + phase);
        middle.print("middle", phase, p.statusFormats);
        moving.print("moving", phase, p.statusFormats);
    }

    private static final class Peak{
        long at, duration, cpu, draw, scan;
        String act;
        boolean change;

        void sample(long time, long frame, long thread, StabilityProbe p){
            if(frame <= duration) return;
            at = time;
            duration = frame;
            cpu = thread;
            draw = p.frameScene;
            scan = p.frameScan;
            act = p.scenePhase;
            change = p.changing;
        }

        void print(String window, String phase, int formats){
            Log.i(StabilityReport.tag, String.format(Locale.ROOT,
                "%s=%s at=%.2f frame=%.2f cpu=%.2f draw=%.2f scan=%.2f act=%s change=%b formats=%d",
                window, phase, at/1e6, duration/1e6, cpu/1e6, draw/1e6, scan/1e6, act, change, formats));
        }
    }
}

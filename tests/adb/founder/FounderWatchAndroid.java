package orbital.android;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Real Android message queue, simulated billing outcomes. No purchase activity. */
public final class FounderWatchAndroid{
    public static void main(String[] args){
        Looper.prepare();
        Handler handler = new Handler(Looper.myLooper());
        long start = SystemClock.uptimeMillis();
        FounderWatch.Timer timer = new FounderWatch.Timer(){
            public void post(Runnable task, long delay){ handler.postDelayed(task, delay); }
            public void remove(Runnable task){ handler.removeCallbacks(task); }
        };
        FounderWatch closed = new FounderWatch(timer, () -> { throw new AssertionError("closed"); });
        closed.onStatus("VERIFIED", false);
        closed.cancel();
        FounderWatch active = new FounderWatch(timer, () -> {
            long elapsed = SystemClock.uptimeMillis() - start;
            if(elapsed < 30000) throw new AssertionError("early refresh");
            System.out.println("PASS Android refresh after " + elapsed + " ms");
            Looper.myLooper().quit();
        });
        active.onStatus("VERIFIED", false);
        handler.postDelayed(() -> { throw new AssertionError("timeout"); }, 45000);
        Looper.loop();
    }
}

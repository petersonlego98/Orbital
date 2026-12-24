package orbital.android;

import android.app.Activity;
import android.opengl.GLES20;
import android.util.Log;

/** Check Arc's current context on its GL thread, then inspect the attached decor on the UI thread. */
public final class StabilityStartup{
    private static final String tag = "OrbitalStability";

    private static boolean measured;

    public static void check(Activity app){
        long requested = Math.round(Double.parseDouble(app.getIntent().getStringExtra("requested")) * 1000);
        long loaded = android.os.SystemClock.elapsedRealtime() - requested;
        arc.Events.run(orbital.game.EventType.Trigger.uiDrawEnd, () -> {
            if(measured) return;
            measured = true;
            long total = android.os.SystemClock.elapsedRealtime() - requested;
            try(var reader = new java.io.BufferedReader(new java.io.FileReader("/proc/self/status"))){
                for(String line; (line = reader.readLine()) != null; ){
                    if(line.startsWith("VmHWM:")) Log.i(tag, "peakRSS=" + line.substring(6).trim());
                }
            }catch(java.io.IOException unavailable){
                Log.i(tag, "peakRSS=unavailable");
            }
            Log.i(tag, "startupMs=" + total + " client=" + loaded + " firstUi=" + (total - loaded) +
                " welcome=" + orbital.ui.fragments.WelcomeFragment.showing() + orbital.diagnostics.StartupTiming.finish());
            verify(app);
        });
    }

    private static void verify(Activity app){
        String renderer = GLES20.glGetString(GLES20.GL_RENDERER);
        String version = GLES20.glGetString(GLES20.GL_VERSION);
        String home = "com.bluestacks.launcher.activity.HomeActivity";
        boolean policy = LauncherWindow.affected(28, "x86_64", home)
            && !LauncherWindow.affected(29, "x86_64", home)
            && !LauncherWindow.affected(28, "arm64-v8a", home)
            && !LauncherWindow.affected(28, "x86_64", null)
            && !LauncherWindow.affected(28, "x86_64", "com.android.launcher3.Launcher");
        app.runOnUiThread(() -> {
            var decor = app.getWindow().getDecorView();
            boolean accelerated = decor.isHardwareAccelerated();
            boolean expected = app.getIntent().getBooleanExtra("startup", false);
            boolean ok = decor.isAttachedToWindow() && accelerated == expected && policy &&
                renderer != null && !renderer.isEmpty() && version != null && version.contains("OpenGL ES");
            Log.i(tag, (ok ? "PASS " : "FAIL ") + "startup hwui=" + accelerated +
                " policy=" + policy + " renderer=" + renderer + " version=" + version);
        });
    }
}

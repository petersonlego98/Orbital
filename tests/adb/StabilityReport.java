package orbital.ui.dialogs;

import android.app.Activity;
import android.content.*;
import android.os.*;
import android.util.Log;
import java.util.Locale;
import orbital.diagnostics.StabilityProbe;
import orbital.diagnostics.StabilityProbe.Timing;

final class StabilityReport{
    static final String tag = "OrbitalStability";

    static void sensors(Activity app, String phase){
        Intent b = app.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int temp = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
        int plugged = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1);
        int thermal = Build.VERSION.SDK_INT >= 29 ? ((PowerManager)app.getSystemService(Context.POWER_SERVICE)).getCurrentThermalStatus() : -1;
        Log.i(tag, "sensors phase=" + phase + " pssKB=" + Debug.getPss() + " nativeKB=" + Debug.getNativeHeapAllocatedSize()/1024
            + " battery=" + level + " tempTenths=" + temp + " plugged=" + plugged + " thermal=" + thermal);
    }

    static void summary(String phase, StabilityProbe p){
        if(p.prepSteps > 0) Log.i(tag, "warm=" + phase + " steps=" + p.prepSteps + " maxMs=" + p.prepMax/1e6 + " stepsUs=" + java.util.Arrays.toString(p.prepTimes));
        if(p.opened != 0){
            Log.i(tag, String.format(Locale.ROOT,
                "launch=%s send=%.2f dialog=%.2f draw=%.2f frame=%.2f peakAt=%.2f preparedFx=%b preparedGround=%b",
                phase, p.sendTime/1e6, p.dialogTime/1e6, p.firstDraw/1e6, p.firstFrame/1e6, p.peakTime/1e6, p.preparedFx, p.preparedGround));
        }
        if(p.mapEnd != 0){
            long other = p.mapAir - p.mapOpaque - p.mapClouds - p.mapGrid - p.mapAtmosphere - p.mapEffects;
            Log.i(tag, String.format(Locale.ROOT,
                "layers=%s clouds=%.2f grid=%.2f atmosphere=%.2f effects=%.2f other=%.2f coronaDecoded=%b",
                phase, p.mapClouds/1e6, p.mapGrid/1e6, p.mapAtmosphere/1e6, p.mapEffects/1e6, other/1e6, p.coronaDecoded));
        }
        if(p.mapOpen != 0 || p.opened != 0){
            Log.i(tag, String.format(Locale.ROOT,
                "cold=%s show=%.2f sky=%.2f opaque=%.2f air=%.2f portal=%.2f finish=%.2f fx=%.2f models=%.2f ground=%.2f",
                phase, p.mapOpen/1e6, p.mapStart/1e6, (p.mapOpaque-p.mapStart)/1e6, (p.mapAir-p.mapOpaque)/1e6,
                (p.mapPortal-p.mapAir)/1e6, (p.mapEnd-p.mapPortal)/1e6, p.fx/1e6, p.models/1e6, p.ground/1e6));
        }
        Timing f = p.frames;
        Log.i(tag, String.format(Locale.ROOT,
            "phase=%s seconds=%.2f frames=%d fps=%.1f p50=%.1f p95=%.1f p99=%.1f max=%.2f over30=%d over60=%d stalls=%d scans=%d sectors=%d pending=%d scanMean=%.4f scanMax=%.3f sceneFrames=%d sceneMean=%.3f changes=%d changeMean=%.3f changeMax=%.3f opened=%d released=%d",
            phase, f.total / 1e9, f.count, f.mean() == 0 ? 0 : 1000 / f.mean(), f.percentile(50), f.percentile(95),
            f.percentile(99), f.max / 1e6, f.over30, f.over60, f.stalls, p.scan.count, p.sectors, p.pending,
            p.scan.mean(), p.scan.max / 1e6, p.scene.count, p.scene.mean(), p.transition.count, p.transition.mean(),
            p.transition.max / 1e6, p.opened, p.released));
    }
}

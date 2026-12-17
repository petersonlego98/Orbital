package orbital.android.acceleration;

import android.app.Activity;
import android.os.*;
import android.util.Log;

/** Standalone emulator Activity for testing both the platform thermal service and the EGL pass. */
public final class SmokeActivity extends Activity{
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        new Thread(() -> {
            try{
                PowerManager power = getSystemService(PowerManager.class);
                int status = power.getCurrentThermalStatus();
                int budget = new ThermalMonitor(power).limit(1400);
                Log.i("OrbitalSmoke","Thermal status "+status+" budget "+budget);
                ParticleSmoke.check(budget > 0 && budget <= 1400,"invalid thermal limit");
                if(status >= 3) ParticleSmoke.check(budget <= 700,"expected thermal reduction");
                ParticleSmoke.assets = getAssets();
                ParticleSmoke.main(new String[0]);
                Log.i("OrbitalSmoke","PASS");
            }catch(Throwable e){
                Log.e("OrbitalSmoke","FAIL",e);
            }finally{
                runOnUiThread(this::finish);
            }
        }).start();
    }
}

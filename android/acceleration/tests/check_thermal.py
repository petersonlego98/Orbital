"""Exercise ThermalMonitor with a deterministic clock and a fake Android power service."""
from pathlib import Path
import subprocess
import tempfile

stubs = {
    'Build': 'public static class VERSION { public static int SDK_INT; }',
    'SystemClock': 'public static long time; public static long elapsedRealtime(){return time;}',
    'PowerManager': """
        public int status, reads, forecasts;
        public float headroom;
        public int getCurrentThermalStatus(){reads++; return status;}
        public float getThermalHeadroom(int seconds){
            if(seconds != 10) throw new AssertionError();
            forecasts++;
            if(headroom < 0) throw new IllegalStateException();
            return headroom;
        }
    """
}

test = """
package orbital.android.acceleration;
import android.os.*;
public class ThermalCheck{
    public static void main(String[] args){
        PowerManager power = new PowerManager();
        ThermalMonitor monitor = new ThermalMonitor(power);
        Build.VERSION.SDK_INT = 28;
        assert monitor.limit(1400) == 1400 && power.reads == 0;
        Build.VERSION.SDK_INT = 29;
        power.status = 2;
        assert monitor.limit(1400) == 1050 && power.forecasts == 0;
        Build.VERSION.SDK_INT = 34;
        power.headroom = 1.1f;
        SystemClock.time = 10999;
        assert monitor.limit(1400) == 1050 && power.reads == 1;
        SystemClock.time++;
        assert monitor.limit(1400) == 350 && power.forecasts == 1;
        power.status = 0;
        power.headroom = Float.NaN;
        for(int i=0; i<6; i++){
            SystemClock.time += 11000;
            assert monitor.limit(1400) == new int[]{350,700,700,1050,1050,1400}[i];
        }
        power.status = 3;
        power.headroom = -1f;
        SystemClock.time += 11000;
        assert monitor.limit(1400) == 700;
        assert new ThermalMonitor(null).limit(1400) == 1400;
        System.out.println("Thermal monitor OK");
    }
}
"""

with tempfile.TemporaryDirectory() as temp:
    folder = Path(temp)
    for name, body in stubs.items():
        (folder / (name + '.java')).write_text('package android.os; public class '+name+'{'+body+'}')
    (folder/'ThermalCheck.java').write_text(test)
    subprocess.run(['javac','-proc:none','-d',temp,*folder.glob('*.java'),
                    'core/src/orbital/engine/particles/ThermalBudget.java',
                    'android/src/orbital/android/acceleration/ThermalMonitor.java'], check=True)
    subprocess.run(['java','-ea','-cp',temp,'orbital.android.acceleration.ThermalCheck'], check=True)

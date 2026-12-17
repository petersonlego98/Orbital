package orbital.android.acceleration;

import android.os.*;
import orbital.engine.particles.ThermalBudget;

/** Render-thread polling avoids keeping an Activity or callbacks alive after recreation. */
final class ThermalMonitor{
    private final PowerManager power;
    private final ThermalBudget budget = new ThermalBudget();
    private long next;
    private int status;

    ThermalMonitor(PowerManager power){
        this.power = power;
    }

    int limit(int requested){
        if(power == null || Build.VERSION.SDK_INT < 29) return requested;
        long now = SystemClock.elapsedRealtime();
        if(now >= next){
            next = now + 11000;
            try{
                status = power.getCurrentThermalStatus();
                float forecast = Build.VERSION.SDK_INT >= 30 ? power.getThermalHeadroom(10) : Float.NaN;
                budget.sample(status, forecast);
            }catch(RuntimeException unavailable){
                budget.sample(status, Float.NaN);
            }
        }
        return budget.limit(requested);
    }
}

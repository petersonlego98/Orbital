package orbital.ui.dialogs;

import android.util.Log;
import orbital.content.Planets;
import orbital.diagnostics.StabilityProbe;
import orbital.type.Planet;
import orbital.ui.fragments.WelcomeFragment;
import static orbital.Vars.*;
import static orbital.ui.dialogs.StabilityReport.*;

/** Exercise the menu without loading a campaign sector. Only installed in the isolated APK. */
final class StabilityMenuMap implements Runnable{
    private final Planet[] route = {null, Planets.qatia, Planets.lumen, Planets.krios0, Planets.qatia};
    private int index = -1;
    private long start, previous, first, worst, worstAt;
    private boolean done;
    private String phase;

    private void begin(){
        first = worst = worstAt = 0;
        Planet body = route[++index];
        phase = "menu" + index + "-" + (body == null ? "system" : body.name);
        var p = StabilityProbe.active = new StabilityProbe();
        previous = start = p.mapRequest = System.nanoTime();
        if(body == null) ui.planet.show();
        else ui.planet.viewPlanet(body, false);
        p.mapOpen = System.nanoTime() - start;
        Log.i(tag, "begin=" + phase);
    }

    @Override public void run(){
        if(done || WelcomeFragment.showing()) return;
        try{
            if(!state.isMenu() || state.rules.sector != null) throw new IllegalStateException("Expected main menu");
            if(index < 0){
                if(mods.hasContentErrors()) throw new IllegalStateException("Content errors");
                Log.i(tag, "menuPrepMaxMs=" + orbital.graphics.g3d.MenuPreparation.peakNanos() / 1e6);
                Log.i(tag, "menuMapReady=" + orbital.graphics.g3d.MenuPreparation.mapReady());
                Log.i(tag, "menuPrepUs" + orbital.graphics.g3d.MenuPreparation.stageMicros());
                Planets.lumen.unlock();
                Planets.krios0.unlock();
                begin();
                return;
            }
            long now = System.nanoTime();
            var p = StabilityProbe.active;
            long elapsed = now - previous;
            if(first == 0) first = elapsed;
            if(elapsed > worst){
                worst = elapsed;
                worstAt = previous - start;
            }
            p.frames.record(elapsed);
            previous = now;
            if(now - start < 5_000_000_000L) return;
            var view = ui.planet.state;
            summary(phase, p);
            Log.i(tag, "menuFrame=" + phase + " firstMs=" + first / 1e6 + " worstAtMs=" + worstAt / 1e6);
            Log.i(tag, "menuDetail=" + phase + " ms=" + p.firstDetail / 1e6 + " previews=" + p.previewFrames);
            if(p.frames.stalls > 0) throw new IllegalStateException("Map frame exceeded 100 ms " + phase);
            if(!ui.planet.isShown() || p.mapEnd == 0 || view.systemView != (index == 0) ||
                (index > 0 && (view.planet != route[index] || p.firstDetail == 0 || p.previewFrames == 0))){
                throw new IllegalStateException("Missing map or wrong target " + phase);
            }
            if(index + 1 < route.length) begin();
            else{
                done = true;
                StabilityProbe.active = null;
                ui.planet.hide();
                Log.i(tag, "PASS menuMap=" + route.length);
            }
        }catch(Throwable failure){
            done = true;
            StabilityProbe.active = null;
            Log.e(tag, "FAIL " + phase, failure);
        }
    }
}

package orbital.ui.dialogs;

import android.app.Activity;
import android.util.Log;
import arc.*;
import arc.math.geom.Vec3;
import orbital.content.*;
import orbital.core.GameState;
import orbital.diagnostics.StabilityProbe;
import orbital.game.*;
import orbital.ui.fragments.WelcomeFragment;
import static orbital.Vars.*;
import static orbital.ui.dialogs.StabilityReport.*;

/** Test APK only. Run from ClientLoadEvent, after recording activity creation. */
public final class StabilityCheckpoint implements Runnable{
    private final Activity app;
    private final StabilityWorld fixture = new StabilityWorld();
    private final int cycles;
    private final boolean immediate, direct, partial;
    private int step = -1, cycle = 1, delivered;
    private long previous, start, began, sceneAt;
    private boolean done;
    private FreightView view;
    private StabilityFlight flight;
    private String phase;

    public static void run(Activity app, long created){
        if(!"com.orbital.peterson.stabilitytest".equals(app.getPackageName())) return;
        Log.i(tag, "loadedMs=" + (System.nanoTime() - created) / 1000000);
        if(app.getIntent().hasExtra("startup")){
            orbital.android.StabilityStartup.check(app);
            return;
        }
        Events.run(EventType.Trigger.update, app.getIntent().getBooleanExtra("menuMap", false)
            ? new StabilityMenuMap() : new StabilityCheckpoint(app));
    }

    private StabilityCheckpoint(Activity app){
        this.app = app;
        String launch = app.getIntent().getStringExtra("launch");
        partial = "partial".equalsIgnoreCase(launch);
        direct = partial || "early".equalsIgnoreCase(launch);
        immediate = app.getIntent().getBooleanExtra("immediate", false);
        cycles = Math.max(1, Math.min(30, app.getIntent().getIntExtra("cycles", 1)));
    }

    private void begin(int next){
        step = next;
        phase = cycle + "-" + (step == 0 ? "factory" : step == 1 ? "map" : "trip" + (step - 1));
        StabilityProbe.active = new StabilityProbe();
        if(step >= 2) flight = new StabilityFlight();
        sceneAt = 0;
        previous = start = System.nanoTime();
        if(step == 0){
            state.set(GameState.State.playing);
            Core.camera.position.set(400f, 400f);
            // Replenish the isolated fixture between cycles, never in a normal campaign.
            fixture.from.info.freightFuel = FreightFuel.capacity;
        }else if(step == 1){
            StabilityProbe.active.mapRequest = start;
            ui.planet.show();
            ui.planet.lookAt(fixture.from);
            StabilityProbe.active.mapOpen = System.nanoTime() - start;
        }else{
            if(!FreightNetwork.send(fixture.from, fixture.to, Items.copper, 10, 0)){
                throw new IllegalStateException("Freight rejected " + phase);
            }
            StabilityProbe.active.sendTime = System.nanoTime() - start;
            view = new FreightView(fixture.from, fixture.to, fixture.from.info.freight);
            view.show();
            StabilityProbe.active.dialogTime = System.nanoTime() - start - StabilityProbe.active.sendTime;
        }
        Log.i(tag, "begin=" + phase);
    }

    @Override public void run(){
        if(done || WelcomeFragment.showing()) return;
        try{
            if(step == -1){
                long before = System.nanoTime();
                fixture.setup();
                Log.i(tag, "setupMs=" + (System.nanoTime() - before) / 1000000);
                sensors(app, "initial");
                began = System.nanoTime();
                begin(0);
                return;
            }
            long now = System.nanoTime();
            StabilityProbe p = StabilityProbe.active;
            if(step >= 2 && now - previous > p.frames.max) p.peakTime = now - start;
            if(step >= 2 && p.frames.count == 0) p.firstFrame = now - start;
            if(step >= 2 && sceneAt == 0 && p.opened > 0) sceneAt = now - start;
            if(step >= 2) flight.record(now - start, now - previous, p);
            p.frames.record(now - previous);
            previous = now;
            double seconds = (now - start) / 1e9;
            if(step == 1){
                if(seconds < 14) ui.planet.state.camPos.rotate(Vec3.Y, Core.graphics.getDeltaTime() * 20f);
                else if(ui.planet.isShown()) ui.planet.hide();
            }
            if(direct && cycle == 1 && step == 0){
                if(partial ? p.prepSteps < 8 : seconds < 0.25) return;
                if(partial ? p.prepSteps != 8 : p.prepSteps != 0 || seconds >= 0.75){
                    throw new IllegalStateException("Missed launch window");
                }
                Log.i(tag, "directMs=" + (now - start) / 1000000 + " completed=" + p.prepSteps);
                begin(2);
                return;
            }
            boolean early = immediate && cycle == 1 && step == 0;
            if(seconds < (early ? 0.25 : step == 0 ? 22 : step == 1 ? 15 : 21)) return;
            if(early){
                if(p.prepSteps != 0 || seconds >= 0.75) throw new IllegalStateException("Missed immediate window");
                Log.i(tag, "immediateMs=" + (now - start) / 1000000);
                begin(1);
                return;
            }
            if(step == 1){
                Log.i(tag, "detailMs=" + p.firstDetail / 1e6 + " previewFrames=" + p.previewFrames);
                if(p.mapEnd == 0 || p.firstDetail == 0) throw new IllegalStateException("Map detail missing");
            }
            summary(phase, p);
            if(step == 0){
                int belts = fixture.loadedBelts();
                Log.i(tag, "loadedBelts=" + belts);
                if(belts == 0 || p.scan.count == 0) throw new IllegalStateException("Factory not active");
            }
            if(step >= 2){
                flight.report(phase, p);
                Log.i(tag, "scene=" + phase + " renderedByMs=" + sceneAt / 1e6);
                if(direct && cycle == 1 && step == 2 && (sceneAt <= 0 || sceneAt > 500_000_000L ||
                    p.prepSteps != (partial ? 1 : 9) || p.frames.stalls != 0)){
                    throw new IllegalStateException("Direct launch missed budget " + phase);
                }
                if(cycle == 1 && (p.preparedFx != (step == 2) || p.preparedGround != (step == 2))){
                    throw new IllegalStateException("Unexpected launch resource ownership " + phase);
                }
                delivered++;
                if(fixture.from.info.freight != null || view.isShown() || p.opened != 1 || p.released != 1 ||
                    p.transition.count < 3 || fixture.to.info.items.get(Items.copper) != 100 + 10 * delivered ||
                    Team.sharded.core().items.get(Items.copper) != 1000 - 10 * delivered){
                    throw new IllegalStateException("Trip check failed " + phase);
                }
                view = null;
            }
            sensors(app, phase);
            if(step < 4) begin(step + 1);
            else if(cycle < cycles){
                cycle++;
                begin(0);
            }else{
                done = true;
                StabilityProbe.active = null;
                state.set(GameState.State.paused);
                Log.i(tag, "PASS seconds=" + (now - began) / 1000000000L + " deliveries=" + delivered);
            }
        }catch(Throwable failure){
            done = true;
            StabilityProbe.active = null;
            Log.e(tag, "FAIL " + phase, failure);
        }
    }
}

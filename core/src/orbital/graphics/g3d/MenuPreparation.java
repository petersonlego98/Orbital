package orbital.graphics.g3d;

import arc.Core;
import arc.graphics.Pixmap;
import arc.util.Log;
import orbital.Vars;
import java.util.concurrent.*;

/** Decode during the menu, publishing at most one asset per render tick. */
public final class MenuPreparation{
    private record Portal(ModelGeometry geometry, Pixmap pixels){}
    private static CompletableFuture<Portal> pending;
    private static final DetailPreparation detail = new DetailPreparation();
    private static int step;
    private static boolean finished;
    private static final MenuPrepTimes times = new MenuPrepTimes();
    public static boolean groupedPasses;

    public static String stageMicros(){
        return times.report();
    }
    private static MenuMapPasses passes;
    public static boolean warmMap = true;
    private static boolean mapReady;

    public static boolean mapReady(){
        return mapReady;
    }

    private static void releasePasses(){
        if(passes != null) passes.dispose();
        passes = null;
    }

    public static long peakNanos(){
        return times.peak();
    }

    private MenuPreparation(){}

    public static void update(boolean menu){
        if(finished) return;
        if(!menu){
            if(pending != null || detail.busy() || passes != null) clear();
            return;
        }
        long start = System.nanoTime();
        times.begin(step);
        advance();
        times.record(System.nanoTime() - start);
    }

    private static void advance(){
        if(pending == null && !Models3D.portalReady()){
            try{
                pending = CompletableFuture.supplyAsync(() -> new Portal(new ModelGeometry("portal", 1f, 1f),
                    new Pixmap(Core.files.internal("models/portal.png"))), Vars.mainExecutor);
            }catch(RejectedExecutionException ignored){
                finished = true;
                return;
            }
        }
        if(step < 2){
            if(detail.advance(step == 0)) step++;
            return;
        }
        if(step < 5){
            switch(step){
                case 2 -> Model3D.prepareSurface();
                case 3 -> BodyEffects.prepareEffects();
                case 4 -> BodyEffects.prepareCorona();
            }
            step++;
            return;
        }
        if(pending != null){
            if(!pending.isDone()) return;
            try{
                Portal portal = pending.getNow(null);
                try{
                    Models3D.preparePortal(portal.geometry, portal.pixels);
                }finally{
                    portal.pixels.dispose();
                }
            }catch(CompletionException failure){
                Log.warn("Portal preparation skipped: @", failure.getCause());
            }finally{
                pending = null;
            }
            if(!Models3D.portalReady()) finished = true;
            return;
        }
        if(warmMap && Core.app.isAndroid() && Models3D.portalReady() && Vars.ui != null &&
            Vars.ui.planet != null && !Vars.ui.planet.isShown() && Vars.renderer.planets != null){
            try{
                if(passes == null) passes = new MenuMapPasses(groupedPasses);
                if(!passes.advance(times)) return;
                mapReady = true;
            }catch(RuntimeException failure){
                Log.warn("Menu map preparation skipped: @", failure);
            }
        }
        releasePasses();
        finished = true;
    }

    static void clear(){
        releasePasses();
        mapReady = false;
        detail.discard();
        if(pending != null) pending.thenAccept(portal -> portal.pixels.dispose());
        pending = null;
        times.clear();
        step = 0;
        finished = false;
    }
}

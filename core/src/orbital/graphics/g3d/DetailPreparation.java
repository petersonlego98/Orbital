package orbital.graphics.g3d;

import arc.Core;
import arc.graphics.Pixmap;
import arc.util.Log;
import orbital.Vars;
import java.util.concurrent.*;

/** Decode at most one detail map at a time. Texture creation stays on the render thread. */
final class DetailPreparation{
    private CompletableFuture<Pixmap> pending;

    boolean busy(){
        return pending != null;
    }

    boolean advance(boolean rock){
        if(Model3D.detailReady(rock)){
            discard();
            return true;
        }
        if(pending == null){
            var file = Core.files.internal(rock ? "models/detail-rock.png" : "models/detail-metal.png");
            try{
                pending = CompletableFuture.supplyAsync(() -> new Pixmap(file), Vars.mainExecutor);
            }catch(RejectedExecutionException ignored){
                return true;
            }
            return false;
        }
        if(!pending.isDone()) return false;
        try{
            Pixmap pixels = pending.getNow(null);
            try{
                Model3D.uploadDetail(rock, pixels);
            }finally{
                pixels.dispose();
            }
        }catch(CompletionException error){
            Log.warn("Detail preparation skipped: @", error.getCause());
        }finally{
            pending = null;
        }
        return true;
    }

    void discard(){
        if(pending != null){
            pending.thenAccept(Pixmap::dispose);
            pending = null;
        }
    }
}

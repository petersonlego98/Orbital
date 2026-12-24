package orbital.graphics;

import arc.graphics.Pixmap;
import arc.util.Log;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** One decoded page at most. Only the asset loader may take ownership. */
final class AtlasPageQueue{
    private CompletableFuture<Pixmap> pending;
    private String path;
    private boolean closed;

    synchronized void submit(String name, Executor executor, Supplier<Pixmap> decode){
        if(closed || pending != null) return;
        try{
            pending = CompletableFuture.supplyAsync(decode, executor);
            path = name;
        }catch(RejectedExecutionException ignored){
            // The normal loader still owns this dependency.
        }
    }

    Pixmap take(String name){
        CompletableFuture<Pixmap> task;
        synchronized(this){
            if(pending == null || !name.equals(path)) return null;
            task = pending;
            pending = null;
        }
        try{
            return task.join();
        }catch(CompletionException failure){
            Log.warn("Atlas preparation failed for @: @", name, failure.getCause());
            return null;
        }
    }

    synchronized void close(){
        closed = true;
        if(pending != null){
            pending.thenAccept(Pixmap::dispose);
            pending = null;
        }
    }
}

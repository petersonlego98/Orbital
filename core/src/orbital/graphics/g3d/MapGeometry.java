package orbital.graphics.g3d;

import arc.util.Log;
import orbital.Vars;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** One pending close-up outside the campaign. Rapid navigation cannot queue a job per tap. */
public final class MapGeometry{
    private static GenericMesh owner;
    private static CompletableFuture<LunarGeometry> pending;

    private MapGeometry(){}

    static boolean defer(GenericMesh mesh){
        if(CampaignGeometry.owns(mesh)) return CampaignGeometry.defer(mesh);
        if(pending != null){
            if(!pending.isDone()) return true;
            if(owner == mesh) return false;
            clear();
        }
        Supplier<LunarGeometry> builder = mesh instanceof LunarMesh moon ? moon.geometryBuilder() :
            mesh instanceof WorldMesh world ? world.geometryBuilder() : null;
        if(builder == null) return false;
        try{
            pending = CompletableFuture.supplyAsync(builder, Vars.mainExecutor);
            owner = mesh;
            return true;
        }catch(RejectedExecutionException ignored){
            return false;
        }
    }

    static LunarGeometry take(GenericMesh mesh){
        if(CampaignGeometry.owns(mesh)) return CampaignGeometry.take(mesh);
        if(mesh != owner || pending == null || !pending.isDone()) return null;
        try{
            return pending.getNow(null);
        }catch(CompletionException failure){
            Log.warn("Map preparation skipped: @", failure.getCause());
            return null;
        }finally{
            clear();
        }
    }

    public static void clear(){
        pending = null;
        owner = null;
    }
}

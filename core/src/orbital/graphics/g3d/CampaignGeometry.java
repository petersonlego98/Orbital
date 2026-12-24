package orbital.graphics.g3d;

import arc.util.Log;
import orbital.Vars;
import orbital.type.Planet;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Single campaign job, polled on the render thread even between warm-up stages. */
final class CampaignGeometry{
    private static Planet target;
    private static GenericMesh preparedFor;
    private static LunarGeometry prepared;
    private static CompletableFuture<Result> pending;
    private static GenericMesh building;
    private static boolean submitted;
    private record Result(Planet planet, GenericMesh mesh, LunarGeometry geometry, VoyageTerrain terrain, float[] vertices){}


    static void reset(Planet planet){
        target = planet;
        preparedFor = building = null;
        prepared = null;
        submitted = false;
        pending = null;
    }

    static boolean finished(){
        return submitted && pending == null;
    }

    static boolean owns(GenericMesh mesh){
        return target != null && target.mesh == mesh;
    }

    static boolean defer(GenericMesh mesh){
        if(target == null || target.mesh != mesh) return false;
        advance();
        return building == mesh;
    }

    static void advance(){
        Planet planet = target;
        if(planet == null) return;
        if(pending != null && pending.isDone()){
            try{
                Result result = pending.getNow(null);
                if(result.planet == target && result.mesh == target.mesh){
                    preparedFor = result.mesh;
                    prepared = result.geometry;
                    VoyageGeometry.remember(result.terrain, result.vertices);
                }
            }catch(CompletionException failure){
                Log.warn("Scene preparation skipped: @", failure.getCause());
            }
            pending = null;
            building = null;
        }
        if(!submitted && pending == null && planet.mesh != null){
            submitted = true;
            GenericMesh mesh = planet.mesh;
            Supplier<LunarGeometry> builder = mesh instanceof LunarMesh moon ? moon.geometryBuilder() :
                mesh instanceof WorldMesh world ? world.geometryBuilder() : () -> null;
            VoyageTerrain terrain = new VoyageTerrain(planet);
            try{
                pending = CompletableFuture.supplyAsync(() ->
                    new Result(planet, mesh, builder.get(), terrain, terrain.buildVertices()), Vars.mainExecutor);
                building = mesh;
            }catch(RejectedExecutionException ignored){
                // A shutting down executor leaves the ordinary synchronous path available.
            }
        }
    }

    static LunarGeometry take(GenericMesh mesh){
        if(mesh != preparedFor) return null;
        LunarGeometry geometry = prepared;
        prepared = null;
        preparedFor = null;
        return geometry;
    }
}

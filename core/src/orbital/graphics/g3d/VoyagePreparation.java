package orbital.graphics.g3d;

import orbital.diagnostics.StabilityProbe;
import orbital.type.Planet;

/** Render thread only. A scene takes ownership once, including disposal. */
final class VoyagePreparation{
    private static Planet origin;
    private static Fx3D effects;
    private static VoyageGround ground;

    static void prepareEffects(Planet planet){
        clear();
        origin = planet;
        effects = new Fx3D();
    }

    static void prepareGround(Planet planet){
        // Never generate a missing landscape synchronously during warm-up.
        if(origin == planet && effects != null && ground == null && VoyageGeometry.ready(new VoyageTerrain(planet))){
            ground = new VoyageGround(planet);
        }
    }

    static Fx3D effects(Planet planet){
        if(origin != planet || effects == null) return new Fx3D();
        Fx3D result = effects;
        effects = null;
        if(StabilityProbe.active != null) StabilityProbe.active.preparedFx = true;
        return result;
    }

    static VoyageGround ground(Planet planet){
        if(origin != planet || ground == null) return new VoyageGround(planet);
        VoyageGround result = ground;
        ground = null;
        if(StabilityProbe.active != null) StabilityProbe.active.preparedGround = true;
        return result;
    }

    static void clear(){
        if(effects != null) effects.dispose();
        if(ground != null) ground.dispose();
        effects = null;
        ground = null;
        origin = null;
    }
}

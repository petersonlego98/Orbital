package orbital.ui.dialogs;

import orbital.content.*;
import orbital.graphics.g3d.*;
import orbital.graphics.g3d.VoyageScene.*;
import orbital.type.*;

/** The inspected world, or the trip to it: 4 seconds of launch, 10 of space and 5 of landing. */
final class LumenScene{
    final AtlasCamera camera = new AtlasCamera();
    private final VoyageScene voyage = new VoyageScene();
    private Planet from, to;
    private float last;

    void render(float seconds){
        if(camera.inspecting){
            camera.draw();
            return;
        }
        Planet origin = camera.origin, target = camera.view.previewDestination;
        if(from != origin || to != target){
            from = origin;
            to = target;
            voyage.set(origin, sector(origin), target, sector(target));
        }
        float delta = seconds > last && seconds - last < 0.2f ? seconds - last : 0f;
        last = seconds;
        if(seconds < 4f) voyage.render(Phase.launch, seconds / 4f, delta);
        else if(seconds < 14f) voyage.render(Phase.space, (seconds - 4f) / 10f, delta);
        else voyage.render(Phase.landing, Math.min(1f, (seconds - 14f) / 5f), delta);
    }

    void dispose(){
        voyage.dispose();
        from = null;
    }

    private static Sector sector(Planet world){
        return world == Planets.gargantua || world.sectors.isEmpty() ? null : world.getStartSector();
    }
}

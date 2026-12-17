package orbital.ui.dialogs;

import arc.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.event.*;
import orbital.content.*;
import orbital.graphics.g3d.*;
import orbital.type.*;
import static orbital.Vars.*;

final class AtlasCamera extends InputListener{
    final PlanetParams view = new PlanetParams();
    /** Where the trip to the inspected world starts. */
    Planet origin;
    private float yaw, pitch, lastX, lastY;
    boolean inspecting;

    AtlasCamera(){
        view.systemView = true;
        view.alwaysDrawAtmosphere = true;
        view.freightFocus = new Vec3();
    }

    void set(Planet world){
        view.previewDestination = world;
        view.planet = world;
        origin = world.parent == null ? world : world.parent;
        if(world.parent == world.solarSystem && world.solarSystem == Planets.sun) origin = Planets.qatia;
        if(world instanceof ExpeditionWorld body && !body.moon && world.solarSystem != Planets.sun){
            int first = Math.min(90, body.level / 10 * 10);
            origin = ExpeditionAtlas.at(body.level == first ? first + 4 : first);
        }
        yaw = world == Planets.krios0 ? 84f : world.parent != world.solarSystem ? 52f : 44f;
        pitch = 18f;
    }

    @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
        lastX = x;
        lastY = y;
        return inspecting && pointer == 0;
    }

    @Override public void touchDragged(InputEvent event, float x, float y, int pointer){
        if(!inspecting || pointer != 0) return;
        yaw -= (x - lastX) * 260f / Core.graphics.getWidth();
        pitch = Mathf.clamp(pitch + (y - lastY) * 160f / Core.graphics.getHeight(), -76f, 76f);
        lastX = x;
        lastY = y;
    }

    /** Draws the inspected world alone, turned by the drag of the finger. */
    void draw(){
        Planet target = view.previewDestination;
        view.freightFocus.set(target.position);
        if(target.parent == null) view.camPos.set(0f, 0f, 1f);
        else view.camPos.set(target.solarSystem.position).sub(target.position).nor();
        view.camPos.rotate(Vec3.Y, yaw);
        view.camPos.y = Mathf.sinDeg(pitch) / Mathf.cosDeg(pitch);
        view.systemDistance = target.radius * (target == Planets.gargantua ? 6.6f :
            target instanceof ExpeditionWorld body && body.rings ? 4.35f : 3.55f);
        //the field of view is vertical: on an upright phone the sides would be cut
        if(Core.graphics.isPortrait()) view.systemDistance *= 1.5f;
        var camera = renderer.planets.cam;
        float previousNear = camera.near;
        try{
            // The front of a small moon can be less than one unit from the lens.
            camera.near = Math.min(previousNear, target.radius);
            renderer.planets.render(view);
        }finally{
            camera.near = previousNear;
        }
    }
}

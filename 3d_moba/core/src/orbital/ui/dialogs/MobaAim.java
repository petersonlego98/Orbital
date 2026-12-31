package orbital.ui.dialogs;

import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.math.geom.Vec3;
import orbital.game.moba.*;
import orbital.game.moba.MobaMatch.*;
import orbital.graphics.g3d.MobaSceneRenderer;

final class MobaAim{
    private final Vec3 point = new Vec3(), delta = new Vec3();
    private Entity selected;

    void clear(){
        selected = null;
    }

    int id(){
        return selected == null || !selected.alive ? 0 : selected.id;
    }

    private boolean project(MobaSceneRenderer scene, Entity e){
        point.set(e.x * MobaMap.tileSize, scene.unitTop(e) * 0.5f, e.y * MobaMap.tileSize);
        if(delta.set(point).sub(scene.cam.position).dot(scene.cam.direction) <= 0f) return false;
        scene.cam.project(point);
        return true;
    }

    void pick(MobaSceneRenderer scene, MobaMatch match, Champion actor, float x, float y, float radius){
        selected = null;
        float best = radius * radius;
        for(Entity e : match.entities){
            if(!e.alive || e.team == actor.team || !project(scene, e)) continue;
            float dx = point.x - x, dy = point.y - y;
            float distance = dx * dx + dy * dy;
            if(distance < best){
                selected = e;
                best = distance;
            }
        }
    }

    void draw(MobaSceneRenderer scene, Champion actor, float unit){
        if(actor == null || !actor.alive || id() == 0){
            clear();
            return;
        }
        if(!project(scene, selected)) return;
        Draw.color(MobaMatch.dist(actor, selected) <= actor.range + selected.radius ? Color.scarlet : Color.gray);
        Lines.stroke(2f);
        Lines.circle(point.x, point.y, unit * 3f);
        Lines.stroke(1f);
        Draw.color();
    }
}

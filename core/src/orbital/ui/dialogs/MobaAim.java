package orbital.ui.dialogs;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.math.geom.Vec2;
import orbital.game.moba.*;
import orbital.game.moba.MobaMatch.*;

/**
 * Target selection of the 2D MOBA HUD: picks an enemy under the touch and marks it on screen.
 * Entities live in world coordinates (tiles x 8), so the pick and the marker go through the game
 * camera ({@link Core#camera}) — the same top-down projection the world renderer uses.
 */
final class MobaAim{
    private final Vec2 screen = new Vec2();
    private Entity selected;

    void clear(){
        selected = null;
    }

    int id(){
        return selected == null || !selected.alive ? 0 : selected.id;
    }

    /** Projects the entity centre into screen pixels (origin bottom-left, as the HUD draws). */
    private void project(Entity e){
        screen.set(MobaRuntime.worldX(e), MobaRuntime.worldY(e));
        Core.camera.project(screen);
    }

    void pick(MobaMatch match, Champion actor, float x, float y, float radius){
        selected = null;
        float best = radius * radius;
        for(Entity e : match.entities){
            if(!e.alive || e.team == actor.team) continue;
            project(e);
            float dx = screen.x - x, dy = screen.y - y;
            float distance = dx * dx + dy * dy;
            if(distance < best){
                selected = e;
                best = distance;
            }
        }
    }

    void draw(Champion actor, float unit){
        if(actor == null || !actor.alive || id() == 0){
            clear();
            return;
        }
        project(selected);
        Draw.color(MobaMatch.dist(actor, selected) <= actor.range + selected.radius ? Color.scarlet : Color.gray);
        Lines.stroke(2f);
        Lines.circle(screen.x, screen.y, unit * 3f);
        Lines.stroke(1f);
        Draw.color();
    }
}

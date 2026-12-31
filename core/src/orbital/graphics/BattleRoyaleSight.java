package orbital.graphics;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import orbital.gen.*;
import orbital.input.*;

import static orbital.Vars.*;

final class BattleRoyaleSight{
    static void draw(InputHandler input){
        if(!ui.hudfrag.shown() || Core.scene.hasDialog()) return;
        Unit unit = player.unit();
        boolean touch = input instanceof MobileInput || android;
        if(touch && !player.shooting) return;
        if(!touch && Core.scene.hasMouse()) return;

        float x = touch ? unit.aimX() : Core.input.mouseWorldX();
        float y = touch ? unit.aimY() : Core.input.mouseWorldY();
        float scale = Core.camera.width / Core.graphics.getWidth() * arc.scene.ui.layout.Scl.scl(1f);
        float dx = x - unit.x, dy = y - unit.y;
        float distance = Mathf.len(dx, dy);
        float start = unit.hitSize * 0.6f + 3f * scale;
        if(distance < 0.001f) return;
        dx /= distance;
        dy /= distance;
        //The marker indicates heading. Zoom must never change the weapon's actual target.
        if(touch){
            float margin = 24f * scale;
            float roomX = Core.camera.width / 2f - margin + (Core.camera.position.x - unit.x) * Math.signum(dx);
            float roomY = Core.camera.height / 2f - margin + (Core.camera.position.y - unit.y) * Math.signum(dy);
            float limit = Math.min(roomX / Math.max(0.001f, Math.abs(dx)), roomY / Math.max(0.001f, Math.abs(dy)));
            distance = Math.min(limit, Math.max(distance, start + Math.max(110f * scale, Core.camera.height * 0.18f)));
            if(distance <= 0f) return;
            x = unit.x + dx * distance;
            y = unit.y + dy * distance;
        }
        float end = distance - 21f * scale;
        for(int pass = 0; pass < 2; pass++){
            if(end > start){
                Draw.color(pass == 0 ? Color.black : Color.white);
                Lines.stroke((pass == 0 ? 5f : 2.5f) * scale);
                Lines.dashLine(unit.x + dx * start, unit.y + dy * start,
                    unit.x + dx * end, unit.y + dy * end,
                    2 * Mathf.clamp((int)((end - start) / (18f * scale)), 2, 64));
            }
            Draw.color(pass == 0 ? Color.black : player.shooting ? Pal.accent : Color.white);
            Lines.stroke((pass == 0 ? 6f : 3f) * scale);
            Lines.circle(x, y, 11f * scale);
            for(int i = 0; i < 4; i++){
                Lines.lineAngle(x + Geometry.d4x(i) * 7f * scale, y + Geometry.d4y(i) * 7f * scale, i * 90f, 11f * scale);
            }
        }
        Draw.reset();
    }
}
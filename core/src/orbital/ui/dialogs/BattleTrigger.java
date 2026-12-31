package orbital.ui.dialogs;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.scene.*;
import arc.scene.ui.layout.*;
import orbital.graphics.*;

/** Circular fire pad. Keep the full square touch area for dragging. */
final class BattleTrigger extends Element{
    private final BattleSight sight;

    BattleTrigger(BattleSight sight){
        this.sight = sight;
        addListener(sight);
    }

    @Override
    public void draw(){
        float cx = x + width / 2f, cy = y + height / 2f;
        float r = Math.min(width, height) * 0.44f;
        Draw.color(Color.black, 0.76f);
        Fill.circle(cx, cy, r);
        Draw.color(sight.held ? Color.cyan : Pal.accent);
        Lines.stroke(Scl.scl(sight.held ? 4f : 2f));
        Lines.circle(cx, cy, r);
        if(sight.held){
            Draw.alpha(0.28f);
            Fill.circle(cx, cy, r);
        }
        Draw.color(Color.white);
        Lines.stroke(Scl.scl(3f));
        Lines.circle(cx, cy, r * 0.46f);
        Fill.circle(cx, cy, r * 0.13f);
        for(int a = 0; a < 360; a += 90) Lines.lineAngleCenter(cx, cy, a, r * 1.48f);
        Lines.stroke(1f);
        Draw.reset();
    }
}

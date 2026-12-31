package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.scene.event.*;
import arc.scene.ui.layout.*;
import orbital.graphics.*;

/** The touch trigger doubles as a relative aiming pad. */
final class BattleSight extends InputListener{
    float x, y;
    boolean held;
    private float startX, startY;
    private int finger = -1;

    void reset(){
        held = false;
        finger = -1;
        center();
    }

    private void center(){
        x = Core.graphics.getWidth() * 0.5f;
        y = Core.graphics.getHeight() * 0.6f;
    }

    void position(boolean touch){
        if(!touch){
            x = Core.input.mouseX();
            y = Core.input.mouseY();
        }else if(!held) center();
    }

    @Override
    public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
        if(held) return false;
        finger = pointer;
        held = true;
        startX = x;
        startY = y;
        return true;
    }

    @Override
    public void touchDragged(InputEvent event, float x, float y, int pointer){
        if(pointer != finger) return;
        center();
        this.x = Mathf.clamp(this.x + (x - startX) * 2f, 0f, Core.graphics.getWidth());
        this.y = Mathf.clamp(this.y + (y - startY) * 2f, 0f, Core.graphics.getHeight());
    }

    @Override
    public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
        if(pointer == finger) reset();
    }

    static void markTarget(float x, float y, float r){
        for(int pass = 0; pass < 2; pass++){
            Draw.color(pass == 0 ? Color.black : Pal.accent);
            Lines.stroke(Scl.scl(pass == 0 ? 6f : 3f));
            for(int dx = -1; dx <= 1; dx += 2){
                for(int dy = -1; dy <= 1; dy += 2){
                    float cx = x + dx * r, cy = y + dy * r;
                    Lines.line(cx, cy, cx - dx * r * 0.48f, cy);
                    Lines.line(cx, cy, cx, cy - dy * r * 0.48f);
                }
            }
        }
        Lines.stroke(1f);
        Draw.reset();
    }

    void draw(boolean locked, float hitTime){
        float r = Scl.scl(held ? 16f : 19f);
        Draw.color(Color.black, 0.22f);
        Fill.circle(x, y, r);
        for(int pass = 0; pass < 2; pass++){
            boolean outline = pass == 0;
            Draw.color(outline ? Color.black : locked ? Pal.accent : held ? Color.cyan : Color.white);
            Lines.stroke(Scl.scl(outline ? 5.5f : 2.5f));
            Lines.circle(x, y, r);
            Fill.circle(x, y, Scl.scl(outline ? 4f : 2.4f));
            for(int a = 0; a < 360; a += 90){
                tick(a, r * 0.72f, r * 0.68f);
            }
            if(hitTime > 0f){
                Draw.color(outline ? Color.black : Color.coral);
                Lines.stroke(Scl.scl(outline ? 6f : 3f));
                for(int a = 45; a < 360; a += 90) tick(a, r * (1.42f - hitTime), r * 0.6f);
            }
        }
        Lines.stroke(1f);
        Draw.reset();
    }

    private void tick(int angle, float offset, float length){
        Lines.lineAngle(x + Mathf.cosDeg(angle) * offset, y + Mathf.sinDeg(angle) * offset, angle, length);
    }
}

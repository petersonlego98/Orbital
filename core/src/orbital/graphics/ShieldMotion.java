package orbital.graphics;

import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.math.Mathf;

import static orbital.graphics.ShieldMesh.*;

/** Moving details stay on the perimeter without rotating the collision polygon. */
final class ShieldMotion{
    private ShieldMotion(){}

    static void edgeLights(float x, float y, float r, int sides, float rot, float t, Color c, Color hi, boolean mirror){
        float phase = Mathf.mod(t / (mirror ? 68f : 88f), 1f);
        for(int i = 0; i < sides; i++){
            float a = rot + 360f * i / sides, b = rot + 360f * (i + 1) / sides;
            float dx = Mathf.cosDeg(a), dy = Mathf.sinDeg(a);
            float vx = Mathf.cosDeg(b) - dx, vy = Mathf.sinDeg(b) - dy;
            float p = mirror && i % 2 == 1 ? 1f - phase : phase;
            float px = x + (dx + vx * p) * r, py = y + (dy + vy * p) * r;
            float tail = Mathf.clamp(p + (mirror && i % 2 == 1 ? 0.28f : -0.28f));
            float tx = x + (dx + vx * tail) * r, ty = y + (dy + vy * tail) * r;
            Draw.color(c, 0.54f);
            Lines.stroke(r * 0.053f);
            Lines.line(tx, ty, px, py);
            Draw.color(hi);
            Lines.stroke(r * 0.014f);
            Lines.line(tx, ty, px, py);
            if(mirror){
                glint(px, py, a + t * 1.8f, r * 0.088f, c, hi);
            }else{
                Fill.poly(px, py, 6, r * 0.036f, -t * 1.5f);
            }
        }
    }

    static void blast(float x, float y, float r, float rot, float t, float flash, Color c, Color hi){
        float phase = Mathf.mod(t / 83f, 1f);
        float wave = r * (0.96f - 0.27f * phase);
        band(x, y, wave * 0.95f, wave, 40, rot, 360f, tint(hi, Mathf.sin(phase * Mathf.pi) * 0.52f), tint(c, 0f));
        for(int i = 0; i < 8; i++){
            float a = rot + 45f * i + t * 0.32f;
            float beat = Mathf.absin(t + i * 7f, 19f, 0.075f);
            float cx = x + Mathf.cosDeg(a) * r, cy = y + Mathf.sinDeg(a) * r;
            Draw.color(c);
            Drawf.tri(cx, cy, r * 0.19f, r * (0.14f + beat), a + 180f);
            Draw.color(hi);
            Drawf.tri(cx, cy, r * 0.085f, r * (0.07f + beat + flash * 0.05f), a + 180f);
            band(x, y, r * 0.89f, r * 0.92f, 6, a + 8f, 29f, tint(c, 0.15f), tint(hi, 0.85f));
        }
    }
}

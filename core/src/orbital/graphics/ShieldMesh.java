package orbital.graphics;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;

/** Gradient bands share an edge with the shield polygon. No textures or per-frame buffers. */
final class ShieldMesh{
    private ShieldMesh(){}

    static float tint(Color color, float opacity){
        return Color.toFloatBits(color.r, color.g, color.b, Mathf.clamp(opacity));
    }

    static void band(float x, float y, float inner, float outer, int sides, float start, float sweep,
                     float inside, float outside){
        float dx = Mathf.cosDeg(start), dy = Mathf.sinDeg(start);
        for(int i = 1; i <= sides; i++){
            float a = start + sweep * i / sides;
            float nx = Mathf.cosDeg(a), ny = Mathf.sinDeg(a);
            Fill.quad(x + dx * inner, y + dy * inner, inside,
                      x + dx * outer, y + dy * outer, outside,
                      x + nx * outer, y + ny * outer, outside,
                      x + nx * inner, y + ny * inner, inside);
            dx = nx;
            dy = ny;
        }
    }

    static void shell(float x, float y, float r, int sides, float rotation, Color color, float flash){
        float clear = tint(color, 0f);
        band(x, y, r * 0.64f, r, sides, rotation, 360f, clear, tint(color, 0.21f + flash * 0.32f));
        band(x, y, r, r * 1.07f, sides, rotation, 360f, tint(color, 0.32f), clear);
        Draw.color(Color.black, 0.35f);
        Lines.stroke(r * 0.034f);
        Lines.poly(x, y, sides, r, rotation);
        Draw.color(color, Color.white, flash * 0.7f);
        Lines.stroke(r * 0.019f);
        Lines.poly(x, y, sides, r, rotation);
    }

    static void glint(float x, float y, float angle, float length, Color color, Color accent){
        Draw.color(color, 0.32f);
        Fill.circle(x, y, length * 0.55f);
        Draw.color(accent);
        for(int i = 0; i < 4; i++){
            Drawf.tri(x, y, length * 0.45f, length * (i % 2 == 0 ? 1f : 0.62f), angle + i * 90f);
        }
    }
}

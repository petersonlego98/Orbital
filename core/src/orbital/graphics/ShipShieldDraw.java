package orbital.graphics;

import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.util.*;
import orbital.entities.abilities.*;
import orbital.gen.Unit;
import orbital.type.*;

import static orbital.graphics.ShieldMesh.*;

/** Field rims, charge indicators and hit feedback for ship modules. */
public final class ShipShieldDraw{
    private ShipShieldDraw(){}

    public static void draw(HadesShieldAbility field, Unit unit, float flash, float remaining){
        float r = field.radius * field.feedback();
        if(r < 1f) return;

        float z = Draw.z(), stroke = Lines.getStroke();
        // Keep fine strokes above the screen-space distortion pass.
        Draw.z(Layer.shields + 1.05f);
        HadesShield kind = field.kind;
        float x = unit.x, y = unit.y, t = Time.time + (unit.id & 63) * 4f, rot = field.rotation;
        Color c = kind.color, hi = kind.accent;
        // Area effects use radial distance. Projectile barriers use the actual collision polygon.
        int sides = kind == HadesShield.blast || kind == HadesShield.ally ? 64 : field.sides;
        if(kind != HadesShield.motion) shell(x, y, r, sides, rot, c, flash);

        switch(kind){
            case alpha -> {
                gauge(x, y, r, remaining, hi);
                for(int i = 0; i < 3; i++){
                    float a = t * 0.38f + i * 120f;
                    band(x, y, r * 0.91f, r * 0.95f, 12, a - 48f, 48f, tint(c, 0f), tint(hi, 0.96f));
                    glint(x + Mathf.cosDeg(a) * r * 0.94f, y + Mathf.sinDeg(a) * r * 0.94f, a, r * 0.087f, c, hi);
                }
            }
            case regenerating -> {
                gauge(x, y, r, remaining, hi);
                for(int i = 0; i < 6; i++){
                    float a = t * 0.32f + i * 60f;
                    band(x, y, r * 0.87f, r * 0.95f, 9, a + 8f, 44f, tint(c, 0.1f), tint(c, 0.98f));
                    float cx = x + Mathf.cosDeg(a) * r * 0.92f, cy = y + Mathf.sinDeg(a) * r * 0.92f;
                    Draw.color(hi);
                    Fill.rect(cx, cy, r * 0.095f, r * 0.029f);
                    Fill.rect(cx, cy, r * 0.029f, r * 0.095f);
                }
            }
            case omega, mirror -> facets(x, y, r, sides, rot, t, flash, kind);
            case blast -> ShieldMotion.blast(x, y, r, rot, t, flash, c, hi);
            case ally -> {
                for(int i = 0; i < 3; i++){
                    float a = t * 0.24f + i * 120f;
                    float cx = x + Mathf.cosDeg(a) * r * 0.92f, cy = y + Mathf.sinDeg(a) * r * 0.92f;
                    band(x, y, r * 0.9f, r * 0.93f, 18, a + 7f, 106f, tint(c, 0f), tint(hi, 0.95f));
                    Draw.color(c);
                    Fill.poly(cx, cy, 6, r * 0.072f, -a);
                    Draw.color(hi);
                    Lines.stroke(r * 0.013f);
                    Lines.poly(cx, cy, 6, r * 0.072f, -a);
                    Fill.circle(cx, cy, r * 0.028f);
                }
            }
            case impulse, motion -> {
                float dir = unit.vel.len() > HadesShieldAbility.moveThreshold ? unit.vel.angle() : unit.rotation;
                wake(x, y, r, dir, t, flash, kind);
            }
        }

        Lines.stroke(stroke);
        Draw.color();
        Draw.z(z);
    }

    private static void gauge(float x, float y, float r, float fraction, Color hi){
        float sweep = 360f * Mathf.clamp(fraction);
        if(sweep < 1f) return;
        band(x, y, r * 0.793f, r * 0.815f, Mathf.ceil(sweep / 5f), 90f, sweep, tint(hi, 0.52f), tint(hi, 1f));
    }

    private static void facets(float x, float y, float r, int sides, float rot, float t, float flash, HadesShield kind){
        boolean mirror = kind == HadesShield.mirror;
        Color c = kind.color, hi = kind.accent;
        ShieldMotion.edgeLights(x, y, r, sides, rot, t, c, hi, mirror);
        for(int i = 0; i < sides; i++){
            float a = rot + 360f * i / sides, b = a + 360f / sides;
            float ax = Mathf.cosDeg(a) * r, ay = Mathf.sinDeg(a) * r;
            float bx = Mathf.cosDeg(b) * r, by = Mathf.sinDeg(b) * r;
            float light = Mathf.absin(t + 17f * i, 28f, 0.42f);
            float inner = mirror ? 0.74f : 0.85f;
            Fill.quad(x + ax, y + ay, tint(c, 0.75f),
                      x + bx, y + by, tint(hi, light + 0.2f),
                      x + bx * inner, y + by * inner, tint(c, 0f),
                      x + ax * inner, y + ay * inner, tint(c, light));
            Draw.color(hi, 0.62f + light * 0.8f);
            Lines.stroke(r * 0.013f);
            Lines.line(x + ax * inner, y + ay * inner, x + bx * inner, y + by * inner);
            if(mirror){
                glint(x + ax, y + ay, a, r * (0.08f + light * 0.14f + flash * 0.05f), c, hi);
            }else{
                Fill.poly(x + ax, y + ay, 6, r * 0.054f, a);
                Draw.color(c);
                Fill.poly(x + ax, y + ay, 6, r * 0.032f, a);
            }
        }
    }

    private static void wake(float x, float y, float r, float dir, float t, float flash, HadesShield kind){
        boolean veil = kind == HadesShield.motion;
        Color c = kind.color, hi = kind.accent;
        float dx = Mathf.cosDeg(dir) * r, dy = Mathf.sinDeg(dir) * r;
        float front = veil ? 1f : 0.91f;
        band(x, y, r * (front - 0.25f), r * front, 36, dir - 85f, 170f,
            tint(c, 0f), tint(c, 0.65f + flash * 0.32f));
        band(x, y, r * (front - 0.025f), r * front, 36, dir - 85f, 170f,
            tint(hi, 0.45f), tint(hi, 1f));
        for(int side = -1; side <= 1; side += 2){
            float flow = Mathf.mod(t / (veil ? 38f : 26f), 1f);
            float heading = dir + side * (12f + 65f * flow);
            band(x, y, r * (front - 0.14f), r * (front - 0.04f), 6, heading - 10f, 20f,
                tint(c, 0f), tint(hi, Mathf.sin(flow * Mathf.pi)));
            for(int i = 0; i < 3; i++){
                float offset = side * (front - i * 0.105f - 0.018f);
                float length = 1.05f - i * 0.23f + Mathf.absin(t + i * 14f, 11f, 0.14f);
                Draw.color(i == 0 ? hi : c, 0.88f);
                Drawf.tri(x + dx * 0.09f - dy * offset, y + dy * 0.09f + dx * offset,
                    r * (0.045f + flash * 0.028f), r * length, dir + 180f + side * (veil ? 22f : 5f));
            }
            if(!veil){
                for(int i = 0; i < 2; i++){
                    float tip = 0.76f - i * 0.14f + Mathf.absin(t, 10f, 0.11f);
                    Draw.color(i == 0 ? hi : c);
                    Lines.stroke(r * 0.046f);
                    Lines.line(x + dx * tip, y + dy * tip,
                        x + dx * (tip - 0.22f) - dy * side * 0.32f, y + dy * (tip - 0.22f) + dx * side * 0.32f);
                }
            }
        }
    }
}

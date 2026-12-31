package orbital.graphics;

import arc.graphics.Color;
import arc.graphics.g2d.*;
import arc.math.Mathf;
import arc.util.Time;
import orbital.entities.abilities.*;
import orbital.gen.Unit;
import orbital.type.HadesShield;

import static orbital.graphics.ShieldMesh.*;

/** Ship-local responses. The last hit can finish drawing after the field collapses. */
public final class ShieldImpactDraw{
    private ShieldImpactDraw(){}

    public static void draw(ForceFieldAbility field, Unit unit){
        HadesShield kind = field instanceof HadesShieldAbility h ? h.kind : null;
        ShieldImpact.Pulse[] pulses = field.impact.pulses;
        if(kind != null && pulses[0].age >= ShieldImpact.duration && pulses[1].age >= ShieldImpact.duration) return;
        float z = Draw.z(), stroke = Lines.getStroke();
        Draw.z(Layer.shields + 1.06f);
        Color c = kind == null ? unit.type.shieldColor(unit) : kind.color;
        Color hi = kind == null ? Color.white : kind.accent;
        if(kind == null && field.feedback() > 0.01f && unit.shield > 0f){
            ShieldMotion.edgeLights(unit.x, unit.y, field.radius * field.feedback(), field.sides,
                field.rotation, Time.time, c, hi, false);
        }
        for(ShieldImpact.Pulse p : pulses){
            if(p.age >= ShieldImpact.duration) continue;
            float t = p.age / ShieldImpact.duration, fade = 1f - t, out = 1f - fade * fade;
            float x = unit.x, y = unit.y, r = p.radius, a = p.angle;
            float dx = Mathf.cosDeg(a), dy = Mathf.sinDeg(a);
            // A square or hexagon is closer at the middle of each face than at its corners.
            float half = 180f / field.sides;
            float reach = r * Mathf.cosDeg(half) / Mathf.cosDeg(Mathf.mod(a - field.rotation, half * 2f) - half);
            float px = x + dx * reach, py = y + dy * reach;
            Lines.stroke(r * (0.008f + fade * 0.024f));
            Draw.color(hi, fade);
            if(kind == null){
                Lines.poly(px, py, 6, r * (0.05f + out * 0.34f), a + 30f);
                Draw.color(c, fade);
                Lines.poly(px, py, 6, r * (0.03f + out * 0.21f), a);
                continue;
            }
            switch(kind){
                case alpha -> {
                    // A sunburst at contact splits into two arcs along the rim.
                    for(int s = -1; s <= 1; s += 2){
                        band(x, y, r * 0.91f, r, 10, a + s * out * 105f - 21f, 42f,
                            tint(c, 0f), tint(hi, fade));
                    }
                    glint(px, py, a + 70f * out, r * 0.33f * fade, c, hi);
                }
                case impulse -> {
                    // A fan of hot exhaust breaks away from the incoming shot.
                    for(int i = -2; i <= 2; i++){
                        float dir = a + i * 31f, d = r * out * (0.51f - Math.abs(i) * 0.09f);
                        Draw.color(c, hi, 1f - Math.abs(i) / 2f);
                        Draw.alpha(fade);
                        Drawf.tri(px + Mathf.cosDeg(dir) * d, py + Mathf.sinDeg(dir) * d,
                            r * 0.07f * fade, r * 0.27f * fade, dir + 180f);
                    }
                }
                case regenerating -> {
                    // Small crosses converge on a closing green seam.
                    Lines.circle(px, py, r * (0.04f + 0.24f * fade));
                    for(int i = 0; i < 4; i++){
                        float dir = a + 90f * i + 36f * out;
                        float cx = px + Mathf.cosDeg(dir) * r * 0.35f * fade;
                        float cy = py + Mathf.sinDeg(dir) * r * 0.35f * fade;
                        Fill.rect(cx, cy, r * 0.1f, r * 0.03f);
                        Fill.rect(cx, cy, r * 0.03f, r * 0.1f);
                    }
                }
                case omega -> {
                    // Reinforcement plates lock against the struck face.
                    for(int i = -1; i <= 1; i++){
                        float step = r * i * (0.14f + 0.16f * fade);
                        float depth = r * (0.1f + 0.21f * (1f - out));
                        float cx = px - dx * depth - dy * step, cy = py - dy * depth + dx * step;
                        Draw.color(c, fade * 0.74f);
                        Fill.poly(cx, cy, 6, r * 0.105f, a);
                        Draw.color(hi, fade);
                        Lines.poly(cx, cy, 6, r * 0.105f, a);
                    }
                }
                case blast -> {
                    // Two pressure fronts travel in opposite directions.
                    float wave = r * (1f - out * 0.77f);
                    band(x, y, wave * 0.77f, wave, 36, a, 360f, tint(hi, fade), tint(c, 0f));
                    band(x, y, r, r * (1.02f + 0.25f * out), 18, a - 75f, 150f, tint(c, 0f), tint(hi, fade));
                }
                case mirror -> {
                    // Refract along the normal to the actual side of the prism.
                    float normal = field.rotation + half + 2f * half * Mathf.floor((a - field.rotation) / (2f * half));
                    for(int i = -1; i <= 1; i++){
                        float dir = normal + 38f * i, d = r * out * (i == 0 ? 0.63f : 0.4f);
                        float cx = px + Mathf.cosDeg(dir) * d, cy = py + Mathf.sinDeg(dir) * d;
                        Draw.color(i == 0 ? hi : c, fade);
                        Drawf.tri(cx, cy, r * 0.09f * fade, r * 0.14f * fade, dir);
                        Drawf.tri(cx, cy, r * 0.09f * fade, r * 0.32f * fade, dir + 180f);
                    }
                }
                case ally -> {
                    // A pulse travels from the carrier to the protected ship.
                    float tx = x + dx * p.reach, ty = y + dy * p.reach;
                    Lines.line(x, y, tx, ty);
                    Fill.circle(x + dx * p.reach * out, y + dy * p.reach * out, r * 0.045f * fade);
                    Lines.poly(tx, ty, 6, r * (0.045f + out * 0.2f), a + t * 60f);
                }
                case motion -> {
                    // Twin slipstreams peel backwards from the bow.
                    for(int s = -1; s <= 1; s += 2){
                        float heading = a + s * (35f + 98f * out);
                        band(x, y, r * 0.89f, r * 1.04f, 10, heading - 25f, 50f, tint(c, 0f), tint(hi, fade));
                        Drawf.tri(x + Mathf.cosDeg(heading) * r, y + Mathf.sinDeg(heading) * r,
                            r * 0.11f * fade, r * 0.34f * fade, heading + 90f * s);
                    }
                }
            }
        }
        Lines.stroke(stroke);
        Draw.color();
        Draw.z(z);
    }
}

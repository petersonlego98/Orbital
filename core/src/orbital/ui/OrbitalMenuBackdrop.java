package orbital.ui;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.content.*;
import orbital.type.*;

import static orbital.ui.OrbitalTheme.*;

/**
 * Living layer of the main menu backdrop: drifting parallax stars, breathing nebulae, a planet with
 * an orbiting moon, small ships crossing the sky and the odd shooting star.
 *
 * <p>Everything is drawn with Arc primitives (plus the unit icons already in the atlas), so there
 * are no new textures. The motion is slow on purpose: the menu is read, not watched, and the left
 * side stays calm because {@link OrbitalTheme} shades it behind the button column afterwards.
 * Positions are pure functions of {@link #time} and a seed, so nothing is allocated per frame.</p>
 */
final class OrbitalMenuBackdrop{
    /** Star layers, far to near: count, speed (fraction of the width per second), size, alpha. */
    private static final int[] layerCount = {70, 40, 18};
    private static final float[] layerSpeed = {0.0035f, 0.008f, 0.016f};
    private static final float[] layerSize = {0.8f, 1.3f, 2.0f};
    private static final float[] layerAlpha = {0.35f, 0.55f, 0.8f};
    /** How strongly each layer leans toward the pointer on desktop. */
    private static final float[] layerLean = {0.006f, 0.014f, 0.03f};

    private static final int shipCount = 3;
    private static final float shootingPeriod = 7.5f;

    private static float time, leanX, leanY;
    private static UnitType[] shipTypes;

    private OrbitalMenuBackdrop(){
    }

    /** Advances the clock; seconds, clamped so a long frame (loading a dialog) does not jump. */
    static void update(){
        float dt = Math.min(Core.graphics.getDeltaTime(), 1f / 10f);
        time += dt;

        float tx = 0f, ty = 0f;
        if(!Core.app.isMobile() && Core.input != null){
            tx = Core.input.mouseX() / Math.max(1f, Core.graphics.getWidth()) - 0.5f;
            ty = Core.input.mouseY() / Math.max(1f, Core.graphics.getHeight()) - 0.5f;
        }
        leanX = Mathf.lerp(leanX, tx, Math.min(1f, dt * 1.5f));
        leanY = Mathf.lerp(leanY, ty, Math.min(1f, dt * 1.5f));
    }

    /** Nebula clouds; drawn under the navy veil so they tint it instead of competing with the text. */
    static void drawNebulae(float w, float h){
        float big = Math.max(w, h);
        light(w * (0.78f + Mathf.sin(time * 0.05f) * 0.04f), h * (0.74f + Mathf.cos(time * 0.04f) * 0.04f),
            big * (0.40f + Mathf.sin(time * 0.13f) * 0.02f), nebula, 0.50f);
        light(w * (0.95f + Mathf.cos(time * 0.035f) * 0.03f), h * (0.25f + Mathf.sin(time * 0.045f) * 0.05f),
            big * 0.30f, nebulaLight, 0.22f + Mathf.absin(time * 0.3f, 1f, 0.06f));
        light(w * (0.50f + Mathf.sin(time * 0.03f) * 0.06f), h * 1.02f, big * 0.28f, cyanDeep, 0.26f);
        light(w * (0.30f + Mathf.cos(time * 0.025f) * 0.05f), h * 0.05f, big * 0.24f, amber, 0.06f);
    }

    /** Stars, shooting stars, planet and ships; drawn over the veil. */
    static void drawScene(float w, float h){
        float s = Scl.scl(1f);
        drawStars(w, h, s);
        drawShootingStar(w, h, s);
        drawPlanet(w, h, s);
        drawShips(w, h, s);
        Draw.reset();
    }

    private static void drawStars(float w, float h, float s){
        for(int layer = 0; layer < layerCount.length; layer++){
            int count = Core.app.isMobile() ? layerCount[layer] * 2 / 3 : layerCount[layer];
            float drift = time * layerSpeed[layer];
            float lx = -leanX * layerLean[layer], ly = -leanY * layerLean[layer];
            for(int i = 0; i < count; i++){
                long seed = layer * 1000L + i;
                //wrap in [0, 1) so stars leave on the left and come back on the right
                float u = ((Mathf.randomSeed(seed + 7, 0f, 1f) - drift + lx) % 1f + 1f) % 1f;
                float v = ((Mathf.randomSeed(seed + 911, 0f, 1f) + ly) % 1f + 1f) % 1f;
                float twinkle = 0.45f + 0.55f * Mathf.absin(time * Mathf.randomSeed(seed + 3, 0.8f, 2.4f) + i * 1.7f, 1f, 1f);
                float size = layerSize[layer] * Mathf.randomSeed(seed + 31, 0.7f, 1.3f) * s;
                Color c = i % 9 == 0 ? gold : i % 3 == 0 ? silver : ice;
                Draw.color(c.r, c.g, c.b, layerAlpha[layer] * twinkle);
                if(layer == 2 && i % 4 == 0){
                    //a few near stars get a small cross glint
                    float len = size * (2.2f + 1.6f * twinkle);
                    Lines.stroke(0.8f * s);
                    Lines.line(u * w - len, v * h, u * w + len, v * h);
                    Lines.line(u * w, v * h - len, u * w, v * h + len);
                }
                Fill.square(u * w, v * h, size * 0.8f, 45f);
            }
        }
    }

    /** One shooting star every few seconds, from a seeded spot in the upper right. */
    private static void drawShootingStar(float w, float h, float s){
        int cycle = (int)(time / shootingPeriod);
        float t = (time % shootingPeriod) / 0.9f;
        if(t > 1f || Mathf.randomSeed(cycle * 13L + 5) < 0.3f) return;

        float sx = w * Mathf.randomSeed(cycle * 13L + 1, 0.45f, 0.95f);
        float sy = h * Mathf.randomSeed(cycle * 13L + 2, 0.62f, 0.95f);
        float angle = Mathf.randomSeed(cycle * 13L + 3, 200f, 235f);
        float dist = Math.max(w, h) * 0.32f;
        float e = Interp.pow2Out.apply(t);
        float hx = sx + Mathf.cosDeg(angle) * dist * e, hy = sy + Mathf.sinDeg(angle) * dist * e;
        float tail = dist * 0.28f * (1f - t * 0.5f);
        float a = Mathf.slope(t);

        Lines.stroke(1.6f * s);
        Tmp.c1.set(ice.r, ice.g, ice.b, 0f);
        Tmp.c2.set(1f, 1f, 1f, 0.85f * a);
        Lines.line(hx - Mathf.cosDeg(angle) * tail, hy - Mathf.sinDeg(angle) * tail, Tmp.c1, hx, hy, Tmp.c2);
        light(hx, hy, 9f * s, ice, 0.6f * a);
    }

    /** Planet in the lower right with an orbiting moon that passes behind it. */
    private static void drawPlanet(float w, float h, float s){
        float min = Math.min(w, h);
        float radius = min * (w > h ? 0.27f : 0.30f);
        float cx = w * (w > h ? 0.83f : 0.88f) - leanX * min * 0.025f;
        float cy = h * (w > h ? 0.22f : 0.12f) + Mathf.sin(time * 0.35f) * 4f * s - leanY * min * 0.02f;

        //orbit: tilted ellipse, far half drawn before the globe so the planet hides it
        float rx = radius * 1.75f, ry = radius * 0.42f, rot = 14f;
        float moonAngle = time * 9f + 40f;
        drawOrbit(cx, cy, rx, ry, rot, s, true);
        if(Mathf.sinDeg(moonAngle) > 0f) drawMoon(cx, cy, rx, ry, rot, moonAngle, s);

        //atmosphere halo
        Tmp.c1.set(cyan.r, cyan.g, cyan.b, 0.30f);
        Tmp.c2.set(cyanDeep.r, cyanDeep.g, cyanDeep.b, 0f);
        Fill.lightInner(cx, cy, 96, radius, radius * 1.22f, 0f, Tmp.c1, Tmp.c2);

        //globe: dark core, bluer toward the limb
        Tmp.c1.set(0.03f, 0.05f, 0.13f, 1f);
        Tmp.c2.set(0.10f, 0.22f, 0.45f, 1f);
        Fill.light(cx, cy, 96, radius, Tmp.c1, Tmp.c2);

        //slow sheen sliding across the day side, so the globe itself reads as turning
        float sheen = Mathf.sin(time * 0.12f);
        light(cx - radius * (0.35f - sheen * 0.12f), cy + radius * (0.30f + sheen * 0.05f), radius * 0.75f, ice, 0.14f);

        //night side: shadow from the lower right, light from the upper left
        Tmp.c1.set(space.r, space.g, space.b, 0.85f);
        Tmp.c2.set(space.r, space.g, space.b, 0f);
        Fill.light(cx + radius * 0.55f, cy - radius * 0.45f, 64, radius * 1.15f, Tmp.c1, Tmp.c2);

        //lit rim
        Lines.stroke(1.6f * s);
        Draw.color(ice.r, ice.g, ice.b, 0.55f);
        Lines.arc(cx, cy, radius, 0.42f, 75f);
        Draw.reset();

        drawOrbit(cx, cy, rx, ry, rot, s, false);
        if(Mathf.sinDeg(moonAngle) <= 0f) drawMoon(cx, cy, rx, ry, rot, moonAngle, s);
    }

    private static void drawOrbit(float cx, float cy, float rx, float ry, float rot, float s, boolean far){
        float cr = Mathf.cosDeg(rot), sr = Mathf.sinDeg(rot);
        int steps = 48;
        Lines.stroke(1.2f * s);
        for(int i = 0; i < steps; i++){
            //far half: angles 0..180 (upper side of the ellipse), near half: 180..360
            float a0 = (far ? 0f : 180f) + 180f * i / steps, a1 = a0 + 180f / steps;
            float x0 = Mathf.cosDeg(a0) * rx, y0 = Mathf.sinDeg(a0) * ry;
            float x1 = Mathf.cosDeg(a1) * rx, y1 = Mathf.sinDeg(a1) * ry;
            Draw.color(ice.r, ice.g, ice.b, far ? 0.12f : 0.26f);
            Lines.line(cx + x0 * cr - y0 * sr, cy + x0 * sr + y0 * cr, cx + x1 * cr - y1 * sr, cy + x1 * sr + y1 * cr);
        }
    }

    private static void drawMoon(float cx, float cy, float rx, float ry, float rot, float angle, float s){
        float cr = Mathf.cosDeg(rot), sr = Mathf.sinDeg(rot);
        float far = Mathf.sinDeg(angle) > 0f ? 0.6f : 1f;
        //short fading trail behind the moon
        for(int j = 0; j < 16; j++){
            float a0 = angle - j * 2.5f, a1 = angle - (j + 1) * 2.5f;
            float x0 = Mathf.cosDeg(a0) * rx, y0 = Mathf.sinDeg(a0) * ry;
            float x1 = Mathf.cosDeg(a1) * rx, y1 = Mathf.sinDeg(a1) * ry;
            Lines.stroke((2.6f - j * 0.12f) * s);
            Draw.color(amber.r, amber.g, amber.b, 0.55f * far * (1f - j / 16f));
            Lines.line(cx + x0 * cr - y0 * sr, cy + x0 * sr + y0 * cr, cx + x1 * cr - y1 * sr, cy + x1 * sr + y1 * cr);
        }
        float x = Mathf.cosDeg(angle) * rx, y = Mathf.sinDeg(angle) * ry;
        float px = cx + x * cr - y * sr, py = cy + x * sr + y * cr;
        light(px, py, 18f * s, amber, 0.45f * far);
        Draw.color(gold.r, gold.g, gold.b, far);
        Fill.circle(px, py, 3.4f * s);
    }

    /** Small ships crossing the sky right to left, each on its own slow, seeded schedule. */
    private static void drawShips(float w, float h, float s){
        if(shipTypes == null){
            shipTypes = new UnitType[]{UnitTypes.flare, UnitTypes.horizon, UnitTypes.poly};
        }
        for(int i = 0; i < shipCount; i++){
            float period = 26f + i * 9f;
            float t = ((time + i * 11f) % period) / period;
            int lap = (int)((time + i * 11f) / period);
            UnitType type = shipTypes[(i + lap) % shipTypes.length];
            TextureRegion icon = type == null ? null : type.fullIcon;
            if(icon == null || !icon.found()) continue;

            //cross between 35% and 90% of the height, never through the logo's top band
            float y0 = h * Mathf.randomSeed(lap * 31L + i, 0.35f, 0.70f);
            float x = Mathf.lerp(w * 1.08f, -w * 0.08f, t);
            float y = y0 + Mathf.lerp(0f, h * 0.10f, t) + Mathf.sin(time * 0.9f + i, 1f, 3f * s);
            float angle = 180f - Mathf.radDeg * (float)Math.atan2(h * 0.10f, w * 1.16f);
            float size = (i == 0 ? 26f : 18f) * s;
            //landscape: fade out before the button column on the left, so no ship crosses a label
            float fade = w > h ? Mathf.clamp((x - w * 0.30f) / (w * 0.10f)) : 1f;
            if(fade <= 0f) continue;
            float scale = size / Math.max(icon.width, icon.height);

            //engine trail
            float tail = size * 3.2f;
            Lines.stroke(size * 0.18f);
            Tmp.c1.set(cyan.r, cyan.g, cyan.b, 0f);
            Tmp.c2.set(cyan.r, cyan.g, cyan.b, 0.5f * fade);
            float bx = x - Mathf.cosDeg(angle) * size * 0.45f, by = y - Mathf.sinDeg(angle) * size * 0.45f;
            Lines.line(bx - Mathf.cosDeg(angle) * tail, by - Mathf.sinDeg(angle) * tail, Tmp.c1, bx, by, Tmp.c2);
            light(bx, by, size * 0.5f, cyan, 0.5f * fade);

            Draw.color(0.75f, 0.82f, 1f, 0.92f * fade);
            Draw.rect(icon, x, y, icon.width * scale, icon.height * scale, angle - 90f);
        }
        Draw.reset();
    }

    /**
     * Wordmark on the menu: additive and drawn on a grid whose border vertices are transparent, so
     * the dark rectangle baked into the key art adds nothing and its edges melt away. Every few
     * seconds a diagonal light band sweeps across the letters (same technique as the welcome screen).
     */
    static void drawWordmark(TextureRegion mark, float x, float y, float w, float h){
        Draw.blend(Blending.additive);
        feathered(mark, x, y, w, h, 1f, -1f);
        float sweep = (time % 7f) / 1.3f;
        if(sweep <= 1f){
            feathered(mark, x, y, w, h, 0.7f, Mathf.lerp(-0.25f, 1.25f, Interp.sine.apply(sweep)));
        }
        Draw.blend();
        Draw.reset();
    }

    private static void feathered(TextureRegion r, float x, float y, float w, float h, float a, float band){
        int cols = band >= 0f ? 20 : 12, rows = 8;
        Texture tex = r.texture;
        for(int i = 0; i < cols; i++){
            for(int j = 0; j < rows; j++){
                float u0 = i / (float)cols, u1 = (i + 1f) / cols, v0 = j / (float)rows, v1 = (j + 1f) / rows;
                Fill.quad(tex,
                    x + w * u0, y + h * v0, featherBits(u0, v0, a, band), Mathf.lerp(r.u, r.u2, u0), Mathf.lerp(r.v2, r.v, v0),
                    x + w * u1, y + h * v0, featherBits(u1, v0, a, band), Mathf.lerp(r.u, r.u2, u1), Mathf.lerp(r.v2, r.v, v0),
                    x + w * u1, y + h * v1, featherBits(u1, v1, a, band), Mathf.lerp(r.u, r.u2, u1), Mathf.lerp(r.v2, r.v, v1),
                    x + w * u0, y + h * v1, featherBits(u0, v1, a, band), Mathf.lerp(r.u, r.u2, u0), Mathf.lerp(r.v2, r.v, v1)
                );
            }
        }
    }

    private static float featherBits(float u, float v, float a, float band){
        float edge = Interp.smooth.apply(Mathf.clamp(Math.min(u, 1f - u) / 0.12f))
            * Interp.smooth.apply(Mathf.clamp(Math.min(v, 1f - v) / 0.25f));
        float k = edge * a;
        if(band >= 0f){
            float d = Math.abs(u + (v - 0.5f) * 0.18f - band);
            k *= Mathf.clamp(1f - d / 0.09f);
        }
        return Color.toFloatBits(1f, 1f, 1f, k);
    }

    private static void light(float x, float y, float radius, Color c, float a){
        Tmp.c1.set(c.r, c.g, c.b, a);
        Tmp.c2.set(c.r, c.g, c.b, 0f);
        Fill.light(x, y, 32, radius, Tmp.c1, Tmp.c2);
    }
}

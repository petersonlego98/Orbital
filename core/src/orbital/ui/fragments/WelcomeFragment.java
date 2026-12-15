package orbital.ui.fragments;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.ui.*;

import static orbital.Vars.*;

/**
 * Animated welcome screen shown once per launch, right after loading, on top of the main menu.
 *
 * <p>Why an overlay after loading (and not a splash before it): before the asset manager finishes
 * there is no atlas, no fonts and no key art, and {@link orbital.graphics.LoadRenderer} already
 * owns that time with the progress bar. Drawn here, the screen costs no loading time at all, the
 * menu is already built underneath, and leaving is a plain fade that reveals it. It replaces the
 * black {@link FadeInFragment} that used to open the menu.</p>
 *
 * <p>The scene is a short "arrival": the starfield comes out of a warp jump and settles into a
 * slow parallax drift, a planet horizon rises with its atmosphere, an orbit is traced around the
 * title, and the ORBITAL wordmark lights up with a flare and a light sweep. Everything except the
 * wordmark (the project's own key art) is drawn with Arc primitives, so there are no new textures.
 * Any tap, click or key leaves; it also leaves by itself after {@link #autoLeave} seconds.
 * Settings &gt; Graphics &gt; "welcomescreen" turns it off.</p>
 */
public class WelcomeFragment{
    /** Settings key; when false the menu opens with the plain fade, as before. */
    public static final String settingKey = "welcomescreen";

    private static final float
        fadeFromBlack = 0.55f,
        warpEnd = 1.7f,
        titleStart = 1.05f,
        titleIn = 0.9f,
        textStart = 2.2f,
        autoLeave = 9f,
        leaveTime = 0.6f;

    private static @Nullable Element active;

    /** True while the welcome screen covers the menu; tutorials wait for it to leave. */
    public static boolean showing(){
        return active != null && active.getScene() != null;
    }

    /** Whether the welcome screen should be built this launch. */
    public static boolean enabled(){
        return Core.settings.getBool(settingKey, true) && OrbitalTheme.wordmark() != null;
    }

    public void build(Group parent){
        parent.addChild(active = new WelcomeElement());
    }

    static class WelcomeElement extends Element{
        //3D starfield: x/y in [-1, 1], depth in (0, 1]; the projection gives parallax for free
        //the device, not Vars.mobile: that flag follows the UI layout and is false on phones in landscape
        final boolean touch = Core.app.isMobile();
        final int starCount = touch ? 150 : 240;
        final float[] sx = new float[starCount], sy = new float[starCount], sz = new float[starCount];
        final int moteCount = touch ? 26 : 44;

        float time, leaving = -1f, camX, camY, alpha = 1f;
        /** Wall clock of the first frame: the auto-leave must not stretch on slow devices. */
        long shownAt = -1;
        Element previousFocus;

        WelcomeElement(){
            touchable = Touchable.enabled;
            for(int i = 0; i < starCount; i++){
                sx[i] = Mathf.range(1f);
                sy[i] = Mathf.range(1f);
                sz[i] = Mathf.random(0.05f, 1f);
            }

            addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    leave();
                    return true;
                }

                @Override
                public boolean keyDown(InputEvent event, KeyCode keycode){
                    leave();
                    return true;
                }
            });
        }

        void leave(){
            if(leaving < 0f) leaving = 0f;
        }

        @Override
        public void act(float delta){
            super.act(delta);

            //seconds, clamped: the first frames after loading can be long, and the intro must not skip
            float dt = Math.min(Core.graphics.getDeltaTime(), 1f / 10f);
            time += dt;

            //a plain Element ignores setFillParent: cover the scene explicitly, or touches fall through
            setBounds(0f, 0f, Core.scene.getWidth(), Core.scene.getHeight());
            //dialogs opened after loading (the desktop star map) must stay underneath until we leave
            toFront();
            Element focus = Core.scene.getKeyboardFocus();
            if(focus != this){
                if(focus != null) previousFocus = focus;
                Core.scene.setKeyboardFocus(this);
            }

            if(shownAt < 0) shownAt = Time.millis();
            if(Time.timeSinceMillis(shownAt) > autoLeave * 1000f || !state.isMenu()) leave();

            if(leaving >= 0f){
                leaving += dt;
                alpha = 1f - Interp.pow2In.apply(Mathf.clamp(leaving / leaveTime));
                if(leaving >= leaveTime){
                    if(Core.scene.getKeyboardFocus() == this){
                        Core.scene.setKeyboardFocus(previousFocus != null && previousFocus.getScene() != null ? previousFocus : null);
                    }
                    remove();
                }
            }

            //desktop: the camera leans toward the pointer, so near stars slide more than far ones
            float tx = 0f, ty = 0f;
            if(!touch){
                tx = (Core.input.mouseX() / Math.max(1f, Core.graphics.getWidth()) - 0.5f) * 0.10f;
                ty = (Core.input.mouseY() / Math.max(1f, Core.graphics.getHeight()) - 0.5f) * 0.10f;
            }
            tx += Mathf.sin(time * 0.35f) * 0.02f;
            ty += Mathf.cos(time * 0.27f) * 0.015f;
            camX = Mathf.lerp(camX, tx, Math.min(1f, dt * 2.5f));
            camY = Mathf.lerp(camY, ty, Math.min(1f, dt * 2.5f));
        }

        /** Warp speed: a fast arrival that eases into a slow cruise; it picks up again when leaving. */
        float speed(){
            float arrive = Interp.pow3Out.apply(Mathf.clamp(time / warpEnd));
            float s = Mathf.lerp(2.6f, 0.035f, arrive);
            if(leaving >= 0f) s += Interp.pow2In.apply(Mathf.clamp(leaving / leaveTime)) * 1.8f;
            return s;
        }

        @Override
        public void draw(){
            float w = Core.graphics.getWidth(), h = Core.graphics.getHeight();
            float s = Scl.scl(1f), min = Math.min(w, h);
            float dt = Math.min(Core.graphics.getDeltaTime(), 1f / 10f);

            Draw.reset();
            drawSpace(w, h);
            drawStars(w, h, s, dt);

            float horizonY = drawPlanet(w, h, s);
            drawMotes(w, h, s, horizonY);

            //title block: centred in the space above the horizon
            float titleY = horizonY + (h - horizonY) * 0.52f;
            float titleW = Math.min(w * 0.86f, min * (w > h ? 1.25f : 0.92f));
            TextureRegion mark = OrbitalTheme.wordmark();
            float titleH = mark == null ? 0f : titleW * mark.height / mark.width;

            drawOrbit(w / 2f, titleY, titleW, titleH, s);
            if(mark != null) drawTitle(mark, w / 2f, titleY, titleW, titleH, s);
            drawFlare(w / 2f, titleY, titleW, s);
            drawTexts(w, h, s, titleY - titleH / 2f, horizonY);
            drawVignette(w, h);

            //opening: comes out of the black the loading screen left behind
            float black = 1f - Mathf.clamp(time / fadeFromBlack);
            if(black > 0f){
                Draw.color(0f, 0f, 0f, black * alpha);
                Fill.crect(0f, 0f, w, h);
            }
            Draw.reset();
            Draw.blend();
        }

        void color(Color c, float a){
            Draw.color(c.r, c.g, c.b, a * alpha);
        }

        float bits(Color c, float a){
            return Color.toFloatBits(c.r, c.g, c.b, a * alpha);
        }

        void light(float x, float y, float radius, Color c, float a){
            Tmp.c1.set(c.r, c.g, c.b, a * alpha);
            Tmp.c2.set(c.r, c.g, c.b, 0f);
            Fill.light(x, y, 40, radius, Tmp.c1, Tmp.c2);
        }

        void drawSpace(float w, float h){
            //vertical deep-space wash (one quad, per-vertex colours: no seams)
            Fill.quad(
                0f, 0f, bits(OrbitalTheme.spaceBlue, 1f),
                w, 0f, bits(OrbitalTheme.space, 1f),
                w, h, bits(OrbitalTheme.space, 1f),
                0f, h, bits(OrbitalTheme.spaceBlue, 1f)
            );

            //drifting nebula clouds
            float big = Math.max(w, h);
            light(w * (0.20f + Mathf.sin(time * 0.11f) * 0.03f), h * (0.78f + Mathf.cos(time * 0.09f) * 0.03f), big * 0.48f, OrbitalTheme.nebula, 0.55f);
            light(w * (0.86f + Mathf.cos(time * 0.08f) * 0.03f), h * (0.66f + Mathf.sin(time * 0.10f) * 0.03f), big * 0.36f, OrbitalTheme.nebulaLight, 0.30f);
            light(w * (0.62f + Mathf.sin(time * 0.07f) * 0.04f), h * 0.92f, big * 0.30f, OrbitalTheme.cyanDeep, 0.28f);
            light(w * 0.08f, h * 0.30f, big * 0.26f, OrbitalTheme.amber, 0.07f);
        }

        void drawStars(float w, float h, float s, float dt){
            float cx = w / 2f, cy = h * 0.56f;
            float scale = Math.max(w, h) * 0.55f;
            float speed = speed();
            float trail = Mathf.clamp(speed * 0.16f, 0.004f, 0.32f);

            for(int i = 0; i < starCount; i++){
                sz[i] -= speed * dt * 0.55f;
                float px = cx + (sx[i] - camX) / sz[i] * scale;
                float py = cy + (sy[i] - camY) / sz[i] * scale;
                if(sz[i] <= 0.03f || px < -40f || px > w + 40f || py < -40f || py > h + 40f){
                    //respawn far away, spread over the whole frame
                    sx[i] = Mathf.range(1f);
                    sy[i] = Mathf.range(1f);
                    sz[i] = Mathf.random(0.75f, 1f);
                    continue;
                }

                float near = 1f - sz[i];
                float a = Mathf.clamp(near * 1.6f) * (0.35f + 0.65f * Mathf.absin(time * 2.1f + i * 1.3f, 1f, 1f));
                Color c = i % 7 == 0 ? OrbitalTheme.gold : i % 3 == 0 ? OrbitalTheme.ice : OrbitalTheme.silver;
                float size = (0.6f + near * 2.1f) * s;

                float tz = sz[i] + trail;
                float qx = cx + (sx[i] - camX) / tz * scale, qy = cy + (sy[i] - camY) / tz * scale;
                if(Mathf.dst(px, py, qx, qy) > size * 1.5f){
                    //warp streak: transparent tail, bright head
                    Lines.stroke(size);
                    Tmp.c1.set(c.r, c.g, c.b, 0f);
                    Tmp.c2.set(c.r, c.g, c.b, a * alpha);
                    Lines.line(qx, qy, Tmp.c1, px, py, Tmp.c2);
                }else{
                    color(c, a);
                    Fill.square(px, py, size * 0.8f, 45f);
                }
            }
        }

        /** Planet horizon rising from the bottom edge; returns the y of its top. */
        float drawPlanet(float w, float h, float s){
            float rise = Interp.pow3Out.apply(Mathf.clamp((time - 0.25f) / 1.6f));
            float radius = Math.max(w * 0.95f, h * 0.62f);
            float top = h * (0.05f + 0.17f * rise);
            float cx = w / 2f, cy = top - radius;

            //outer atmosphere glow and the bright rim (lit from the upper left)
            Tmp.c1.set(OrbitalTheme.cyan.r, OrbitalTheme.cyan.g, OrbitalTheme.cyan.b, 0.42f * alpha * rise);
            Tmp.c2.set(OrbitalTheme.cyanDeep.r, OrbitalTheme.cyanDeep.g, OrbitalTheme.cyanDeep.b, 0f);
            Fill.lightInner(cx, cy, 128, radius, radius + 70f * s + h * 0.05f, 0f, Tmp.c1, Tmp.c2);

            //body: dark globe, slightly bluer toward the limb
            Tmp.c1.set(0.012f, 0.016f, 0.045f, alpha);
            Tmp.c2.set(0.035f, 0.09f, 0.22f, alpha);
            Fill.light(cx, cy, 128, radius, Tmp.c1, Tmp.c2);

            //inner atmosphere band
            Tmp.c1.set(OrbitalTheme.ice.r, OrbitalTheme.ice.g, OrbitalTheme.ice.b, 0f);
            Tmp.c2.set(OrbitalTheme.ice.r, OrbitalTheme.ice.g, OrbitalTheme.ice.b, 0.55f * alpha * rise);
            Fill.lightInner(cx, cy, 128, radius - 26f * s - h * 0.02f, radius, 0f, Tmp.c1, Tmp.c2);

            Lines.stroke(2.2f * s);
            color(Color.white, 0.75f * rise);
            Lines.poly(cx, cy, 128, radius);

            //sunrise on the limb: a warm glow travelling slowly along the horizon
            float sunX = w * (0.28f + Mathf.sin(time * 0.12f) * 0.05f);
            light(sunX, top, Math.min(w, h) * 0.24f, OrbitalTheme.amber, 0.30f * rise);
            light(sunX, top, Math.min(w, h) * 0.08f, OrbitalTheme.gold, 0.45f * rise);
            //short anamorphic glint on the limb, fading out at both ends
            Lines.stroke(1.4f * s);
            Tmp.c1.set(OrbitalTheme.gold.r, OrbitalTheme.gold.g, OrbitalTheme.gold.b, 0f);
            Tmp.c2.set(OrbitalTheme.gold.r, OrbitalTheme.gold.g, OrbitalTheme.gold.b, 0.55f * rise * alpha);
            float glint = Math.min(w, h) * 0.16f;
            Lines.line(sunX - glint, top + 2f * s, Tmp.c1, sunX, top + 2f * s, Tmp.c2);
            Lines.line(sunX, top + 2f * s, Tmp.c2, sunX + glint, top + 2f * s, Tmp.c1);
            return top;
        }

        /** Dust motes lifting off the atmosphere. */
        void drawMotes(float w, float h, float s, float horizonY){
            for(int i = 0; i < moteCount; i++){
                float life = 7f + Mathf.randomSeed(i * 5L + 3, 0f, 5f);
                float t = ((time + Mathf.randomSeed(i * 5L + 1, 0f, life)) % life) / life;
                float x = Mathf.randomSeed(i * 5L + 2, 0f, 1f) * w + Mathf.sin(time * 0.6f + i, 1f, 18f * s);
                float y = horizonY - 20f * s + t * h * 0.55f;
                float a = Mathf.slope(t) * 0.55f * Mathf.clamp((time - 1f) / 1.5f);
                color(i % 4 == 0 ? OrbitalTheme.gold : OrbitalTheme.cyan, a);
                Fill.circle(x, y, (1f + Mathf.randomSeed(i * 5L + 4, 0f, 1.6f)) * s);
            }
        }

        /** Tilted orbit traced around the title, with two satellites and their fading trails. */
        void drawOrbit(float cx, float cy, float titleW, float titleH, float s){
            float draw = Interp.pow2Out.apply(Mathf.clamp((time - 0.7f) / 1.3f));
            if(draw <= 0f) return;
            float rx = titleW * 0.60f, ry = titleH * 0.95f + 18f * s, rot = -9f;
            float cr = Mathf.cosDeg(rot), sr = Mathf.sinDeg(rot);
            int steps = 96;

            Lines.stroke(1.6f * s);
            float start = 200f;
            int drawn = (int)(steps * draw);
            for(int i = 0; i < drawn; i++){
                float a0 = start + 360f * i / steps, a1 = start + 360f * (i + 1) / steps;
                float x0 = Mathf.cosDeg(a0) * rx, y0 = Mathf.sinDeg(a0) * ry;
                float x1 = Mathf.cosDeg(a1) * rx, y1 = Mathf.sinDeg(a1) * ry;
                //far side (top of the ellipse) dimmer than the near side
                float depth = 0.35f + 0.65f * (1f - (Mathf.sinDeg(a0) + 1f) / 2f);
                color(OrbitalTheme.ice, 0.32f * depth);
                Lines.line(cx + x0 * cr - y0 * sr, cy + x0 * sr + y0 * cr, cx + x1 * cr - y1 * sr, cy + x1 * sr + y1 * cr);
            }

            //satellites, each with a fading arc trail
            for(int k = 0; k < 2; k++){
                float ang = start + 360f * draw + (draw >= 1f ? (time - 2f) * (k == 0 ? 26f : 17f) : 0f) + k * 180f;
                float sa = Mathf.clamp((time - 1.2f - k * 0.3f) / 0.6f);
                if(sa <= 0f) continue;
                Color col = k == 0 ? OrbitalTheme.cyan : OrbitalTheme.amber;
                for(int j = 0; j < 24; j++){
                    float a0 = ang - j * 2.2f, a1 = ang - (j + 1) * 2.2f;
                    float x0 = Mathf.cosDeg(a0) * rx, y0 = Mathf.sinDeg(a0) * ry;
                    float x1 = Mathf.cosDeg(a1) * rx, y1 = Mathf.sinDeg(a1) * ry;
                    Lines.stroke((3.2f - j * 0.11f) * s);
                    color(col, sa * 0.8f * (1f - j / 24f));
                    Lines.line(cx + x0 * cr - y0 * sr, cy + x0 * sr + y0 * cr, cx + x1 * cr - y1 * sr, cy + x1 * sr + y1 * cr);
                }
                float x = Mathf.cosDeg(ang) * rx, y = Mathf.sinDeg(ang) * ry;
                float px = cx + x * cr - y * sr, py = cy + x * sr + y * cr;
                light(px, py, 22f * s, col, 0.7f * sa);
                color(Color.white, sa);
                Fill.circle(px, py, 2.6f * s);
            }
        }

        void drawTitle(TextureRegion mark, float cx, float cy, float tw, float th, float s){
            float p = Mathf.clamp((time - titleStart) / titleIn);
            if(p <= 0f) return;
            float e = Interp.pow3Out.apply(p);
            float zoom = Mathf.lerp(1.18f, 1f, e) * (leaving >= 0f ? 1f + Interp.pow2In.apply(Mathf.clamp(leaving / leaveTime)) * 0.08f : 1f);
            float w = tw * zoom, h = th * zoom;
            float x = cx - w / 2f, y = cy - h / 2f + (1f - e) * 14f * s;

            //additive: the dark backdrop baked into the wordmark adds almost nothing, the letters glow
            Draw.blend(Blending.additive);
            //soft bloom copy, a little larger
            feathered(mark, x - w * 0.015f, y - h * 0.04f, w * 1.03f, h * 1.08f, 0.22f * e, -1f);
            feathered(mark, x, y, w, h, e, -1f);
            //light sweep, repeating every few seconds once the title has landed
            float sweep = (time - titleStart - 0.35f) % 4.5f / 1.1f;
            if(time > titleStart + 0.35f && sweep <= 1f){
                feathered(mark, x, y, w, h, 0.85f, Mathf.lerp(-0.25f, 1.25f, Interp.sine.apply(sweep)));
            }
            Draw.blend();

            //the four-point star of the key art (top right of the wordmark) twinkles
            float starX = x + w * 0.925f, starY = y + h * (1f - 0.17f);
            float tw2 = e * (0.55f + 0.45f * Mathf.absin(time * 3.1f, 1f, 1f));
            light(starX, starY, h * 0.35f, OrbitalTheme.ice, 0.5f * tw2);
            Lines.stroke(1.8f * s);
            color(Color.white, 0.8f * tw2);
            float len = h * (0.22f + 0.08f * Mathf.absin(time * 3.1f, 1f, 1f));
            Lines.line(starX - len, starY, starX + len, starY);
            Lines.line(starX, starY - len, starX, starY + len);
        }

        /**
         * Draws a region on a grid whose border vertices are transparent, so the rectangle edge of the
         * key art melts into the scene. With band >= 0 only a diagonal light band around that u
         * position is lit, which gives the sweeping shine.
         */
        void feathered(TextureRegion r, float x, float y, float w, float h, float a, float band){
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

        float featherBits(float u, float v, float a, float band){
            //smooth fade over the outer 14% horizontally and 30% vertically (the letters sit in the middle)
            float edge = Interp.smooth.apply(Mathf.clamp(Math.min(u, 1f - u) / 0.14f))
                * Interp.smooth.apply(Mathf.clamp(Math.min(v, 1f - v) / 0.30f));
            float k = edge * a * alpha;
            if(band >= 0f){
                float d = Math.abs(u + (v - 0.5f) * 0.18f - band);
                k *= Mathf.clamp(1f - d / 0.09f);
            }
            return Color.toFloatBits(1f, 1f, 1f, k);
        }

        /** Arrival flash: a horizontal anamorphic streak and a bloom behind the title. */
        void drawFlare(float cx, float cy, float tw, float s){
            float t = (time - titleStart - titleIn * 0.35f) / 0.9f;
            if(t < 0f || t > 1f) return;
            float a = Mathf.slope(Mathf.clamp(t * 1.6f)) * (1f - t);
            Draw.blend(Blending.additive);
            light(cx, cy, tw * 0.45f, OrbitalTheme.cyan, 0.55f * a);
            Fill.quad(
                cx - tw * 0.7f, cy, bits(OrbitalTheme.cyan, 0f),
                cx, cy - 3f * s, bits(Color.white, a),
                cx + tw * 0.7f, cy, bits(OrbitalTheme.cyan, 0f),
                cx, cy + 3f * s, bits(Color.white, a)
            );
            Draw.blend();
        }

        void drawTexts(float w, float h, float s, float titleBottom, float horizonY){
            Font font = Fonts.outline != null ? Fonts.outline : Fonts.def;
            if(font == null) return;
            GlyphLayout layout = GlyphLayout.obtain();
            float baseScale = font.getData().scaleX;
            boolean integers = font.usesIntegerPositions();
            font.setUseIntegerPositions(false);

            //tagline under the title
            float ta = Interp.smooth.apply(Mathf.clamp((time - textStart + 0.4f) / 0.8f));
            if(ta > 0f){
                String tagline = Core.bundle.get("welcome.tagline");
                font.getData().setScale(baseScale * 1.05f);
                layout.setText(font, tagline);
                if(layout.width > w * 0.9f){
                    font.getData().setScale(baseScale * 1.05f * w * 0.9f / layout.width);
                    layout.setText(font, tagline);
                }
                font.setColor(OrbitalTheme.silver.r, OrbitalTheme.silver.g, OrbitalTheme.silver.b, ta * alpha * 0.92f);
                font.draw(tagline, w / 2f - layout.width / 2f, titleBottom - 10f * s - (1f - ta) * 8f * s);
            }

            //"tap to start" prompt, breathing, between the title and the horizon
            float pa = Interp.smooth.apply(Mathf.clamp((time - textStart) / 0.6f));
            if(pa > 0f){
                String prompt = Core.bundle.get(touch ? "welcome.start.mobile" : "welcome.start");
                font.getData().setScale(baseScale * 1.15f);
                layout.setText(font, prompt);
                if(layout.width > w * 0.9f){
                    font.getData().setScale(baseScale * 1.15f * w * 0.9f / layout.width);
                    layout.setText(font, prompt);
                }
                float pulse = 0.55f + 0.45f * Mathf.absin(time * 3.2f, 1f, 1f);
                float py = Math.max(horizonY + layout.height + 26f * s, h * 0.06f + layout.height);
                py = Math.min(py, titleBottom - 50f * s);
                light(w / 2f, py - layout.height / 2f, Math.max(layout.width * 0.7f, 60f * s), OrbitalTheme.cyanDeep, 0.35f * pa * pulse);
                Tmp.c3.set(OrbitalTheme.ice).lerp(Color.white, pulse * 0.6f);
                font.setColor(Tmp.c3.r, Tmp.c3.g, Tmp.c3.b, pa * pulse * alpha);
                font.draw(prompt, w / 2f - layout.width / 2f, py);
            }

            font.getData().setScale(baseScale);
            font.setColor(Color.white);
            font.setUseIntegerPositions(integers);
            layout.free();
        }

        void drawVignette(float w, float h){
            float big = Math.max(w, h);
            Tmp.c1.set(0f, 0f, 0f, 0f);
            Tmp.c2.set(0f, 0f, 0f, 0.55f * alpha);
            Fill.lightInner(w / 2f, h / 2f, 48, big * 0.42f, big * 0.9f, 0f, Tmp.c1, Tmp.c2);
        }
    }
}

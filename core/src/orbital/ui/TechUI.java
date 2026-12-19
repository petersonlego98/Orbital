package orbital.ui;

import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.gen.*;

/**
 * Look and widgets shared by the two command surfaces of the HUD: the tablet of the x86 interface
 * and the tapped-unit panel of the touch interface. Everything is drawn in code - chamfered glass,
 * thin frames, segmented meters - so there are no textures to ship and it follows the ui scale.
 */
public final class TechUI{
    /** Cyan of the command surfaces, apart from the orange of the default hud. */
    public static final Color accent = Color.valueOf("4ad7ff");
    /** An order that waits for a tap on the map, and anything else that asks for attention. */
    public static final Color armed = Color.valueOf("ffb84d");
    public static final Color good = Color.valueOf("6fe38a"), mid = Color.valueOf("ffd166"), bad = Color.valueOf("ff6b6b");
    public static final Color dim = Color.valueOf("8ea3c4");

    private static final Color glassTop = Color.valueOf("12305a"), glassBottom = Color.valueOf("050b1c");
    private static final Color tmp = new Color();

    /** Quiet chamfered plate, for cells that only need a background. */
    public static final Drawable cell = new BaseDrawable(){
        @Override
        public void draw(float x, float y, float width, float height){
            float alpha = Draw.getColor().a;
            float cut = Scl.scl(5f);
            glass(x, y, width, height, cut, 0.55f * alpha);
            frame(x, y, width, height, cut, accent, 0.22f * alpha, 1f);
            Draw.color();
        }
    };

    private TechUI(){
    }

    public static Color health(float fraction){
        return fraction > 0.6f ? good : fraction > 0.3f ? mid : bad;
    }

    /** Vertical-gradient glass with its top-left and bottom-right corners cut. */
    public static void glass(float x, float y, float w, float h, float cut, float alpha){
        if(w <= 0f || h <= 0f) return;
        cut = Math.min(cut, Math.min(w, h) / 2f);
        float low = shade(0f, alpha), high = shade(1f, alpha);
        float nearLow = shade(cut / h, alpha), nearHigh = shade(1f - cut / h, alpha);
        Draw.color();
        Fill.quad(x, y, low, x + w - cut, y, low, x + w, y + cut, nearLow, x + w, y + h, high);
        Fill.quad(x, y, low, x + w, y + h, high, x + cut, y + h, high, x, y + h - cut, nearHigh);
    }

    private static float shade(float height, float alpha){
        tmp.set(glassBottom).lerp(glassTop, Mathf.clamp(height));
        return Color.toFloatBits(tmp.r, tmp.g, tmp.b, Mathf.clamp(alpha));
    }

    /** Solid fill in the same chamfered shape. */
    public static void fill(float x, float y, float w, float h, float cut, Color color, float alpha){
        if(w <= 0f || h <= 0f || alpha <= 0f) return;
        cut = Math.min(cut, Math.min(w, h) / 2f);
        Draw.color(color, alpha);
        Fill.quad(x, y, x + w - cut, y, x + w, y + cut, x + w, y + h);
        Fill.quad(x, y, x + w, y + h, x + cut, y + h, x, y + h - cut);
    }

    /** Outline of the chamfered shape. */
    public static void frame(float x, float y, float w, float h, float cut, Color color, float alpha, float stroke){
        cut = Math.min(cut, Math.min(w, h) / 2f);
        Lines.stroke(Scl.scl(stroke), tmp.set(color).a(alpha));
        Lines.line(x, y, x + w - cut, y);
        Lines.line(x + w - cut, y, x + w, y + cut);
        Lines.line(x + w, y + cut, x + w, y + h);
        Lines.line(x + w, y + h, x + cut, y + h);
        Lines.line(x + cut, y + h, x, y + h - cut);
        Lines.line(x, y + h - cut, x, y);
    }

    /** Small round status light. */
    public static void light(float x, float y, float radius, Color color, float alpha){
        Draw.color(color, 0.3f * alpha);
        Fill.circle(x, y, radius * 1.7f);
        Draw.color(color, alpha);
        Fill.circle(x, y, radius);
        Draw.reset();
    }

    /** Section title: a small caption followed by a line that fades out to the right. */
    public static Table section(String text){
        Table table = new Table();
        table.left();
        Label label = table.add(text).style(Styles.outlineLabel).color(accent).get();
        label.setFontScale(0.55f);
        table.add(new Element(){
            @Override
            public void draw(){
                float from = Color.toFloatBits(accent.r, accent.g, accent.b, 0.5f * parentAlpha);
                float to = Color.toFloatBits(accent.r, accent.g, accent.b, 0f);
                float mid = y + height / 2f, half = Scl.scl(0.6f);
                Draw.color();
                Fill.quad(x, mid - half, from, x + width, mid - half, to, x + width, mid + half, to, x, mid + half, from);
            }
        }).growX().height(8f).padLeft(6f);
        return table;
    }

    /** The outer surface: glass, frame, bright corner brackets and a slow scan line. */
    public static class Panel extends Table{
        private static final float cut = 14f;

        @Override
        public void draw(){
            validate();
            float c = Scl.scl(cut), w = getWidth(), h = getHeight(), a = parentAlpha * color.a;
            glass(x, y, w, h, c, 0.93f * a);

            //slow refresh line, fading at both ends
            float sy = y + Mathf.mod(Time.globalTime * Scl.scl(0.35f), Math.max(1f, h - c * 2f)) + c;
            float clear = Color.toFloatBits(accent.r, accent.g, accent.b, 0f), lit = Color.toFloatBits(accent.r, accent.g, accent.b, 0.1f * a);
            float half = Scl.scl(7f);
            Draw.color();
            Fill.quad(x, sy - half, clear, x + w, sy - half, clear, x + w, sy, lit, x, sy, lit);

            super.draw();

            frame(x, y, w, h, c, accent, 0.38f * a, 1f);
            float len = Scl.scl(26f);
            Lines.stroke(Scl.scl(2.4f), tmp.set(accent).a(0.95f * a));
            Lines.line(x, y + h - c, x + c, y + h);
            Lines.line(x + c, y + h, x + c + len, y + h);
            Lines.line(x, y + h - c, x, y + h - c - len);
            Lines.line(x + w, y + c, x + w - c, y);
            Lines.line(x + w - c, y, x + w - c - len, y);
            Lines.line(x + w, y + c, x + w, y + c + len);
            Draw.reset();
        }
    }

    /**
     * Order key: icon with its name always written under it. It reads four states at a glance:
     * idle, running ({@link #active}, cyan), waiting for a map tap ({@link #armedIf}, pulsing amber)
     * and unavailable (faded). It never toggles by itself: both states come from the game.
     */
    public static class Key extends Button{
        private final Glyph image;
        private final Label label;
        private final float baseScale;
        private @Nullable Boolp active, armed;
        private float lit;

        public Key(Drawable icon, String text, float iconSize, Runnable action){
            super(new ButtonStyle());
            baseScale = 0.6f;
            margin(3f);
            image = new Glyph(icon);
            add(image).size(iconSize).padTop(2f).row();
            label = new Label(text, Styles.outlineLabel);
            label.setAlignment(Align.center);
            label.setFontScale(baseScale);
            add(label).growX().minWidth(0f).padTop(1f);
            clicked(action);
        }

        /** @param active whether the order is running right now. */
        public Key active(Boolp active){
            this.active = active;
            return this;
        }

        /** Uses a live label supplier; useful for buttons naming the current target or mode. */
        public Key text(Prov<CharSequence> text){
            if(text != null) label.update(() -> label.setText(text.get()));
            return this;
        }

        /** @param armed whether the order waits for a tap on the map. */
        public Key armedIf(Boolp armed){
            this.armed = armed;
            return this;
        }

        public Key enabledIf(Boolp enabled){
            setDisabled(() -> !enabled.get());
            return this;
        }

        public Key tip(String text){
            addListener(Tooltip.Tooltips.getInstance().create(text, true));
            return this;
        }

        public Key id(String name){
            this.name = name;
            return this;
        }

        @Override
        protected void sizeChanged(){
            super.sizeChanged();
            if(label == null) return;
            //a long name shrinks to its own key instead of running into the next one
            label.setFontScale(baseScale);
            float room = getWidth() - Scl.scl(8f), wide = label.getPrefWidth();
            if(wide > room && room > 0f) label.setFontScale(baseScale * room / wide);
        }

        @Override
        public void draw(){
            boolean off = isDisabled(), waits = !off && armed != null && armed.get(), on = !off && active != null && active.get();
            boolean hover = !off && (isOver() || isPressed());
            lit = Mathf.lerpDelta(lit, waits || on ? 1f : hover ? 0.45f : 0f, 0.2f);

            float a = parentAlpha * color.a, c = Scl.scl(8f), w = getWidth(), h = getHeight();
            Color tint = waits ? TechUI.armed : accent;
            float pulse = waits ? 0.7f + Mathf.absin(Time.globalTime, 6f, 0.3f) : 1f;

            glass(x, y, w, h, c, (off ? 0.35f : 0.8f) * a);
            TechUI.fill(x, y, w, h, c, tint, (isPressed() && !off ? 0.45f : 0.26f * lit) * pulse * a);
            frame(x, y, w, h, c, tint, (off ? 0.12f : 0.35f + 0.6f * lit) * pulse * a, waits || on ? 1.8f : 1f);
            if(on || waits){
                //status light on the top edge
                Draw.color(tint, pulse * a);
                Fill.crect(x + c + Scl.scl(3f), y + h - Scl.scl(3f), w - c * 2f - Scl.scl(6f), Scl.scl(2f));
            }

            image.setColor(off ? Color.gray : waits ? TechUI.armed : Color.white);
            label.setColor(off ? Color.gray : waits ? TechUI.armed : on ? accent : Color.lightGray);
            Draw.reset();
            super.draw();
        }
    }

    /**
     * Icon drawn at the size of its element. The icons of the game come from a font and draw
     * themselves at that font's size whatever room they get, which ran over the text under them.
     */
    public static class Glyph extends Element{
        private final Drawable icon;

        public Glyph(Drawable icon){
            this.icon = icon;
        }

        @Override
        public void draw(){
            Draw.color(color, color.a * parentAlpha);
            if(icon instanceof TextureRegionDrawable textured && textured.getRegion() != null){
                TextureRegion region = textured.getRegion();
                float scale = Math.min(width / Math.max(1, region.width), height / Math.max(1, region.height));
                Draw.rect(region, x + width / 2f, y + height / 2f, region.width * scale, region.height * scale);
            }else{
                icon.draw(x, y, width, height);
            }
            Draw.reset();
        }
    }

    /** Segmented meter with an optional second layer (a shield over the hull). */
    public static class Meter extends Element{
        private final Floatp value;
        private final Prov<Color> tint;
        private @Nullable Floatp extra;
        private float shown = -1f;

        public Meter(Floatp value, Prov<Color> tint){
            this.value = value;
            this.tint = tint;
        }

        public Meter extra(Floatp extra){
            this.extra = extra;
            return this;
        }

        @Override
        public void draw(){
            float target = Mathf.clamp(value.get());
            if(Float.isNaN(target)) target = 0f;
            shown = shown < 0f ? target : Mathf.lerpDelta(shown, target, 0.15f);

            float a = parentAlpha * color.a, gap = Scl.scl(1.5f);
            int parts = Mathf.clamp((int)(width / Scl.scl(9f)), 4, 60);
            float part = (width - gap * (parts - 1)) / parts;
            Color tone = tint.get();
            for(int i = 0; i < parts; i++){
                float px = x + i * (part + gap), full = Mathf.clamp(shown * parts - i);
                Draw.color(tone, 0.14f * a);
                Fill.crect(px, y, part, height);
                if(full > 0f){
                    Draw.color(tone, 0.95f * a);
                    Fill.crect(px, y, part * full, height);
                }
            }
            float over = extra == null ? 0f : Mathf.clamp(extra.get());
            if(over > 0f){
                Draw.color(accent, 0.95f * a);
                Fill.crect(x, y + height - Scl.scl(2f), width * over, Scl.scl(2f));
            }
            Draw.reset();
        }
    }

    /** A hull inside a targeting hexagon whose ring shows its health. */
    public static class Portrait extends Element{
        private final Prov<TextureRegion> region;
        private final Floatp health;

        public Portrait(Prov<TextureRegion> region, Floatp health){
            this.region = region;
            this.health = health;
        }

        @Override
        public void draw(){
            float cx = x + width / 2f, cy = y + height / 2f, r = Math.min(width, height) / 2f, a = parentAlpha * color.a;
            float hp = Mathf.clamp(health.get());

            Draw.color(glassBottom, 0.9f * a);
            Fill.poly(cx, cy, 6, r * 0.9f);
            Lines.stroke(Scl.scl(1.2f), tmp.set(accent).a(0.35f * a));
            Lines.poly(cx, cy, 6, r * 0.9f);
            Lines.stroke(Scl.scl(2.2f), tmp.set(health(hp)).a(0.95f * a));
            if(hp > 0f) Lines.arc(cx, cy, r * 0.98f, hp, 90f);

            TextureRegion icon = region.get();
            if(icon != null && icon.found()){
                float max = r * 1.15f, scale = max / Math.max(icon.width, icon.height);
                Draw.color(Color.white, a);
                Draw.rect(icon, cx, cy, icon.width * scale, icon.height * scale);
            }
            Draw.reset();
        }
    }

    /** Pulsing link light. */
    public static class Dot extends Element{
        private final Prov<Color> tint;

        public Dot(Prov<Color> tint){
            this.tint = tint;
        }

        @Override
        public void draw(){
            float cx = x + width / 2f, cy = y + height / 2f, r = Math.min(width, height) / 2f, a = parentAlpha * color.a;
            Color tone = tint.get();
            Draw.color(tone, (0.22f + Mathf.absin(Time.globalTime, 6f, 0.2f)) * a);
            Fill.circle(cx, cy, r);
            Draw.color(tone, a);
            Fill.circle(cx, cy, r * 0.5f);
            Draw.reset();
        }
    }

    /** Frameless icon button for a panel's title bar (minimize, close, settings). */
    public static ImageButton plain(Drawable icon, Runnable action){
        ImageButton button = new ImageButton(icon, Styles.clearNonei);
        button.resizeImage(22f);
        button.clicked(action);
        return button;
    }
}

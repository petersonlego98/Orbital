package orbital.ui;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.core.UI;
import orbital.game.EventType.*;
import orbital.graphics.*;

import static orbital.Vars.*;

/**
 * Small "tap here" coach: one short sentence per step and a pulsing ring (plus a bouncing arrow)
 * around the real UI element, world point or screen point the player has to touch.
 *
 * <ul>
 *     <li>The overlay never takes touches, except its small "Skip" button: the player taps the
 *     real element underneath.</li>
 *     <li>A step ends when its {@link Step#done} condition turns true and/or when the player taps
 *     the target ({@link Step#tap}, on by default).</li>
 *     <li>A target that is missing (not in the scene, hidden, faded out or off screen) hides the
 *     coach; after {@link Step#timeout} seconds of absence the step is skipped, so the game is
 *     never blocked. A target covered by another dialog, a false {@link Step#when} gate or the
 *     loading screen only hide the coach, without counting towards the timeout.</li>
 *     <li>Finishing or skipping stores {@code orbital.clicktut.<id>} in {@link Core#settings};
 *     {@link #start} does nothing for a tutorial already seen.</li>
 *     <li>The overlay sits on top of the scene root, so it draws above any open dialog.</li>
 *     <li>{@link ResetEvent} (world reset, back to menu, new map) stops the running tutorial without
 *     marking it seen, unless it was started with {@link Builder#keepOnReset()}.</li>
 *     <li>It never pauses the game; online matches keep running underneath.</li>
 * </ul>
 *
 * Example:
 * <pre>{@code
 * ClickTutorial.start("example",
 *     ClickTutorial.Step.named("main-menu", "tutorial.example.menu"),
 *     ClickTutorial.Step.element(() -> someButton, "tutorial.example.button").done(() -> something()),
 *     ClickTutorial.Step.world(() -> Tmp.v1.set(x, y), "tutorial.example.world").radius(30f)
 * );
 * }</pre>
 */
public final class ClickTutorial{
    /** Settings prefix of the "seen" flag of every tutorial. */
    public static final String settingPrefix = "orbital.clicktut.";
    /** Default seconds a step waits for a missing target before it is skipped. */
    public static final float defaultTimeout = 10f;

    private static final int below = 0, above = 1, right = 2, left = 3;

    private static @Nullable Run current;
    private static @Nullable Overlay overlay;
    private static boolean hooked;

    private ClickTutorial(){
    }

    // ---------------------------------------------------------------- public API

    /** @return whether the tutorial with this id was already finished or skipped. */
    public static boolean seen(String id){
        return Core.settings != null && Core.settings.getBool(settingPrefix + id, false);
    }

    /** Marks a tutorial as seen without running it. */
    public static void markSeen(String id){
        if(Core.settings != null) Core.settings.put(settingPrefix + id, true);
    }

    /** Forgets the "seen" flag, so the next {@link #start} runs the tutorial again. */
    public static void reset(String id){
        if(Core.settings != null) Core.settings.remove(settingPrefix + id);
    }

    /**
     * Starts a tutorial unless it was already seen or any tutorial is running.
     * @return true when the tutorial actually started.
     */
    public static boolean start(String id, Step... steps){
        return create(id).steps(steps).start();
    }

    /** @return a builder for the options of {@link #start} (keep on reset, finish callback, force). */
    public static Builder create(String id){
        return new Builder(id);
    }

    /** @return whether any tutorial is running. */
    public static boolean active(){
        return current != null;
    }

    /** @return whether the tutorial with this id is running. */
    public static boolean active(String id){
        return current != null && current.id.equals(id);
    }

    /** @return the index of the running step, or -1 when no tutorial runs. */
    public static int stepIndex(){
        return current == null ? -1 : current.index;
    }

    /** Stops the running tutorial without marking it seen and without calling its finish callback. */
    public static void stop(){
        end(false, false);
    }

    /** Skips the running tutorial: marks it seen and calls its finish callback with {@code false}. */
    public static void skip(){
        end(true, false);
    }

    // ---------------------------------------------------------------- step definition

    /** One "tap here" step. Build with the static factories, then chain the options. */
    public static class Step{
        /** Bundle key of the sentence ({@code "@"} prefix optional). On desktop, {@code key + ".desktop"} wins when present. */
        public final String key;
        /** UI element target, or null. */
        public @Nullable Prov<Element> element;
        /** Stage (screen pixel, y up) point target, or null. */
        public @Nullable Prov<Vec2> screen;
        /** World point target, or null; converted with {@code Core.input.mouseScreen}. */
        public @Nullable Prov<Vec2> world;
        /** Ends the step when true (checked every frame, even while the target is missing). */
        public @Nullable Boolp done;
        /** The step is only shown (and its timeout only runs) while this is true. */
        public @Nullable Boolp when;
        /** For point targets: the dialog that must be the top one (null = no dialog open). */
        public @Nullable Prov<Element> owner;
        /** Ends the step when the player touches the target. */
        public boolean tap = true;
        /** Seconds the target may be missing before the step is skipped; 0 or less waits forever. */
        public float timeout = defaultTimeout;
        /** Radius of point targets, in UI units (scaled with {@link Scl}). */
        public float radius = 40f;

        private @Nullable Element cached;

        public Step(String key){
            this.key = key;
        }

        /** Targets a UI element, re-resolved every frame (return null while it does not exist). */
        public static Step element(Prov<Element> target, String key){
            Step step = new Step(key);
            step.element = target;
            return step;
        }

        /** Targets the first visible element with this {@link Element#name} anywhere in the scene. */
        public static Step named(String name, String key){
            Step step = new Step(key);
            step.element = () -> {
                if(usable(step.cached) && name.equals(step.cached.name)) return step.cached;
                if(Core.scene == null) return null;
                step.cached = Core.scene.find(e -> name.equals(e.name) && usable(e));
                return step.cached;
            };
            return step;
        }

        /** Targets the first visible element with this name inside a given root (e.g. a dialog). */
        public static Step named(Prov<Group> root, String name, String key){
            Step step = new Step(key);
            step.element = () -> {
                Group group = root.get();
                if(group == null) return null;
                if(usable(step.cached) && name.equals(step.cached.name) && step.cached.isDescendantOf(group)) return step.cached;
                step.cached = group.find(e -> name.equals(e.name) && usable(e));
                return step.cached;
            };
            return step;
        }

        /** Targets a point of the game world (world units). */
        public static Step world(Prov<Vec2> position, String key){
            Step step = new Step(key);
            step.world = position;
            return step;
        }

        /** Targets a point of the screen, in stage coordinates (pixels, origin bottom-left). */
        public static Step screen(Prov<Vec2> position, String key){
            Step step = new Step(key);
            step.screen = position;
            return step;
        }

        /** A step with no target: the sentence is shown at the top of the screen until {@code done}. */
        public static Step info(String key, Boolp done){
            Step step = new Step(key);
            step.done = done;
            step.tap = false;
            step.timeout = 0f;
            return step;
        }

        public Step done(Boolp done){
            this.done = done;
            return this;
        }

        public Step when(Boolp when){
            this.when = when;
            return this;
        }

        public Step tap(boolean tap){
            this.tap = tap;
            return this;
        }

        public Step timeout(float seconds){
            this.timeout = seconds;
            return this;
        }

        public Step radius(float radius){
            this.radius = radius;
            return this;
        }

        /** For point targets drawn inside a dialog (e.g. the star map): show only while it is the top dialog. */
        public Step owner(Prov<Element> dialog){
            this.owner = dialog;
            return this;
        }
    }

    /** Options of a tutorial run. */
    public static class Builder{
        final String id;
        Step[] steps = {};
        boolean keepOnReset, force;
        @Nullable Boolc finished;

        Builder(String id){
            this.id = id;
        }

        public Builder steps(Step... steps){
            this.steps = steps;
            return this;
        }

        /** Keeps running across {@link ResetEvent} (e.g. a tutorial that starts in the menu and goes on in the match). */
        public Builder keepOnReset(){
            this.keepOnReset = true;
            return this;
        }

        /** Runs even if already seen (e.g. a "retake tutorial" button). */
        public Builder force(){
            this.force = true;
            return this;
        }

        /** Called once when the run ends with every step done ({@code true}) or skipped by the player ({@code false}). */
        public Builder onFinish(Boolc finished){
            this.finished = finished;
            return this;
        }

        /** @return true when the tutorial actually started. */
        public boolean start(){
            if(headless || Core.scene == null || Core.settings == null) return false;
            if(steps == null || steps.length == 0) return false;
            if(!force && seen(id)) return false;
            //one tutorial at a time: a second call (same id or not) is ignored
            if(current != null) return false;

            hook();
            current = new Run(this);
            if(overlay.getScene() == null) Core.scene.add(overlay);
            overlay.toFront();
            overlay.hideTarget();
            overlay.shownStep = null;
            return true;
        }
    }

    // ---------------------------------------------------------------- internals

    private static final class Run{
        final String id;
        final Step[] steps;
        final boolean keepOnReset;
        final @Nullable Boolc finished;
        int index;
        float missingTime;
        boolean tapped, anyShown;

        Run(Builder b){
            id = b.id;
            steps = b.steps.clone();
            keepOnReset = b.keepOnReset;
            finished = b.finished;
        }

        Step step(){
            return steps[index];
        }

        void advance(){
            index++;
            missingTime = 0f;
            tapped = false;
            if(overlay != null) overlay.hideTarget();
            if(index >= steps.length){
                //every step was skipped for lack of a target: keep the tutorial for a later run
                end(anyShown, true);
            }
        }
    }

    private static void end(boolean markSeen, boolean completed){
        Run run = current;
        current = null;
        if(overlay != null) overlay.hideTarget();
        if(run == null) return;
        if(markSeen){
            markSeen(run.id);
            if(run.finished != null){
                try{
                    run.finished.get(completed);
                }catch(Throwable t){
                    Log.err("[click-tutorial] finish callback of " + run.id + " failed", t);
                }
            }
        }
    }

    private static void hook(){
        if(overlay == null) overlay = new Overlay();
        if(hooked) return;
        hooked = true;

        Events.on(ResetEvent.class, e -> {
            if(current != null && !current.keepOnReset) stop();
        });

        //touches on UI elements: a capture listener on the root sees every one of them first
        Core.scene.root.addCaptureListener(new InputListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                Run run = current;
                if(run != null && overlay != null && overlay.showing && overlay.targetElement != null
                    && event.targetActor != null && event.targetActor.isDescendantOf(overlay.targetElement)
                    && run.index < run.steps.length && run.step().tap){
                    run.tapped = true;
                }
                //never consume: the real element must still get the touch
                return false;
            }
        });
    }

    /** @return true when the element is in the scene, it and all its parents visible and not faded out. */
    public static boolean usable(@Nullable Element e){
        if(e == null || e.getScene() == null) return false;
        if(e.getWidth() <= 0f || e.getHeight() <= 0f) return false;
        for(Element c = e; c != null; c = c.parent){
            if(!c.visible || c.color.a <= 0.05f) return false;
        }
        return true;
    }

    /** @return the shown dialog nearest to the top of the scene, or null. */
    static @Nullable Dialog topDialog(){
        if(Core.scene == null) return null;
        var children = Core.scene.root.getChildren();
        for(int i = children.size - 1; i >= 0; i--){
            Element child = children.get(i);
            if(child instanceof Dialog d && d.visible && d.isShown()) return d;
        }
        return null;
    }

    static String text(String key){
        String k = key.startsWith("@") ? key.substring(1) : key;
        //same variant convention as HintsFragment (".mobile"), plus ".desktop" for mouse wording
        if(mobile && Core.bundle.has(k + ".mobile")) return UI.formatIcons(Core.bundle.get(k + ".mobile"));
        if(!mobile && Core.bundle.has(k + ".desktop")) return UI.formatIcons(Core.bundle.get(k + ".desktop"));
        return UI.formatIcons(Core.bundle.get(k));
    }

    /** Per-frame logic, run from the overlay's update. */
    static void update(){
        Overlay o = overlay;
        Run run = current;
        if(o == null) return;
        if(run == null){
            o.hideTarget();
            return;
        }

        try{
            if(run.index >= run.steps.length){
                end(run.anyShown, true);
                return;
            }
            Step step = run.step();

            if((step.done != null && step.done.get()) || run.tapped){
                run.advance();
                return;
            }

            boolean loading = ui != null && ui.loadfrag != null && ui.loadfrag.shown();
            if(loading || (step.when != null && !step.when.get())){
                o.hideTarget();
                return;
            }

            int status = o.locate(step);
            if(status == Overlay.found){
                if(o.shownStep != step) o.setStep(step, run.index, run.steps.length);
                run.anyShown = true;
                run.missingTime = 0f;
                o.layoutBubble();

                //point targets: a touch near the point counts as tapping it
                if(step.tap && o.targetElement == null && !o.infoOnly && Core.input.justTouched()){
                    float r = Scl.scl(step.radius) * 1.5f;
                    if(Mathf.within(Core.input.mouseX(), Core.input.mouseY(), o.cx(), o.cy(), r)){
                        run.advance();
                    }
                }
            }else{
                o.hideTarget();
                if(status == Overlay.missing){
                    run.missingTime += Core.graphics.getDeltaTime();
                    if(step.timeout > 0f && run.missingTime > step.timeout){
                        Log.info("[click-tutorial] @ step @: target missing for @s, skipped", run.id, run.index, step.timeout);
                        run.advance();
                    }
                }
            }
        }catch(Throwable t){
            //a broken target must never block the game: drop the step
            Log.err("[click-tutorial] step failed, skipped", t);
            if(current == run) run.advance();
        }
    }

    /** Full-screen layer on top of the scene: draws the highlight and holds the sentence bubble. */
    static final class Overlay extends WidgetGroup{
        static final int found = 0, missing = 1, covered = 2;

        final Table bubble = new Table();
        final Vec2 tmp = new Vec2();
        boolean showing, infoOnly;
        @Nullable Element targetElement;
        @Nullable Step shownStep;
        float tx, ty, tw, th;
        boolean point;
        int side = below;
        float anim;

        Overlay(){
            setFillParent(true);
            touchable = Touchable.childrenOnly;
            name = "click-tutorial";
            bubble.touchable = Touchable.childrenOnly;
            bubble.visible = false;
            addChild(bubble);
            update(() -> {
                anim += Core.graphics.getDeltaTime();
                ClickTutorial.update();
                //dialogs opened later are added above: stay on top while something is shown
                //...except under the welcome screen, which covers everything until it leaves
                if(showing && parent != null && parent.getChildren().peek() != this
                    && !orbital.ui.fragments.WelcomeFragment.showing()) toFront();
            });
        }

        float cx(){
            return tx + tw / 2f;
        }

        float cy(){
            return ty + th / 2f;
        }

        void hideTarget(){
            showing = false;
            bubble.visible = false;
            targetElement = null;
        }

        /** Resolves the step's target into the target rectangle (stage pixels). */
        int locate(Step step){
            float sw = Core.graphics.getWidth(), sh = Core.graphics.getHeight();
            infoOnly = false;

            if(step.element != null){
                Element e = step.element.get();
                if(!usable(e)) return missing;
                Dialog top = topDialog();
                if(top != null && !e.isDescendantOf(top)) return covered;

                tmp.set(0f, 0f);
                e.localToStageCoordinates(tmp);
                float x1 = tmp.x, y1 = tmp.y;
                tmp.set(e.getWidth(), e.getHeight());
                e.localToStageCoordinates(tmp);
                float x2 = tmp.x, y2 = tmp.y;

                tx = Math.min(x1, x2);
                ty = Math.min(y1, y2);
                tw = Math.abs(x2 - x1);
                th = Math.abs(y2 - y1);
                if(tx + tw < 0f || ty + th < 0f || tx > sw || ty > sh) return missing;

                point = false;
                targetElement = e;
                return found;
            }

            if(step.world != null || step.screen != null){
                Dialog top = topDialog();
                Element owner = step.owner == null ? null : step.owner.get();
                if(top != owner) return covered;

                Vec2 pos;
                if(step.world != null){
                    Vec2 w = step.world.get();
                    if(w == null) return missing;
                    pos = tmp.set(Core.input.mouseScreen(w.x, w.y));
                }else{
                    Vec2 s = step.screen.get();
                    if(s == null) return missing;
                    pos = tmp.set(s);
                }
                if(pos.x < 0f || pos.y < 0f || pos.x > sw || pos.y > sh) return missing;

                float r = Scl.scl(step.radius);
                tx = pos.x - r;
                ty = pos.y - r;
                tw = th = r * 2f;
                point = true;
                targetElement = null;
                return found;
            }

            //no target: sentence alone near the top centre, no ring
            infoOnly = true;
            point = false;
            targetElement = null;
            tw = th = 0f;
            tx = sw / 2f;
            ty = sh - Core.scene.marginTop - Scl.scl(70f);
            return found;
        }

        void setStep(Step step, int index, int total){
            shownStep = step;
            anim = 0f;
            bubble.clearChildren();
            bubble.background(Styles.black8);
            bubble.margin(mobile ? 10f : 8f);

            float units = Core.graphics.getWidth() / Scl.scl(1f);
            float width = Math.min(mobile ? 300f : 280f, units * 0.42f);

            Label label = bubble.add(text(step.key)).style(Styles.outlineLabel).width(width).wrap().left().get();
            label.touchable = Touchable.disabled;
            bubble.row();

            bubble.table(row -> {
                row.touchable = Touchable.childrenOnly;
                Label counter = row.add((index + 1) + "/" + total).color(Color.lightGray).left().growX().get();
                counter.touchable = Touchable.disabled;
                row.button("@tutorial.click.skip", Styles.cleart, ClickTutorial::skip)
                    .size(mobile ? 96f : 84f, mobile ? 44f : 36f).right();
            }).growX().padTop(6f);

            bubble.pack();
        }

        /** Places the bubble beside the target, inside the screen and its safe-area margins. */
        void layoutBubble(){
            bubble.pack();
            float bw = bubble.getWidth(), bh = bubble.getHeight();
            float m = Scl.scl(8f);
            float minX = Core.scene.marginLeft + m, maxX = Core.graphics.getWidth() - Core.scene.marginRight - m;
            float minY = Core.scene.marginBottom + m, maxY = Core.graphics.getHeight() - Core.scene.marginTop - m;

            if(infoOnly){
                //bubble is a child of the root, which Scene.act() offsets by the safe-area margins
                bubble.setPosition(Mathf.clamp(tx - bw / 2f, minX, Math.max(minX, maxX - bw)) - Core.scene.marginLeft, Mathf.clamp(ty - bh, minY, Math.max(minY, maxY - bh)) - Core.scene.marginBottom);
                showing = true;
                bubble.visible = true;
                return;
            }

            float gap = Scl.scl(44f);
            float cx = cx(), cy = cy();
            int[] order = cy > (minY + maxY) / 2f ? new int[]{below, above, left, right} : new int[]{above, below, right, left};
            //desktop layout: targets on the left edge are stacked button columns (main menu, star
            //map planet list); above/below covered the neighbouring buttons, the right side is free
            if(!mobile && cx < minX + (maxX - minX) / 3f){
                order = new int[]{right, below, above, left};
            }

            int chosen = -1;
            float bx = 0f, by = 0f;
            for(int s : order){
                float x, y;
                if(s == below || s == above){
                    x = Mathf.clamp(cx - bw / 2f, minX, Math.max(minX, maxX - bw));
                    y = s == below ? ty - gap - bh : ty + th + gap;
                }else{
                    y = Mathf.clamp(cy - bh / 2f, minY, Math.max(minY, maxY - bh));
                    x = s == right ? tx + tw + gap : tx - gap - bw;
                }
                if(x >= minX - 0.5f && x + bw <= maxX + 0.5f && y >= minY - 0.5f && y + bh <= maxY + 0.5f){
                    chosen = s;
                    bx = x;
                    by = y;
                    break;
                }
            }

            if(chosen == -1){
                //nothing fits cleanly (huge target or tiny screen): take the roomiest side and clamp
                float spaceBelow = ty - minY, spaceAbove = maxY - (ty + th), spaceRight = maxX - (tx + tw), spaceLeft = tx - minX;
                float best = Math.max(Math.max(spaceBelow, spaceAbove), Math.max(spaceRight, spaceLeft));
                chosen = best == spaceBelow ? below : best == spaceAbove ? above : best == spaceRight ? right : left;
                if(chosen == below || chosen == above){
                    bx = cx - bw / 2f;
                    by = chosen == below ? ty - gap - bh : ty + th + gap;
                }else{
                    by = cy - bh / 2f;
                    bx = chosen == right ? tx + tw + gap : tx - gap - bw;
                }
                bx = Mathf.clamp(bx, minX, Math.max(minX, maxX - bw));
                by = Mathf.clamp(by, minY, Math.max(minY, maxY - bh));
            }

            side = chosen;
            bubble.setPosition(bx - Core.scene.marginLeft, by - Core.scene.marginBottom);
            showing = true;
            bubble.visible = true;
        }

        @Override
        public void draw(){
            if(showing){
                drawHighlight();
            }
            super.draw();
        }

        void drawHighlight(){
            float alpha = parentAlpha * Mathf.clamp(anim * 4f);
            //screen position of the bubble: while drawing, x/y already carry the root's safe-area offset
            float bX = x + bubble.x, bY = y + bubble.y;

            //accent frame around the bubble so it reads as part of the highlight
            Draw.color(Pal.accent, alpha);
            Lines.stroke(Scl.scl(2f));
            Lines.rect(bX, bY, bubble.getWidth(), bubble.getHeight());

            if(infoOnly){
                Draw.reset();
                return;
            }

            float pulse = Mathf.absin(anim * 60f, 6f, 1f);
            float pad = Scl.scl(6f) + pulse * Scl.scl(4f);
            float cx = cx(), cy = cy();

            //steady ring
            Draw.color(Pal.accent, alpha);
            Lines.stroke(Scl.scl(3f));
            if(point){
                Lines.circle(cx, cy, tw / 2f + pad);
            }else{
                Lines.rect(tx - pad, ty - pad, tw + pad * 2f, th + pad * 2f);
            }

            //expanding ripple, once per second
            float t = anim % 1f;
            float grow = pad + t * Scl.scl(18f);
            Draw.color(Pal.accent, alpha * (1f - t) * 0.8f);
            Lines.stroke(Scl.scl(2f));
            if(point){
                Lines.circle(cx, cy, tw / 2f + grow);
            }else{
                Lines.rect(tx - grow, ty - grow, tw + grow * 2f, th + grow * 2f);
            }

            //bouncing arrow between the bubble and the target, pointing at the target
            float size = Scl.scl(14f), half = size * 0.7f;
            float bounce = Mathf.absin(anim * 60f, 4f, Scl.scl(5f));
            float edge = Scl.scl(10f) + Scl.scl(4f) + bounce;
            Draw.color(Pal.accent, alpha);
            switch(side){
                case below -> {
                    float ax = Mathf.clamp(cx, bX + half, bX + bubble.getWidth() - half);
                    float tip = ty - edge;
                    Fill.tri(ax, tip, ax - half, tip - size, ax + half, tip - size);
                }
                case above -> {
                    float ax = Mathf.clamp(cx, bX + half, bX + bubble.getWidth() - half);
                    float tip = ty + th + edge;
                    Fill.tri(ax, tip, ax - half, tip + size, ax + half, tip + size);
                }
                case right -> {
                    float ay = Mathf.clamp(cy, bY + half, bY + bubble.getHeight() - half);
                    float tip = tx + tw + edge;
                    Fill.tri(tip, ay, tip + size, ay - half, tip + size, ay + half);
                }
                default -> {
                    float ay = Mathf.clamp(cy, bY + half, bY + bubble.getHeight() - half);
                    float tip = tx - edge;
                    Fill.tri(tip, ay, tip - size, ay - half, tip - size, ay + half);
                }
            }
            Draw.reset();
        }
    }
}

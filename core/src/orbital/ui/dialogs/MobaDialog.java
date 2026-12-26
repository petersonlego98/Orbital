package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.actions.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.game.moba.*;
import orbital.game.moba.MobaMatch.*;
import orbital.gen.Icon;
import orbital.graphics.Pal;
import orbital.graphics.g3d.*;
import orbital.ui.*;
import static orbital.Vars.*;

/**
 * Full-screen 3D scene of the 5v5 MOBA mode: runs a {@link MobaMatch} (bots driving the ten T4
 * champions), draws it with {@link MobaSceneRenderer} — the map tiles, the structures as blocks and
 * every unit with its improved ground-unit model — and overlays health bars and a compact HUD.
 *
 * <p>Camera: WASD or the arrow keys pan, the mouse wheel zooms, dragging rotates, C cycles the
 * followed champion and F toggles following. The camera follows a champion of the blue team by
 * default.</p>
 */
public class MobaDialog extends BaseDialog{
    private static final float step = 1f / 30f;
    private static final float minDistance = 60f, maxDistance = 900f;
    private static final Color barBlue = Color.valueOf("4fa3ff"), barRed = Color.valueOf("ff5a4a");
    private static final Color barNeutral = Color.valueOf("c9b458"), barMonster = Color.valueOf("d06bff");
    private static final Color barShield = Color.valueOf("84f4c8");

    private static boolean open;

    private final MobaSceneRenderer scene3d = new MobaSceneRenderer();
    private final Vec3 world = new Vec3(), screen = new Vec3(), ahead = new Vec3();
    private MobaMatch match;
    private float accumulator, endTime;
    private int followedSlot;
    private boolean follow = true, paused;

    public MobaDialog(){
        super("", Styles.fullDialog);
        shouldPause = true;

        addListener(new InputListener(){
            @Override
            public boolean keyDown(InputEvent event, KeyCode key){
                if(key == KeyCode.escape || key == KeyCode.back){
                    //handled after this event, so closing does not also reach the scene behind
                    Core.app.post(MobaDialog.this::hide);
                    return true;
                }
                return isCameraKey(key);
            }

            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY){
                scene3d.distance = Mathf.clamp(scene3d.distance + amountY * 20f, minDistance, maxDistance);
                return true;
            }
        });
        hidden(() -> {
            open = false;
            //each open creates a fresh dialog and renderer: release the textures and batches of this one
            scene3d.dispose();
            if(mobile) platform.endForceLandscape();
        });
        onResize(() -> {
            if(isShown()) build();
        });
    }

    private static boolean isCameraKey(KeyCode key){
        return switch(key){
            case w, a, s, d, q, e, c, f, up, down, left, right, space -> true;
            default -> false;
        };
    }

    /** @return whether a MOBA scene is on screen. */
    public static boolean isOpen(){
        return open;
    }

    /** The running match. */
    public MobaMatch match(){
        return match;
    }

    /** Opens the scene and starts a fresh match. */
    public void open(){
        open = true;
        if(mobile) platform.beginForceLandscape();
        restart();
        build();
        //no fade: a translucent dialog would need its own depth buffer
        show(Core.scene, Actions.sequence());
        color.a = 1f;
        Core.scene.setScrollFocus(this);
    }

    private void restart(){
        match = MobaMode.newMatch(System.nanoTime());
        accumulator = 0f;
        endTime = 0f;
        followedSlot = 0;
        follow = true;
        paused = false;
        scene3d.reset();
        snapToChampion(1f);
    }

    private void build(){
        clearChildren();
        margin(0f);
        stack(new View(), new Table(this::buildHud), new Table(this::buildResult)).grow();
    }

    // ---- HUD -----------------------------------------------------------------------------------

    private void buildHud(Table t){
        t.touchable = Touchable.childrenOnly;
        t.margin(10f);
        t.table(top -> {
            top.button(Icon.left, Styles.clearNonei, this::hide).size(52f).left();
            top.add().growX();
            top.table(Styles.black6, info -> {
                info.margin(8f);
                info.label(this::status).style(Styles.outlineLabel);
            });
            top.add().growX();
            top.button(Icon.pause, Styles.clearNonei, () -> paused = !paused).size(52f)
                .update(b -> b.getStyle().imageUp = paused ? Icon.play : Icon.pause).right();
        }).growX().row();
        t.label(this::ticker).style(Styles.outlineLabel).color(Color.lightGray).padTop(4f).row();
        t.add().grow().row();
        t.table(bottom -> {
            float cardW = mobile ? 98f : 132f;
            bottom.table(Styles.black6, cards -> {
                cards.margin(6f);
                for(int slot = 0; slot < 5; slot++){
                    int s = slot;
                    cards.table(Styles.black3, card -> buildCard(card, s, cardW))
                        .width(cardW).pad(3f).get().addListener(new ClickListener(){
                            @Override
                            public void clicked(InputEvent event, float x, float y){
                                followedSlot = s;
                                follow = true;
                            }
                        });
                }
            }).left().bottom();
            bottom.add().growX();
            bottom.add("@moba.controls").style(Styles.outlineLabel).color(Color.lightGray).right().bottom();
        }).growX();
    }

    private void buildCard(Table card, int slot, float width){
        card.touchable = Touchable.enabled;
        card.margin(6f);
        card.defaults().width(width - 14f);
        card.label(() -> {
            Champion c = match.champion(0, slot);
            return (slot == followedSlot ? "> " : "") + c.def.label() + "  Nv " + c.level;
        }).style(Styles.outlineLabel).left().row();
        card.add(new Bar(
            () -> {
                Champion c = match.champion(0, slot);
                return (int)Math.max(0f, c.hp) + "/" + (int)c.maxHp;
            },
            () -> slot == followedSlot ? Pal.accent : Pal.health,
            () -> {
                Champion c = match.champion(0, slot);
                return c.maxHp <= 0f ? 0f : Mathf.clamp(c.hp / c.maxHp);
            }
        )).height(14f).row();
        card.label(() -> {
            Champion c = match.champion(0, slot);
            String dead = c.alive ? "" : "renasce " + (int)Math.ceil(Math.max(0f, c.respawnTimer)) + "s  ";
            return dead + (int)c.gold + "g  " + c.kills + "/" + c.deaths + "/" + c.assists;
        }).style(Styles.outlineLabel).color(Color.lightGray).fontScale(0.85f).left().row();
    }

    private void buildResult(Table t){
        t.touchable = Touchable.childrenOnly;
        t.visible(() -> match != null && match.over && endTime > 0.8f);
        t.table(Styles.black8, panel -> {
            panel.margin(18f);
            panel.label(() -> match.winner == 0 ? Core.bundle.get("moba.blue.wins") : match.winner == 1 ? Core.bundle.get("moba.red.wins") : Core.bundle.get("moba.draw"))
                .style(Styles.outlineLabel).fontScale(1.4f).row();
            panel.label(() -> {
                int sec = (int)match.time;
                return String.format("%02d:%02d", sec / 60, sec % 60) + "   "
                    + Core.bundle.format("moba.result", match.towersDestroyed(1), match.towersDestroyed(0), totalKills(0), totalKills(1));
            }).pad(10f).row();
            panel.table(buttons -> {
                buttons.defaults().size(170f, 56f).pad(4f);
                buttons.button("@moba.again", Icon.refresh, () -> {
                    restart();
                    build();
                });
                if(Core.graphics.isPortrait()) buttons.row();
                buttons.button("@back", Icon.left, this::hide);
            });
        });
    }

    private int totalKills(int team){
        int n = 0;
        for(Champion c : match.champions) if(c.team == team) n += c.kills;
        return n;
    }

    private CharSequence status(){
        if(match == null) return "";
        int sec = (int)match.time;
        return String.format("%02d:%02d", sec / 60, sec % 60)
            + "   " + Core.bundle.format("moba.score", match.towersDestroyed(1), match.towersDestroyed(0))
            + "   " + Core.bundle.format("moba.jungle", match.aliveMonsters(), match.reinforcements.size())
            + (paused ? "   " + Core.bundle.get("moba.paused") : "");
    }

    private CharSequence ticker(){
        if(match == null || match.feed.isEmpty()) return "";
        return match.feed.get(match.feed.size() - 1);
    }

    // ---- frame ---------------------------------------------------------------------------------

    @Override
    public void act(float delta){
        super.act(delta);
        if(!isShown() || match == null) return;
        if(Core.scene.getDialog() != this) return;
        float seconds = Math.min(Core.graphics.getDeltaTime(), 0.1f);
        readCamera(seconds);
        if(!paused && !match.over){
            accumulator += seconds;
            int steps = 0;
            while(accumulator >= step && steps < 8 && !match.over){
                match.update(step);
                accumulator -= step;
                steps++;
            }
            if(accumulator > step * 8f) accumulator = 0f;
        }
        if(match.over) endTime += seconds;
    }

    private void readCamera(float seconds){
        float dx = (down(KeyCode.d) || down(KeyCode.right) ? 1f : 0f) - (down(KeyCode.a) || down(KeyCode.left) ? 1f : 0f);
        float dz = (down(KeyCode.s) || down(KeyCode.down) ? 1f : 0f) - (down(KeyCode.w) || down(KeyCode.up) ? 1f : 0f);
        if(dx != 0f || dz != 0f){
            follow = false;
            float speed = scene3d.distance * 0.9f * seconds;
            float fx = -Mathf.sinDeg(scene3d.yaw), fz = -Mathf.cosDeg(scene3d.yaw);
            float rx = Mathf.cosDeg(scene3d.yaw), rz = -Mathf.sinDeg(scene3d.yaw);
            scene3d.focus.x += (fx * (-dz) + rx * dx) * speed;
            scene3d.focus.z += (fz * (-dz) + rz * dx) * speed;
        }
        if(down(KeyCode.q)) scene3d.yaw -= 90f * seconds;
        if(down(KeyCode.e)) scene3d.yaw += 90f * seconds;
        if(Core.input.keyTap(KeyCode.c)){
            followedSlot = (followedSlot + 1) % 5;
            follow = true;
        }
        if(Core.input.keyTap(KeyCode.f)) follow = !follow;
        if(follow) snapToChampion(Mathf.clamp(seconds * 6f, 0f, 1f));
        float limit = MobaMap.size * MobaMap.tileSize;
        scene3d.focus.x = Mathf.clamp(scene3d.focus.x, 0f, limit);
        scene3d.focus.z = Mathf.clamp(scene3d.focus.z, 0f, limit);
    }

    private static boolean down(KeyCode key){
        return Core.input.keyDown(key);
    }

    private void snapToChampion(float k){
        if(match == null) return;
        Champion c = match.champion(0, followedSlot);
        float tx = c.x * MobaMap.tileSize, tz = c.y * MobaMap.tileSize;
        scene3d.focus.x += (tx - scene3d.focus.x) * k;
        scene3d.focus.z += (tz - scene3d.focus.z) * k;
    }

    // ---- 3D view -------------------------------------------------------------------------------

    /** The 3D scene plus the health bars drawn over it; also takes the drags that rotate the camera. */
    private class View extends Element{
        private final Mat oldTransform = new Mat(), identity = new Mat();
        private float lastX, lastY, moved;
        private int dragPointer = -1;

        View(){
            addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(dragPointer != -1) return false;
                    dragPointer = pointer;
                    lastX = x;
                    lastY = y;
                    moved = 0f;
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    if(pointer != dragPointer) return;
                    float dx = x - lastX, dy = y - lastY;
                    lastX = x;
                    lastY = y;
                    moved += Math.abs(dx) + Math.abs(dy);
                    if(moved < Scl.scl(8f)) return;
                    scene3d.yaw -= dx / Scl.scl(3.5f);
                    scene3d.pitch = Mathf.clamp(scene3d.pitch - dy / Scl.scl(4.5f), 18f, 86f);
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(pointer == dragPointer) dragPointer = -1;
                }
            });
        }

        @Override
        public void draw(){
            //the 3D scene covers the whole screen: draw over it in screen coordinates
            oldTransform.set(Draw.trans());
            Draw.trans(identity);
            if(match != null){
                scene3d.render(match, Core.graphics.getWidth(), Core.graphics.getHeight());
                drawBars();
            }
            Draw.trans(oldTransform);
        }

        private void drawBars(){
            float ts = MobaMap.tileSize;
            float screenW = Core.graphics.getWidth(), screenH = Core.graphics.getHeight();
            for(int i = 0; i < match.entities.size(); i++){
                Entity e = match.entities.get(i);
                if(!e.alive) continue;
                boolean champion = e instanceof Champion, monster = e instanceof Monster, structure = e instanceof Structure;
                boolean reinforcement = e instanceof Reinforcement, camp = e instanceof Camp;
                //minions only show a bar once damaged: a wave would be a wall of bars
                if(e instanceof Minion && e.hp >= e.maxHp) continue;
                float w = champion ? 46f : structure ? 58f : monster ? 76f : reinforcement ? 58f : camp ? 26f : 16f;
                float h = champion || monster || structure || reinforcement ? 5f : 3f;
                world.set(e.x * ts, scene3d.unitTop(e) + 1.5f, e.y * ts);
                if(ahead.set(world).sub(scene3d.cam.position).dot(scene3d.cam.direction) <= 0f) continue;
                scene3d.cam.project(screen.set(world));
                float sx = screen.x, sy = screen.y;
                if(sx < -w || sx > screenW + w || sy < -30f || sy > screenH + 30f) continue;
                Draw.color(Color.black, 0.65f);
                Fill.crect(sx - w / 2f - 1f, sy - 1f, w + 2f, h + 2f);
                Draw.color(barColor(e));
                float frac = e.maxHp <= 0f ? 0f : Mathf.clamp(e.hp / e.maxHp);
                Fill.crect(sx - w / 2f, sy, w * frac, h);
                if(e.shield > 0f){
                    Draw.color(barShield);
                    Fill.crect(sx - w / 2f, sy + h, w * Mathf.clamp(e.shield / Math.max(1f, e.maxHp)), 2f);
                }
                if(champion){
                    Champion c = (Champion)e;
                    Fonts.outline.setColor(barColor(e));
                    Fonts.outline.getData().setScale(0.7f);
                    Fonts.outline.draw(c.name, sx, sy + h + 4f, Align.center);
                    Fonts.outline.getData().setScale(1f);
                    if(c == match.champion(0, followedSlot)){
                        Draw.color(Pal.accent);
                        Lines.stroke(2f);
                        Lines.circle(sx, sy + h + 16f, 4f);
                    }
                }
            }
            Draw.color();
        }

        private Color barColor(Entity e){
            if(e.team == 0) return barBlue;
            if(e.team == 1) return barRed;
            return e instanceof Monster ? barMonster : barNeutral;
        }
    }
}

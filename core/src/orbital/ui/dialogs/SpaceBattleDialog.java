package orbital.ui.dialogs;

import arc.*;
import arc.audio.*;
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
import orbital.audio.*;
import orbital.game.space.*;
import orbital.game.space.SpaceBattle.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.graphics.g3d.*;
import orbital.input.*;
import orbital.ui.*;

import static orbital.Vars.*;

/** Full-screen 3D battlefield reached through the portal next to Quatia. Never touches campaign data. */
public class SpaceBattleDialog extends BaseDialog{
    private static final String bestKey = "orbital.portal-best-wave", lightKey = "orbital.portal-light-graphics";
    private static final float stickRadius = 70f, warpTime = 1.3f;

    private static boolean open;
    private static @Nullable Music music;

    private final SpaceBattleRenderer scene3d = new SpaceBattleRenderer();
    private final Vec3 tmp = new Vec3();
    private final Vec2 stick = new Vec2(), stickOrigin = new Vec2();
    private final SpaceBattleAudio audio = new SpaceBattleAudio(scene3d.cam);
    private final TextureRegion flare = new TextureRegion();
    private SpaceBattle battle = new SpaceBattle(0);
    private Runnable onExit = () -> {};
    private @Nullable Button upButton, downButton, boostButton;
    private int stickPointer = -1;
    /** Flash of the jump; seconds since the end; seconds left of slow motion; battle time since the last frame. */
    private float warp, endTime, slow, advanced;
    private boolean leftPortal, finished;

    public SpaceBattleDialog(){
        super("", Styles.fullDialog);
        shouldPause = true;

        addListener(new InputListener(){
            @Override
            public boolean keyDown(InputEvent event, KeyCode key){
                if(key == KeyCode.escape || key == KeyCode.back){
                    //handled after this event, or the confirmation would receive the same key
                    Core.app.post(SpaceBattleDialog.this::askLeave);
                    return true;
                }
                return false;
            }

            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY){
                scene3d.distance = Mathf.clamp(scene3d.distance + amountY * 3f, 18f, 70f);
                return true;
            }
        });
        hidden(() -> {
            open = false;
            audio.stop();
        });
        onResize(this::build);
    }

    /** @return whether a battle is on screen; its sounds must play even while the sector is paused. */
    public static boolean isOpen(){
        return open;
    }

    /** Track the battle wants to hear right now. */
    public static @Nullable Music music(){
        return music;
    }

    /**
     * Starts a new battle.
     * @param onExit runs after the player leaves the battlefield
     */
    public void enter(Runnable onExit){
        this.onExit = onExit;
        open = true;
        scene3d.preload(battle);
        scene3d.quality(!Core.settings.getBool(lightKey, false));
        flare.set(scene3d.flare());
        restart();
        build();
        //no fade: a translucent dialog would need its own depth buffer, and the warp flash covers the cut
        show(Core.scene, Actions.sequence());
        color.a = 1f;
        Core.scene.setScrollFocus(this);
        audio.enter();
    }

    /** The running battle. */
    public SpaceBattle battle(){
        return battle;
    }

    private void restart(){
        battle = new SpaceBattle(Time.millis());
        battle.cues = this::cue;
        scene3d.reset();
        audio.reset();
        stick.setZero();
        stickPointer = -1;
        warp = 1f;
        endTime = slow = advanced = 0f;
        leftPortal = finished = false;
    }

    private void askLeave(){
        if(!isShown() || Core.scene.getDialog() != this) return;
        if(battle.state != State.fighting){
            leave();
        }else{
            ui.showConfirm("@portal.leave", "@portal.leave.confirm", this::leave);
        }
    }

    private void leave(){
        if(!isShown()) return;
        hide(null);
        onExit.run();
    }

    private void build(){
        clearChildren();
        margin(0f);
        stack(new View(), new Table(this::buildHud), new Table(this::buildResult)).grow();
    }

    private void buildHud(Table t){
        t.touchable = Touchable.childrenOnly;
        t.margin(10f);
        t.table(top -> {
            top.button(Icon.left, Styles.clearNonei, this::askLeave).size(56f).left();
            top.add().growX();
            top.table(Styles.black6, info -> {
                info.margin(8f);
                info.label(this::status).style(Styles.outlineLabel);
            });
            top.add().growX();
            top.button(Icon.eyeSmall, Styles.clearNonei, this::toggleQuality).size(56f).right();
        }).growX().row();
        t.label(this::notice).style(Styles.outlineLabel).padTop(6f).row();
        t.add().grow().row();
        t.table(bottom -> {
            bottom.table(Styles.black6, bars -> {
                bars.margin(6f);
                bars.defaults().width(mobile ? 170f : 260f).height(20f).pad(2f);
                bars.add(new orbital.ui.Bar(() -> Core.bundle.format("portal.fuel", (int)battle.fuel), () -> Pal.accent, () -> battle.fuel / SpaceBattle.maxFuel)).row();
                bars.add(new orbital.ui.Bar(() -> Core.bundle.format("portal.shield", (int)battle.shield), () -> StarPortal.light, () -> battle.shield / SpaceBattle.maxShield)).row();
                bars.add(new orbital.ui.Bar(() -> Core.bundle.format("portal.hull", Math.max(0, Mathf.ceil(battle.player.health))), () -> Pal.health, () -> Mathf.clamp(battle.player.health / battle.player.kind.health)));
            }).left().bottom();
            bottom.add().growX();
            if(mobile){
                bottom.table(lift -> {
                    lift.defaults().size(72f).pad(4f);
                    lift.add();
                    upButton = lift.button(Icon.upOpen, Styles.clearNonei, () -> {}).get();
                    lift.row();
                    boostButton = lift.button(Icon.power, Styles.clearNonei, () -> {}).get();
                    downButton = lift.button(Icon.downOpen, Styles.clearNonei, () -> {}).get();
                }).right().bottom();
            }else{
                upButton = downButton = boostButton = null;
                bottom.add("@portal.controls").style(Styles.outlineLabel).color(Color.lightGray).right().bottom();
            }
        }).growX();
    }

    private void toggleQuality(){
        boolean light = !Core.settings.getBool(lightKey, false);
        Core.settings.put(lightKey, light);
        scene3d.quality(!light);
        ui.showInfoToast(Core.bundle.get(light ? "portal.quality.light" : "portal.quality.max"), 2f);
    }

    private void buildResult(Table t){
        t.touchable = Touchable.childrenOnly;
        t.visible(() -> battle.state != State.fighting && endTime > 1.2f);
        t.table(Styles.black8, panel -> {
            panel.margin(18f);
            panel.label(() -> battle.state == State.won ? "@portal.won" : "@portal.lost").style(Styles.outlineLabel).fontScale(1.4f).row();
            panel.label(() -> Core.bundle.format("portal.result", battle.wave, SpaceBattle.totalWaves, battle.kills, Core.settings.getInt(bestKey, 0))).pad(10f).row();
            panel.table(buttons -> {
                buttons.defaults().size(170f, 56f).pad(4f);
                buttons.button("@portal.again", Icon.refresh, this::restart);
                if(Core.graphics.isPortrait()) buttons.row();
                buttons.button("@portal.return", Icon.left, this::leave);
            });
        });
    }

    private CharSequence status(){
        if(battle.state != State.fighting) return Core.bundle.format("wave.cap", battle.wave, SpaceBattle.totalWaves);
        if(battle.enemies.isEmpty()) return Core.bundle.format("wave.waiting", Mathf.ceil(battle.waveCountdown()));
        return Core.bundle.format("wave.cap", battle.wave, SpaceBattle.totalWaves) + "  " + Core.bundle.format(battle.enemies.size == 1 ? "wave.enemy" : "wave.enemies", battle.enemies.size);
    }

    /** What the battlefield is doing to the player right now: storm first, then supply points. */
    private CharSequence notice(){
        if(battle.state != State.fighting) return "";
        if(battle.storm()) return Core.bundle.get("portal.storm");
        if(battle.stormCountdown() > 0f) return Core.bundle.format("portal.storm.warning", Mathf.ceil(battle.stormCountdown()));
        if(battle.nearIce() && battle.fuel < SpaceBattle.maxFuel) return Core.bundle.get("portal.refuel");
        if(battle.nearArtifact() && battle.player.health < battle.player.kind.health) return Core.bundle.get("portal.repair");
        return "";
    }

    @Override
    public void act(float delta){
        super.act(delta);
        //confirmation dialogs on top pause the battle
        advanced = 0f;
        if(!isShown()) return;
        if(Core.scene.getDialog() != this){
            audio.pause();
            return;
        }

        float seconds = Math.min(Core.graphics.getDeltaTime(), 0.1f);
        warp = Math.max(0f, warp - seconds / warpTime);
        readInput();
        //the decisive blow is worth a second look
        slow = Math.max(0f, slow - seconds);
        advanced = seconds * Mathf.lerp(1f, 0.25f, Mathf.clamp(slow * 2f));
        battle.update(advanced);
        audio.update(battle, advanced);
        music = audio.music(battle);

        if(battle.state != State.fighting){
            endTime += seconds;
            if(!finished){
                finished = true;
                int cleared = battle.state == State.won ? battle.wave : battle.wave - 1;
                if(cleared > Core.settings.getInt(bestKey, 0)) Core.settings.put(bestKey, cleared);
            }
        }

        //the ring is the way out, but only after having flown away from it once
        if(!battle.atPortal()) leftPortal = true;
        else if(leftPortal && battle.state != State.lost) leave();
    }

    private void readInput(){
        float right = Core.input.axis(Binding.moveX), forward = Core.input.axis(Binding.moveY);
        float lift = Mathf.num(Core.input.keyDown(KeyCode.e)) - Mathf.num(Core.input.keyDown(KeyCode.q));
        if(stickPointer != -1){
            right += stick.x / Scl.scl(stickRadius);
            forward += stick.y / Scl.scl(stickRadius);
        }
        if(upButton != null && upButton.isPressed()) lift += 1f;
        if(downButton != null && downButton.isPressed()) lift -= 1f;

        battle.boost = Core.input.keyDown(KeyCode.shiftLeft) || boostButton != null && boostButton.isPressed();

        float sin = Mathf.sinDeg(scene3d.yaw), cos = Mathf.cosDeg(scene3d.yaw);
        battle.input.set(right * cos - forward * sin, lift, -right * sin - forward * cos);
    }

    private void cue(Cue cue, Vec3 pos){
        audio.cue(cue, pos);
        scene3d.cue(battle, cue, pos);
        if(cue == Cue.bossKill) slow = 0.7f;
        if(cue == Cue.won || cue == Cue.lost) slow = 1.4f;
    }

    /** The 3D scene plus the markers drawn over it; also takes the touches that no button wants. */
    private class View extends Element{
        View(){
            addListener(new InputListener(){
                float lastX, lastY, moved;
                int dragPointer = -1;

                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(mobile && stickPointer == -1 && x < width * 0.45f && y < height * 0.6f){
                        stickPointer = pointer;
                        stickOrigin.set(x, y);
                        stick.setZero();
                        return true;
                    }
                    if(dragPointer != -1) return false;
                    dragPointer = pointer;
                    lastX = x;
                    lastY = y;
                    moved = 0f;
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    if(pointer == stickPointer){
                        stick.set(x, y).sub(stickOrigin).limit(Scl.scl(stickRadius));
                    }else if(pointer == dragPointer){
                        float dx = x - lastX, dy = y - lastY;
                        lastX = x;
                        lastY = y;
                        moved += Math.abs(dx) + Math.abs(dy);
                        if(moved < Scl.scl(8f)) return;
                        scene3d.yaw -= dx / Scl.scl(3.5f);
                        scene3d.pitch = Mathf.clamp(scene3d.pitch - dy / Scl.scl(4.5f), -20f, 86f);
                    }
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(pointer == stickPointer){
                        stickPointer = -1;
                        stick.setZero();
                    }else if(pointer == dragPointer){
                        dragPointer = -1;
                        if(moved < Scl.scl(8f)) battle.focus = pick(event.stageX, event.stageY);
                    }
                }
            });
        }

        private @Nullable Ship pick(float x, float y){
            Ray ray = scene3d.cam.getPickRay(x, y);
            Ship result = null;
            float best = Float.MAX_VALUE;
            for(Ship enemy : battle.enemies){
                float along = tmp.set(enemy.pos).sub(ray.origin).dot(ray.direction);
                //generous for fingers: small drones are hard to hit
                float miss = tmp.set(ray.direction).scl(along).add(ray.origin).dst(enemy.pos);
                if(along > 0f && miss < enemy.kind.size * 0.8f && miss < best){
                    best = miss;
                    result = enemy;
                }
            }
            return result;
        }

        @Override
        public void draw(){
            scene3d.render(battle, Core.graphics.getWidth(), Core.graphics.getHeight(), advanced);
            advanced = 0f;
            drawFlare();

            for(Ship enemy : battle.enemies) drawMarker(enemy);

            if(battle.storm()){
                Draw.color(Color.orange, 0.07f + Mathf.absin(Time.globalTime, 2f, 0.04f));
                Fill.crect(0f, 0f, Core.graphics.getWidth(), Core.graphics.getHeight());
            }

            if(stickPointer != -1){
                Draw.color(Color.white, 0.25f);
                Fill.circle(x + stickOrigin.x, y + stickOrigin.y, Scl.scl(stickRadius));
                Draw.color(StarPortal.light, 0.7f);
                Fill.circle(x + stickOrigin.x + stick.x, y + stickOrigin.y + stick.y, Scl.scl(26f));
            }
            vignette(Color.black, 0.35f);
            float hurt = battle.state == State.lost ? 0.4f : battle.shield > 0f ? 0f : battle.player.flash * 0.45f;
            if(battle.state == State.fighting && battle.player.health < battle.player.kind.health * 0.35f) hurt = Math.max(hurt, Mathf.absin(Time.globalTime, 7f, 0.35f));
            vignette(Pal.remove, hurt);
            if(warp > 0f) drawJump();
            if(warp > 0f){
                Draw.color(StarPortal.light, Color.white, warp);
                Draw.alpha(Interp.pow2In.apply(warp));
                Fill.crect(0f, 0f, Core.graphics.getWidth(), Core.graphics.getHeight());
            }
            Draw.reset();
        }

        /** Darkens or tints the borders, leaving the middle clear. */
        private void vignette(Color color, float alpha){
            if(alpha <= 0.01f) return;
            //the dialog keeps a margin: cover the whole screen, not just this element
            float width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
            float edge = Tmp.c1.set(color).a(alpha).toFloatBits(), clear = Tmp.c1.a(0f).toFloatBits();
            float w = width * 0.22f, h = height * 0.22f;
            Draw.color();
            Fill.quad(0f, 0f, edge, w, 0f, clear, w, height, clear, 0f, height, edge);
            Fill.quad(width - w, 0f, clear, width, 0f, edge, width, height, edge, width - w, height, clear);
            Fill.quad(0f, 0f, edge, width, 0f, edge, width, h, clear, 0f, h, clear);
            Fill.quad(0f, height - h, clear, width, height - h, clear, width, height, edge, 0f, height, edge);
        }

        /** Reflections of the sun inside the lens, on the line through the middle of the screen. */
        private void drawFlare(){
            if(scene3d.sunVisible < 0.02f) return;
            float width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
            Draw.blend(Blending.additive);
            float dx = width / 2f - scene3d.sunScreen.x, dy = height / 2f - scene3d.sunScreen.y, unit = Math.min(width, height);
            for(int i = 0; i < 6; i++){
                float along = 0.35f + i * 0.33f, size = unit * (i % 2 == 0 ? 0.09f : 0.2f) * (1f + i * 0.12f);
                Draw.color(i % 3 == 0 ? Color.orange : i % 3 == 1 ? StarPortal.light : Pal.heal, 0.22f * scene3d.sunVisible);
                Draw.rect(flare, scene3d.sunScreen.x + dx * along, scene3d.sunScreen.y + dy * along, size, size);
            }
            Draw.color(Color.orange, 0.3f * scene3d.sunVisible);
            Draw.rect(flare, scene3d.sunScreen.x, scene3d.sunScreen.y, width * 1.3f, unit * 0.05f);
            Draw.blend();
            Draw.color();
        }

        /** Streaks rushing past while the ship comes out of the portal. */
        private void drawJump(){
            float width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
            float fin = 1f - warp, reach = Mathf.len(width, height) / 2f;
            Draw.blend(Blending.additive);
            for(int i = 0; i < 90; i++){
                float angle = Mathf.randomSeed(i * 3L + 1, 360f), start = (Mathf.randomSeed(i * 7L + 2) + fin * 1.6f) % 1f;
                float cos = Mathf.cosDeg(angle), sin = Mathf.sinDeg(angle), from = reach * start, to = Math.min(reach * 1.1f, from + reach * 0.35f * warp);
                Draw.color(i % 3 == 0 ? Color.white : StarPortal.light, warp * start);
                Lines.stroke(Scl.scl(1f + 2.5f * start));
                Lines.line(width / 2f + cos * from, height / 2f + sin * from, width / 2f + cos * to, height / 2f + sin * to);
            }
            Draw.blend();
            Draw.color();
        }

        private void drawMarker(Ship enemy){
            boolean ahead = tmp.set(enemy.pos).sub(scene3d.cam.position).dot(scene3d.cam.direction) > 0f;
            scene3d.cam.project(tmp.set(enemy.pos));
            float sx = tmp.x, sy = tmp.y, pad = Scl.scl(28f);
            boolean boss = enemy.kind == Kind.brood, focused = enemy == battle.focus;

            if(ahead && sx > 0f && sx < width && sy > 0f && sy < height){
                float w = Scl.scl(boss ? 90f : 44f), h = Scl.scl(5f), top = sy + Scl.scl(boss ? 60f : 30f);
                if(focused){
                    Draw.color(Pal.accent);
                    Lines.stroke(Scl.scl(2f));
                    Lines.poly(sx, sy, 4, w * 0.7f, Time.globalTime);
                }
                Draw.color(Color.black, 0.6f);
                Fill.crect(sx - w / 2f, top, w, h);
                Draw.color(focused ? Pal.accent : Pal.remove);
                Fill.crect(sx - w / 2f, top, w * Mathf.clamp(enemy.health / enemy.kind.health), h);
                return;
            }

            //the storm blinds the radar too
            if(battle.storm()) return;

            //off-screen: an arrow on the border. A point behind the camera projects mirrored
            float dx = sx - width / 2f, dy = sy - height / 2f;
            if(!ahead){
                dx = -dx;
                dy = -dy;
            }
            float scale = Math.min((width / 2f - pad) / Math.max(Math.abs(dx), 0.01f), (height / 2f - pad) / Math.max(Math.abs(dy), 0.01f));
            Draw.color(focused ? Pal.accent : Pal.remove);
            Fill.poly(width / 2f + dx * scale, height / 2f + dy * scale, 3, Scl.scl(11f), Mathf.atan2(dx, dy) * Mathf.radDeg);
        }
    }
}

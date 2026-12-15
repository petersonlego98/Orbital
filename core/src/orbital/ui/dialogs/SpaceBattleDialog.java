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
    private static final String bestKey = "orbital.portal-best-wave";
    private static final float stickRadius = 70f, warpTime = 1.1f;

    private static boolean open;

    private final SpaceBattleRenderer scene3d = new SpaceBattleRenderer();
    private final Vec3 tmp = new Vec3();
    private final Vec2 stick = new Vec2(), stickOrigin = new Vec2();
    private final long[] lastSound = new long[Cue.values().length];
    private SpaceBattle battle = new SpaceBattle(0);
    private Runnable onExit = () -> {};
    private @Nullable Button upButton, downButton, boostButton;
    private int stickPointer = -1;
    private float warp, endTime;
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
        hidden(() -> open = false);
        onResize(this::build);
    }

    /** @return whether a battle is on screen; its sounds must play even while the sector is paused. */
    public static boolean isOpen(){
        return open;
    }

    /**
     * Starts a new battle.
     * @param onExit runs after the player leaves the battlefield
     */
    public void enter(Runnable onExit){
        this.onExit = onExit;
        open = true;
        restart();
        scene3d.preload(battle);
        build();
        //no fade: a translucent dialog would need its own depth buffer, and the warp flash covers the cut
        show(Core.scene, Actions.sequence());
        color.a = 1f;
        Core.scene.setScrollFocus(this);
        Sounds.massdriverReceive.play(0.8f);
    }

    /** The running battle. */
    public SpaceBattle battle(){
        return battle;
    }

    private void restart(){
        battle = new SpaceBattle(Time.millis());
        battle.cues = this::cue;
        scene3d.reset();
        stick.setZero();
        stickPointer = -1;
        warp = 1f;
        endTime = 0f;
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
            top.add().size(56f);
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
        if(!isShown() || Core.scene.getDialog() != this) return;

        float seconds = Math.min(Core.graphics.getDeltaTime(), 0.1f);
        warp = Math.max(0f, warp - seconds / warpTime);
        readInput();
        battle.update(seconds);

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
        Sound sound = switch(cue){
            case shootMalign -> Sounds.shootMalign;
            case shootForeshadow -> Sounds.shootForeshadow;
            case shootDisperse -> Sounds.shootDisperse;
            case shootSwarmer -> Sounds.shootMissile;
            case shootSegment -> Sounds.shootSegment;
            case enemyShoot -> Sounds.shootLaser;
            case hit -> Sounds.shieldHit;
            case kill -> Sounds.unitExplode2;
            case bossKill, lost -> Sounds.unitExplode3;
            case wave -> Sounds.waveSpawn;
            case storm -> Sounds.shockwaveTower;
            case won -> Sounds.uiUnlock;
        };
        //five automatic guns would otherwise stack into noise
        if(Time.timeSinceMillis(lastSound[cue.ordinal()]) < 90) return;
        lastSound[cue.ordinal()] = Time.millis();
        float volume = cue.ordinal() >= Cue.kill.ordinal() ? 0.8f : 0.35f;
        sound.play(volume * Mathf.clamp(1.15f - pos.dst(battle.player.pos) / 80f, 0.2f, 1f), Mathf.random(0.95f, 1.05f), 0f);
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
            scene3d.render(battle, Core.graphics.getWidth(), Core.graphics.getHeight());

            for(Ship enemy : battle.enemies) drawMarker(enemy);

            if(battle.storm()){
                Draw.color(Color.orange, 0.07f + Mathf.absin(Time.globalTime, 2f, 0.04f));
                Fill.crect(x, y, width, height);
            }

            if(stickPointer != -1){
                Draw.color(Color.white, 0.25f);
                Fill.circle(x + stickOrigin.x, y + stickOrigin.y, Scl.scl(stickRadius));
                Draw.color(StarPortal.light, 0.7f);
                Fill.circle(x + stickOrigin.x + stick.x, y + stickOrigin.y + stick.y, Scl.scl(26f));
            }
            boolean lost = battle.state == State.lost;
            if(lost || battle.player.flash > 0f && battle.shield <= 0f){
                Draw.color(Pal.remove, lost ? 0.25f : battle.player.flash * 0.2f);
                Fill.crect(x, y, width, height);
            }
            if(warp > 0f){
                Draw.color(StarPortal.light, Color.white, warp);
                Draw.alpha(Interp.pow2In.apply(warp));
                Fill.crect(x, y, width, height);
            }
            Draw.reset();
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

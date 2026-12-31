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
import orbital.game.WaveRewards;
import orbital.game.multiplayer.PlayerColors;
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
    private static final String bestKey = "orbital.portal-best-wave", lightKey = SpaceBattleRenderer.lightKey;
    private static final float stickRadius = 70f, stickHome = 110f, warpTime = 1.3f;
    /** Camera rotation in degrees per second at full stick deflection. */
    private static final float stickYaw = 150f, stickPitch = 85f;

    private static boolean open;
    private static @Nullable Music music;

    private final SpaceBattleRenderer scene3d = new SpaceBattleRenderer();
    private final BattleSight sight = new BattleSight();
    private final Vec3 tmp = new Vec3();
    private final Vec2 stick = new Vec2(), stickOrigin = new Vec2(), look = new Vec2(), lookOrigin = new Vec2();
    private final CometScene film = new CometScene();
    private final SpaceBattleAudio audio = new SpaceBattleAudio(scene3d.cam);
    private final TextureRegion flare = new TextureRegion();
    private SpaceBattle battle = new SpaceBattle(0);
    private Runnable onExit = () -> {};
    private @Nullable Button upButton, downButton, boostButton;
    private int stickPointer = -1, lookPointer = -1;
    /** Flash of the jump; seconds since the end; seconds left of slow motion; battle time since the last frame. */
    private float warp, endTime, slow, advanced;
    private int rewardedWaves;
    private boolean leftPortal, finished;
    /** Whether the comet's film is running, whether the player came from a sector, and how long the film has waited for the screen to turn. */
    private boolean filming, fromSector, struck;
    private float turning;
    private float edgeLookTime;
    private @Nullable MpMatch match, pendingMatch;
    private boolean matchFailureShown;
    private @Nullable Image localColorSwatch;

    public SpaceBattleDialog(){
        super("", Styles.fullDialog);
        shouldPause = true;

        addListener(new InputListener(){
            @Override
            public boolean keyDown(InputEvent event, KeyCode key){
                if(filming){
                    skipFilm();
                    return true;
                }
                if(key == KeyCode.escape || key == KeyCode.back){
                    //handled after this event, or the confirmation would receive the same key
                    Core.app.post(SpaceBattleDialog.this::askLeave);
                    return true;
                }
                return false;
            }

            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY){
                scene3d.distance = Mathf.clamp(scene3d.distance + amountY * 3f, 18f, 160f);
                return true;
            }
        });
        hidden(() -> {
            open = false;
            audio.stop();
            if(match != null){
                match.close();
                match = null;
            }
            if(mobile) platform.endForceLandscape();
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
        pendingMatch = null;
        fromSector = filming = false;
        open();
        audio.enter();
    }

    /** Starts a synchronized multiplayer battle using the host-authoritative match transport. */
    public void enterMultiplayer(MpMatch match, Runnable onExit){
        this.onExit = onExit;
        this.pendingMatch = match;
        fromSector = filming = false;
        open();
        audio.enter();
    }

    /** The electric comet drags the player from the current sector into the battle, film included. */
    public void enterByComet(){
        if(isShown()) return;
        onExit = () -> {};
        fromSector = filming = true;
        struck = false;
        turning = 0f;
        film.start(!Core.settings.getBool(lightKey, false));
        open();
        warp = 0f;
        Sounds.acceleratorCharge.play(Core.audio.sfxVolume, 0.7f, 0f);
    }

    private void skipFilm(){
        if(film.time() > 0.6f) film.skip();
    }

    private void open(){
        open = true;
        //the touch layout is portrait: too narrow for a dogfight
        if(mobile) platform.beginForceLandscape();
        scene3d.preload(battle);
        scene3d.quality(!Core.settings.getBool(lightKey, false));
        flare.set(scene3d.flare());
        restart();
        build();
        //no fade: a translucent dialog would need its own depth buffer, and the warp flash covers the cut
        show(Core.scene, Actions.sequence());
        color.a = 1f;
        Core.scene.setScrollFocus(this);
    }

    /** The running battle. */
    public SpaceBattle battle(){
        return battle;
    }

    private void restart(){
        if(match != null){
            match.close();
            match = null;
        }
        if(pendingMatch != null){
            match = pendingMatch;
            pendingMatch = null;
            battle = new SpaceBattle(match.seed);
            battle.localColor = match.localColor();
            matchFailureShown = false;
        }else{
            battle = new SpaceBattle(Time.millis());
        }
        battle.cues = this::cue;
        scene3d.reset();
        audio.reset();
        stick.setZero();
        look.setZero();
        stickPointer = lookPointer = -1;
        music = Musics.boss1;
        sight.reset();
        edgeLookTime = 0f;
        warp = 1f;
        endTime = slow = advanced = 0f;
        rewardedWaves = 0;
        leftPortal = finished = false;
    }

    private void askLeave(){
        if(!isShown() || Core.scene.getDialog() != this) return;
        if(battle.state != State.fighting){
            leave();
        }else{
            ui.showConfirm("@portal.leave", fromSector ? "@portal.leave.sector" : "@portal.leave.confirm", this::leave);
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
        t.visible(() -> !filming);
        t.margin(10f);
        t.table(top -> {
            top.button(Icon.left, Styles.clearNonei, this::askLeave).size(56f).left();
            top.add().growX();
            top.table(Styles.black6, info -> {
                info.margin(8f);
                info.label(this::status).style(Styles.outlineLabel);
            });
            top.add().growX();
            localColorSwatch = top.image(Tex.whiteui).size(22f).pad(6f).visible(() -> match != null).get();
            top.button(Icon.eyeSmall, Styles.clearNonei, this::toggleQuality).size(56f).right();
        }).growX().row();
        t.label(this::notice).style(Styles.outlineLabel).padTop(6f).row();
        //on touch screens the lower corners belong to the two sticks
        if(mobile) t.table(this::buildBars).left().row();
        t.add().grow().row();
        t.table(bottom -> {
            if(!mobile) bottom.table(this::buildBars).left().bottom();
            bottom.add().growX();
            if(mobile){
                bottom.table(lift -> {
                    lift.defaults().size(72f).pad(4f);
                    lift.add(new BattleTrigger(sight));
                    upButton = lift.button(Icon.upOpen, Styles.clearNonei, () -> {}).get();
                    lift.row();
                    boostButton = lift.button(Icon.power, Styles.clearNonei, () -> {}).get();
                    downButton = lift.button(Icon.downOpen, Styles.clearNonei, () -> {}).get();
                }).right().bottom().padRight(Core.graphics.isPortrait() ? 0f : stickHome + stickRadius + 16f);
            }else{
                upButton = downButton = boostButton = null;
                bottom.add("@portal.aimcontrols").style(Styles.outlineLabel).color(Color.lightGray).right().bottom();
            }
        }).growX();
    }

    private void buildBars(Table t){
        t.table(Styles.black6, bars -> {
            bars.margin(6f);
            bars.defaults().width(mobile ? 170f : 260f).height(20f).pad(2f);
            bars.add(new orbital.ui.Bar(() -> Core.bundle.format("portal.fuel", (int)battle.fuel), () -> Pal.accent, () -> battle.fuel / SpaceBattle.maxFuel)).row();
            bars.add(new orbital.ui.Bar(() -> Core.bundle.format("portal.shield", (int)battle.shield), () -> StarPortal.light, () -> battle.shield / SpaceBattle.maxShield)).row();
            bars.add(new orbital.ui.Bar(() -> Core.bundle.format("portal.hull", Math.max(0, Mathf.ceil(battle.player.health))), () -> Pal.health, () -> Mathf.clamp(battle.player.health / battle.player.kind.health)));
        });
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
            panel.label(() -> Core.bundle.format("portal.result", battle.wave, "∞", battle.kills, Core.settings.getInt(bestKey, 0))).pad(10f).row();
            panel.table(buttons -> {
                buttons.defaults().size(170f, 56f).pad(4f);
                if(match == null) buttons.button("@portal.again", Icon.refresh, this::restart);
                if(Core.graphics.isPortrait()) buttons.row();
                buttons.button(match != null ? Core.bundle.get("portal.mp.return", "Voltar") : (fromSector ? "@portal.return.sector" : "@portal.return"), Icon.left, this::leave);
            });
        });
    }

    private CharSequence status(){
        if(battle.enemies.any() && battle.enemies.first().arachnus != null && battle.state == State.fighting){
            return Core.bundle.format("wave.cap", battle.wave, "∞") + "   Arachnus ×" + battle.enemies.size;
        }
        if(battle.state != State.fighting) return Core.bundle.format("wave.cap", battle.wave, "∞");
        if(battle.enemies.isEmpty()) return Core.bundle.format("wave.waiting", Mathf.ceil(battle.waveCountdown()));
        return Core.bundle.format("wave.cap", battle.wave, "∞") + "  " + Core.bundle.format(battle.enemies.size == 1 ? "wave.enemy" : "wave.enemies", battle.enemies.size);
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
        if(filming){
            updateFilm(seconds);
            return;
        }
        //same orbital clock as the star map: bodies keep drifting at the same speed here
        float orbitDelta = Core.graphics.getDeltaTime();
        if(orbitDelta > 0f && orbitDelta < 1f){
            for(var planet : content.planets()) planet.visualTimeOffset += orbitDelta * 10f;
        }
        warp = Math.max(0f, warp - seconds / warpTime);
        readInput();
        turnCamera(seconds);
        //the decisive blow is worth a second look
        slow = Math.max(0f, slow - seconds);
        advanced = seconds * Mathf.lerp(1f, 0.25f, Mathf.clamp(slow * 2f));
        if(match != null && !match.isHost()){
            //Client: snapshots are authoritative; no local battle simulation, only interpolation/input.
            match.updateClient(battle, seconds);
            if(!match.failure().isEmpty() && battle.state == State.fighting){
                battle.state = State.lost;
                if(!matchFailureShown){
                    matchFailureShown = true;
                    ui.showInfoToast(match.failure(), 2.5f);
                }
            }
        }else{
            battle.update(advanced);
            if(match != null) match.updateHost(battle, advanced);
        }
        if(localColorSwatch != null && match != null){
            int color = battle.localColor >= 0 ? battle.localColor : match.localColor();
            localColorSwatch.setColor(PlayerColors.red(color), PlayerColors.green(color), PlayerColors.blue(color), 1f);
        }
        while(rewardedWaves < battle.wavesCleared){
            rewardedWaves++;
            WaveRewards.grant(1);
        }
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

    private void updateFilm(float seconds){
        //the phone takes a moment to turn; the film waits for it behind a black screen
        if(mobile && Core.graphics.isPortrait() && turning < 1.5f){
            turning += seconds;
            return;
        }
        float before = film.time();
        film.update(seconds);
        if(!struck){
            if(Mathf.chance(seconds * 6f)) Sounds.acceleratorLightning1.play(Core.audio.sfxVolume * 0.5f, Mathf.random(0.7f, 1.3f), Mathf.range(0.5f));
            if(before < CometScene.chase && film.time() >= CometScene.chase) Sounds.windHowl.play(Core.audio.sfxVolume, 1.5f, 0f);
            if(film.time() >= CometScene.impact){
                struck = true;
                Sounds.explosionReactor.play(Core.audio.sfxVolume, 0.9f, 0f);
                Sounds.shockwaveTower.play(Core.audio.sfxVolume, 0.7f, 0f);
                Sounds.blockExplodeElectricBig.play(Core.audio.sfxVolume, 0.8f, 0f);
            }
        }
        if(film.done()){
            filming = false;
            restart();
            audio.enter();
        }
    }

    /** Mouse on computers and x86, right stick on touch screens. */
    private void turnCamera(float seconds){
        float yaw = 0f, pitch = 0f;
        if(lookPointer != -1){
            float x = look.x / Scl.scl(stickRadius), y = look.y / Scl.scl(stickRadius), len = Mathf.len(x, y);
            //linear response from the first touch: no quadratic ramp-up delay when the finger starts moving
            if(len > 0.03f){
                float response = Mathf.clamp((len - 0.03f) / 0.97f);
                yaw = x / len * response * stickYaw * seconds;
                pitch = y / len * response * stickPitch * seconds;
            }
        }else if((Core.app.isDesktop() || desktopUI) && !mobile && battle.state == State.fighting){
            // Pan at the edge after mouse movement. Keep the camera still while firing.
            if(Core.input.isTouched() || sight.held) edgeLookTime = 0f;
            else if(Core.input.deltaX() != 0 || Core.input.deltaY() != 0) edgeLookTime = 2.5f;
            else edgeLookTime = Math.max(0f, edgeLookTime - seconds);
            if(edgeLookTime > 0f){
                int x = Core.input.mouseX();
                yaw = (Mathf.num(x >= Core.graphics.getWidth() - 3) - Mathf.num(x <= 2)) * 110f * seconds;
            }
        }
        scene3d.yaw -= yaw;
        scene3d.pitch = Mathf.clamp(scene3d.pitch - pitch, -20f, 86f);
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
        private final Mat oldTransform = new Mat(), identity = new Mat();

        View(){
            update(() -> {
                if(filming || battle.state != State.fighting) return;
                sight.position(mobile);
                battle.firing = sight.held;
                if(battle.firing){
                    battle.focus = pick(sight.x, sight.y);
                    Ray ray = scene3d.cam.getPickRay(sight.x, sight.y);
                    battle.sight.set(ray.origin).add(ray.direction, ray.origin.dst(battle.player.pos) + 35f);
                }
            });
            addListener(new InputListener(){
                float lastX, lastY, moved;
                int dragPointer = -1;
                boolean lookMoved;

                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(filming){
                        skipFilm();
                        return false;
                    }
                    if(!mobile && button == KeyCode.mouseLeft){
                        sight.held = true;
                        return true;
                    }
                    if(mobile && lookPointer == -1 && x > width * 0.55f && y < height * 0.65f){
                        lookPointer = pointer;
                        lookOrigin.set(x, y);
                        look.setZero();
                        lookMoved = false;
                        return true;
                    }
                    if(mobile && stickPointer == -1 && x < width * 0.45f && y < height * 0.65f){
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
                    }else if(pointer == lookPointer){
                        look.set(x, y).sub(lookOrigin).limit(Scl.scl(stickRadius));
                        lookMoved |= look.len() > Scl.scl(10f);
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
                    if(!mobile && button == KeyCode.mouseLeft){
                        sight.held = false;
                    }else if(pointer == stickPointer){
                        stickPointer = -1;
                        stick.setZero();
                    }else if(pointer == lookPointer){
                        lookPointer = -1;
                        look.setZero();
                        //a tap is still an order to the guns
                        if(!lookMoved) battle.focus = pick(event.stageX, event.stageY);
                    }else if(pointer == dragPointer){
                        dragPointer = -1;
                        if(moved < Scl.scl(8f)) battle.focus = pick(event.stageX, event.stageY);
                    }
                }
            });
        }

        private @Nullable Ship pick(float x, float y){
            Ray ray = scene3d.cam.getPickRay(x, y);
            battle.focusLeg = -1;
            Ship result = null;
            float best = Float.MAX_VALUE;
            for(Ship enemy : battle.enemies){
                if(enemy.arachnus != null){
                    for(int i = 0; i < Arachnus.count; i++){
                        Arachnus.Leg leg = enemy.arachnus.legs[i];
                        if(!leg.alive()) continue;
                        float depth = tmp.set(leg.foot).sub(ray.origin).dot(ray.direction);
                        float error = tmp.set(ray.direction).scl(depth).add(ray.origin).dst(leg.foot);
                        if(depth > 0 && error < enemy.size() * 0.11f && error < best){
                            result = enemy;
                            best = error;
                            battle.focusLeg = i;
                        }
                    }
                }
                float along = tmp.set(enemy.pos).sub(ray.origin).dot(ray.direction);
                //generous for fingers: small drones are hard to hit
                float miss = tmp.set(ray.direction).scl(along).add(ray.origin).dst(enemy.pos);
                if(along > 0f && miss < enemy.size() * (enemy.arachnus == null ? 0.8f : 0.42f) && miss < best){
                    best = miss;
                    battle.focusLeg = -1;
                    result = enemy;
                }
            }
            return result;
        }

        @Override
        public void draw(){
            //phones keep a margin next to the camera cutout, but the 3D scene covers the whole screen: draw over it in screen coordinates
            oldTransform.set(Draw.trans());
            Draw.trans(identity);
            if(filming) drawFilm();
            else drawBattle();
            Draw.trans(oldTransform);
        }

        private void drawBattle(){
            scene3d.render(battle, Core.graphics.getWidth(), Core.graphics.getHeight(), advanced);
            advanced = 0f;
            drawFlare();

            for(Ship enemy : battle.enemies) drawMarker(enemy);
            if(match != null) drawMultiplayerMinimap();


            if(battle.storm()){
                Draw.color(Color.orange, 0.07f + Mathf.absin(Time.globalTime, 2f, 0.04f));
                Fill.crect(0f, 0f, Core.graphics.getWidth(), Core.graphics.getHeight());
            }

            if(mobile && battle.state == State.fighting){
                float home = Scl.scl(stickHome);
                drawStick(stickPointer != -1, stickOrigin, stick, home, home);
                drawStick(lookPointer != -1, lookOrigin, look, width - home, home);
            }
            vignette(Color.black, 0.35f);
            float hurt = battle.state == State.lost ? 0.4f : battle.shield > 0f ? 0f : battle.player.flash * 0.45f;
            if(battle.state == State.fighting && battle.player.health < battle.player.kind.health * 0.35f) hurt = Math.max(hurt, Mathf.absin(Time.globalTime, 7f, 0.35f));
            vignette(Pal.remove, hurt);
            if(battle.state == State.fighting){
                sight.draw(battle.focus != null && battle.firing, battle.hitTime);
            }
            if(warp > 0f) drawJump();
            if(warp > 0f){
                Draw.color(StarPortal.light, Color.white, warp);
                Draw.alpha(Interp.pow2In.apply(warp));
                Fill.crect(0f, 0f, Core.graphics.getWidth(), Core.graphics.getHeight());
            }
            Draw.reset();
        }

        private void drawFilm(){
            float width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
            if(film.time() <= 0f){
                Draw.color(Color.black);
                Fill.crect(0f, 0f, width, height);
                Draw.reset();
                return;
            }
            film.render((int)width, (int)height);
            vignette(Color.black, 0.4f);
            //cinema bars
            Draw.color(Color.black);
            Fill.crect(0f, 0f, width, height * 0.085f);
            Fill.crect(0f, height * 0.915f, width, height * 0.085f);
            if(film.time() > 0.8f && film.time() < CometScene.impact){
                Fonts.outline.setColor(Color.lightGray);
                Fonts.outline.draw(Core.bundle.get(mobile ? "comet.skip.touch" : "comet.skip"), width / 2f, height * 0.06f, Align.center);
                Fonts.outline.setColor(Color.white);
            }
            float flash = film.flash();
            if(flash > 0f){
                Draw.color(StarPortal.light, Color.white, flash);
                Draw.alpha(flash);
                Fill.crect(0f, 0f, width, height);
            }
            Draw.reset();
        }

        /** Faint at its resting place; under the finger while in use. */
        private void drawStick(boolean active, Vec2 origin, Vec2 offset, float homeX, float homeY){
            Vec2 corner = localToStageCoordinates(Tmp.v1.setZero());
            float cx = corner.x + (active ? origin.x : homeX), cy = corner.y + (active ? origin.y : homeY);
            Draw.color(Color.white, active ? 0.2f : 0.08f);
            Fill.circle(cx, cy, Scl.scl(stickRadius));
            Draw.color(StarPortal.light, active ? 0.8f : 0.35f);
            Lines.stroke(Scl.scl(2f));
            Lines.circle(cx, cy, Scl.scl(stickRadius));
            Fill.circle(cx + (active ? offset.x : 0f), cy + (active ? offset.y : 0f), Scl.scl(26f));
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

        /** Compact multiplayer radar: the same dominant colour as each Oct marks its position. */
        private void drawMultiplayerMinimap(){
            float cx = width - Scl.scl(74f), cy = height - Scl.scl(112f), radius = Scl.scl(48f);
            Draw.color(0f, 0f, 0f, 0.35f);
            Fill.circle(cx, cy, radius + Scl.scl(4f));
            Draw.color(StarPortal.light, 0.55f);
            Lines.stroke(Scl.scl(1.5f));
            Lines.circle(cx, cy, radius);
            float scale = radius / SpaceBattle.arenaRadius;
            int localColor = battle.localColor >= 0 ? battle.localColor : (match == null ? 0x84f491 : match.localColor());
            Draw.color(PlayerColors.red(localColor), PlayerColors.green(localColor), PlayerColors.blue(localColor), 1f);
            Fill.circle(cx + battle.player.pos.x * scale, cy + battle.player.pos.z * scale, Scl.scl(4.5f));
            for(RemoteOct oct : battle.remoteOcts){
                if(oct.dead) continue;
                Draw.color(PlayerColors.red(oct.color), PlayerColors.green(oct.color), PlayerColors.blue(oct.color), 1f);
                Fill.circle(cx + oct.pos.x * scale, cy + oct.pos.z * scale, Scl.scl(3.8f));
            }
            Draw.color(Pal.remove, 0.85f);
            for(Ship enemy : battle.enemies){
                Fill.circle(cx + enemy.pos.x * scale, cy + enemy.pos.z * scale, Scl.scl(2f));
            }
            Draw.color();
        }

        private void drawMarker(Ship enemy){
            if(enemy.arachnus != null){
                for(int i = 0; i < Arachnus.count; i++){
                    Arachnus.Leg leg = enemy.arachnus.legs[i];
                    if(!leg.alive() || tmp.set(leg.foot).sub(scene3d.cam.position).dot(scene3d.cam.direction) <= 0) continue;
                    scene3d.cam.project(tmp.set(leg.foot));
                    float length = Scl.scl(26f);
                    Draw.color(Color.black, 0.7f);
                    Fill.crect(tmp.x - length/2f, tmp.y, length, Scl.scl(3f));
                    Draw.color(battle.focus == enemy && battle.focusLeg == i ? Pal.accent : Pal.remove);
                    Fill.crect(tmp.x - length/2f, tmp.y, length * leg.health / enemy.arachnus.legHealth, Scl.scl(3f));
                }
            }
            boolean ahead = tmp.set(enemy.pos).sub(scene3d.cam.position).dot(scene3d.cam.direction) > 0f;
            scene3d.cam.project(tmp.set(enemy.pos));
            float sx = tmp.x, sy = tmp.y, pad = Scl.scl(28f), width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
            boolean boss = enemy.kind == Kind.brood, focused = enemy == battle.focus;

            if(ahead && sx > 0f && sx < width && sy > 0f && sy < height){
                float w = Scl.scl(boss ? 90f : 44f), h = Scl.scl(5f), top = sy + Scl.scl(boss ? 60f : 30f);
                if(focused){
                    BattleSight.markTarget(sx, sy, w * 0.6f);
                }
                Draw.color(Color.black, 0.6f);
                Fill.crect(sx - w / 2f, top, w, h);
                Draw.color(focused ? Pal.accent : Pal.remove);
                Fill.crect(sx - w / 2f, top, w * Mathf.clamp(enemy.health / enemy.maxHealth()), h);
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

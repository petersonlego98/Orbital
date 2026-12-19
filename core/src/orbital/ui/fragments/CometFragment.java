package orbital.ui.fragments;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.graphics.g3d.*;
import orbital.ui.*;

import static orbital.Vars.*;

/**
 * Event of the sectors of Quatia: now and then an electric comet heads for the portal. A red alert with a siren warns
 * the player, the comet crosses the sky, and the film and the 3D battle of SpaceBattleDialog follow. The sector is paused meanwhile.
 */
public class CometFragment{
    /** Seconds of play left until the next comet; survives closing the game. */
    private static final String nextKey = "orbital.comet-next";
    /** The portal strike is a one-time campaign event. */
    private static final String doneKey = "orbital.comet-done";
    private static final float firstDelay = 6f * 60f, minDelay = 20f * 60f, maxDelay = 30f * 60f;
    /** Seconds: whole alert, and the part of it in which the comet crosses the screen. */
    private static final float alertTime = 7.5f, flyTime = 2.2f;

    private float next = -1f, saved, alert = -1f;
    private int siren = -1;
    private boolean thundered;
    private final Mat oldTransform = new Mat(), identity = new Mat();

    public void build(Group parent){
        parent.addChild(new Element(){
            {
                setFillParent(true);
                touchable = Touchable.disabled;
            }

            @Override
            public void act(float delta){
                super.act(delta);
                CometFragment.this.tick(Math.min(Core.graphics.getDeltaTime(), 0.1f));
            }

            @Override
            public void draw(){
                if(alert < 0f) return;
                //over the whole screen, margins of the camera cutout included
                oldTransform.set(Draw.trans());
                Draw.trans(identity);
                drawAlert();
                Draw.trans(oldTransform);
            }
        });
    }

    /** Only the player's own campaign on Quatia: the battle pauses the sector, which is not possible online. */
    private static boolean allowed(){
        return state.isGame() && state.isCampaign() && state.rules.sector.planet == Planets.qatia && !net.active()
            && !state.isEditor() && !state.gameOver && !BattleRoyaleMode.active();
    }

    private static boolean alreadyHappened(){
        return Core.settings.getBool(doneKey, false);
    }

    /** Starts the alert now, unless the portal was already struck once. */
    public void trigger(){
        if(alreadyHappened()) return;
        alert = 0f;
        thundered = false;
    }

    private void tick(float delta){
        if(!allowed() || alreadyHappened()){
            stopSiren();
            alert = -1f;
            return;
        }
        if(next < 0f) next = saved = Core.settings.getFloat(nextKey, firstDelay);

        boolean running = state.isPlaying() && !Core.scene.hasDialog() && !renderer.isCutscene();
        if(alert < 0f){
            if(!running || player.team().core() == null) return;
            next -= delta;
            if(saved - next > 30f) save();
            if(next <= 0f) trigger();
            return;
        }
        if(!running){
            stopSiren();
            return;
        }

        alert += delta;
        if(siren <= 0 || !Core.audio.isPlaying(siren)) siren = Sounds.loopSiren.loop(sirenVolume(), 1f, 0f);
        Core.audio.setVolume(siren, sirenVolume());

        if(!thundered && alert > alertTime - flyTime){
            thundered = true;
            Sounds.acceleratorCharge.play(Core.audio.sfxVolume * 0.8f, 0.8f, 0f);
            Sounds.windHowl.play(Core.audio.sfxVolume, 1.3f, 0f);
        }
        if(thundered){
            renderer.shake(3f, 4f);
            if(Mathf.chance(delta * 5f)) Sounds.acceleratorLightning1.play(Core.audio.sfxVolume * 0.6f, Mathf.random(0.8f, 1.3f), Mathf.range(0.6f));
        }
        if(alert >= alertTime){
            alert = -1f;
            stopSiren();
            next = -1f;
            Core.settings.remove(nextKey);
            Core.settings.put(doneKey, true);
            Core.settings.forceSave();
            ui.planet.battle().enterByComet();
        }
    }

    private void save(){
        saved = next;
        Core.settings.put(nextKey, next);
    }

    private float sirenVolume(){
        return 0.55f * Mathf.clamp(alert * 2f) * Core.audio.sfxVolume;
    }

    private void stopSiren(){
        if(siren > 0) Core.audio.stop(siren);
        siren = -1;
    }

    private void drawAlert(){
        float width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
        float pulse = 0.5f - 0.5f * Mathf.cos(alert * Mathf.pi * 2f), in = Mathf.clamp(alert * 2.5f);

        //red light from the borders, in step with the siren's sweep
        float edge = Tmp.c1.set(Pal.remove).a(in * (0.22f + pulse * 0.45f)).toFloatBits(), clear = Tmp.c1.a(0f).toFloatBits();
        float w = width * 0.2f, h = height * 0.22f;
        Draw.color();
        Fill.quad(0f, 0f, edge, w, 0f, clear, w, height, clear, 0f, height, edge);
        Fill.quad(width - w, 0f, clear, width, 0f, edge, width, height, edge, width - w, height, clear);
        Fill.quad(0f, 0f, edge, width, 0f, edge, width, h, clear, 0f, h, clear);
        Fill.quad(0f, height - h, clear, width, height - h, clear, width, height, edge, 0f, height, edge);

        float fly = (alert - alertTime + flyTime) / flyTime;
        if(fly > 0f) drawComet(width, height, fly);
        drawBanner(width, height, in, pulse);

        if(fly > 0.8f){
            Draw.color(CometScene.bolt, Color.white, 0.6f);
            Draw.alpha(Interp.pow2In.apply((fly - 0.8f) / 0.2f));
            Fill.crect(0f, 0f, width, height);
        }
        Draw.reset();
    }

    private void drawBanner(float width, float height, float in, float pulse){
        float band = Scl.scl(86f) * in, y = height * 0.72f, stripe = Scl.scl(9f), step = Scl.scl(26f);
        Draw.color(Color.black, 0.72f);
        Fill.crect(0f, y - band / 2f, width, band);

        //hazard stripes running along both borders of the band
        Draw.color(Pal.remove, 0.65f + pulse * 0.35f);
        float shift = (alert * Scl.scl(60f)) % step;
        for(int side = -1; side <= 1; side += 2){
            float sy = y + side * band / 2f - stripe / 2f;
            for(float x = -step * 2f; x < width + step; x += step){
                float sx = x + shift * -side + step;
                Fill.quad(sx, sy, sx + step * 0.5f, sy, sx + step * 0.5f + stripe, sy + stripe, sx + stripe, sy + stripe);
            }
        }
        if(in < 1f) return;

        Font font = Fonts.outline;
        float old = font.getScaleX();
        font.setColor(Tmp.c2.set(Pal.remove).lerp(Color.white, pulse * 0.5f));
        font.getData().setScale(old * 1.7f);
        font.draw(Core.bundle.get("comet.alert"), width / 2f, y + Scl.scl(30f), Align.center);
        font.getData().setScale(old);
        font.setColor(Color.white);
        font.draw(Core.bundle.format("comet.incoming", Planets.qatia.localizedName), width * 0.03f, y - Scl.scl(6f), width * 0.94f, Align.center, true);
        font.setColor(Color.white);
    }

    /** The comet over the sector: falls from the top left corner to the middle of the screen, growing. */
    private void drawComet(float width, float height, float fly){
        float f = Interp.pow2In.apply(Mathf.clamp(fly)), unit = Math.max(width, height);
        float x = Mathf.lerp(-width * 0.1f, width * 0.55f, f), y = Mathf.lerp(height * 1.15f, height * 0.45f, f), size = unit * (0.02f + f * 0.075f);
        Vec2 back = Tmp.v1.set(-width * 0.65f, height * 0.7f).nor();
        float bx = back.x, by = back.y;
        int seed = (int)(alert * 24f) * 131;

        Draw.blend(Blending.additive);
        for(int i = 0; i < 14; i++){
            float along = i / 14f;
            Draw.color(CometScene.bolt, CometScene.core, along);
            Draw.alpha((1f - along) * 0.3f);
            Fill.light(x + bx * along * size * 9f, y + by * along * size * 9f, 20, size * (2.1f - along), Tmp.c1.set(CometScene.bolt).lerp(CometScene.core, along).a((1f - along) * 0.4f), Tmp.c2.set(CometScene.core).a(0f));
        }
        Draw.color();
        Fill.light(x, y, 24, size * 1.6f, Color.white, Tmp.c2.set(CometScene.bolt).a(0f));

        for(int i = 0; i < 8; i++){
            float angle = Mathf.randomSeed(seed + i * 5L, 360f), reach = size * Mathf.randomSeed(seed + i * 9L, 2f, 5.5f);
            lightning(x, y, x + Mathf.cosDeg(angle) * reach, y + Mathf.sinDeg(angle) * reach, size * 0.45f, seed + i * 40);
        }
        Draw.blend();
        Draw.color();
    }

    private static void lightning(float x, float y, float x2, float y2, float spread, int seed){
        float lx = x, ly = y;
        for(int i = 1; i <= 7; i++){
            float f = i / 7f, amount = spread * Mathf.sin(f * Mathf.pi);
            float nx = Mathf.lerp(x, x2, f) + Mathf.randomSeedRange(seed + i, amount), ny = Mathf.lerp(y, y2, f) + Mathf.randomSeedRange(seed + i * 3L + 1, amount);
            Lines.stroke(Scl.scl(5f) * (1f - f * 0.7f), Tmp.c1.set(CometScene.core).a(0.5f));
            Lines.line(lx, ly, nx, ny);
            Lines.stroke(Scl.scl(1.8f) * (1f - f * 0.7f), Color.white);
            Lines.line(lx, ly, nx, ny);
            lx = nx;
            ly = ny;
        }
    }
}

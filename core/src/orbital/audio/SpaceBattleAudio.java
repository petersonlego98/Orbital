package orbital.audio;

import arc.*;
import arc.audio.*;
import arc.graphics.g3d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import orbital.game.space.*;
import orbital.game.space.SpaceBattle.*;
import orbital.gen.*;

/** Mix of the 3D battle: layered one-shots placed around the camera, continuous loops and the choice of music. */
public class SpaceBattleAudio{
    private static final int minInterval = 70;

    private final Loop engine = new Loop(Sounds.loopThruster), afterburner = new Loop(Sounds.loopMissileTrail),
        storm = new Loop(Sounds.windHowl), hum = new Loop(Sounds.loopElectricHum), artifact = new Loop(Sounds.loopPulse),
        portal = new Loop(Sounds.loopFlux), ice = new Loop(Sounds.loopSteam), missile = new Loop(Sounds.loopMissileTrail);
    private final Loop plasma = new Loop(Sounds.beamPlasma);
    private boolean charging, firing;
    private final Loop[] loops = {plasma, engine, afterburner, storm, hum, artifact, portal, ice, missile};
    private final long[] last = new long[Cue.values().length];
    private final Vec3 right = new Vec3(), offset = new Vec3();
    private final Camera3D cam;

    private float alarm;
    private boolean boosting, bosses;

    public SpaceBattleAudio(Camera3D cam){
        this.cam = cam;
    }

    /** Track for the current moment of the battle; SoundControl fades between them. */
    public @Nullable Music music(SpaceBattle battle){
        if(battle.state == State.won) return Musics.fine;
        if(battle.state == State.lost) return Musics.coldIronMaw;
        return bosses ? Musics.boss2 : Musics.boss1;
    }

    public void reset(){
        stop();
        alarm = 0f;
        charging = firing = boosting = bosses = false;
    }

    public void stop(){
        for(Loop loop : loops) loop.stop();
    }

    /** Mutes the loops while the battle is paused by a dialog, without losing them. */
    public void pause(){
        for(Loop loop : loops) loop.set(0f, 1f, 0f);
    }

    public void update(SpaceBattle battle, float delta){
        boolean alive = battle.state != State.lost;
        float speed = Mathf.clamp(battle.player.vel.len() / 34f);
        bosses = battle.enemies.contains(e -> e.kind == Kind.brood);

        boolean charge = false, beam = false;
        for(Ship enemy : battle.enemies){
            Arachnus a = enemy.arachnus;
            if(!alive || a == null || (!a.active(a.pair) && !a.active(a.pair + 4))) continue;
            if(a.phase < Arachnus.charge) charge = true;
            else beam = true;
        }
        if(charge && !charging) play(Sounds.chargeVela, 0.55f, 1f, 0f);
        if(beam && !firing) play(Sounds.shootBeamPlasma, 0.55f, 1f, 0f);
        charging = charge;
        firing = beam;
        plasma.set(beam ? 0.5f : 0f, 1f, 0f);

        engine.set(alive ? 0.16f + speed * 0.3f : 0f, 0.65f + speed * 0.7f, 0f);
        boolean boost = alive && battle.boosting();
        afterburner.set(boost ? 0.4f : 0f, 0.8f, 0f);
        if(boost && !boosting) play(Sounds.shootMissilePlasma, 0.35f, 0.6f, 0f);
        boosting = boost;

        float warning = battle.stormCountdown() > 0f ? 1f - battle.stormCountdown() / SpaceBattle.stormWarning : 0f;
        storm.set(battle.storm() ? 0.6f : warning * 0.3f, 0.7f + warning * 0.2f, 0f);
        hum.set(battle.storm() ? 0.35f : 0f, 1.3f + Mathf.sin(battle.time * 3f) * 0.2f, 0f);

        place(artifact, offset.setZero(), battle.nearArtifact() ? 0.5f : 0.3f, 26f, 0.7f);
        place(portal, offset.set(0f, 0f, SpaceBattle.portalZ), 0.5f, 30f, 0.8f);
        place(ice, offset.set(SpaceBattle.iceX, 0f, SpaceBattle.iceZ), battle.nearIce() ? 0.5f : 0.15f, 24f, 1f);

        Shot threat = battle.shots.find(s -> s.enemy && s.missile);
        if(threat == null) missile.set(0f, 1f, 0f);
        else place(missile, offset.set(threat.pos), 0.6f, 35f, 1.2f);

        //heartbeat of the hull when one more hit could be the last
        boolean danger = battle.state == State.fighting && battle.shield <= 0f && battle.player.health < battle.player.kind.health * 0.35f;
        alarm = danger ? alarm - delta : 0f;
        if(danger && alarm <= 0f){
            alarm = 0.9f;
            play(Sounds.uiNotify, 0.5f, 0.6f, 0f);
        }
    }

    private void place(Loop loop, Vec3 pos, float volume, float range, float pitch){
        float dst = pos.dst(cam.position);
        loop.set(volume * Mathf.clamp(1.6f - dst / range), pitch, pan(pos));
    }

    /** -1 to 1 from the camera's left to its right. */
    private float pan(Vec3 pos){
        right.set(cam.direction).crs(cam.up).nor();
        float x = (pos.x - cam.position.x) * right.x + (pos.y - cam.position.y) * right.y + (pos.z - cam.position.z) * right.z;
        return Mathf.clamp(x / Math.max(pos.dst(cam.position), 1f) * 1.2f, -0.85f, 0.85f);
    }

    public void cue(Cue cue, Vec3 pos){
        //five automatic guns would otherwise stack into noise
        if(Time.timeSinceMillis(last[cue.ordinal()]) < minInterval) return;
        last[cue.ordinal()] = Time.millis();

        switch(cue){
            case shootMalign -> at(Sounds.shootMalign, pos, 0.3f, 1f);
            case shootForeshadow -> {
                at(Sounds.shootForeshadow, pos, 0.75f, 1f);
                at(Sounds.acceleratorLightning1, pos, 0.4f, 1.3f);
            }
            case shootDisperse -> at(Sounds.shootDisperse, pos, 0.25f, 1.1f);
            case shootSwarmer -> at(Sounds.shootMissile, pos, 0.4f, 1f);
            case shootSegment -> at(Sounds.shootSegment, pos, 0.4f, 1f);
            case enemyShoot -> at(Sounds.shootLaser, pos, 0.4f, 0.85f);
            case enemyMissile -> at(Sounds.shootMissileLarge, pos, 0.9f, 0.9f);
            case impact -> at(Sounds.explosionPlasmaSmall, pos, 0.25f, 1.2f);
            case rockHit -> at(Sounds.rockBreak, pos, 0.3f, 1f);
            case hit -> at(Sounds.shieldHit, pos, 0.5f, 1f);
            case hullHit -> {
                at(Sounds.explosionDull, pos, 0.7f, 1f);
                at(Sounds.blockExplodeWall, pos, 0.35f, 0.8f);
            }
            case shieldDown -> {
                play(Sounds.shieldBreak, 0.9f, 1f, 0f);
                play(Sounds.blockExplodeElectric, 0.5f, 0.8f, 0f);
            }
            case shieldUp -> play(Sounds.shieldWave, 0.5f, 1.2f, 0f);
            case arrive -> at(Sounds.massdriverReceive, pos, 0.5f, 1.3f);
            case kill -> {
                at(Sounds.unitExplode2, pos, 0.8f, 1f);
                at(Sounds.explosionArtilleryShock, pos, 0.45f, 1.1f);
            }
            case bossKill -> {
                at(Sounds.explosionReactor, pos, 1f, 1f);
                at(Sounds.bossBoom, pos, 0.9f, 0.9f);
                at(Sounds.wreckFallBig, pos, 0.6f, 0.8f);
            }
            case wave -> play(Sounds.waveSpawn, 0.8f, 1f, 0f);
            case bossWave -> {
                play(Sounds.waveSpawn, 0.9f, 0.7f, 0f);
                play(Sounds.acceleratorCharge, 0.6f, 0.8f, 0f);
            }
            case storm -> {
                play(Sounds.shockwaveTower, 0.9f, 0.7f, 0f);
                play(Sounds.explosionArtilleryShockBig, 0.5f, 0.6f, 0f);
            }
            case won -> {
                play(Sounds.uiUnlock, 1f, 1f, 0f);
                play(Sounds.healWave, 0.7f, 0.9f, 0f);
            }
            case lost -> {
                play(Sounds.explosionReactor2, 1f, 0.9f, 0f);
                play(Sounds.explosionCore, 0.9f, 0.8f, 0f);
            }
        }
    }

    /** The jump through the ring. */
    public void enter(){
        play(Sounds.massdriverReceive, 0.8f, 0.8f, 0f);
        play(Sounds.acceleratorLaunch, 0.7f, 1f, 0f);
    }

    private void at(Sound sound, Vec3 pos, float volume, float pitch){
        play(sound, volume * Mathf.clamp(1.25f - pos.dst(cam.position) / 110f, 0.15f, 1f), pitch, pan(pos));
    }

    private void play(Sound sound, float volume, float pitch, float pan){
        sound.play(volume * Core.audio.sfxVolume, pitch * Mathf.random(0.94f, 1.06f), pan);
    }

    /** A continuous sound that glides to the volume it is asked for. */
    private static class Loop{
        final Sound sound;
        int id = -1;
        float volume;

        Loop(Sound sound){
            this.sound = sound;
        }

        void set(float target, float pitch, float pan){
            volume = Mathf.lerp(volume, target, Mathf.clamp(Core.graphics.getDeltaTime() * 6f));
            boolean playing = id > 0 && Core.audio.isPlaying(id);
            if(volume < 0.01f){
                if(playing) stop();
                return;
            }
            float result = volume * Core.audio.sfxVolume * Core.settings.getInt("ambientvol", 100) / 100f;
            if(!playing){
                id = sound.loop(result, pitch, pan);
                Core.audio.protect(id, true);
            }else{
                Core.audio.set(id, pan, result);
                Core.audio.setPitch(id, pitch);
            }
        }

        void stop(){
            if(id > 0) Core.audio.stop(id);
            id = -1;
            volume = 0f;
        }
    }
}

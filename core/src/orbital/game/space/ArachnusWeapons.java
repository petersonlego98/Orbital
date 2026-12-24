package orbital.game.space;

import arc.graphics.*;
import arc.math.geom.*;
import orbital.game.space.SpaceBattle.*;

final class ArachnusWeapons{
    private static final Color tracer = Color.valueOf("ffb36b"), rail = Color.valueOf("f3e979");
    private static final float[] reload = {0.31f, 0.31f, 5.5f, 4.2f};

    static void update(SpaceBattle battle, Ship ship, Ship target, float delta){
        Arachnus a = ship.arachnus;
        if(a.phase < 0 || target.dead() || battle.state != State.fighting) return;
        if(a.phase < Arachnus.charge || a.aim.len2() == 0) a.aim.set(target.pos);
        if(a.phase >= Arachnus.charge){
            for(int i = a.pair; i < 8; i += 4){
                if(!a.active(i)) continue;
                Vec3 foot = a.legs[i].foot;
                if(battle.blocked(foot, a.aim)) continue;
                laser(battle, a, foot, battle.player, delta);
                for(RemoteOct other : battle.remoteOcts) laser(battle, a, foot, other, delta);
            }
        }
        for(int i = 0; i < 4; i++){
            Vec3 from = a.mounts[i];
            a.cooldown[i] -= delta;
            if(a.cooldown[i] > 0 || from.dst(target.pos) > 85f + a.size || battle.blocked(from, target.pos)) continue;
            a.cooldown[i] = reload[i];
            if(i == 3){
                battle.beam(from, target.pos, rail, 0.55f, 0.32f);
                battle.strike(target, 38f, from);
                battle.cues.get(Cue.shootForeshadow, from);
            }else{
                boolean missile = i == 2;
                Shot shot = battle.shoot(from, target.pos, missile ? 24f : 58f, missile ? 56f : 7f,
                    tracer, missile ? 0.85f : 0.36f, 115f + a.size);
                shot.enemy = true;
                shot.missile = missile;
                if(missile) shot.target = target;
                battle.cues.get(missile ? Cue.enemyMissile : Cue.enemyShoot, from);
            }
        }
    }

    private static void laser(SpaceBattle battle, Arachnus a, Vec3 from, Ship target, float delta){
        if(!target.dead() && a.touches(from, a.aim, target.pos, target.kind.radius() + 0.55f)){
            battle.strike(target, 42f * delta, from);
        }
    }
}

package orbital.game.moba;

import orbital.game.moba.MobaMatch.*;

/** Once inside an open base, walk toward the nearest remaining tower instead of blocking spawns. */
final class MobaSiege{
    private MobaSiege(){}

    static boolean advance(MobaMatch match, Entity unit, int lane, float dt){
        int enemy = 1 - unit.team;
        if(!unit.flanking){
            float remaining = unit.team == 0 ? match.map.lane(lane).length - unit.p : unit.p;
            if(remaining > 30f || !match.inhibitorDestroyed(enemy, lane) || match.coreVulnerable(enemy)) return false;
            for(Structure s : match.structures){
                if(s.team == enemy && s.isTower && s.alive && s.lane == lane) return false;
            }
            unit.flanking = true;
        }
        Structure objective = match.core(enemy);
        float nearest = Float.MAX_VALUE;
        for(Structure s : match.structures){
            if(s.team != enemy || !s.isTower || !s.alive) continue;
            float distance = MobaMatch.dist(unit, s);
            if(distance < nearest){
                objective = s;
                nearest = distance;
            }
        }
        unit.aimX = objective.x;
        unit.aimY = objective.y;
        float distance = MobaMatch.dist(unit, objective);
        unit.aiming = distance <= unit.engageRange + objective.radius;
        if(unit.aiming){
            match.attack(unit, objective);
        }else{
            float factor = dt * unit.effSpeed() / distance;
            match.freeMove(unit, (objective.x - unit.x) * factor, (objective.y - unit.y) * factor);
        }
        return true;
    }
}

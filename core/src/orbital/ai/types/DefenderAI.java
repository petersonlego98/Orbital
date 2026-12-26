package orbital.ai.types;

import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import orbital.ai.*;
import orbital.entities.*;
import orbital.entities.units.*;
import orbital.game.Team;
import orbital.gen.*;
import orbital.input.UnitOrders;
import orbital.world.blocks.ConstructBlock.*;

import static orbital.Vars.*;

public class DefenderAI extends AIController{
    /** Last damage alert of the team this hull answers to; a new alert retargets at once. */
    private long seenAlert = -1L;

    @Override
    public void updateMovement(){
        unloadPayloads();

        if(target != null){
            //HOLD keeps the hull in place, but it still faces and shoots the target
            if(!hasStance(UnitStance.holdPosition)){
                moveTo(target, (target instanceof Sized s ? s.hitSize()/2f * 1.1f : 0f) + unit.hitSize/2f + 15f, 50f);
            }
            unit.lookAt(target);
        }
    }

    @Override
    public void updateTargeting(){
        long alert = UnitOrders.defendAlertVersion();
        if(alert != seenAlert){
            seenAlert = alert;
            timer.reset(timerTarget, -1f);
        }
        if(retarget()) target = findTarget(unit.x, unit.y, unit.range(), true, true);
        //without this the mounts never get a target or a shoot order: defending units would
        //fly at the enemy and never fire (same call the base class and RepairAI make)
        if(unit.hasWeapons()) updateWeapons();

        //healing hulls with no enemy to fight go to the closest hurt ally, like RepairAI
        if(unit.type.canHeal){
            boolean canFight = unit.type.canAttack || unit.hasMountedGun();
            boolean enemyTarget = target != null && target.team() != unit.team
                && !Units.invalidateTarget(target, unit.team, unit.x, unit.y);
            if(!canFight || !enemyTarget){
                Teamc hurt = closestHurtAlly();
                if(hurt != null) target = hurt;
            }
        }
    }

    /** @return the closest damaged allied unit or building, or null. */
    private @Nullable Teamc closestHurtAlly(){
        Unit ally = Units.closest(unit.team, unit.x, unit.y, u -> u != unit && !u.dead && u.isValid() && u.damaged());
        Building build = Units.findDamagedTile(unit.team, unit.x, unit.y);
        if(build instanceof ConstructBuild) build = null;
        if(ally == null) return build;
        if(build == null) return ally;
        return ally.dst2(unit) <= build.dst2(unit) ? ally : build;
    }

    @Override
    public Teamc findTarget(float x, float y, float range, boolean air, boolean ground){

        //an ally or building was hurt: go after the unit that did it, or the closest enemy to the spot
        Teamc threat = UnitOrders.defendThreat(unit.team);
        if(threat != null && !Units.invalidateTarget(threat, unit.team, x, y) && hittable(threat, air, ground)){
            return threat;
        }
        Vec2 alert = UnitOrders.defendAlertPosition(unit.team);
        if(alert != null){
            Unit attacker = null;
            float best = Float.MAX_VALUE;
            for(Unit other : Groups.unit){
                if(other == null || other == unit || other.dead || !other.isValid()) continue;
                if(other.team == unit.team || other.team == Team.derelict) continue;
                if(!other.targetable(unit.team) || !other.checkTarget(air, ground)) continue;
                float dst = other.dst2(alert.x, alert.y);
                if(dst < best){
                    best = dst;
                    attacker = other;
                }
            }
            if(attacker != null) return attacker;
        }

        //Sort by max health and closer target. Same-type enemies count too: an allied Flare
        //defending the core must be able to engage an enemy Flare.
        var result = Units.closest(unit.team, x, y, Math.max(range, 400f), u -> !u.dead() && u.targetable(unit.team) && u.playerControllable() && u.checkTarget(air, ground),
            (u, tx, ty) -> -u.maxHealth + Mathf.dst2(u.x, u.y, tx, ty) / 6400f);
        if(result != null) return result;

        //return core if found
        var core = unit.closestCore();
        if(core != null) return core;

        //for enemies, target the enemy core.
        if(state.rules.waves && unit.team == state.rules.waveTeam){
            return unit.closestEnemyCore();
        }

        return null;
    }

    private static boolean hittable(Teamc target, boolean air, boolean ground){
        return target instanceof Building ? ground : (target instanceof Unit u && u.checkTarget(air, ground));
    }
}

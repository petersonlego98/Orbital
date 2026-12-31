package orbital.game.moba;

import orbital.game.moba.MobaMatch.*;

/** Continuous input is per champion. Discrete actions are validated at execution time. */
public final class MobaControl{
    private float x, y;

    public void stop(){
        x = y = 0f;
    }

    public static boolean submit(MobaMatch match, Champion actor, MobaCommand command){
        if(match == null || match.over || actor == null || !actor.human || !actor.alive
            || command == null || command.action == null || actor.team < 0 || actor.team >= match.teams.length
            || actor.slot < 0 || actor.slot >= match.teams[actor.team].length
            || match.champion(actor.team, actor.slot) != actor) return false;
        return switch(command.action){
            case move -> actor.control.move(command.x, command.y);
            case learn -> match.spendSkillPoint(actor, command.index);
            case buy -> match.buyItem(actor, command.index);
            case deploy -> match.deployReinforcement(actor.team, command.index);
            case attack -> {
                Entity enemy = target(match, actor, command.target, false);
                if(command.target <= 0) enemy = autoTarget(match, actor, 0f);
                if(enemy == null || actor.cooldown > 0f) yield false;
                actor.aiming = true;
                actor.aimX = enemy.x;
                actor.aimY = enemy.y;
                match.attack(actor, enemy);
                yield true;
            }
            case cast -> {
                Entity enemy = command.index == 0 ? target(match, actor, command.target, true) : null;
                if(command.index == 0 && command.target <= 0) enemy = autoTarget(match, actor, 1.5f);
                if(command.index == 0 && enemy == null) yield false;
                yield match.castAbility(actor, command.index, enemy);
            }
            case recall -> match.startRecall(actor);
            case regen -> match.useRegen(actor);
            case spell -> match.useSpell(actor, command.x, command.y);
        };
    }

    private boolean move(float dx, float dy){
        if(!Float.isFinite(dx) || !Float.isFinite(dy) || Math.abs(dx) > 1f || Math.abs(dy) > 1f) return false;
        float length = Math.max(1f, (float)Math.hypot(dx, dy));
        x = dx / length;
        y = dy / length;
        return true;
    }

    void update(MobaMatch match, Champion c, float dt){
        if(c.cooldown <= 0f) c.aiming = false;
        float distance = c.effSpeed() * (1f + c.speedBuff) * dt;
        if(x != 0f || y != 0f){
            c.recallTime = 0f;
            match.freeMove(c, x * distance, y * distance);
        }
    }

    /**
     * No explicit selection: the nearest enemy in range, champions first on a tie — the basic
     * attack button and the Q button work on their own, like the mobile MOBA HUD they mirror.
     */
    private static Entity autoTarget(MobaMatch match, Champion actor, float rangeBonus){
        Entity best = null;
        float bestDist = Float.MAX_VALUE;
        for(Entity e : match.entities){
            if(e.team == actor.team || !match.targetable(e)) continue;
            float distance = MobaMatch.dist(actor, e);
            if(distance > actor.range + rangeBonus + e.radius) continue;
            boolean better = best == null || distance < bestDist - 0.5f
                || (distance <= bestDist + 0.5f && e instanceof Champion && !(best instanceof Champion));
            if(better){
                best = e;
                bestDist = distance;
            }
        }
        return best;
    }

    private static Entity target(MobaMatch match, Champion actor, int id, boolean spell){
        if(id <= 0) return null;
        for(Entity e : match.entities){
            if(e.id != id || e.team == actor.team || !match.targetable(e)) continue;
            float distance = MobaMatch.dist(actor, e);
            return distance <= actor.range + (spell ? 1.5f : e.radius) ? e : null;
        }
        return null;
    }
}

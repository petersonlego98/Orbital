package orbital.game.moba;

import orbital.game.moba.MobaMatch.*;

/** Per-champion decisions and counters. No global state or wall clock. */
public final class MobaBot{
    static int objectiveLane(MobaMatch match, int team, int preferred){
        for(int i = 0; i < 3; i++){
            int lane = (preferred + i) % 3;
            for(Structure s : match.structures){
                if(s.alive && s.isTower && s.team != team && s.lane == lane) return lane;
            }
        }
        return preferred;
    }

    public static String summary(MobaMatch match){
        StringBuilder out = new StringBuilder("t=").append((int)match.time).append(" seed=").append(match.seed)
            .append(" sent=").append(match.reinforcementsSent);
        for(Champion c : match.champions){
            MobaBot b = c.bot;
            out.append(" ").append(c.team).append('/').append(c.slot).append(" dmg=").append((int)b.championDamage)
                .append(" kills=").append(c.kills).append(" retreats=").append(b.retreats).append(" tower=").append(b.towerRetreats)
                .append(" base=").append((int)b.fountainSeconds).append(" switches=").append(b.targetChanges);
            if(b.jungleDamage > 0) out.append(" first=").append(b.openingCamp).append(" jungle=").append((int)b.jungleDamage)
                .append(" hunts=").append(b.hunts).append(" resets=").append(b.resets).append(" captures=").append(b.captures);
        }
        return out.toString();
    }

    public int retreats, towerRetreats, targetChanges, hunts, captures, resets;
    public float fountainSeconds, championDamage, jungleDamage;
    int openingCamp, targetId = -1;
    float pursuitLeft, pursuitRest;
    boolean rotating;
    float homeDelay;

    // A crowded entrance can keep a fully healed champion circling outside the fountain.
    // Rejoin from the base without a purchase if the entrance is still blocked.
    boolean readyAtBase(Champion c, float dt){
        float[] home = MobaMap.fountainPos(c.team);
        if(c.hp < c.maxHp || MobaMatch.dist(c, home[0], home[1]) > 21f){
            homeDelay = 0f;
            return false;
        }
        homeDelay += dt;
        return homeDelay >= 5f;
    }

    /** Join an experienced hunter from base, never abandon a lane fight. */
    Entity rotation(MobaMatch match, Champion c, boolean fountain){
        Champion hunter = match.champion(c.team, 1);
        if(!hunter.alive || hunter.retreating || !hunter.jungling || hunter.bot.captures > 0 || hunter.level < 4) return null;
        if(!rotating && (!fountain || MobaMatch.dist(c, hunter) > 60f)) return null;
        Entity prey = hunter.monsterTarget != null ? hunter.monsterTarget : hunter.campTarget;
        if(prey != null && prey.alive){
            rotating = true;
            return prey;
        }
        return null;
    }

    Monster assistHunt(MobaMatch match, Champion c){
        for(Champion ally : match.champions){
            Monster prey = ally.monsterTarget;
            if(ally.team == c.team && ally.alive && prey != null && prey.alive && prey.aggro
                && MobaMatch.dist(c, prey) <= c.range + prey.radius) return prey;
        }
        return null;
    }

    // Keep a passing lane beside the minion file, mirrored for the opposing team.
    static float shoulder(Champion c){
        return (c.team == 0 ? 1f : -1f) * (c.slot == 4 ? -4.4f : 4.4f);
    }

    void focus(Entity target){
        int id = target == null ? -1 : target.id;
        if(targetId != id){
            targetChanges++;
            targetId = id;
        }
    }

    Camp camp(MobaMatch match, Champion c){
        for(int i = 0; i < 2; i++){
            int spot = c.team * 2 + (openingCamp ^ i);
            for(Camp prey : match.camps){
                if(prey.alive && prey.spotIndex == spot) return prey;
            }
        }
        return null;
    }

    boolean exposed(MobaMatch match, Champion c){
        for(Structure tower : match.structures){
            if(!tower.alive || !tower.isTower || tower.team == c.team || MobaMatch.dist(c, tower) > tower.range) continue;
            boolean covered = false;
            for(Minion m : match.minions){
                if(m.alive && m.team == c.team && m.lane == tower.lane && MobaMatch.dist(m, tower) <= tower.range){
                    covered = true;
                    break;
                }
            }
            if(!covered){
                for(Reinforcement r : match.reinforcements){
                    if(r.alive && r.team == c.team && MobaMatch.dist(r, tower) <= tower.range){
                        covered = true;
                        break;
                    }
                }
            }
            if(!covered) return true;
        }
        return false;
    }

    Champion priority(MobaMatch match, Champion c, float dt){
        pursuitRest = Math.max(0f, pursuitRest - dt);
        Champion best = null;
        float score = Float.MAX_VALUE;
        for(Champion enemy : match.champions){
            if(!enemy.alive || enemy.team == c.team) continue;
            float gap = MobaMatch.dist(c, enemy) - enemy.radius - c.range;
            if(gap > 5f) continue;
            boolean assist = false;
            for(Champion ally : match.champions){
                if(ally == c || !ally.alive || ally.team != c.team) continue;
                Float hit = ally.damageBy.get(enemy.id);
                if(hit != null && match.time - hit <= 3f && MobaMatch.dist(c, ally) <= 18f){
                    assist = true;
                    break;
                }
            }
            boolean wounded = enemy.hp < enemy.maxHp * 0.4f;
            if(gap > 0.25f && (pursuitRest > 0f || !(assist || wounded) || c.hp < c.maxHp * 0.5f
                || c.lane != enemy.lane || (enemy.p - c.p) * (c.team == 0 ? 1 : -1) <= 0f || exposed(match, c))) continue;
            float value = gap - (assist ? 12f : 0f) - (wounded ? 6f : 0f);
            if(value < score){
                score = value;
                best = enemy;
            }
        }
        if(best != null && MobaMatch.dist(c, best) - best.radius > c.range + 0.25f){
            pursuitLeft += dt;
            if(pursuitLeft >= 1.5f){
                pursuitRest = 3f;
                pursuitLeft = 0f;
                return null;
            }
        }else pursuitLeft = 0f;
        return best;
    }
}

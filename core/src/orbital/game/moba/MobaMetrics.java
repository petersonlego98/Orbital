package orbital.game.moba;

import orbital.game.moba.MobaMatch.*;

/** Cumulative counters belong to one match. Missing events use -1 seconds. */
public final class MobaMetrics{
    public float firstFight = -1, firstDeath = -1, firstObjective = -1;
    public final int[][] born = new int[2][3], lost = new int[2][3];

    void death(Entity victim, float time){
        if(victim instanceof Minion m) lost[m.team][(int)m.lane]++;
        if(victim instanceof Champion && firstDeath < 0) firstDeath = time;
        if((victim instanceof Structure || victim instanceof Monster) && firstObjective < 0) firstObjective = time;
    }
}

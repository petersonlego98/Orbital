package orbital.game.moba;

import java.util.*;
import orbital.game.moba.MobaMatch.Minion;

/** Stable order keeps the existing target tie-break. Positions are read live during the step. */
final class MobaLaneIndex{
    private final List<List<Minion>> lanes = new ArrayList<>(6);

    MobaLaneIndex(){
        for(int i = 0; i < 6; i++) lanes.add(new ArrayList<>());
    }

    void rebuild(List<Minion> units){
        for(int i = 0; i < 6; i++) lanes.get(i).clear();
        for(int i = 0; i < units.size(); i++){
            Minion m = units.get(i);
            if(m.alive) lanes.get(m.team * 3 + (int)m.lane).add(m);
        }
    }

    List<Minion> enemies(int team, int lane){
        return lanes.get((1 - team) * 3 + lane);
    }
}

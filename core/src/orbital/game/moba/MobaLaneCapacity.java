package orbital.game.moba;

import orbital.game.moba.MobaMatch.Minion;

/** Leave room for a full column in transit, including siege and super units. */
final class MobaLaneCapacity{
    private MobaLaneCapacity(){}

    static int limit(MobaMap map, int lane){
        float distancePerWave = MobaRanges.moveSpeed(MobaRoster.melee.unitFor(0)) * MobaMatch.waveInterval;
        int waves = (int)Math.ceil(map.lane(lane).length / distancePerWave);
        return waves * 8;
    }

    static boolean fits(MobaMatch match, int team, int lane, int incoming){
        int remaining = limit(match.map, lane) - incoming;
        for(Minion unit : match.minions){
            if(unit.alive && unit.team == team && unit.lane == lane && --remaining < 0) return false;
        }
        return remaining >= 0;
    }
}

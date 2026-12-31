package orbital.game.moba;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MobaLaneCapacityTest{
    @Test void reinforcementUsesSelectedLaneForMovementAndCombat(){
        for(int team = 0; team < 2; team++) for(int lane = 0; lane < 3; lane++){
            var match = new MobaMatch(MobaMap.standard(), 42);
            match.botsEnabled = false;
            var monster = match.monsters.get(0);
            match.dealDamage(monster, monster.maxHp * 2, match.champion(team, 0));
            assertTrue(match.deployReinforcement(team, lane));
            var unit = match.reinforcements.get(0);
            float start = unit.p;
            for(int tick = 0; tick < 90; tick++){
                float[] point = match.map.walkerPos(lane, unit.p, unit.lateral);
                assertEquals(point[0], unit.x, 0.001f);
                assertEquals(point[1], unit.y, 0.001f);
                match.update(MobaMatch.stepSeconds);
            }
            assertTrue((unit.p - start) * (1 - 2 * team) > 0);
        }
    }

    @Test void onlySaturatedLaneSkipsWaveAndResumesAfterLosses(){
        var match = new MobaMatch(MobaMap.standard(), 42);
        int limit = MobaLaneCapacity.limit(match.map, 0);
        for(int i = 0; i < limit - 5; i++){
            var m = new MobaMatch.Minion();
            m.team = 0;
            m.lane = 0;
            match.minions.add(m);
        }
        assertFalse(MobaLaneCapacity.fits(match, 0, 0, 6));
        assertTrue(MobaLaneCapacity.fits(match, 1, 0, 6));
        assertTrue(MobaLaneCapacity.fits(match, 0, 1, 6));
        match.minions.get(0).alive = false;
        assertTrue(MobaLaneCapacity.fits(match, 0, 0, 6));
        assertFalse(MobaLaneCapacity.fits(match, 0, 0, 7));
    }
}

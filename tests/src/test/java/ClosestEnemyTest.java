import arc.math.Rand;
import orbital.content.UnitTypes;
import orbital.entities.Units;
import orbital.game.Team;
import orbital.gen.Groups;
import orbital.gen.Unit;
import orbital.type.UnitType;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** The direct tree walk of {@link Units#closestEnemy} must pick exactly the unit the rectangle query picked. */
class ClosestEnemyTest{
    private static Unit best;
    private static float distance, priority;

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void map(){
        world.resize(96, 96);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
        Groups.unit.clear();
    }

    @AfterEach
    void cleanup(){
        Groups.unit.clear();
        state.teams.updateTeamStats();
    }

    /** The previous implementation, kept as the reference. */
    private static Unit reference(Team team, float x, float y, float range, boolean air, boolean ground){
        best = null;
        distance = 0f;
        priority = -99999f;
        Units.nearbyEnemies(team, x - range, y - range, range*2f, range*2f, e -> {
            if(e.dead() || !e.checkTarget(air, ground) || e.team == Team.derelict || !e.targetable(team) || e.inFogTo(team)) return;
            float dst2 = e.dst2(x, y) - (e.hitSize * e.hitSize);
            if(dst2 < range*range && (best == null || dst2 < distance || e.type.targetPriority > priority) && e.type.targetPriority >= priority){
                best = e;
                distance = dst2;
                priority = e.type.targetPriority;
            }
        });
        return best;
    }

    @Test
    void picksTheSameUnitAsTheRectangleQuery(){
        Rand rand = new Rand(42817);
        UnitType[] types = {UnitTypes.flare, UnitTypes.dagger, UnitTypes.quad, UnitTypes.mono, UnitTypes.corvus};
        Team[] teams = {Team.sharded, Team.crux, Team.malis, Team.derelict};
        float old = UnitTypes.quad.targetPriority;
        UnitTypes.quad.targetPriority = old + 1f; //mixed priorities: a farther unit can win
        try{
            for(int i = 0; i < 1200; i++){
                //a coarse grid produces exact distance ties
                types[rand.random(types.length - 1)].spawn(teams[rand.random(teams.length - 1)],
                    rand.random(0, 95) * 8f, rand.random(0, 95) * 8f);
            }
            state.teams.updateTeamStats();
            //units move between tree rebuilds
            for(Unit unit : Groups.unit) if(rand.chance(0.3)) unit.x += rand.range(12f);

            int found = 0;
            for(int i = 0; i < 4000; i++){
                Team team = teams[rand.random(2)];
                float x = rand.random(0, 95) * 8f, y = rand.random(0, 95) * 8f;
                float range = i % 5 == 0 ? rand.random(1f, 12f) : rand.random(12f, 300f);
                boolean air = i % 3 != 0, ground = i % 3 != 1;
                Unit expected = reference(team, x, y, range, air, ground);
                assertSame(expected, Units.closestEnemy(team, x, y, range, u -> u.checkTarget(air, ground)));
                if(expected != null) found++;
            }
            assertTrue(found > 1000, "the scenario must find targets: " + found);
            assertNull(Units.closestEnemy(Team.derelict, 100f, 100f, 300f, u -> true));
        }finally{
            UnitTypes.quad.targetPriority = old;
        }
    }
}

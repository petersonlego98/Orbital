import arc.math.geom.Vec2;
import arc.struct.Seq;
import arc.util.Time;
import orbital.content.*;
import orbital.core.GameState.*;
import orbital.game.*;
import orbital.gen.Unit;
import org.junit.jupiter.api.*;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Manual benchmark, not a correctness test. It only runs when ORBITAL_BENCH=1
 * is set in the environment, so the normal suite skips it.
 *
 * Scenario: 256x256 map with vertical wall stripes (gaps offset per stripe),
 * 200 ground units on the left with distinct destinations on the right.
 * Measures main-thread getPathPosition() cost once flowfields are ready.
 */
class PathfindingBenchmarkTest{
    static final int size = 256, unitCount = 200, rounds = 20;

    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test void benchmarkGetPathPosition() throws Exception{
        Assumptions.assumeTrue("1".equals(System.getenv("ORBITAL_BENCH")),
            "set ORBITAL_BENCH=1 to run the pathfinding benchmark");

        state.rules = new Rules();
        //the pathfinding thread only processes its queue while playing
        state.set(State.playing);
        world.resize(size, size);
        world.beginMapLoad();
        world.tiles.fill();
        //vertical wall stripes with one gap each, offset so paths must weave
        for(int x = 32; x < size - 16; x += 32){
            int gap = (x * 37) % (size - 32) + 16;
            for(int y = 0; y < size; y++){
                if(Math.abs(y - gap) > 2){
                    world.tile(x, y).setBlock(Blocks.copperWall, Team.crux);
                }
            }
        }
        world.endMapLoad();

        Seq<Unit> units = new Seq<>();
        Seq<Vec2> dests = new Seq<>();
        for(int i = 0; i < unitCount; i++){
            int y = 8 + (i * (size - 16)) / unitCount;
            Unit unit = UnitTypes.dagger.spawn(Team.sharded, 8 * tilesize, y * tilesize);
            units.add(unit);
            dests.add(new Vec2((size - 8) * tilesize, (size - 1 - y) * tilesize));
        }

        //wait until the pathfinding thread has built flowfields for most units
        long deadline = System.currentTimeMillis() + 60_000;
        int moving = 0;
        while(System.currentTimeMillis() < deadline){
            moving = 0;
            for(int i = 0; i < unitCount; i++){
                if(controlPath.getPathPosition(units.get(i), dests.get(i)).move) moving++;
            }
            if(moving >= unitCount * 9 / 10) break;
            Thread.sleep(50);
        }
        System.out.println("BENCH ready moving=" + moving + "/" + unitCount);
        assertTrue(moving > 0, "no unit got a path; benchmark scenario is broken");

        //warmup rounds (also forces re-walks by shifting units one tile)
        for(int round = 0; round < 3; round++) runRound(units, dests, round);

        long start = System.nanoTime();
        int totalMoving = 0;
        for(int round = 0; round < rounds; round++){
            totalMoving += runRound(units, dests, round);
        }
        long elapsedNs = System.nanoTime() - start;
        int calls = rounds * unitCount;

        System.out.println("BENCH getPathPosition calls=" + calls
            + " totalMs=" + (elapsedNs / 1_000_000)
            + " perCallUs=" + (elapsedNs / 1_000 / calls)
            + " perFrame200UnitsMs=" + String.format("%.3f", elapsedNs / 1_000_000.0 / rounds)
            + " moving=" + totalMoving + "/" + calls);
    }

    int runRound(Seq<Unit> units, Seq<Vec2> dests, int round){
        int moving = 0;
        for(int i = 0; i < units.size; i++){
            Unit unit = units.get(i);
            //shift one tile back and forth so the flowfield walk is not cached away
            unit.set((8 + (round % 2)) * tilesize, unit.y);
            if(controlPath.getPathPosition(unit, dests.get(i)).move) moving++;
        }
        return moving;
    }
}

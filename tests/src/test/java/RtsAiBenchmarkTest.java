import arc.struct.Seq;
import orbital.ai.RtsAI;
import orbital.ai.types.CommandAI;
import orbital.content.*;
import orbital.core.GameState.*;
import orbital.game.*;
import orbital.gen.Unit;
import orbital.world.meta.BlockFlag;
import org.junit.jupiter.api.*;
import java.lang.reflect.Method;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Manual benchmark, not a correctness test. Only runs with ORBITAL_BENCH=1.
 *
 * Scenario: 256x256 map, 20 crux squads of 10 daggers on the left, a sharded
 * base on the right with 200 duo turrets and 100 drills as targets.
 * Measures one RtsAI.assignSquads() pass (what update() runs every 2 seconds).
 */
class RtsAiBenchmarkTest{
    static final int size = 256, squads = 20, squadSize = 10, rounds = 20;

    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test void benchmarkAssignSquads() throws Exception{
        Assumptions.assumeTrue("1".equals(System.getenv("ORBITAL_BENCH")),
            "set ORBITAL_BENCH=1 to run the RtsAI benchmark");

        state.rules = new Rules();
        state.rules.teams.get(Team.crux).rtsAi = true;
        state.set(State.playing);
        world.resize(size, size);
        world.beginMapLoad();
        world.tiles.fill();

        //sharded base: turrets (estimateStats scans these) and drills (targets)
        int turrets = 0;
        for(int x = 180; x < size - 8 && turrets < 200; x += 4){
            for(int y = 16; y < size - 16 && turrets < 200; y += 6){
                world.tile(x, y).setBlock(Blocks.duo, Team.sharded);
                turrets++;
            }
        }
        int drills = 0;
        for(int x = 150; x < 176 && drills < 100; x += 3){
            for(int y = 16; y < size - 16 && drills < 100; y += 7){
                world.tile(x, y).setBlock(Blocks.mechanicalDrill, Team.sharded);
                drills++;
            }
        }
        world.tile(size - 12, size / 2).setBlock(Blocks.coreShard, Team.sharded);
        world.endMapLoad();

        Seq<Unit> units = new Seq<>();
        for(int s = 0; s < squads; s++){
            int cx = 16 + (s % 5) * 24, cy = 24 + (s / 5) * 56;
            for(int i = 0; i < squadSize; i++){
                units.add(UnitTypes.dagger.spawn(Team.crux,
                    (cx + i % 5) * tilesize, (cy + i / 5) * tilesize));
            }
        }

        int commandable = units.count(u -> u.controller() instanceof CommandAI);
        int indexedTurrets = indexer.getEnemy(Team.crux, BlockFlag.turret).size;
        int indexedDrills = indexer.getEnemy(Team.crux, BlockFlag.drill).size;
        System.out.println("BENCH rtsai setup units=" + units.size
            + " commandable=" + commandable
            + " turrets=" + indexedTurrets + " drills=" + indexedDrills);
        assertTrue(commandable > 0, "no unit got a CommandAI; benchmark scenario is broken");
        assertTrue(indexedTurrets > 0 && indexedDrills > 0, "indexer did not register the base");

        RtsAI ai = new RtsAI(Team.crux.data());
        Method assign = RtsAI.class.getDeclaredMethod("assignSquads");
        assign.setAccessible(true);

        for(int round = 0; round < 3; round++){
            reset(units);
            assign.invoke(ai);
        }

        long start = System.nanoTime();
        for(int round = 0; round < rounds; round++){
            reset(units);
            assign.invoke(ai);
        }
        long elapsedNs = System.nanoTime() - start;

        System.out.println("BENCH rtsai assignSquads rounds=" + rounds
            + " totalMs=" + (elapsedNs / 1_000_000)
            + " perPassMs=" + String.format("%.3f", elapsedNs / 1_000_000.0 / rounds)
            + " squads=" + squads + " units=" + units.size);
    }

    void reset(Seq<Unit> units){
        for(Unit unit : units){
            if(unit.controller() instanceof CommandAI ai) ai.clearCommands();
            unit.flag = 0;
        }
    }
}

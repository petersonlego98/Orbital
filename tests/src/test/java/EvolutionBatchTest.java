import arc.util.Time;
import orbital.content.*;
import orbital.engine.world.OreReserves;
import orbital.game.*;
import orbital.gen.Building;
import orbital.io.SaveIO;
import orbital.type.ItemStack;
import orbital.world.Block;
import orbital.world.blocks.production.InterplanetaryDrill;
import org.junit.jupiter.api.*;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class EvolutionBatchTest{
    Building core;
    Rules rules;
    float delta;

    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach void prepare(){
        rules = state.rules;
        state.rules = new Rules();
        delta = Time.delta;
        Time.delta = 1;
        world.resize(40, 40);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
        core = place(Blocks.coreShard, 4);
        core.items.clear();
    }

    @AfterEach void restore(){
        Time.delta = delta;
        state.rules = rules;
    }

    Building place(Block block, int x){
        world.tile(x, 12).setBlock(block, Team.sharded);
        return world.tile(x, 12).build;
    }

    EvolutionBatch batch(Building... builds){
        var group = new BuildingGroup(builds[0].block, Team.sharded);
        for(Building b : builds) group.buildings.add(b);
        return new EvolutionBatch(group);
    }

    void fund(EvolutionBatch batch){
        for(ItemStack stack : batch.cost) core.items.set(stack.item, stack.amount);
    }

    @Test void milestonesAndSimulation(){
        var drill = (InterplanetaryDrill)Blocks.interplanetaryAccelerator;
        Building b = place(drill, 16);
        int previous = 1;
        float elapsed = 0;
        int[] totals = new int[drill.requirements.length];
        for(int goal : new int[]{5, 10, 25, 50, 75, 100}){
            assertEquals(goal, EvolutionBatch.next(previous));
            var batch = batch(b);
            assertEquals(goal, batch.target);
            elapsed += batch.seconds;
            for(int i = 0; i < totals.length; i++) totals[i] += batch.cost[i].amount;
            System.out.println("SIM " + goal + " " + elapsed + " " + drill.restoration(goal) + " " + java.util.Arrays.toString(totals));
            b.setLevel(goal);
            previous = goal;
        }
        assertEquals(2772f, elapsed);
        assertFalse(batch(b).start());
    }

    @Test void exactSharedCostAndNoDoubleCharge(){
        Building a = place(Blocks.duo, 10), b = place(Blocks.duo, 14), high = place(Blocks.duo, 18);
        high.setLevel(3);
        assertEquals(3, a.level, "identical buildings share the level");
        assertEquals(3, b.level, "identical buildings share the level");
        state.rules.buildCostMultiplier = 1.25f;
        var batch = batch(a, b, high);
        assertEquals(3, batch.count);
        assertEquals(9.5f, batch.seconds);
        int expected = 0;
        for(int i = 4; i <= 5; i++) expected += BuildingLevels.upgradeCost(Blocks.duo, i)[0].amount;
        assertEquals(expected, batch.cost[0].amount);
        core.items.set(Items.copper, expected - 1);
        assertFalse(batch.start());
        assertEquals(expected - 1, core.items.get(Items.copper));
        core.items.set(Items.copper, expected * 2);
        assertTrue(batch.start());
        assertFalse(batch.start());
        assertEquals(expected, core.items.get(Items.copper));
        assertTrue(high.evolving, "every copy evolves together");
        assertEquals(3, a.level);
        Time.delta = Math.round(9.5f * 60) - 1;
        a.updateEvolution();
        assertEquals(4, a.level);
        Time.delta = 1;
        a.updateEvolution();
        assertEquals(5, a.level);
        assertFalse(a.evolving);
    }

    @Test void changedQuoteCannotCharge(){
        Building a = place(Blocks.duo, 10);
        var batch = batch(a);
        fund(batch);
        a.setLevel(2);
        assertFalse(batch.start());
        assertEquals(batch.cost[0].amount, core.items.get(Items.copper));
    }

    @Test void savedQueueResumesAtSameTick(){
        Building b = place(Blocks.duo, 10);
        var batch = batch(b);
        fund(batch);
        assertTrue(batch.start());
        Time.delta = 235;
        b.updateEvolution();
        var file = saveDirectory.child("batch-progress.msav");
        SaveIO.write(file);
        logic.reset();
        SaveIO.load(file);
        b = world.tile(10, 12).build;
        assertEquals(2, b.level);
        assertEquals(3, b.evolveTarget);
        assertEquals(5, b.evolveUntil);
        assertEquals(25f, b.evolveTimer);
        assertTrue(b.evolving);
        Time.delta = 785;
        b.updateEvolution();
        assertEquals(5, b.level);
        assertFalse(b.evolving);
        assertEquals(0, Team.sharded.core().items.get(Items.copper));
    }

    @Test void padUnlocksOnlyCompletedSteps(){
        boolean lunar = Planets.lumen.unlocked(), giant = Planets.gargantua.unlocked();
        boolean known = Planets.krios0.unlocked(), gier = Planets.gier.unlocked();
        try{
            state.rules.sector = Planets.qatia.sectors.first();
            Building pad = place(Blocks.advancedLaunchPad, 18);
            Planets.lumen.clearUnlock();
            Planets.gargantua.clearUnlock();
            var batch = batch(pad);
            fund(batch);
            assertTrue(batch.start());
            assertFalse(Planets.lumen.unlocked());
            Time.delta = 210;
            pad.updateEvolution();
            assertTrue(Planets.lumen.unlocked());
            assertFalse(Planets.gargantua.unlocked());
            Time.delta = 240;
            pad.updateEvolution();
            assertTrue(Planets.gargantua.unlocked());
        }finally{
            if(!lunar) Planets.lumen.clearUnlock();
            if(!giant) Planets.gargantua.clearUnlock();
            if(!known) Planets.krios0.clearUnlock();
            if(!gier) Planets.gier.clearUnlock();
        }
    }

    @Test void drillBonusMatchesActualRestorationAndRespectsCap(){
        var drill = (InterplanetaryDrill.InterplanetaryDrillBuild)place(Blocks.interplanetaryAccelerator, 16);
        var tile = world.tile(22, 12);
        tile.setOverlay(Blocks.oreCopper);
        int full = OreReserves.remaining(tile);
        OreReserves.consume(tile, 150);
        drill.setLevel(9);
        assertEquals(90, drill.revealValue(Items.copper));
        drill.setLevel(10);
        assertEquals(101, drill.revealValue(Items.copper));
        //cover every open tile in range with a full deposit so no new deposit is seeded:
        //this test is about restoration and its cap, seeding has its own test below
        int rad = ((InterplanetaryDrill)drill.block).rechargeRadius;
        for(int x = drill.tileX() - rad; x <= drill.tileX() + rad; x++){
            for(int y = drill.tileY() - rad; y <= drill.tileY() + rad; y++){
                if(!world.tiles.in(x, y)) continue;
                var open = world.tile(x, y);
                if(open.build == null && open.overlay().itemDrop == null) open.setOverlay(Blocks.oreCopper);
            }
        }
        assertEquals(101, drill.rechargeNearby());
        assertEquals(49, drill.rechargeNearby());
        assertEquals(full, OreReserves.remaining(tile));
    }

    @Test void drillSeedsOneNewDepositOnOpenTile(){
        var drill = (InterplanetaryDrill.InterplanetaryDrillBuild)place(Blocks.interplanetaryAccelerator, 16);
        int rad = ((InterplanetaryDrill)drill.block).rechargeRadius;
        int restored = drill.rechargeNearby();
        int deposits = 0, reserve = 0;
        for(int x = drill.tileX() - rad; x <= drill.tileX() + rad; x++){
            for(int y = drill.tileY() - rad; y <= drill.tileY() + rad; y++){
                if(!world.tiles.in(x, y)) continue;
                var tile = world.tile(x, y);
                if(tile.overlay().itemDrop != null){
                    deposits++;
                    reserve += OreReserves.remaining(tile);
                }
            }
        }
        assertEquals(1, deposits, "one recharge seeds exactly one new deposit");
        assertEquals(reserve, restored, "the seeded reserve counts toward the restored total");
        assertTrue(restored == 100 || restored == 200 || restored == 400,
            "seeded reserve is a rarity reserve: " + restored);
    }
}

import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.entities.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.environment.*;
import orbital.world.blocks.payloads.*;
import orbital.world.blocks.units.*;
import orbital.world.consumers.*;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Every unit factory really makes its units: each one is placed headlessly with a core and a
 * power source, given the items of each plan through acceptItem, ticked, and must release the
 * planned unit. Also covers the reconstructors, the unit cap growth and the stall reasons the
 * factory panel shows.
 */
class UnitFactoryProductionTest{
    static final Team team = Team.sharded;

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void reset(){
        Groups.unit.copy(new Seq<>()).each(u -> ((Unit)u).remove());
        state.rules.unitCap = 0;
        state.rules.unitCapVariable = true;
        state.rules.disableUnitCap = false;
        state.rules.waveTeam = Team.crux;
        Time.setDeltaProvider(() -> 4f);
    }

    @AfterEach
    void restore(){
        Groups.unit.copy(new Seq<>()).each(u -> ((Unit)u).remove());
        Time.setDeltaProvider(() -> 1f);
    }

    /** A flat map with a shard core; deep water instead of stone for naval factories. */
    static void map(boolean water){
        //a loaded game starts with fresh team data; reloading the test world must too, or the
        //cores of every earlier map keep adding to the unit cap
        state.teams = new Teams();
        world.resize(48, 48);
        world.beginMapLoad();
        world.tiles.fill();
        for(Tile tile : world.tiles) tile.setFloor((Floor)(water ? Blocks.deepwater : Blocks.stone));
        world.tile(4, 4).setBlock(Blocks.coreShard, team, 0);
        world.endMapLoad();
    }

    /** Places a block facing right at (x, y) with a power source glued to its left side. */
    static Building place(Block block, int x, int y){
        Tile tile = world.tile(x, y);
        tile.setBlock(block, team, 0);
        int left = x - (block.size - 1) / 2 - 1;
        world.tile(left, y).setBlock(Blocks.powerSource, team, 0);
        for(Tile t : world.tiles) if(t.build != null && t.isCenter()) t.build.updateProximity();
        return tile.build;
    }

    static void tick(int times, Runnable each){
        for(int i = 0; i < times; i++){
            Time.update();
            Groups.powerGraph.update();
            if(each != null) each.run();
            //buildings can be replaced while ticking (a factory growing), so re-read them each tick
            Seq<Building> builds = new Seq<>();
            for(Tile tile : world.tiles){
                if(tile.build != null && tile.isCenter() && !builds.contains(tile.build, true)) builds.add(tile.build);
            }
            builds.each(Building::update);
        }
    }

    static int count(UnitType type){
        return Groups.unit.count(u -> u.team == team && u.type == type);
    }

    static void supply(Building build, ItemStack[] requirements){
        for(ItemStack stack : requirements){
            assertTrue(build.acceptItem(build, stack.item), build.block.name + " must accept " + stack.item.name);
            build.items.add(stack.item, Math.round(stack.amount * state.rules.unitCost(team)));
        }
    }

    @Test
    void everyFactoryPlanReleasesItsUnit(){
        Seq<UnitFactory> factories = content.blocks().select(b -> b instanceof UnitFactory f && f.plans.any()).as();
        assertTrue(factories.contains((UnitFactory)Blocks.airFactory));

        for(UnitFactory factory : factories){
            for(int i = 0; i < factory.plans.size; i++){
                UnitFactory.UnitPlan plan = factory.plans.get(i);
                map(plan.unit.naval);
                var build = (UnitFactory.UnitFactoryBuild)place(factory, 20, 20);
                build.currentPlan = i;
                supply(build, plan.requirements);

                int before = count(plan.unit);
                int ticks = (int)(plan.time / 4f) + 400;
                tick(ticks, null);

                assertEquals(before + 1, count(plan.unit),
                    factory.name + " must release a " + plan.unit.name + " (stall: " + build.stallReason() + ")");
                assertNull(build.payload, factory.name + " output must be empty after releasing " + plan.unit.name);
                Groups.unit.copy(new Seq<>()).each(u -> ((Unit)u).remove());
            }
        }
    }

    @Test
    void everyReconstructorUpgradesItsUnits(){
        Seq<Reconstructor> recons = content.blocks().select(b -> b instanceof Reconstructor).as();
        assertFalse(recons.isEmpty());

        for(Reconstructor recon : recons){
            ConsumeItems items = recon.findConsumer(c -> c instanceof ConsumeItems);
            ConsumeLiquid liquid = recon.findConsumer(c -> c instanceof ConsumeLiquid);
            for(UnitType[] upgrade : recon.upgrades){
                map(upgrade[1].naval);
                var build = (Reconstructor.ReconstructorBuild)place(recon, 20, 20);
                if(items != null) supply(build, items.items);

                UnitPayload pay = new UnitPayload(upgrade[0].create(team));
                assertTrue(build.acceptPayload(build, pay), recon.name + " must take " + upgrade[0].name);
                build.handlePayload(build, pay);

                int before = count(upgrade[1]);
                tick((int)(recon.constructTime / 4f) + 400, () -> {
                    if(liquid != null) build.liquids.add(liquid.liquid, recon.liquidCapacity - build.liquids.get(liquid.liquid));
                });

                assertEquals(before + 1, count(upgrade[1]),
                    recon.name + " must turn " + upgrade[0].name + " into " + upgrade[1].name);
                Groups.unit.copy(new Seq<>()).each(u -> ((Unit)u).remove());
            }
        }
    }

    @Test
    void airFactoryFeedsAdjacentReconstructor(){
        map(false);
        var factory = (UnitFactory.UnitFactoryBuild)place(Blocks.airFactory, 20, 20);
        factory.currentPlan = ((UnitFactory)Blocks.airFactory).plans.indexOf(p -> p.unit == UnitTypes.flare);
        supply(factory, ((UnitFactory)Blocks.airFactory).plans.get(factory.currentPlan).requirements);
        //the reconstructor's input faces the factory output; its power source sits above it
        world.tile(23, 20).setBlock(Blocks.additiveReconstructor, team, 0);
        world.tile(23, 22).setBlock(Blocks.powerSource, team, 0);
        for(Tile t : world.tiles) if(t.build != null && t.isCenter()) t.build.updateProximity();
        Building recon = world.tile(23, 20).build;
        supply(recon, ((ConsumeItems)Blocks.additiveReconstructor.findConsumer(c -> c instanceof ConsumeItems)).items);

        tick(4000, null);
        assertEquals(1, count(UnitTypes.horizon), "a flare built next to the reconstructor comes out as a horizon");
    }

    @Test
    void flyingUnitsLeaveOverSolidOrRefusingBlocks(){
        map(false);
        var factory = (UnitFactory.UnitFactoryBuild)place(Blocks.airFactory, 20, 20);
        UnitFactory air = (UnitFactory)Blocks.airFactory;
        factory.currentPlan = air.plans.indexOf(p -> p.unit == UnitTypes.flare);
        //another air factory right in front of the output: it outputs payloads but takes none
        world.tile(23, 20).setBlock(Blocks.airFactory, team, 0);
        supply(factory, air.plans.get(factory.currentPlan).requirements);
        tick(800, null);
        assertEquals(1, count(UnitTypes.flare), "a flare must not be stuck behind a neighbouring factory");

        Groups.unit.copy(new Seq<>()).each(u -> ((Unit)u).remove());
        map(false);
        factory = (UnitFactory.UnitFactoryBuild)place(Blocks.airFactory, 20, 20);
        factory.currentPlan = air.plans.indexOf(p -> p.unit == UnitTypes.flare);
        //a solid wall in front of the output
        world.tile(22, 20).setBlock(Blocks.copperWall, team, 0);
        supply(factory, air.plans.get(factory.currentPlan).requirements);
        tick(800, null);
        assertEquals(1, count(UnitTypes.flare), "a flying unit leaves over a solid block in front of the output");
    }

    @Test
    void unitCapGrowsWithCoreAndFactoryLevel(){
        map(false);
        assertEquals(8, Units.getCap(team), "a shard core alone gives 8");
        var factory = (UnitFactory.UnitFactoryBuild)place(Blocks.airFactory, 20, 20);
        assertEquals(12, Units.getCap(team), "a level 1 air factory adds 4");
        for(Item item : content.items()) team.core().items.add(item, 100000);
        factory.levelUp();
        assertEquals(2, factory.level);
        assertEquals(16, Units.getCap(team), "each factory level adds 4 more");
        world.tile(20, 20).setAir();
        assertEquals(8, Units.getCap(team), "removing the factory removes its share");
    }

    @Test
    void capStallIsExplainedAndLiftedByLevelUp(){
        map(false);
        var factory = (UnitFactory.UnitFactoryBuild)place(Blocks.airFactory, 20, 20);
        UnitFactory air = (UnitFactory)Blocks.airFactory;
        factory.currentPlan = air.plans.indexOf(p -> p.unit == UnitTypes.flare);
        int cap = Units.getCap(team);
        for(int i = 0; i < cap; i++) UnitTypes.flare.spawn(team, 100f, 100f);
        assertEquals(cap, count(UnitTypes.flare));

        assertEquals("factory.stall.cap", factory.stallKey(), "the panel names the unit limit");
        assertNotNull(factory.stallReason());

        supply(factory, air.plans.get(factory.currentPlan).requirements);
        tick(800, null);
        assertNotNull(factory.payload, "the finished flare waits inside while the cap is reached");
        assertEquals(cap, count(UnitTypes.flare));

        //a second air factory adds its share of the cap (levelling up would also do it, but it
        //evolves the flares themselves into horizons)
        world.tile(32, 32).setBlock(Blocks.airFactory, team, 0);
        assertEquals(cap + 4, Units.getCap(team));
        tick(200, null);
        assertEquals(cap + 1, count(UnitTypes.flare), "a higher cap releases the waiting unit");
    }

    @Test
    void missingItemsAndPowerAreExplained(){
        map(false);
        Tile tile = world.tile(20, 20);
        tile.setBlock(Blocks.airFactory, team, 0);
        var factory = (UnitFactory.UnitFactoryBuild)tile.build;
        UnitFactory air = (UnitFactory)Blocks.airFactory;
        factory.currentPlan = air.plans.indexOf(p -> p.unit == UnitTypes.flare);
        tick(5, null);
        assertEquals("factory.stall.power", factory.stallKey(), "no power source");

        world.tile(18, 20).setBlock(Blocks.powerSource, team, 0);
        for(Tile t : world.tiles) if(t.build != null && t.isCenter()) t.build.updateProximity();
        tick(5, null);
        assertEquals("factory.stall.items", factory.stallKey());
        Seq<ItemStack> missing = factory.missingItems();
        assertEquals(1, missing.size);
        assertSame(Items.silicon, missing.first().item);
        assertEquals(15, missing.first().amount, "the flare still lacks all 15 silicon");
        assertNotNull(factory.stallReason());

        factory.items.add(Items.silicon, 15);
        assertNull(factory.stallKey(), "a supplied, powered factory under the cap is working");

        factory.currentPlan = -1;
        assertEquals("factory.stall.noplan", factory.stallKey());
    }

    @Test
    void evolutionDoesNotKillUnitsOverTheCap(){
        map(false);
        var factory = (UnitFactory.UnitFactoryBuild)place(Blocks.airFactory, 20, 20);
        int cap = Units.getCap(team);
        for(int i = 0; i < cap; i++) UnitTypes.horizon.spawn(team, 100f, 100f);
        for(int i = 0; i < 3; i++) UnitTypes.flare.spawn(team, 140f, 140f);

        factory.replaceAllUnits(1, 2);
        assertEquals(cap, count(UnitTypes.horizon), "no horizon beyond the cap");
        assertEquals(3, count(UnitTypes.flare), "flares that would exceed the cap keep their form instead of dying");
    }
}

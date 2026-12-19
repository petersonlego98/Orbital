import arc.Core;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.Building;
import orbital.ui.dialogs.BuildCatalogDialog;
import orbital.type.UnitType;
import orbital.world.Block;
import orbital.world.blocks.units.UnitFactory;
import org.junit.jupiter.api.*;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class CampaignConstructionTest{
    private Building core;
    private Block block;

    @BeforeAll
    static void launch(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void setup(){
        state.rules = new Rules();
        state.rules.sector = Planets.qatia.sectors.get(Planets.qatia.startSector);
        state.rules.env = Planets.qatia.defaultEnv;
        world.resize(32, 32);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
        world.tile(5, 5).setBlock(Blocks.coreShard, Team.sharded);
        core = Team.sharded.core();
        core.items.clear();
        GlobalInventory.items().clear();
        block = Blocks.microProcessor;
        block.clearUnlock();
    }

    @AfterEach
    void cleanUp(){
        GlobalInventory.items().clear();
        block.clearUnlock();
        state.rules = new Rules();
    }

    @Test
    void lockedCardsAreVisibleButCannotBeSelected(){
        assertTrue(BuildCatalogDialog.isBuildable(block));
        assertTrue(CampaignConstruction.locked(block));
        assertFalse(CampaignConstruction.selectable(block));
        assertFalse(CampaignConstruction.listed(Blocks.air));
        state.rules.bannedBlocks.add(block);
        assertFalse(CampaignConstruction.listed(block));
        for(var stack : block.requirements) core.items.add(stack.item, stack.amount);
        CampaignConstruction.refresh();
        assertFalse(block.unlocked());
    }

    @Test
    void waterAndOilExtractorsAreListedInConstruction(){
        assertTrue(CampaignConstruction.listed(Blocks.waterExtractor));
        assertTrue(CampaignConstruction.listed(Blocks.oilExtractor));
    }

    @Test
    void resourceFactoriesAreBackInConstruction(){
        for(Block factory : new Block[]{
            Blocks.graphitePress, Blocks.multiPress, Blocks.siliconSmelter, Blocks.siliconCrucible,
            Blocks.kiln, Blocks.plastaniumCompressor, Blocks.phaseWeaver, Blocks.surgeSmelter,
            Blocks.pyratiteMixer, Blocks.blastMixer, Blocks.separator, Blocks.disassembler,
            Blocks.pulverizer, Blocks.coalCentrifuge
        }){
            assertTrue(CampaignConstruction.listed(factory), factory.name + " must be back in the construction menu");
        }
    }

    @Test
    void planetAndEnvironmentRestrictionsSurviveFullInventory(){
        for(var stack : block.requirements) core.items.add(stack.item, stack.amount);
        var planets = block.shownPlanets;
        try{
            block.shownPlanets = arc.struct.ObjectSet.with(Planets.sun);
            assertFalse(BuildCatalogDialog.isBuildable(block));
            CampaignConstruction.refresh();
            assertFalse(block.unlocked());
        }finally{
            block.shownPlanets = planets;
        }
        state.rules.env = 0;
        assertFalse(CampaignConstruction.listed(block));
        CampaignConstruction.refresh();
        assertFalse(block.unlocked());
    }

    @Test
    void exactScaledCostUnlocksPermanentlyWithoutSpending(){
        state.rules.buildCostMultiplier = 1.5f;
        for(var stack : block.requirements) core.items.add(stack.item, Math.round(stack.amount * 1.5f));
        var item = block.requirements[0].item;
        core.items.remove(item, 1);
        int local = core.items.get(item);
        CampaignConstruction.refresh();
        assertFalse(CampaignConstruction.selectable(block));
        GlobalInventory.items().add(item, 1);
        CampaignConstruction.refresh();
        assertTrue(CampaignConstruction.selectable(block));
        assertTrue(Core.settings.getBool(block.name + "-unlocked"));
        assertEquals(local, core.items.get(item));
        assertEquals(1, GlobalInventory.items().get(item));
        core.items.clear();
        GlobalInventory.items().clear();
        CampaignConstruction.refresh();
        assertTrue(CampaignConstruction.selectable(block));
    }

    /** The tech tree is gone: without this rule no campaign player could ever build a unit. */
    @Test
    void factoryUnlocksItsUnitsInTheCampaign(){
        UnitType[] units = {UnitTypes.flare, UnitTypes.mono, UnitTypes.poly, UnitTypes.horizon};
        for(UnitType unit : units) unit.clearUnlock();
        try{
            CampaignConstruction.refresh();
            assertFalse(UnitTypes.flare.unlocked(), "no factory, no units");

            world.tile(15, 15).setBlock(Blocks.airFactory, Team.sharded);
            Building factory = world.build(15, 15);
            CampaignConstruction.refresh();
            assertTrue(UnitTypes.flare.unlocked());
            assertTrue(UnitTypes.mono.unlocked());
            assertFalse(UnitTypes.horizon.unlocked(), "stronger hulls wait for the factory level");
            assertFalse(UnitTypes.disrupt.unlocked(), "an advanced hull is never free");

            factory.level = 2;
            CampaignConstruction.refresh();
            assertFalse(UnitTypes.horizon.unlocked(), "and for the resources");
            for(var plan : ((UnitFactory)Blocks.airFactory).plans){
                if(plan.unit == UnitTypes.horizon) for(var stack : plan.requirements) core.items.add(stack.item, stack.amount * 2);
            }
            CampaignConstruction.refresh();
            assertTrue(UnitTypes.horizon.unlocked());
            assertEquals(Blocks.airFactory.unitCapModifier + 8, UnitFactory.levelCapBonus(Team.sharded), "the general level raises the cap too");
        }finally{
            for(UnitType unit : units) unit.clearUnlock();
        }
    }

    @Test
    void customGameDoesNotWriteProgress(){
        state.rules.sector = null;
        for(var stack : block.requirements) core.items.add(stack.item, stack.amount);
        CampaignConstruction.refresh();
        assertFalse(block.unlocked());
        assertFalse(CampaignConstruction.locked(block));
    }
}

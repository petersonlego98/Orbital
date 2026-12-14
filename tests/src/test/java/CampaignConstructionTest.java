import arc.Core;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.Building;
import orbital.ui.dialogs.BuildCatalogDialog;
import orbital.world.Block;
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

    @Test
    void customGameDoesNotWriteProgress(){
        state.rules.sector = null;
        for(var stack : block.requirements) core.items.add(stack.item, stack.amount);
        CampaignConstruction.refresh();
        assertFalse(block.unlocked());
        assertFalse(CampaignConstruction.locked(block));
    }
}

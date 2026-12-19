import arc.Core;
import orbital.content.*;
import orbital.game.*;
import orbital.ui.*;
import orbital.ui.fragments.HintsFragment;
import org.junit.jupiter.api.*;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class QuatiaMilestonesTest{
    private Rules previous;

    @BeforeAll static void start(){
        ApplicationTests.launchApplication(false);
        if(Core.assets == null) Core.assets = new arc.assets.AssetManager();
    }

    @BeforeEach void enter(){
        previous = state.rules;
        state.rules = new Rules();
        state.rules.sector = Planets.qatia.getStartSector();
        HintsFragment.resetCampaignTutorialFlags();
    }

    @AfterEach void leave(){
        state.rules = previous;
        HintsFragment.resetCampaignTutorialFlags();
    }

    @Test void firstVisitPrefersCampaignAndExistingBaseDoesNot() throws Exception{
        var pick = MenuTutorial.class.getDeclaredMethod("pick");
        pick.setAccessible(true);
        ClickTutorial.reset(MenuTutorial.battleId);
        ClickTutorial.reset(MenuTutorial.starmapId);
        ClickTutorial.reset(StarMapTutorial.id);
        ClickTutorial.reset(BattleRoyaleTutorial.setupId);
        Core.settings.remove("orbital.clicktut.replay");
        var sector = state.rules.sector;
        var old = sector.save;
        try{
            sector.save = null;
            assertEquals(MenuTutorial.starmapId, pick.invoke(null));
            sector.save = new Saves().new SaveSlot(saveDirectory.child("quatia-test.msav"));
            assertEquals(MenuTutorial.battleId, pick.invoke(null));
        }finally{
            sector.save = old;
        }
    }

    @Test void extractionWithoutCreditCannotFinishDelivery(){
        QuatiaMilestones.mined(0, true);
        assertFalse(QuatiaMilestones.delivered());
        QuatiaMilestones.mined(1, false);
        assertTrue(HintsFragment.CampaignHint.campaignMine.complete());
        QuatiaMilestones.mined(1, false);
        assertFalse(QuatiaMilestones.delivered());
        QuatiaMilestones.mined(1, true);
        assertTrue(HintsFragment.CampaignHint.campaignBuild.complete());
        QuatiaMilestones.reset();
        assertFalse(QuatiaMilestones.extracted());
        assertFalse(QuatiaMilestones.delivered());
    }

    @Test void manualDepositAndOtherPlanetsDoNotAdvance(){
        state.rules.sector = Planets.lumen.getStartSector();
        QuatiaMilestones.mined(1, false);
        assertFalse(QuatiaMilestones.extracted());
        state.rules.sector = Planets.qatia.getStartSector();
        world.resize(16, 16);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
        world.tile(5, 5).setBlock(Blocks.coreShard, Team.sharded);
        world.tile(7, 5).setBlock(Blocks.conveyor, Team.sharded);
        var core = world.tile(5, 5).build;
        core.items.clear();
        int global = GlobalInventory.items().total;
        boolean unlocked = Planets.gier.unlocked();
        QuatiaMilestones.mined(1, false);
        core.handleStack(Items.copper, 1, null);
        assertFalse(QuatiaMilestones.delivered());
        var pilot = UnitTypes.alpha.create(Team.sharded);
        var oldPlayer = player;
        player = orbital.gen.Player.create();
        player.team(Team.sharded);
        player.unit(pilot);
        try{
            pilot.set(core.x, core.y);
            var tile = world.tile(9, 5);
            tile.setOverlay(Blocks.oreCopper);
            pilot.mineTile(tile);
            pilot.mineTimer(70f);
            pilot.update();
            assertTrue(QuatiaMilestones.delivered());
        }finally{
            player = oldPlayer;
        }
        assertEquals(2, core.items.get(Items.copper));
        assertEquals(global, GlobalInventory.items().total);
        assertEquals(unlocked, Planets.gier.unlocked());
        assertNull(state.rules.sector.info.freight);
    }

    @Test void skipAndReplayPreserveShowcaseAndAssault(){
        Core.settings.put("orbital.quatia0-showcase", true);
        Core.settings.put("orbital.quatia0-enemies", true);
        var hints = new HintsFragment();
        hints.skipCampaignTutorial();
        assertTrue(HintsFragment.CampaignHint.campaignBuild.finished());
        hints.replayCampaignGuidance();
        assertFalse(HintsFragment.CampaignHint.campaignBuild.finished());
        assertTrue(Core.settings.getBool("orbital.quatia0-showcase"));
        assertTrue(Core.settings.getBool("orbital.quatia0-enemies"));
    }
}


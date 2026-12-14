import arc.*;
import arc.math.geom.Vec2;
import arc.struct.*;
import orbital.*;
import orbital.ai.*;
import orbital.ai.types.*;
import orbital.content.*;
import orbital.core.*;
import orbital.core.GameState.*;
import orbital.entities.units.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.input.*;
import orbital.type.*;
import orbital.world.*;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;
import static orbital.Vars.*;

/**
 * Tests for building in the test-features mode and for the command tablet's construction mode.
 *
 * <p>Every flying unit in this fork gets a 0.5 build speed by default, so the Mono hull used by
 * the test mode can already build: what blocked construction there was the hidden block menu.
 * Construction is always manual: the player places plans and the tablet button puts a group into
 * the rebuild command that executes them.</p>
 */
public class TestModeBuildTest{

    private Player previousPlayer;
    private String previousMode;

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
        state.set(State.playing);
        //headless Rules start with a zero unit cap; spawning would kill every unit
        state.rules.unitCap = 100;
        Groups.unit.clear();

        previousMode = state.rules.modeName;
        state.rules.modeName = TestNewFeaturesMode.rulesName;
        state.rules.infiniteResources = true;

        previousPlayer = Vars.player;
        Player pilot = Player.create();
        pilot.team(Team.sharded);
        Vars.player = pilot;
    }

    @AfterEach
    void cleanup(){
        EnemyBuildTool.disarmStructureTools();
        state.rules.modeName = previousMode;
        state.rules.infiniteResources = false;
        Vars.player = previousPlayer;
        state.set(State.menu);
    }

    /** Player + a non-builder hull, wired exactly like TestNewFeaturesMode.spawnInitialMono does. */
    private Unit pilotMono(){
        Unit mono = UnitTypes.mono.spawn(Team.sharded, 10 * 8f, 10 * 8f);
        mono.controller(Vars.player);
        Vars.player.unit(mono);
        Vars.player.set(mono);
        return mono;
    }

    @Test
    void testModeIsKeyedToTheRulesName(){
        assertTrue(TestNewFeaturesMode.active());
        state.rules.modeName = null;
        assertFalse(TestNewFeaturesMode.active(), "outside the mode the build catalog and the menu return to normal rules");
        state.rules.modeName = TestNewFeaturesMode.rulesName;
        assertTrue(TestNewFeaturesMode.active());
    }

    @Test
    void theTestPilotCanQueueBuildPlans(){
        Unit mono = pilotMono();

        assertTrue(TestNewFeaturesMode.active(), "test mode is active by rules name");
        assertTrue(mono.canBuild(), "flying hulls build in this fork, including Mono");
        assertTrue(Vars.player.isBuilder(), "the input handlers see the pilot as a builder");

        mono.addBuild(new BuildPlan(10, 10, 0, Blocks.conveyor));

        assertEquals(1, mono.plans.size, "the manually placed plan stays on the player's unit");
    }

    @Test
    void testToolsPlaceVisibleStructuresForThePlayerByHand(){
        Unit mono = pilotMono();
        Block block = Blocks.vault;

        assertTrue(EnemyBuildTool.enemyBlocks().contains(block), "only visible, buildable blocks are offered");
        EnemyBuildTool.armPlayerBuildBlock(block);
        assertTrue(EnemyBuildTool.playerBuildToolArmed());

        assertTrue(EnemyBuildTool.queuePlayerBuild(block, 12, 12, 0, null));
        assertEquals(1, mono.plans.size, "the player places the plan on his own unit");
        assertEquals(0, Team.sharded.data().plans.size, "no automatic builder queue is filled");
        assertFalse(EnemyBuildTool.playerBuildToolArmed(), "placing once clears the selection");

        EnemyBuildTool.disarmStructureTools();
        assertFalse(EnemyBuildTool.playerBuildToolArmed());
    }

    @Test
    void clickingTheSameCatalogBlockTwiceClearsIt(){
        EnemyBuildTool.togglePlayerBuildBlock(Blocks.vault);
        assertTrue(EnemyBuildTool.playerBuildToolArmed());
        assertEquals(Blocks.vault, EnemyBuildTool.playerBuildBlock);

        EnemyBuildTool.togglePlayerBuildBlock(Blocks.vault);
        assertFalse(EnemyBuildTool.playerBuildToolArmed(), "second click deselects");
        assertNull(EnemyBuildTool.playerBuildBlock);
    }

    @Test
    void testToolsIgnoreProgressionPlacementRules(){
        Unit mono = pilotMono();

        //an enemy core makes ordinary placement illegal within its protection radius
        world.tile(14, 14).setBlock(Blocks.coreShard, Team.crux);
        assertFalse(orbital.world.Build.validPlaceIgnoreUnits(Blocks.vault, Team.sharded, 18, 14, 0, true, true));

        //the showcase ignores that rule, while still checking floor and overlap
        assertTrue(EnemyBuildTool.queuePlayerBuild(Blocks.vault, 18, 14, 0, null));
        assertEquals(1, mono.plans.size);
    }

    @Test
    void finishedPlansLeaveThePilotQueueInTestMode(){
        Unit mono = pilotMono();
        mono.addBuild(new BuildPlan(10, 10, 0, Blocks.conveyor));
        assertEquals(1, mono.plans.size);

        //a builder unit finished the block; the pilot's queue must not keep the plan forever
        world.tile(10, 10).setBlock(Blocks.conveyor, Team.sharded);
        mono.updateBuildLogic();

        assertEquals(0, mono.plans.size, "a finished plan leaves the pilot's queue");
    }

    @Test
    void normalModeDoesNotOfferTheTestCatalog(){
        state.rules.modeName = null;
        assertFalse(TestNewFeaturesMode.active());

        //the same hull still builds normally; what changes is the mode-gated catalog rule
        //used by PlacementFragment.unlocked, not the unit's build capability
        Unit mono = pilotMono();
        assertTrue(mono.canBuild());
        mono.addBuild(new BuildPlan(10, 10, 0, Blocks.conveyor));
        assertEquals(1, mono.plans.size, "normal placement keeps working outside the test mode");
    }

    @Test
    void testModeCatalogOffersBothPlanetsRegardlessOfEnvironment(){
        int env = state.rules.env;
        try{
            state.rules.env = 0;
            assertTrue(TestNewFeaturesMode.blockAvailable(Blocks.copperWall), "Serpulo block");
            assertTrue(TestNewFeaturesMode.blockAvailable(Blocks.berylliumWall), "Erekir block");

            state.rules.env = env;
            assertTrue(TestNewFeaturesMode.blockAvailable(Blocks.copperWall), "environment bits do not filter the test catalog");
            assertTrue(TestNewFeaturesMode.blockAvailable(Blocks.berylliumWall));
        }finally{
            state.rules.env = env;
        }
    }

    @Test
    void constructionCommandSwitchesTheGroupAndBack(){
        Unit oct = UnitTypes.oct.spawn(Team.sharded, 20 * 8f, 20 * 8f);
        assertTrue(oct.controller() instanceof CommandAI, "oct is RTS-commandable on the player team");
        CommandAI ai = (CommandAI)oct.controller();
        assertEquals(UnitCommand.moveCommand, ai.currentCommand(), "oct starts with the move command");
        assertTrue(oct.type.allowCommand(oct, UnitCommand.rebuildCommand), "oct can take the rebuild command");

        IntSeq ids = new IntSeq();
        ids.add(oct.id);

        //this is the same call the tablet's CONSTRUIR button makes
        InputHandler.setUnitCommandChunked(ids, UnitCommand.rebuildCommand);
        assertEquals(UnitCommand.rebuildCommand, ai.currentCommand(), "the group is now in construction mode");

        //toggling off returns to move and clears the group's plans (CommandAI.command does it)
        InputHandler.setUnitCommandChunked(ids, UnitCommand.moveCommand);
        assertEquals(UnitCommand.moveCommand, ai.currentCommand());
        assertNull(oct.buildPlan(), "turning construction mode off leaves no plan behind");
    }

    @Test
    void miningCommandAndAutomaticStanceAreAppliedByTheTabletHelpers(){
        //every player-controllable hull must take the mine command, not just boost/flying ones
        for(UnitType type : content.units()){
            if(!type.playerControllable || type.mineTier <= 0) continue;
            Unit probe = type.spawn(Team.sharded, 24 * 8f, 24 * 8f);
            assertTrue(type.allowCommand(probe, UnitCommand.mineCommand),
                type.name + " must be able to mine (commands=" + type.commands + ")");
            probe.remove();
        }

        Unit mono = UnitTypes.mono.spawn(Team.sharded, 24 * 8f, 24 * 8f);
        assertTrue(mono.controller() instanceof CommandAI, "mono is RTS-commandable on the player team");
        CommandAI ai = (CommandAI)mono.controller();

        IntSeq ids = new IntSeq();
        ids.add(mono.id);

        //the same helpers the tablet's MINERAR button uses for "all minerals"
        InputHandler.setUnitCommandChunked(ids, UnitCommand.mineCommand);
        InputHandler.setUnitStanceChunked(ids, UnitStance.mineAuto, true);
        assertEquals(UnitCommand.mineCommand, ai.currentCommand(), "the group is now mining");
        assertTrue(ai.hasStance(UnitStance.mineAuto), "all minerals is the default mining stance");
    }

    /** The piloted hull is a Player, not a CommandAI: the tablet must reach it through the local route. */
    @Test
    void pilotedHullReceivesTheMineOrderLocally(){
        Tile core = world.tile(20, 20);
        core.setBlock(Blocks.coreShard, Team.sharded);

        //one copper deposit next to the core; overlays are indexed on world load, not on
        //TileOverlayChangeEvent, so feed the indexer explicitly the same way the generator does
        Tile ore = world.tile(24, 20);
        ore.setOverlay(Blocks.oreCopper);
        Vars.indexer.addIndex(ore);

        Unit oct = UnitTypes.oct.spawn(Team.sharded, 21 * 8f, 20 * 8f);
        Vars.player.unit(oct);
        Vars.player.set(oct);
        assertFalse(oct.isCommandable(), "the piloted hull has the Player controller");
        assertTrue(InputHandler.commandLocalMine(oct, Items.copper) != null,
            "the tablet's local route must choose the nearby copper");

        //the order arms a local mining cycle: the hull walks to the deposit and only then
        //starts cutting, so mineTile is still empty right after the order
        assertTrue(InputHandler.localMining(oct), "the tablet's route is armed on the piloted hull");
        assertNull(oct.mineTile, "the mining starts only when the hull reaches the deposit");

        Vec2 movement = new Vec2();
        assertTrue(InputHandler.steerLocalMining(oct, movement), "the order keeps the hull under the pilot's control");
        assertEquals(ore, oct.mineTile, "the armed deposit is the one the tablet chose");

        assertTrue(UnitTypes.oct.commands.contains(UnitCommand.mineCommand),
            "oct must advertise the mine command to the tablet");
        assertFalse(oct.controller() instanceof orbital.ai.types.CommandAI,
            "a deactivated/empty stance is not needed on the piloted hull");
    }
}

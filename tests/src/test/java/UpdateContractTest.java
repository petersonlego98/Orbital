import orbital.content.*;
import orbital.core.GameState.State;
import orbital.entities.units.*;
import orbital.game.*;
import orbital.game.space.SpaceBattle;
import orbital.game.space.SpaceBattle.Ship;
import orbital.gen.*;
import orbital.input.UnitOrders;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.ConstructBlock;
import orbital.world.blocks.ConstructBlock.*;
import orbital.world.blocks.environment.Floor;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Contracts for the expedition, HUD module and incomplete-construction updates. */
class UpdateContractTest{
    private Rules previous;

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void flatWorld(){
        previous = state.rules;
        state.rules = new Rules();
        state.rules.sector = Planets.qatia.sectors.first();
        world.tiles = new Tiles(24, 24);
        world.beginMapLoad();
        world.tiles.fill();
        for(Tile tile : world.tiles) tile.setFloor((Floor)Blocks.stone);
        world.endMapLoad();
        world.tile(5, 5).setBlock(Blocks.coreShard, state.rules.defaultTeam, 0);
    }

    @AfterEach
    void restoreRules(){
        state.rules = previous;
    }

    @Test
    void expeditionDurationIsTenMinutes(){
        assertEquals(10, ExpeditionClock.defaultDurationMinutes);
        assertEquals(10 * 60_000L, ExpeditionClock.defaultDurationMillis);
    }

    @Test
    void supportModulesSeparateTogglesFromPassiveEffectsAndCooldowns(){
        SupportMount repair = new SupportMount(Blocks.mender, SupportModuleCategory.repair, 0, 0f, 0f);
        SupportMount overdrive = new SupportMount(Blocks.overdriveProjector, SupportModuleCategory.overdrive, 0, 0f, 0f);
        SupportMount shield = new SupportMount(Blocks.forceProjector, SupportModuleCategory.force, 0, 0f, 0f);
        SupportMount pd = new SupportMount(Blocks.segment, SupportModuleCategory.pointDefense, 0, 0f, 0f);
        SupportMount liquid = new SupportMount(Blocks.wave, SupportModuleCategory.liquid, 0, 0f, 0f);
        SupportMount driver = new SupportMount(Blocks.massDriver, SupportModuleCategory.transport, 0, 0f, 0f);
        SupportMount bay = new SupportMount(Blocks.vault, SupportModuleCategory.cargo, 0, 0f, 0f);

        assertFalse(repair.toggleable(), "passive heal fields keep running without a HUD toggle");
        assertFalse(overdrive.toggleable());
        assertFalse(shield.toggleable());
        assertFalse(bay.toggleable());
        assertTrue(pd.toggleable());
        assertTrue(liquid.toggleable());
        assertTrue(driver.toggleable());

        assertTrue(repair.hasCooldown(), "pulsed heal fields show their reload progress");
        assertTrue(overdrive.hasCooldown());
        assertTrue(pd.hasCooldown());
        assertFalse(shield.hasCooldown(), "continuous shields have no cooldown bar");
        assertFalse(bay.hasCooldown(), "storage bays have no cooldown bar");
    }

    @Test
    void incompleteConstructionCannotEvolveAndEntersTheBuildQueue(){
        Team team = state.rules.defaultTeam;
        Building core = team.core();
        core.items.add(Items.copper, 100000);

        Tile tile = world.tile(12, 12);
        tile.setBlock(ConstructBlock.get(Blocks.duo.size), team, 0);
        assertTrue(tile.build instanceof ConstructBuild, "the site starts as an unfinished construction");
        ConstructBuild site = (ConstructBuild)tile.build;
        site.setConstruct(Blocks.air, Blocks.duo);

        assertTrue(BuildingLevels.isIncomplete(site));
        assertFalse(BuildingLevels.isComplete(site));
        assertFalse(BuildingLevels.canUpgrade(site, team));
        assertNull(BuildingGroup.of(Blocks.duo, team), "an incomplete building has no evolution group");

        Unit builder = UnitTypes.poly.spawn(team, 100f, 100f);
        UnitOrders.queueIncompleteConstructions(builder);
        assertNotNull(builder.buildPlan(), "construction mode queues the unfinished site");
        assertEquals(12, builder.buildPlan().x);
        assertEquals(12, builder.buildPlan().y);
        assertSame(Blocks.duo, builder.buildPlan().block);
    }

    @Test
    void waveRewardsPayPetronioAndPortalBattleCountsClearedWaves(){
        state.set(State.playing);
        Team team = state.rules.defaultTeam;
        Building core = team.core();
        core.items.clear();
        GlobalInventory.items().clear();

        WaveRewards.grant(2);
        assertEquals(WaveRewards.petronioPerWave * 2, core.items.get(Items.petronio));

        SpaceBattle battle = new SpaceBattle(1);
        for(int i = 0; i < 180 && battle.enemies.isEmpty(); i++) battle.update(1f / 60f);
        assertFalse(battle.enemies.isEmpty(), "first wave must spawn");
        for(Ship enemy : battle.enemies) enemy.health = 0f;
        battle.update(1f / 60f);
        battle.update(1f / 60f);
        assertEquals(1, battle.wavesCleared);
    }

    @Test
    void autoDefendTogglesItsState(){
        boolean before = UnitOrders.autoDefendEnabled();
        try{
            if(before) UnitOrders.toggleAutoDefend();
            assertFalse(UnitOrders.autoDefendEnabled());
            UnitOrders.toggleAutoDefend();
            assertTrue(UnitOrders.autoDefendEnabled());
        }finally{
            if(UnitOrders.autoDefendEnabled() != before) UnitOrders.toggleAutoDefend();
        }
    }
}

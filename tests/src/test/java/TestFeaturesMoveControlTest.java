import arc.math.geom.Vec2;
import orbital.content.*;
import orbital.entities.units.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.input.TestFeaturesMoveControl;
import orbital.world.Tile;
import orbital.world.blocks.defense.turrets.Turret;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Contrato do movimento por destino em Novidades: no toque, a Unidade só se desloca quando
 * recebe um destino, e a ordem vale exclusivamente para a Unidade escolhida.
 */
public class TestFeaturesMoveControlTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    private Player previousPlayer;
    private String previousMode;
    private Unit pilotUnit;

    @BeforeEach
    void enterTestMode(){
        world.resize(96, 96);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
        state.set(orbital.core.GameState.State.playing);
        //headless Rules start with a zero unit cap; spawning would kill every unit
        state.rules.unitCap = 100;
        Groups.unit.clear();

        previousMode = state.rules.modeName;
        state.rules.modeName = TestNewFeaturesMode.rulesName;
        previousPlayer = player;
        Player pilot = Player.create();
        pilot.team(Team.sharded);
        player = pilot;

        pilotUnit = UnitTypes.mono.spawn(Team.sharded, 100f, 100f);
        pilotUnit.controller(pilot);
        pilot.unit(pilotUnit);
        pilot.set(pilotUnit);
        TestFeaturesMoveControl.clear();
    }

    @AfterEach
    void leaveTestMode(){
        TestFeaturesMoveControl.clear();
        state.rules.modeName = previousMode;
        player = previousPlayer;
        Groups.unit.clear();
        state.set(orbital.core.GameState.State.menu);
    }

    @Test
    void onlyThePlayersOwnUnitCanBeSelectedForAnOrder(){
        Unit ally = UnitTypes.mono.spawn(Team.sharded, 300f, 300f);
        TestFeaturesMoveControl.select(ally);
        assertFalse(TestFeaturesMoveControl.selected(), "an allied unit is not the one being moved here");

        TestFeaturesMoveControl.select(pilotUnit);
        assertTrue(TestFeaturesMoveControl.selected());

        TestFeaturesMoveControl.select(null);
        assertFalse(TestFeaturesMoveControl.selected(), "a tap outside the unit must deselect it");
    }

    @Test
    void selectionIsRequiredToArmTheDestinationPick(){
        TestFeaturesMoveControl.armMove();
        assertFalse(TestFeaturesMoveControl.awaitingDestination(), "there is nothing to move yet");

        TestFeaturesMoveControl.select(UnitTypes.mono.spawn(Team.sharded, 300f, 300f));
        TestFeaturesMoveControl.armMove();
        assertFalse(TestFeaturesMoveControl.awaitingDestination());

        TestFeaturesMoveControl.select(pilotUnit);
        TestFeaturesMoveControl.armMove();
        assertTrue(TestFeaturesMoveControl.awaitingDestination());
    }

    @Test
    void anOrderIsScopedToOneUnitAndEndsOnArrival(){
        Unit ally = UnitTypes.mono.spawn(Team.sharded, 300f, 300f);
        Vec2 target = new Vec2(500f, 500f);
        TestFeaturesMoveControl.order(pilotUnit, target);

        assertNotNull(TestFeaturesMoveControl.destination(pilotUnit));
        assertNull(TestFeaturesMoveControl.destination(ally), "another ship must not inherit the order");

        target.set(900f, 900f);
        assertEquals(500f, TestFeaturesMoveControl.destination(pilotUnit).x,
            "the destination must be copied, not held by reference");

        pilotUnit.set(500f, 500f);
        assertNull(TestFeaturesMoveControl.destination(pilotUnit), "arriving must end the walk");
    }

    @Test
    void destinationSnapsToBuildingsAndOreTiles(){
        Tile built = world.tile(20, 20);
        built.setBlock(Blocks.duo, Team.sharded, 0);
        Vec2 onBuilding = TestFeaturesMoveControl.destinationFor(built.worldx() + 3f, built.worldy() - 3f);
        assertEquals(built.build.x, onBuilding.x, 0.01f, "a tapped building must be the exact destination");
        assertEquals(built.build.y, onBuilding.y, 0.01f);

        Tile ore = world.tile(30, 30);
        ore.setFloor((orbital.world.blocks.environment.Floor)Blocks.sand);
        Vec2 onOre = TestFeaturesMoveControl.destinationFor(ore.worldx() + 3f, ore.worldy());
        assertEquals(ore.worldx(), onOre.x, 0.01f, "a tapped ore tile must snap to its centre");
        assertEquals(ore.worldy(), onOre.y, 0.01f);

        Tile plain = world.tile(40, 40);
        plain.setFloor((orbital.world.blocks.environment.Floor)Blocks.stone);
        Vec2 raw = TestFeaturesMoveControl.destinationFor(plain.worldx() + 3f, plain.worldy() + 2f);
        assertEquals(plain.worldx() + 3f, raw.x, 0.01f, "empty ground keeps the tapped point");
        assertEquals(plain.worldy() + 2f, raw.y, 0.01f);
    }

    @Test
    void orderKeepsTheUnitSelectedSoTheMoveButtonStaysVisible(){
        TestFeaturesMoveControl.select(pilotUnit);
        TestFeaturesMoveControl.armMove();
        TestFeaturesMoveControl.order(pilotUnit, new Vec2(500f, 500f));

        assertTrue(TestFeaturesMoveControl.selected(),
            "sending a unit must not hide the Move button for the next order");
    }

    @Test
    void clearDropsSelectionPendingPickAndWalk(){
        TestFeaturesMoveControl.select(pilotUnit);
        TestFeaturesMoveControl.armMove();
        TestFeaturesMoveControl.order(pilotUnit, new Vec2(500f, 500f));

        TestFeaturesMoveControl.clear();

        assertFalse(TestFeaturesMoveControl.selected());
        assertFalse(TestFeaturesMoveControl.awaitingDestination());
        assertNull(TestFeaturesMoveControl.destination(pilotUnit));
    }

    @Test
    void theCompactModuleBarTogglesOnRepeatedUnitTaps(){
        TestFeaturesMoveControl.clear();
        assertFalse(TestFeaturesMoveControl.moduleBarOpen(), "the bar must start hidden");
        TestFeaturesMoveControl.toggleModuleBar();
        assertTrue(TestFeaturesMoveControl.moduleBarOpen(), "the first tap on the unit opens it");
        TestFeaturesMoveControl.toggleModuleBar();
        assertFalse(TestFeaturesMoveControl.moduleBarOpen(), "the next tap on the unit closes it");
    }

    @Test
    void aTapOutsideClosesTheCompactModuleBar(){
        TestFeaturesMoveControl.clear();
        TestFeaturesMoveControl.toggleModuleBar();
        assertTrue(TestFeaturesMoveControl.moduleBarOpen());

        //selecting the unit (the tap that opens the bar) must not close it again
        TestFeaturesMoveControl.select(pilotUnit);
        assertTrue(TestFeaturesMoveControl.moduleBarOpen());

        //a tap on the world outside the unit closes it
        TestFeaturesMoveControl.select(null);
        assertFalse(TestFeaturesMoveControl.moduleBarOpen(),
            "the control bar must close when the player taps outside it");
    }

    @Test
    void weaponModulesNeverTakeFocusInNovidades(){
        Unit oct = UnitTypes.oct.spawn(Team.sharded, 400f, 400f);
        assertNotNull(oct.mountTurret((Turret)Blocks.duo));
        int weapon = -1;
        for(int i = 0; i < oct.moduleCount(); i++){
            if(oct.moduleFires(i)){
                weapon = i;
                break;
            }
        }
        assertTrue(weapon >= 0, "premise: the mounted Duo must be a weapon module");

        assertFalse(oct.selectModule(weapon), "Novidades must not silence the other modules");
        assertNull(oct.selectedModule());

        state.rules.modeName = Gamemode.survival.name();
        assertTrue(oct.selectModule(weapon), "the same gesture must still focus outside Novidades");
        assertNotNull(oct.selectedModule());
        state.rules.modeName = TestNewFeaturesMode.rulesName;
    }

    @Test
    void noUnitCanBeSelectedOutsideNovidades(){
        state.rules.modeName = Gamemode.survival.name();
        TestFeaturesMoveControl.select(pilotUnit);
        assertFalse(TestFeaturesMoveControl.selected());
        state.rules.modeName = TestNewFeaturesMode.rulesName;
    }
}

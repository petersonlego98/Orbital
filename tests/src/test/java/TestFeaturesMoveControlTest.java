import arc.math.Mathf;
import arc.math.geom.Vec2;
import orbital.content.*;
import orbital.entities.units.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.input.TestFeaturesMoveControl;
import orbital.world.Tile;
import orbital.entities.units.BuildPlan;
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
    void unitTapOnlyHitsTheDrawnSprite(){
        //mirrors the production fallback: no loaded sprite region means the hitbox itself
        float hw = pilotUnit.type.region == null || !pilotUnit.type.region.found()
            ? pilotUnit.hitSize / 2f
            : pilotUnit.type.region.width * pilotUnit.type.region.scl() / 2f;
        float hh = pilotUnit.type.region == null || !pilotUnit.type.region.found()
            ? pilotUnit.hitSize / 2f
            : pilotUnit.type.region.height * pilotUnit.type.region.scl() / 2f;

        assertTrue(TestFeaturesMoveControl.withinSprite(pilotUnit, pilotUnit.x, pilotUnit.y),
            "the sprite centre must hit");
        assertTrue(TestFeaturesMoveControl.withinSprite(pilotUnit, pilotUnit.x + hw * 0.5f, pilotUnit.y),
            "still inside the drawing must hit");
        assertFalse(TestFeaturesMoveControl.withinSprite(pilotUnit, pilotUnit.x + hw + 10f, pilotUnit.y),
            "past the drawing edge must miss, with no generous halo");
        assertFalse(TestFeaturesMoveControl.withinSprite(pilotUnit, pilotUnit.x, pilotUnit.y + hh + 10f),
            "past the drawing edge must miss vertically too");
    }

    @Test
    void aTapElsewhereSendsTheUnitToItsNearestQueuedPlan(){
        assertFalse(TestFeaturesMoveControl.orderToNearestPlan(pilotUnit), "no plan, no order");

        pilotUnit.addBuild(new BuildPlan(60, 60, 0, Blocks.launchPad, null));
        assertTrue(TestFeaturesMoveControl.orderToNearestPlan(pilotUnit),
            "a queued plan must send the unit to build it");

        Vec2 dest = TestFeaturesMoveControl.destination(pilotUnit);
        assertNotNull(dest);
        assertEquals(60 * tilesize + tilesize / 2f, dest.x, 0.01f);
        assertEquals(60 * tilesize + tilesize / 2f, dest.y, 0.01f);
    }

    @Test
    void stopsArePlannedBeforeDepartureAndFollowedInOrder(){
        TestFeaturesMoveControl.select(pilotUnit);
        TestFeaturesMoveControl.armMove();
        TestFeaturesMoveControl.addStop(new Vec2(300f, 100f));
        TestFeaturesMoveControl.addStop(new Vec2(500f, 100f));

        assertEquals(2, TestFeaturesMoveControl.stopCount());
        assertTrue(TestFeaturesMoveControl.awaitingDestination(), "the pick stays open until Move is pressed again");
        assertNull(TestFeaturesMoveControl.destination(pilotUnit), "the ship holds position while the route is planned");

        TestFeaturesMoveControl.armMove();
        assertFalse(TestFeaturesMoveControl.awaitingDestination());
        assertEquals(300f, TestFeaturesMoveControl.destination(pilotUnit).x, 0.01f);

        pilotUnit.set(300f, 100f);
        assertEquals(500f, TestFeaturesMoveControl.destination(pilotUnit).x, 0.01f, "reaching a stop advances to the next");
        pilotUnit.set(500f, 100f);
        assertNull(TestFeaturesMoveControl.destination(pilotUnit));
        assertEquals(0, TestFeaturesMoveControl.stopCount());
    }

    @Test
    void courseIsLockedAfterDeparture(){
        TestFeaturesMoveControl.select(pilotUnit);
        TestFeaturesMoveControl.armMove();
        TestFeaturesMoveControl.addStop(new Vec2(300f, 100f));
        TestFeaturesMoveControl.armMove();

        TestFeaturesMoveControl.armMove();
        assertFalse(TestFeaturesMoveControl.awaitingDestination(), "no retarget while the route runs");
        TestFeaturesMoveControl.addStop(new Vec2(900f, 100f));
        assertEquals(1, TestFeaturesMoveControl.stopCount(), "no stop can be added mid-course");
    }

    @Test
    void routeHasAStopLimit(){
        TestFeaturesMoveControl.select(pilotUnit);
        TestFeaturesMoveControl.armMove();
        for(int i = 0; i < 20; i++){
            TestFeaturesMoveControl.addStop(new Vec2(200f + i * 10f, 200f));
        }
        assertEquals(15, TestFeaturesMoveControl.stopCount());
    }

    @Test
    void cancelMoveDropsThePlannedRoute(){
        TestFeaturesMoveControl.select(pilotUnit);
        TestFeaturesMoveControl.armMove();
        TestFeaturesMoveControl.addStop(new Vec2(300f, 100f));
        TestFeaturesMoveControl.cancelMove();

        assertEquals(0, TestFeaturesMoveControl.stopCount());
        assertNull(TestFeaturesMoveControl.destination(pilotUnit));
        assertFalse(TestFeaturesMoveControl.awaitingDestination());
    }

    @Test
    void destinationCanBeAnAlliedShip(){
        Unit ally = UnitTypes.mono.spawn(Team.sharded, 302f, 303f);
        Vec2 point = TestFeaturesMoveControl.destinationFor(ally.x + 2f, ally.y);
        assertNotNull(point, "a friendly ship must be a valid stop");
        assertEquals(ally.x, point.x, 0.01f, "the stop must be the ship, not the tile centre");
        assertEquals(ally.y, point.y, 0.01f);
    }

    @Test
    void arrivalTimeFollowsTheMovementPhysics(){
        Vec2 goal = new Vec2(400f, 100f);
        pilotUnit.set(100f, 100f);
        pilotUnit.vel.setZero();

        float predicted = TestFeaturesMoveControl.routeSeconds(pilotUnit, goal);

        //independent stepping of the same equations: acceleration, drag and direction smoothing
        float dt = 1f / 60f, elapsed = 0f;
        Vec2 pos = new Vec2(pilotUnit.x, pilotUnit.y);
        Vec2 vel = new Vec2();
        Vec2 move = new Vec2(), delta = new Vec2();
        while(Mathf.dst(pos.x, pos.y, goal.x, goal.y) > 15f && elapsed < 600f){
            move.set(goal).sub(pos).limit(pilotUnit.speed());
            move.setAngle(Mathf.slerp(move.angle(), vel.angle(), 0.05f));
            delta.set(move).sub(vel).limit(pilotUnit.type().accel * move.len() * dt);
            vel.add(delta);
            pos.add(vel.x * dt, vel.y * dt);
            vel.scl(Math.max(1f - pilotUnit.drag() * dt, 0f));
            elapsed += dt;
        }

        assertEquals(elapsed, predicted, 0.05f, "the HUD time must be the real arrival time");
    }

    @Test
    void routeTimeIncludesEveryStop(){
        pilotUnit.set(100f, 100f);
        pilotUnit.vel.setZero();
        Vec2 next = new Vec2(200f, 100f);

        TestFeaturesMoveControl.select(pilotUnit);
        TestFeaturesMoveControl.armMove();
        TestFeaturesMoveControl.addStop(new Vec2(300f, 100f));
        float withStop = TestFeaturesMoveControl.routeSeconds(pilotUnit, next);
        TestFeaturesMoveControl.cancelMove();
        float alone = TestFeaturesMoveControl.routeSeconds(pilotUnit, next);

        assertTrue(withStop > alone, "a planned stop must add its travel time to the preview");
    }

    @Test
    void destinationSnapsToBuildingsAndOreTiles(){
        Tile built = world.tile(20, 20);
        built.setBlock(Blocks.duo, Team.sharded, 0);
        Vec2 onBuilding = TestFeaturesMoveControl.destinationFor(built.worldx() + 3f, built.worldy() - 3f);
        assertEquals(built.build.x, onBuilding.x, 0.01f, "a tapped building must be the exact destination");
        assertEquals(built.build.y, onBuilding.y, 0.01f);

        Tile ore = world.tile(30, 30);
        ore.setOverlay(Blocks.oreCopper);
        Vec2 onOre = TestFeaturesMoveControl.destinationFor(ore.worldx() + 3f, ore.worldy());
        assertEquals(ore.worldx(), onOre.x, 0.01f, "a tapped ore tile must snap to its centre");
        assertEquals(ore.worldy(), onOre.y, 0.01f);

        Tile liquid = world.tile(40, 40);
        liquid.setFloor((orbital.world.blocks.environment.Floor)Blocks.water);
        Vec2 onLiquid = TestFeaturesMoveControl.destinationFor(liquid.worldx() + 3f, liquid.worldy());
        assertEquals(liquid.worldx(), onLiquid.x, 0.01f, "a liquid tile must snap to its centre");
        assertEquals(liquid.worldy(), onLiquid.y, 0.01f);

        Tile plain = world.tile(50, 50);
        plain.setFloor((orbital.world.blocks.environment.Floor)Blocks.stone);
        assertNull(TestFeaturesMoveControl.destinationFor(plain.worldx() + 3f, plain.worldy() + 2f),
            "empty ground is not a stop");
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

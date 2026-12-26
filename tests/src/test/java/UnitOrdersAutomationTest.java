import arc.Events;
import arc.struct.IntSeq;
import orbital.Vars;
import orbital.ai.UnitCommand;
import orbital.ai.types.CommandAI;
import orbital.ai.types.DefenderAI;
import orbital.content.*;
import orbital.core.GameState.*;
import orbital.game.Team;
import orbital.gen.*;
import orbital.input.UnitOrders;
import orbital.type.UnitType;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Contracts for the automatic DEFEND and ATTACK orders of the command tablet and the ARM panel. */
class UnitOrdersAutomationTest{
    private Player previousPlayer;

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
        state.rules.unitCap = 100;
        Groups.unit.clear();
        previousPlayer = Vars.player;
        Player pilot = Player.create();
        pilot.team(Team.sharded);
        Vars.player = pilot;
        Assertions.assertNotNull(Vars.player);
    }

    @AfterEach
    void cleanup(){
        if(UnitOrders.autoDefendEnabled()) UnitOrders.toggleAutoDefend();
        UnitOrders.clearAttackMode();
        Groups.unit.clear();
        Vars.player = previousPlayer;
        state.set(State.menu);
    }

    /** Every hull with a healing weapon must take the defend command, like a combat hull. */
    @Test
    void healingHullsTakeTheDefendCommand(){
        int healing = 0;
        for(UnitType type : content.units()){
            if(!type.canHeal) continue;
            healing++;
            assertTrue(type.commands.contains(UnitCommand.defendCommand),
                type.name + " has a healing weapon and must accept the defend command");
        }
        assertTrue(healing > 0, "the game has healing hulls");
    }

    /** A hit on an allied unit or building makes defending hulls pick the attacker as target. */
    @Test
    void defendersAnswerDamageToAllyOrBuilding(){
        Unit ally = UnitTypes.flare.spawn(Team.sharded, 20 * 8f, 20 * 8f);
        Unit enemy = UnitTypes.flare.spawn(Team.crux, 70 * 8f, 70 * 8f);
        DefenderAI ai = new DefenderAI();
        ai.unit(ally);

        UnitOrders.reportAllyDamage(ally, enemy);
        assertSame(enemy, ai.findTarget(ally.x, ally.y, ally.range(), true, true),
            "damage to an allied unit must point the defender at the attacker");

        world.tile(40, 40).setBlock(Blocks.duo, Team.sharded, 0);
        Building build = world.tile(40, 40).build;
        build.damage(5f);
        assertNotNull(UnitOrders.defendAlertPosition(Team.sharded), "damage to a building must raise the alert");
        assertEquals(build.x, UnitOrders.defendAlertPosition(Team.sharded).x, 0.01f);
        assertEquals(build.y, UnitOrders.defendAlertPosition(Team.sharded).y, 0.01f);
    }

    /** A healing hull is put on the defend command by the automatic defend toggle. */
    @Test
    void autoDefendIncludesHealingHullsAndClearsOnOff(){
        UnitType healType = null;
        for(UnitType type : content.units()){
            if(type.canHeal && type.playerControllable && type.allowCommand(null, UnitCommand.defendCommand)){
                healType = type;
                break;
            }
        }
        assertNotNull(healType, "a controllable healing hull exists");
        Unit healer = healType.spawn(Team.sharded, 24 * 8f, 24 * 8f);
        assertTrue(healer.controller() instanceof CommandAI);
        CommandAI ai = (CommandAI)healer.controller();

        UnitOrders.toggleAutoDefend();
        assertEquals(UnitCommand.defendCommand, ai.currentCommand(), "the healing hull joins the automatic defence");
        UnitOrders.toggleAutoDefend();
        assertEquals(UnitCommand.moveCommand, ai.currentCommand(), "turning defend off returns the hull to move");
    }

    /** ATTACK hunts the closest enemy in the sector without a map tap. */
    @Test
    void attackOrderEngagesEnemyInTheSector(){
        Unit ally = UnitTypes.flare.spawn(Team.sharded, 20 * 8f, 20 * 8f);
        Unit enemy = UnitTypes.flare.spawn(Team.crux, 70 * 8f, 70 * 8f);
        IntSeq ids = new IntSeq();
        ids.add(ally.id);

        UnitOrders.attackOrder(ids);

        assertTrue(UnitOrders.attacking(ids), "the group stays in automatic attack mode");
        assertTrue(ally.controller() instanceof CommandAI);
        assertSame(enemy, ((CommandAI)ally.controller()).attackTarget,
            "ATTACK must send the ally after the enemy in the sector at once");
    }

    /** With no enemy yet, ATTACK waits and engages as soon as one appears in the sector. */
    @Test
    void attackOrderWaitsForAnEnemyToEnterTheSector(){
        Unit ally = UnitTypes.flare.spawn(Team.sharded, 20 * 8f, 20 * 8f);
        IntSeq ids = new IntSeq();
        ids.add(ally.id);

        UnitOrders.attackOrder(ids);
        assertTrue(UnitOrders.attacking(ids), "the group waits in attack mode");
        assertNull(((CommandAI)ally.controller()).attackTarget, "no enemy means no target");

        Unit enemy = UnitTypes.flare.spawn(Team.crux, 80 * 8f, 80 * 8f);
        Events.fire(orbital.game.EventType.Trigger.update);

        assertSame(enemy, ((CommandAI)ally.controller()).attackTarget,
            "the enemy is attacked as soon as it is in the sector");
    }

    /** ATTACK and DEFEND are exclusive: turning one on turns the other off. */
    @Test
    void attackAndDefendNeverRunTogether(){
        Unit ally = UnitTypes.flare.spawn(Team.sharded, 20 * 8f, 20 * 8f);
        Unit enemy = UnitTypes.flare.spawn(Team.crux, 70 * 8f, 70 * 8f);
        IntSeq ids = new IntSeq();
        ids.add(ally.id);

        UnitOrders.toggleAutoDefend();
        assertTrue(UnitOrders.autoDefendEnabled(), "defend is on");

        UnitOrders.attackOrder(ids);
        assertTrue(UnitOrders.attacking(ids), "attack is on");
        assertFalse(UnitOrders.autoDefendEnabled(), "turning attack on turns defend off");
        assertEquals(UnitCommand.moveCommand, ((CommandAI)ally.controller()).currentCommand(),
            "the hull leaves the defend command");
        assertSame(enemy, ((CommandAI)ally.controller()).attackTarget, "and attacks the enemy");

        UnitOrders.toggleAutoDefend();
        assertTrue(UnitOrders.autoDefendEnabled(), "defend is on again");
        assertFalse(UnitOrders.attacking(ids), "turning defend on turns attack off");
        assertEquals(UnitCommand.defendCommand, ((CommandAI)ally.controller()).currentCommand(),
            "the hull takes the defend command");
    }
}

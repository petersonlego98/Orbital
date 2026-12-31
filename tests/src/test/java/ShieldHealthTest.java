import orbital.content.*;
import orbital.entities.abilities.*;
import orbital.game.Team;
import orbital.gen.Unit;
import orbital.type.HadesShield;
import orbital.ui.ShieldHealth;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class ShieldHealthTest{
    private final ShieldHealth hud = new ShieldHealth();

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void mountedShieldsUseTheirOwnColorAndActualCapacity(){
        for(HadesShield kind : HadesShield.values()){
            Unit ship = UnitTypes.quad.create(Team.sharded);
            var mount = ship.mountSupport(content.block(kind.blockName()));
            assertNotNull(mount);
            if(kind == HadesShield.motion){
                assertFalse(hud.read(ship));
                continue;
            }
            var field = (HadesShieldAbility)mount.ability;
            assertTrue(hud.read(ship), kind.name());
            assertEquals(kind.color, hud.color());
            assertEquals(kind == HadesShield.impulse ? 0f : 1f, hud.fraction());
            assertTrue(hud.amount().endsWith("/" + (int)Math.ceil(field.scaledMax(ship))));
            mount.setActive(ship, false);
            assertFalse(hud.read(ship));
            mount.setActive(ship, true);
            assertTrue(hud.read(ship));
        }
    }

    @Test
    void switchingSelectedShipsDoesNotKeepThePreviousChargeOrColor(){
        Unit first = UnitTypes.quad.create(Team.sharded);
        Unit second = UnitTypes.quad.create(Team.sharded);
        first.mountSupport(Blocks.forceProjectorBlast);
        second.mountSupport(Blocks.forceProjectorOmega);
        HadesShieldAbility.absorbArea(first, 900f);
        assertTrue(hud.read(first));
        assertEquals("300/1200", hud.amount());
        assertTrue(hud.read(second));
        assertEquals(HadesShield.omega.color, hud.color());
        assertEquals("1800/1800", hud.amount());
        assertFalse(hud.read(UnitTypes.quad.create(Team.sharded)));
        assertEquals("0/0", hud.amount());
        assertTrue(hud.read(first));
        assertEquals(HadesShield.blast.color, hud.color());
        assertEquals("300/1200", hud.amount());
    }

    @Test
    void blastTracksAreaDamageAndRefillIndependentlyOfHullShield(){
        Unit ship = UnitTypes.quad.create(Team.sharded);
        var mount = ship.mountSupport(Blocks.forceProjectorBlast);
        var field = (HadesShieldAbility)mount.ability;
        HadesShieldAbility.absorbArea(ship, field.poolMax(ship) * 0.75f);
        assertEquals(0f, ship.shield);
        assertTrue(hud.read(ship));
        assertEquals(0.25f, hud.fraction(), 0.0001f);
        float before = arc.util.Time.delta;
        try{
            arc.util.Time.delta = 1f;
            mount.update(ship);
            assertTrue(hud.read(ship));
            assertTrue(hud.fraction() > 0.25f);
        }finally{
            arc.util.Time.delta = before;
        }
    }

    @Test
    void brokenAndOverfilledFieldsStayWithinTheScaledRange(){
        Unit ship = UnitTypes.quad.create(Team.sharded);
        var mount = ship.mountSupport(Blocks.forceProjector);
        var field = (ForceFieldAbility)mount.ability;
        field.max = 800f;
        float scale = state.rules.unitHealthMultiplier;
        try{
            state.rules.unitHealthMultiplier = 1.5f;
            ship.shield = 600f;
            assertTrue(hud.read(ship));
            assertEquals("600/1200", hud.amount());
            assertEquals(0.5f, hud.fraction());
            ship.shield = -20f;
            assertTrue(hud.read(ship));
            assertEquals("0/1200", hud.amount());
            ship.shield = 1300f;
            assertTrue(hud.read(ship));
            assertEquals("1200/1200", hud.amount());
        }finally{
            state.rules.unitHealthMultiplier = scale;
        }
    }

    @Test
    void nativeShieldsFollowThePilotAndClearOnDeath(){
        Unit ship = UnitTypes.quad.create(Team.sharded);
        var arc = new ShieldArcAbility();
        arc.data = 60f;
        arc.max = 240f;
        ship.abilities = new Ability[]{arc};
        assertTrue(hud.read(ship));
        assertEquals("60/240", hud.amount());
        ship.abilities = new Ability[]{new ForceFieldAbility(100f, 1f, 500f, 60f)};
        ship.shield = 50f;
        assertTrue(hud.read(ship));
        assertEquals("50/500", hud.amount());
        ship.dead = true;
        assertFalse(hud.read(ship));
        assertFalse(hud.read(UnitTypes.quad.create(Team.sharded)));
        assertFalse(hud.read(null));
        assertEquals(0f, hud.fraction());
    }
}

import arc.math.geom.*;
import arc.struct.*;
import orbital.content.*;
import orbital.game.space.*;
import orbital.graphics.g3d.*;
import orbital.type.*;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** The expanded battlefield must contain every celestial body of the game. */
class SpaceBattleUniverseTest{
    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void everyCelestialBodyFitsInsideThePlayableArena(){
        Seq<Planet> planets = content.planets();
        ObjectMap<Planet, Vec3> layout = SpaceBattleRenderer.layoutCelestial(planets, new Vec3(0.5f, -0.02f, -0.86f).nor());
        assertTrue(planets.size > 100, "expected all game bodies, got " + planets.size);
        assertEquals(planets.size, layout.size, "some planet was left out of the layout");
        for(Planet planet : planets){
            Vec3 pos = layout.get(planet);
            assertNotNull(pos, planet.name);
            assertTrue(pos.len() <= SpaceBattle.arenaRadius - 40f, planet.name + " outside the arena at " + pos.len());
            assertTrue(Math.abs(pos.y) < SpaceBattle.ceiling, planet.name + " above the ceiling at " + pos.y);
        }
    }
}

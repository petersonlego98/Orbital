import arc.math.geom.*;
import arc.struct.*;
import orbital.content.*;
import orbital.game.space.*;
import orbital.graphics.g3d.*;
import orbital.type.*;
import org.junit.jupiter.api.*;

import java.nio.file.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The expanded battlefield must contain every celestial body of the game. */
class SpaceBattleUniverseTest{
    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
    }

    private static final Vec3 sunDir = new Vec3(0.5f, -0.02f, -0.86f).nor();

    @Test
    void everyCelestialBodyFitsInsideThePlayableArena(){
        Seq<Planet> planets = content.planets();
        ObjectMap<Planet, Vec3> layout = SpaceBattleRenderer.layoutCelestial(planets, sunDir);
        assertTrue(planets.size > 100, "expected all game bodies, got " + planets.size);
        assertEquals(planets.size, layout.size, "some planet was left out of the layout");
        for(Planet planet : planets){
            Vec3 pos = layout.get(planet);
            assertNotNull(pos, planet.name);
            assertTrue(pos.len() <= SpaceBattle.arenaRadius - 40f, planet.name + " outside the arena at " + pos.len());
            assertTrue(Math.abs(pos.y) < SpaceBattle.ceiling, planet.name + " above the ceiling at " + pos.y);
        }
    }

    @Test
    void bodiesOrbitLikeTheStarMapAndStayInsideTheArena(){
        Seq<Planet> planets = content.planets();
        float[] saved = new float[planets.size];
        ObjectMap<Planet, Vec3> before = SpaceBattleRenderer.layoutCelestial(planets, sunDir);
        try{
            for(int i = 0; i < planets.size; i++){
                saved[i] = planets.get(i).visualTimeOffset;
                planets.get(i).visualTimeOffset += 3600f;
            }
            ObjectMap<Planet, Vec3> after = SpaceBattleRenderer.layoutCelestial(planets, sunDir);
            int moved = 0;
            for(Planet planet : planets){
                Vec3 a = after.get(planet);
                assertTrue(a.len() <= SpaceBattle.arenaRadius - 40f, planet.name + " left the arena while orbiting: " + a.len());
                assertTrue(Math.abs(a.y) < SpaceBattle.ceiling, planet.name + " rose above the ceiling: " + a.y);
                if(before.get(planet).dst(a) > 0.01f) moved++;
            }
            assertTrue(moved > 50, "bodies barely orbited, moved: " + moved);
            assertTrue(before.get(Planets.qatia).dst(after.get(Planets.qatia)) > 0.01f, "Quatia stayed still");
        }finally{
            for(int i = 0; i < planets.size; i++) planets.get(i).visualTimeOffset = saved[i];
        }
    }

    @Test
    void mouseLookWorksOnX86AndLookStickHasNoRampDelay() throws Exception{
        String dialog = read("core/src/orbital/ui/dialogs/SpaceBattleDialog.java");
        assumeTrue(dialog != null, "sources not reachable from this working directory");
        assertTrue(dialog.contains("(Core.app.isDesktop() || desktopUI) && !mobile"), "x86 mouse camera is not wired");
        assertTrue(dialog.contains("planet.visualTimeOffset += orbitDelta * 10f"), "orbital clock does not match the star map");
        assertTrue(dialog.contains("/ len * response * stickYaw"), "look stick does not respond linearly");
        assertFalse(dialog.contains("yaw = x * force * stickYaw"), "quadratic ramp-up delay is back");
    }

    private static String read(String relative) throws Exception{
        for(java.nio.file.Path dir = java.nio.file.Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()){
            java.nio.file.Path candidate = dir.resolve(relative);
            if(Files.isRegularFile(candidate)) return Files.readString(candidate);
        }
        return null;
    }
}

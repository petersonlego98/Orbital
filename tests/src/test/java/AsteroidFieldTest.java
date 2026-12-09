import arc.struct.Seq;
import orbital.content.*;
import orbital.game.ExpeditionClock;
import orbital.maps.generators.PlanetGenerator;
import orbital.type.Sector;
import orbital.world.*;
import orbital.world.blocks.environment.Floor;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Contrato do campo de asteroide: todo asteroide tem minério e o céu é espaço profundo. */
class AsteroidFieldTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void everyEntryDrawsAFreshRandomField(){
        Sector gier = ExpeditionClock.sector();
        assertNotNull(gier);

        String first = fieldSignature(), second = fieldSignature();

        assertNotEquals(first, second, "each expedition entry must draw a new random layout of rocks and ores");
    }

    /** @return a signature of the ore blocks and where they sit in a freshly generated field. */
    private static String fieldSignature(){
        Sector gier = ExpeditionClock.sector();
        logic.reset();
        state.rules.sector = gier;
        PlanetGenerator generator = (PlanetGenerator)gier.planet.generator;
        world.loadGenerator(500, 500, tiles -> generator.generate(tiles, gier, new WorldParams()));

        StringBuilder signature = new StringBuilder();
        for(int y = 0; y < world.height(); y++){
            for(int x = 0; x < world.width(); x++){
                Block overlay = world.tile(x, y).overlay();
                if(overlay != null && overlay.itemDrop != null){
                    signature.append(x).append(',').append(y).append(',').append(overlay.name).append(';');
                }
            }
        }
        return signature.toString();
    }

    @Test
    void everyAsteroidCarriesOreAndTheSkyIsSpace(){
        Sector gier = ExpeditionClock.sector();
        assertNotNull(gier);

        logic.reset();
        state.rules.sector = gier;
        PlanetGenerator generator = (PlanetGenerator)gier.planet.generator;
        world.loadGenerator(500, 500, tiles -> generator.generate(tiles, gier, new WorldParams()));

        assertNull(state.rules.planetBackground, "no planet may be drawn behind the asteroid field");

        boolean[] seen = new boolean[world.width() * world.height()];
        int islands = 0, barren = 0, oreTiles = 0, barrenX = -1, barrenY = -1;
        Seq<Tile> stack = new Seq<>();

        for(int y = 0; y < world.height(); y++){
            for(int x = 0; x < world.width(); x++){
                int index = y * world.width() + x;
                if(seen[index] || !isRock(world.tile(x, y))) continue;

                islands++;
                boolean hasOre = false;
                stack.clear();
                stack.add(world.tile(x, y));
                seen[index] = true;

                while(stack.size > 0){
                    Tile tile = stack.pop();
                    if(tile.overlay() != null && tile.overlay().itemDrop != null){
                        hasOre = true;
                        oreTiles++;
                    }

                    int[][] around = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                    for(int[] offset : around){
                        Tile next = world.tile(tile.x + offset[0], tile.y + offset[1]);
                        if(next == null) continue;
                        int ni = next.y * world.width() + next.x;
                        if(seen[ni] || !isRock(next)) continue;
                        seen[ni] = true;
                        stack.add(next);
                    }
                }

                if(!hasOre){
                    if(barrenX < 0){
                        barrenX = x;
                        barrenY = y;
                    }
                    barren++;
                }
            }
        }

        assertTrue(islands > 0, "the field must contain asteroids");
        assertTrue(oreTiles > 0, "the asteroids must contain ore");
        assertEquals(0, barren, "every asteroid island must carry ore (first barren at " + barrenX + "," + barrenY + ")");
    }

    private static boolean isRock(Tile tile){
        if(tile == null) return false;
        Floor floor = tile.floor();
        return floor != null && floor != Blocks.space && floor != Blocks.empty && floor != Blocks.air;
    }
}

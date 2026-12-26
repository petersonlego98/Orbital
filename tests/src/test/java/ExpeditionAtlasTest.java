import java.util.*;
import orbital.content.*;
import orbital.game.*;
import orbital.type.*;
import orbital.world.*;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class ExpeditionAtlasTest{
    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test void uniqueDestinationsWithValidParentsAndSectors(){
        Set<String> names = new HashSet<>();
        Set<Planet> seen = new HashSet<>();
        seen.add(Planets.qatia);
        for(int level = 1; level <= 100; level++){
            Planet p = ExpeditionAtlas.at(level);
            assertNotNull(p);
            assertTrue(names.add(p.localizedName), p.name);
            assertSame(p, content.planet(p.name));
            assertTrue(seen.add(p));
            if(p instanceof ExpeditionWorld body){
                assertEquals(level, body.level);
                assertTrue(!body.moon || seen.contains(body.parent));
                assertEquals(body.landingCount, body.sectors.count(LunarContent::open));
                assertTrue(FreightNetwork.colonizable(body.getStartSector()));
            }
        }
    }

    @Test void everyStarHasAStationSectorWithCore(){
        var previous = state.rules;
        try{
            for(Planet body : content.planets()){
                assertTrue(body.sectors.size > 0, body.name);
                if(!orbital.maps.generators.StarGenerator.is(body)) continue;
                Sector s = body.getStartSector();
                state.rules = new Rules();
                state.rules.sector = s;
                int size = body.generator.getSectorSize(s);
                world.loadGenerator(size, size, tiles -> body.generator.generate(tiles, s, new WorldParams()));
                assertNotNull(world.tile(size / 2, size / 2).build, body.name);
                //a star is a station deck over a plasma sea: no ore islands, only the deck floor
                Set<Block> ores = new HashSet<>();
                boolean deck = false;
                for(Tile tile : world.tiles){
                    if(tile.overlay().itemDrop != null) ores.add(tile.overlay());
                    if(tile.floor() == Blocks.metalFloor || tile.floor() == Blocks.metalFloor2 || tile.floor() == Blocks.metalFloor3
                        || tile.floor() == Blocks.metalFloor4 || tile.floor() == Blocks.metalFloor5) deck = true;
                }
                assertTrue(ores.isEmpty(), "estrela nao tem ilhas de minerio: " + body.name);
                assertTrue(deck, "deck da estacao: " + body.name);
            }
        }finally{
            state.rules = previous;
        }
    }

    @Test void orbitalStylesAreDistinctWithinEachBiome(){
        Set<String> palettes = new HashSet<>(), patterns = new HashSet<>();
        for(int level = 4; level <= 100; level++){
            ExpeditionWorld body = (ExpeditionWorld)ExpeditionAtlas.at(level);
            if(body.moon){
                assertNull(body.style);
                continue;
            }
            WorldStyle style = body.style;
            assertNotNull(style, body.name);
            assertTrue(palettes.add(style.low.toString() + style.mid + style.high), body.name);
            assertTrue(patterns.add(body.biome + "/" + style.frequency + "/" + style.feature), body.name);
            assertEquals(body.rings, style.tilt != 0f, body.name);
        }
        assertEquals(41, palettes.size());
    }

    @Test void generatedSurfaceHasCoreAndOreForEveryBiome(){
        var previous = state.rules;
        Set<WorldBiome> tested = new HashSet<>();
        try{
            for(int level = 4; level <= 100; level++){
                ExpeditionWorld body = (ExpeditionWorld)ExpeditionAtlas.at(level);
                if(!tested.add(body.biome)) continue;
                Sector s = body.getStartSector();
                state.rules = new Rules();
                state.rules.sector = s;
                int size = body.generator.getSectorSize(s);
                world.loadGenerator(size, size, tiles -> body.generator.generate(tiles, s, new WorldParams()));
                assertNotNull(world.tile(size / 2, size / 2).build, body.name);
                int ores = 0;
                for(Tile tile : world.tiles) if(tile.overlay().itemDrop != null) ores++;
                assertTrue(ores > 0, body.name);
            }
            assertEquals(WorldBiome.values().length, tested.size());
        }finally{
            state.rules = previous;
        }
    }

    @Test void upgradesUnlockExactlyThroughTheCompletedLevel(){
        var previous = state.rules;
        var known = content.planets().select(Planet::unlocked);
        try{
            state.rules = new Rules();
            state.rules.sector = Planets.qatia.getStartSector();
            for(int i = 4; i <= 100; i++) ExpeditionAtlas.at(i).clearUnlock();
            world.loadGenerator(18, 18, tiles -> {
                tiles.fill();
                for(Tile t : tiles) t.setFloor(Blocks.stone.asFloor());
                tiles.get(8, 8).setBlock(Blocks.advancedLaunchPad, state.rules.defaultTeam);
            });
            var pad = world.tile(8, 8).build;
            for(int level : new int[]{4, 10, 50, 99, 100}){
                pad.setLevel(level);
                for(int i = 4; i <= 100; i++) assertEquals(i <= level, ExpeditionAtlas.at(i).visible(), "level " + i);
            }
        }finally{
            state.rules = previous;
            for(Planet p : content.planets()) if(!known.contains(p) && p.unlocked()) p.clearUnlock();
        }
    }
}

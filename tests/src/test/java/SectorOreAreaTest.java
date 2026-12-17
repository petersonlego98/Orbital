import arc.files.*;
import arc.struct.*;
import orbital.content.*;
import orbital.core.World;
import orbital.io.*;
import orbital.maps.generators.QuatiaSectorGenerator;
import orbital.type.*;
import orbital.world.*;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Generated sectors only carry ore inside the area the darkness leaves visible and buildable. */
class SectorOreAreaTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @AfterEach
    void cleanup(){
        logic.reset();
    }

    @Test
    void quatiaOreStaysInsideTheVisibleArea(){
        Seq<Sector> open = Planets.qatia.sectors.select(s -> s.preset == null && s.squadSeed < 0);
        assertFalse(open.isEmpty());
        check(open.first());
        check(open.get(open.size / 2));
        check(open.peek());

        Sector preset = Planets.qatia.sectors.find(s -> s.preset != null);
        assertNotNull(preset);
        check(preset);
    }

    @Test
    void squadOreStaysInsideTheVisibleArea(){
        Sector sector = Planets.qatia.sectors.find(s -> s.preset == null);
        assertNotNull(sector);
        sector.squadSeed = 12345L;
        try{
            check(sector);
        }finally{
            sector.squadSeed = -1;
        }
    }

    @Test
    void kriosOreStaysInsideTheVisibleAreaAndKeepsItsSpawns(){
        Sector open = Planets.krios0.sectors.find(s -> s.preset == null);
        assertNotNull(open);
        for(Sector sector : new Sector[]{open, SectorPresets.twilightLanding.sector}){
            check(sector);
            int spawns = 0;
            for(Tile tile : world.tiles) if(tile.overlay() == Blocks.spawn) spawns++;
            assertEquals(4, spawns, "the ore cut must never remove wave spawns (sector " + sector.id + ")");
        }
    }

    @Test
    void moonAndAtlasOreStaysInsideTheVisibleArea(){
        check(Planets.lumen.sectors.get(0));
        check(Planets.lumen.sectors.get(1));
        for(int level = 4; level <= 6; level++){
            if(ExpeditionAtlas.at(level) instanceof ExpeditionWorld body) check(body.getStartSector());
        }
    }

    @Test
    void loadingAnOldSaveStripsHiddenOreButFeedsDrills(){
        Sector sector = Planets.qatia.sectors.find(s -> s.preset == null && s.squadSeed < 0);
        assertNotNull(sector);
        int size = sector.getSize();

        //a map as generators wrote it before the cut: same seed, no area
        logic.reset();
        state.rules.sector = sector;
        world.loadGenerator(size, size, tiles -> new QuatiaSectorGenerator(sector.id).generate(tiles, new WorldParams()));

        Tile drilled = null;
        int hidden = 0;
        for(Tile tile : world.tiles){
            if(tile.overlay().itemDrop == null || !World.outsideSectorArea(sector, tile.x, tile.y, size, size)) continue;
            hidden++;
            if(drilled == null && tile.x > 2 && tile.y > 2 && tile.x < size - 3 && tile.y < size - 3) drilled = tile;
        }
        assertTrue(hidden > 0, "the old generator left ore in the dark");
        assertNotNull(drilled);
        Block ore = drilled.overlay();
        drilled.setBlock(Blocks.mechanicalDrill, state.rules.defaultTeam);

        Fi file = saveDirectory.child("sector-ore-area.msav");
        try{
            SaveIO.write(file);
            logic.reset();
            SaveIO.load(file, world.makeSectorContext(sector));

            assertSame(ore, world.tile(drilled.x, drilled.y).overlay(), "ore under a drill must stay");
            int left = 0;
            for(Tile tile : world.tiles){
                if(tile.overlay().itemDrop == null || !World.outsideSectorArea(sector, tile.x, tile.y, size, size)) continue;
                left++;
                assertTrue(Math.abs(tile.x - drilled.x) <= 2 && Math.abs(tile.y - drilled.y) <= 2,
                    "hidden ore away from buildings must be stripped on load (" + tile.x + "," + tile.y + ")");
            }
            assertTrue(left < hidden, "loading must strip the hidden ore");
        }finally{
            file.delete();
        }
    }

    /** Generates the sector as World.loadSector does and checks where its ore lies. */
    private static void check(Sector sector){
        logic.reset();
        state.rules.sector = sector;
        int size = sector.getSize();
        world.loadGenerator(size, size, tiles -> {
            if(sector.preset != null){
                sector.preset.generator.generate(tiles, new WorldParams());
            }else{
                sector.planet.generator.generate(tiles, sector, new WorldParams());
            }
        });

        String name = sector.planet.name + " sector " + sector.id;
        ObjectSet<Item> inside = new ObjectSet<>();
        for(Tile tile : world.tiles){
            if(tile.overlay().itemDrop == null) continue;
            assertFalse(World.outsideSectorArea(sector, tile.x, tile.y, size, size),
                name + " has " + tile.overlay().name + " outside the visible area at " + tile.x + "," + tile.y);
            inside.add(tile.overlay().itemDrop);
        }
        assertFalse(inside.isEmpty(), name + " must still have ore inside the visible area");

        //informative only: the distribution is not changed by the cut, so report instead of failing
        for(Item basic : new Item[]{Items.copper, Items.lead, Items.coal}){
            if(!inside.contains(basic)) System.out.println("[SectorOreAreaTest] " + name + " has no visible " + basic.name);
        }
    }
}

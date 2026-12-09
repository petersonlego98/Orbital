import orbital.content.*;
import orbital.game.ExpeditionClock;
import orbital.type.ItemSeq;
import orbital.maps.generators.PlanetGenerator;
import orbital.maps.generators.QuatiaSectorGenerator;
import orbital.type.Sector;
import orbital.world.*;
import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.Files;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Contrato dos fundos: todo chão sólido de Quatia é verde e o vazio da expedição é estrelas. */
class GreenWorldTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void quatiaGroundIsAllGreen(){
        Sector sector = Planets.qatia.sectors.first();
        logic.reset();
        state.rules.sector = sector;
        int size = QuatiaSectorGenerator.size;
        world.loadGenerator(size, size, tiles -> new QuatiaSectorGenerator(sector).generate(tiles, new WorldParams()));

        int grass = 0;
        for(Tile tile : world.tiles){
            if(tile.floor().isLiquid) continue;
            assertSame(Blocks.grass.asFloor(), tile.floor(),
                "every solid Quatia floor must be green (found " + tile.floor().name + " at " + tile.x + "," + tile.y + ")");
            grass++;
        }
        assertTrue(grass > 0, "Quatia must have green ground");
    }

    @Test
    void expeditionBackgroundIsStars(){
        generateGier();

        assertEquals("sprites/space.png", state.rules.backgroundTexture,
            "the expedition background must be the starfield texture");

        int voidTiles = 0;
        for(Tile tile : world.tiles){
            if(tile.floor() == Blocks.empty) voidTiles++;
        }
        assertTrue(voidTiles > 0, "the expedition void must have no floor under the asteroids");
    }

    @Test
    void contourWallsRingTheAsteroids(){
        generateGier();

        int walls = 0;
        for(Tile tile : world.tiles){
            if(tile.block() != Blocks.air && tile.block().solid && tile.floor() != Blocks.empty) walls++;
        }
        assertTrue(walls > 50, "asteroid contours must carry stone walls (found " + walls + ")");
    }

    @Test
    void expeditionOpensZoomedOutToTheWholeSector() throws Exception{
        File clock = source("core/src/orbital/game/ExpeditionClock.java");
        assumeTrue(clock != null, "sources not reachable from this working directory");
        String text = Files.readString(clock.toPath());

        assertTrue(text.contains("renderer.setScale(renderer.minScale())"),
            "entering the expedition must open at whole-sector zoom");
    }

    @Test
    void expeditionCargoPackagesIntoTypedArtifacts(){
        arc.struct.ObjectIntMap<String> packaged = new arc.struct.ObjectIntMap<>();
        ItemSeq collected = new ItemSeq();
        collected.add(Items.copper, 130);
        collected.add(Items.lead, 24);
        collected.add(Items.titanium, 50);

        ItemSeq raw = ExpeditionClock.packageOres(collected, packaged);

        //cost per artifact level is 15/25/40/65/100/160 ore, spent highest level first:
        //130 copper -> one T5 (100) + one T2 (25), 5 left raw; 50 titanium -> one T3 (40), 10 raw
        assertEquals(1, packaged.get("cargueiro:5", 0), "130 copper afford one level-5 logistics artifact");
        assertEquals(1, packaged.get("cargueiro:2", 0), "the remaining 30 copper afford one level-2 artifact");
        assertEquals(1, packaged.get("cargueiro:1", 0), "24 lead afford one level-1 artifact");
        assertEquals(1, packaged.get("combate:3", 0), "50 titanium afford one level-3 combat artifact");
        assertEquals(5, raw.get(Items.copper), "the unpackaged remainder stays raw");
        assertEquals(9, raw.get(Items.lead), "24 lead minus the 15-unit level-1 artifact stays raw");
        assertEquals(10, raw.get(Items.titanium), "50 titanium minus the 40-unit level-3 artifact stays raw");

        assertEquals("arma", ExpeditionClock.artifactTypeOf(Items.thorium));
        assertEquals("arma", ExpeditionClock.artifactTypeOf(Items.graphite));
        assertEquals("mineracao", ExpeditionClock.artifactTypeOf(Items.silicon));
        assertEquals("escudo", ExpeditionClock.artifactTypeOf(Items.beryllium));
        assertNull(ExpeditionClock.artifactTypeOf(Items.coal), "coal feeds no module category and must stay raw");
        assertNull(ExpeditionClock.artifactTypeOf(Items.petronioRed), "petronio refines into category ores instead of packaging");

        ItemSeq cargo = new ItemSeq();
        cargo.add(Items.petronioRed, 10);
        cargo.add(Items.petronioGreen, 5);
        cargo.add(Items.petronioYellow, 3);
        ItemSeq refined = ExpeditionClock.refinePetronio(cargo);
        assertEquals(20, refined.get(Items.copper), "red refines into weapon copper");
        assertEquals(21, refined.get(Items.silicon), "all three variants yield silicon");
        assertEquals(10, refined.get(Items.graphite), "red refines into weapon graphite");
        assertEquals(5, refined.get(Items.lead), "green refines into support lead");
        assertEquals(5, refined.get(Items.titanium), "green refines into support titanium");
        assertEquals(3, refined.get(Items.tungsten), "yellow refines into drill tungsten");
        assertEquals(3, refined.get(Items.thorium), "yellow refines into drill thorium");
    }

    @Test
    void artifactRewardRaisesModuleLevelsInstantly(){
        String key = "test-artifact-grant";
        assertEquals(1, orbital.game.ModuleLevels.level(key));
        assertTrue(orbital.game.ModuleLevels.grantLevel(key));
        assertEquals(2, orbital.game.ModuleLevels.level(key));

        for(int i = 0; i < 20; i++) orbital.game.ModuleLevels.grantLevel(key);
        assertEquals(orbital.game.ModuleLevels.maxLevel, orbital.game.ModuleLevels.level(key));
        assertFalse(orbital.game.ModuleLevels.grantLevel(key), "maxed modules must not level past the cap");
    }

    @Test
    void petronioBorderBlinksLikeDroppedModules() throws Exception{
        File renderer = source("core/src/orbital/graphics/PetronioRenderer.java");
        assumeTrue(renderer != null, "sources not reachable from this working directory");
        String text = Files.readString(renderer.toPath());
        assertTrue(text.contains("pulseSpeed = 0.03f"), "the border must breathe slowly, not flicker at the drops' rate");
        assertTrue(text.contains("tile.build != null"), "borders must never draw over buildings such as the expedition core");
        assertTrue(text.contains("LootRenderer.markerLayer"), "the border must draw on the dropped-module layer");
        assertTrue(text.contains("Blending.additive"), "the border must blend additively like the drops");
        assertTrue(text.contains("nearest"), "the proximity label must be drawn once, on the nearest deposit tile");
        assertFalse(text.contains("tile.pos()"), "the whole disc must pulse in one phase, not per-tile phases");
        assertFalse(text.contains("Fill.rect"), "no fill halo: the border alone marks the deposit, small");

        File block = source("core/src/orbital/world/blocks/environment/PetronioOreBlock.java");
        assumeTrue(block != null, "sources not reachable from this working directory");
        String blockText = Files.readString(block.toPath());
        assertFalse(blockText.contains("Lines.rect"), "the border must not live in the cached floor drawing");
        assertTrue(blockText.contains("Events.run(Trigger.draw, PetronioRenderer::draw)"),
            "the per-frame renderer must be registered on the draw trigger");
    }

    private static void generateGier(){
        Sector gier = ExpeditionClock.sector();
        assertNotNull(gier);

        logic.reset();
        state.rules.sector = gier;
        PlanetGenerator generator = (PlanetGenerator)gier.planet.generator;
        world.loadGenerator(500, 500, tiles -> generator.generate(tiles, gier, new WorldParams()));
    }

    /** @return a project source file, walking upward from the test working directory. */
    private static File source(String relative){
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return file;
        }
        return null;
    }
}

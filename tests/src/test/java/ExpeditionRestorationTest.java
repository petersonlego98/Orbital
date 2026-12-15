import orbital.content.*;
import orbital.game.ExpeditionClock;
import orbital.maps.planet.AsteroidGenerator;
import orbital.type.Planet;
import orbital.type.Sector;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Contrato do campo de asteroide Gier restaurado como destino da expedição. */
class ExpeditionRestorationTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void gierIsAnAccessibleAsteroidField(){
        assertNotNull(Planets.gier, "the asteroid field must be registered in the star map");
        assertTrue(Planets.gier.accessible);
        assertTrue(Planets.gier.visible);
        assertFalse(Planets.gier.alwaysUnlocked);
        assertEquals(1, Planets.gier.sectors.size, "the expedition has one generated sector");
        assertTrue(Planets.gier.generator instanceof AsteroidGenerator, "the sector uses the original asteroid generator");

        //the old planet Erekir is gone, so the field orbits the sun
        assertSame(Planets.sun, Planets.gier.solarSystem);
    }

    @Test
    void theExpeditionIsNeverSaved() throws Exception{
        java.io.File saves = source("core/src/orbital/game/Saves.java");
        assumeTrue(saves != null, "sources not reachable from this working directory");

        assertTrue(read(saves).contains("if(ExpeditionClock.isExpedition(sector)) return;"),
            "the expedition sector must never get a save slot");

        java.io.File clock = source("core/src/orbital/game/ExpeditionClock.java");
        assumeTrue(clock != null, "sources not reachable from this working directory");
        assertFalse(read(clock).contains("saveCurrentSector"),
            "the expedition clock may not write a sector save anymore");
    }

    @Test
    void expeditionPointsAtGier(){
        Sector expedition = ExpeditionClock.sector();
        assertNotNull(expedition);
        assertSame(Planets.gier.sectors.first(), expedition);

        assertTrue(ExpeditionClock.isExpedition(expedition));
        assertFalse(ExpeditionClock.isExpedition(Planets.qatia.sectors.first()), "Quatia stays directly playable");
        assertFalse(ExpeditionClock.isExpedition(null));
    }

    @Test
    void theAsteroidGeneratorKeepsItsOriginalTuning() throws Exception{
        AsteroidGenerator generator = (AsteroidGenerator)Planets.gier.generator;
        assertEquals(25, generator.min);
        assertEquals(35, generator.max);
        assertEquals(0.6f, generator.carbonChance, 0.0001f);
        assertEquals(0f, generator.iceChance, 0.0001f);
        assertEquals(0.1f, generator.berylChance, 0.0001f);
        assertEquals(500, generator.getSectorSize(Planets.gier.sectors.first()));
    }

    @Test
    void withdrawalReturnsToGierAndEntryNeedsTheClock() throws Exception{
        java.io.File source = new java.io.File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && source != null && !new java.io.File(source, "core/src/orbital/game/ExpeditionClock.java").isFile(); i++){
            source = source.getParentFile();
        }
        assumeTrue(source != null, "sources not reachable from this working directory");
        String clock = java.nio.file.Files.readString(new java.io.File(source, "core/src/orbital/game/ExpeditionClock.java").toPath());

        assertTrue(clock.contains("Retirada forçada de Gier"), "the withdrawal notice names the asteroid field");
        assertTrue(clock.contains("ui.planet.viewPlanet(Planets.gier, false)"), "the star map returns to Gier");
        assertFalse(clock.contains("isExpedition(@Nullable Sector sector){\n        //The asteroid expedition"),
            "the disabled expedition guard must be gone");
    }

    @Test
    void mobileMenuCanStartTheExpedition() throws Exception{
        java.io.File menu = source("core/src/orbital/ui/fragments/MenuFragment.java");
        assumeTrue(menu != null, "sources not reachable from this working directory");
        String text = read(menu);

        assertTrue(text.contains("new MobileButton(Icon.terrain, \"Expedição\", () -> checkPlay(ui.expedition::show))"),
            "Android needs its own button to start the expedition clock");
        assertTrue(text.contains("grid.add(expedition).center();"), "the button must occupy the free centre cell");
    }

    @Test
    void compactHudShowsTheExpeditionClock() throws Exception{
        java.io.File hud = source("core/src/orbital/ui/fragments/HudFragment.java");
        assumeTrue(hud != null, "sources not reachable from this working directory");
        String text = read(hud);

        assertTrue(text.contains("addExpeditionTable(t.table().left().get());"),
            "the Android compact HUD needs the deadline and the collection button");
        assertTrue(text.contains("table.visible(ExpeditionClock::inExpedition);"),
            "the panel must only appear inside Gier");
    }

    private static java.io.File source(String relative){
        java.io.File dir = new java.io.File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            java.io.File file = new java.io.File(dir, relative);
            if(file.isFile()) return file;
        }
        return null;
    }

    private static String read(java.io.File file) throws Exception{
        return java.nio.file.Files.readString(file.toPath());
    }
}

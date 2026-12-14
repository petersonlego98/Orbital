import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Quatia's map shows sector numbers only; names and drawings stay out of the globe. */
public class QuatiaSectorLabelsTest{

    @Test
    void quatiaGlobeDrawsNumbersInsteadOfIcons() throws Exception{
        String source = source("core/src/orbital/ui/dialogs/PlanetDialog.java");
        assumeTrue(source != null, "planet dialog source not reachable from this working directory");

        assertTrue(source.contains("boolean numbered = planet == Planets.qatia;"),
            "the Quatia check must gate the globe labels");
        assertTrue(source.contains("private void drawSectorNumber(Sector sec)"),
            "the number label must live in one helper");
        assertTrue(source.contains("hovered != null && state.planet.hasGrid() && state.planet != Planets.qatia"),
            "Quatia must keep the sector number visible without a second number on hover");
        assertTrue(source.contains("sector.planet == Planets.qatia ? \"#\" + sector.id : sector.name()"),
            "sector panels must use the number on Quatia");
        assertTrue(source.contains("sec.planet == Planets.qatia ? \"#\" + sec.id :"),
            "the sector list must use the number on Quatia");

        //only the player's own sector stays visible
        assertTrue(source.contains("if(SquadSectorRegistry.quatiaOpen(sec)){"),
            "the globe must draw only open sectors");
        assertTrue(source.contains("s.hasBase() && SquadSectorRegistry.quatiaOpen(s)"),
            "the base list must show only open sectors");
        assertTrue(source.contains("hovered.planet == Planets.qatia && !SquadSectorRegistry.quatiaOpen(hovered)"),
            "locked sectors must not be hoverable");
        assertTrue(source.contains("planet.sectors.find(SquadSectorRegistry::quatiaOpen)"),
            "entering Quatia must focus an open sector when one is available");
        assertTrue(source.contains("private void addResourceIcons(Table table, Seq<UnlockableContent> resp)"),
            "sector resources must wrap instead of running off the screen");
        assertTrue(source.contains(".tooltip(\"@sector.changeicon\").visible(() -> sector.planet != Planets.qatia)"),
            "Quatia's sector panel must hide its content drawings");
        assertTrue(source.contains("sector.info.resources.any() && sector.planet != Planets.qatia"),
            "Quatia's sector panel must hide the resource icon row");
    }

    @Test
    void launchDialogUsesTheSectorNumberOnQuatia() throws Exception{
        String source = source("core/src/orbital/ui/dialogs/LaunchLoadoutDialog.java");
        assumeTrue(source != null, "launch dialog source not reachable from this working directory");

        assertTrue(source.contains("sector.planet == Planets.qatia ? \"#\" + sector.id : sector.name()"),
            "the launch panel must use the number on Quatia");
    }

    private static String source(String relative){
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()){
                try{
                    return Files.readString(file.toPath());
                }catch(java.io.IOException e){
                    return null;
                }
            }
        }
        return null;
    }
}

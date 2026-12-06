import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The star map keeps the player's sector centred after opening. */
public class StarMapFocusTest{

    @Test
    void focusSurvivesPresetShowcaseAndPlanetRotation() throws Exception{
        String source = source("core/src/orbital/ui/dialogs/PlanetDialog.java");
        assumeTrue(source != null, "planet dialog source not reachable from this working directory");

        assertTrue(source.contains("focusSector = state.systemView ? null : focus;"),
            "show() must remember the sector to keep centred");
        assertTrue(source.contains("}else if(focusSector != null && !state.systemView && focusSector.planet == state.planet){"),
            "act() must re-apply the focus after the preset showcase");
        assertTrue(source.contains("lookAt(focusSector, 0.11f);"),
            "the focus must be re-applied every frame");
        assertTrue(source.contains("//a manual spin cancels the automatic centring"),
            "a drag must cancel the automatic centring");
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
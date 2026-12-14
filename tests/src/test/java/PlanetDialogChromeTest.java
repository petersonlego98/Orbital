import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Star map chrome: no difficulty button and no abandon button in sector statistics. */
public class PlanetDialogChromeTest{

    @Test
    void starMapHidesDifficultyButton() throws Exception{
        String source = source("core/src/orbital/ui/dialogs/PlanetDialog.java");
        assumeTrue(source != null, "planet dialog source not reachable from this working directory");

        assertFalse(source.contains("\"@campaign.difficulty\""),
            "the star map must not add a difficulty button or reserve space for one");
    }

    @Test
    void statsDialogHidesAbandonButton() throws Exception{
        String source = source("core/src/orbital/ui/dialogs/PlanetDialog.java");
        assumeTrue(source != null, "planet dialog source not reachable from this working directory");

        assertFalse(source.contains("@sector.abandon\""),
            "statistics must not offer the abandon action");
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

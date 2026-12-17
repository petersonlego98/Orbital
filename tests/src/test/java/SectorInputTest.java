import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Sectors opened from the star map keep a free camera and a fixed possession state. */
public class SectorInputTest{

    @Test
    void touchInputDoesNotDriveTheUnitFromTheCameraOrFollowIt() throws Exception{
        String source = source("core/src/orbital/input/MobileInput.java");
        assumeTrue(source != null, "input source not reachable from this working directory");

        assertTrue(source.contains("}else if(state.rules.sector != null){"),
            "dragging the camera must not move the unit in a sector");
        //the camera only follows while the stick steers, and never against a hand-moved camera
        assertFalse(source.contains("}else if(state.rules.sector == null){"),
            "a stick-steered ship must not fly out of view in a sector");
        assertTrue(source.contains("if(!releaseHeldCamera(unit)) return;"),
            "a camera dragged by hand must not be pulled back by the follow");
        assertFalse(source.contains("Call.unitControl("),
            "tapping must not possess units: double-tap possession is disabled");
    }

    @Test
    void desktopInputKeepsTheCameraFreeInSectors() throws Exception{
        String source = source("core/src/orbital/input/DesktopInput.java");
        assumeTrue(source != null, "input source not reachable from this working directory");

        assertTrue(source.contains("!panning && state.rules.sector == null"),
            "the desktop camera must not chase the unit in a sector");
        assertTrue(source.contains("!BattleRoyaleMode.active() && state.rules.sector == null"),
            "possession must be disabled in a sector");
        assertTrue(source.contains("settings.getBool(\"detach-camera\") && state.rules.sector == null"),
            "detached camera must not drive the unit in a sector");
    }

    @Test
    void sectorUnitTapOpensTheCompactModuleBar() throws Exception{
        String control = source("core/src/orbital/input/TestFeaturesMoveControl.java");
        String hud = source("core/src/orbital/ui/fragments/HudFragment.java");
        assumeTrue(control != null && hud != null, "sources not reachable from this working directory");

        assertTrue(control.contains("TestNewFeaturesMode.active() || state.rules.sector != null"),
            "unit selection must work in a sector, not only in Novidades");
        assertTrue(hud.contains("TestNewFeaturesMode.active() || state.rules.sector != null) && shown()"),
            "the compact module bar must open in a sector");
    }

    @Test
    void sectorMenuCentresTheThirdButtonOnPortraitPhones() throws Exception{
        String source = source("core/src/orbital/ui/dialogs/PlanetDialog.java");
        assumeTrue(source != null, "planet dialog source not reachable from this working directory");

        assertTrue(source.contains("bottomRow.add(new Table(t -> addTech(t))).colspan(2).center();"),
            "the tech-tree button must be centred under the two sector buttons");
        //with the system button hidden (already in system view) the invisible cell used to keep
        //its space, leaving Back alone on the left and the tech button flush on the bottom edge
        assertTrue(source.contains("}else if(mode == look){") && source.contains("addTech(bottomRow);"),
            "back and the tech-tree button must share one row while the system button is hidden");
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

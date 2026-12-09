import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Contracts for the compact HUD buttons used by the Novidades mode on Android. */
public class CompactHudButtonsTest{

    @Test
    void compactButtonsLookLikeButtonsAndHaveStableNames() throws Exception{
        File src = source("core/src/orbital/ui/fragments/HudFragment.java");
        assumeTrue(src != null, "HUD source not reachable from this working directory");
        String text = java.nio.file.Files.readString(src.toPath());

        //a visible background instead of bare icons on the transparent HUD
        assertTrue(text.contains("Styles.cleari, 56f"), "corner buttons need a button background");
        assertTrue(text.contains("public static boolean classicHudActive()"),
            "classic widgets need a runtime visibility predicate");
        assertTrue(text.contains("return !compactHudActive();"),
            "classic HUD must hide whenever the compact HUD owns the screen");
        assertTrue(text.contains("classicLayer.visible(() -> classicHudActive() && shown())"),
            "classic widgets must live in a layer gated at runtime");
        assertFalse(text.contains("if(!android){"),
            "skipping the classic layer on Android would break the Battle Royale HUD");

        for(String name : new String[]{"compact-build", "compact-research", "compact-menu", "compact-ok",
            "testfeatures-move-compact", "turret-add", "turret-menu"}){
            assertTrue(text.contains(".name(\"" + name + "\")"), "missing stable name " + name);
        }

        assertTrue(text.contains("\"MOVER\"") && text.contains("\"MINA\""),
            "the unit panel buttons must carry their short names under the icons");
        assertTrue(text.contains("buildDialog != null && buildDialog.isShown()"),
            "the build button must highlight while the catalogue is open");
        assertTrue(text.contains("ui.research != null && ui.research.isShown()"),
            "the research button must highlight while its dialog is open");
        assertTrue(text.contains("control.input.deselectAndBuild()"),
            "the placement bar's third button must deselect and build instead of pausing");
        assertFalse(text.contains("togglePlacementPause"),
            "the compact placement bar must no longer offer the pause toggle");
    }

    /** The tablet is x86/desktop-only; ARM orders mining from its compact module bar. */
    @Test
    void commandTabletIsNotShownOnArm() throws Exception{
        File hud = source("core/src/orbital/ui/fragments/HudFragment.java");
        File tablet = source("core/src/orbital/ui/fragments/UnitCommandTablet.java");
        assumeTrue(hud != null && tablet != null, "sources not reachable from this working directory");
        String hudText = Files.readString(hud.toPath());
        String tabletText = Files.readString(tablet.toPath());

        assertTrue(hudText.contains("unitCommandTablet.visible(() -> !mobile)"),
            "the command tablet must be hidden on ARM/mobile");
        assertTrue(hudText.contains("testfeatures-mine-compact"),
            "the ARM module bar needs its own mine button");
        assertTrue(hudText.contains("new MiningOrderDialog(unit, item -> mineCompact(unit, item)).show()"),
            "the ARM bar must use the all-or-one-ore chooser");
        assertTrue(tabletText.contains("desiredSide()"), "the tablet now sizes itself by boxes");
        assertTrue(tabletText.contains("present.size + 1"), "the board grows with the unit groups");
    }

    /** The move crosshair is reserved for the fixed-camera mode, not the Novidades route. */
    @Test
    void moveCrosshairIsNotDrawnForTheRoutePicker() throws Exception{
        File hud = source("core/src/orbital/ui/fragments/HudFragment.java");
        assumeTrue(hud != null, "HUD source not reachable from this working directory");
        String text = Files.readString(hud.toPath());

        assertTrue(text.contains("if(!orbital.input.FixedCameraControl.awaitingDestination()) return;"),
            "the crosshair must still serve the fixed-camera mode");
        assertFalse(text.contains("&& !orbital.input.TestFeaturesMoveControl.awaitingDestination()) return;"),
            "the route picker must not draw the crosshair");
    }

    /** The upgrade notice must clear the compact HUD's top-corner widgets on a phone. */
    @Test
    void upgradeNoticeClearsCompactTopRow() throws Exception{
        File hud = source("core/src/orbital/ui/fragments/HudFragment.java");
        assumeTrue(hud != null, "HUD source not reachable from this working directory");
        String text = Files.readString(hud.toPath());

        assertTrue(text.contains("t.add(upgradeNotice).padTop(compactHudActive() ? 210f : 44f)"),
            "the mobile upgrade notice must be drawn below the status and core readouts");
        assertTrue(text.contains("}).padTop(compactHudActive() ? 270f : 44f);"),
            "the destination hint must clear both the corner widgets and the upgrade notice");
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

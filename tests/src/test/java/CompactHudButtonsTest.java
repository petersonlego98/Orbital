import org.junit.jupiter.api.*;

import java.io.File;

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

        for(String name : new String[]{"compact-build", "compact-research", "compact-menu",
            "testfeatures-move-compact", "turret-add", "turret-menu"}){
            assertTrue(text.contains(".name(\"" + name + "\")"), "missing stable name " + name);
        }

        assertTrue(text.contains(".size(48f).padLeft(8f)"), "the Move button should match the other actions");
        assertTrue(text.contains("buildDialog != null && buildDialog.isShown()"),
            "the build button must highlight while the catalogue is open");
        assertTrue(text.contains("ui.research != null && ui.research.isShown()"),
            "the research button must highlight while its dialog is open");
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

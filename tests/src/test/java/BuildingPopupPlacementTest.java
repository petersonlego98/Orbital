import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Contrato do popup de construção: ancorado à direita, entre o botão construir e o HUD das
 * unidades, com o corpo rolando quando não cabe na altura disponível.
 */
public class BuildingPopupPlacementTest{

    private static String read(String relative) throws Exception{
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return Files.readString(file.toPath());
        }
        assumeTrue(false, "source not reachable from this working directory");
        return "";
    }

    @Test
    void popupAnchorsRightBetweenBuildButtonAndUnitHud() throws Exception{
        String text = read("core/src/orbital/ui/fragments/BlockConfigFragment.java");

        assertTrue(text.contains("sw - table.getWidth() - margin"),
            "the popup must be right-aligned instead of left-aligned at x = margin");
        assertFalse(text.contains("float x = margin;"), "the old left anchor must be gone");

        for(String name : new String[]{"compact-build", "classic-build", "command-tablet", "unit-command-panel"}){
            assertTrue(text.contains("\"" + name + "\""), "missing anchor for both layouts: " + name);
        }
        assertTrue(text.contains("pos.y - Core.scene.marginBottom + gap"),
            "the bottom edge must stop at the top of the unit HUD");
        assertTrue(text.contains("pos.y - Core.scene.marginBottom - gap"),
            "the top edge must stop at the bottom of the build button");
    }

    @Test
    void tallPopupScrollsInsideTheBand() throws Exception{
        String text = read("core/src/orbital/ui/fragments/BlockConfigFragment.java");

        assertTrue(text.contains("new ScrollPane(body, paneStyle)"), "the body must scroll instead of overflowing");
        assertTrue(text.contains(".maxHeight(lastBodyMaxUi)"), "the body height must be capped to the available band");
        assertTrue(text.contains("bodyCell.maxHeight(maxUi)"), "the cap must follow HUD changes while the popup is open");
        assertTrue(text.contains("setScrollingDisabled(true, false)"), "only vertical scrolling is allowed");
    }
}

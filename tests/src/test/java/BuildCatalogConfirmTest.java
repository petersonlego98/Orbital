import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Catálogo de construção: tocar num card só seleciona a construção; armar a ferramenta de
 * construção e fechar o menu é papel do botão "Construir" da barra de prévia.
 */
public class BuildCatalogConfirmTest{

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
    void tappingACardSelectsItInsteadOfArmingTheBlock() throws Exception{
        String catalog = read("core/src/orbital/ui/dialogs/BuildCatalogDialog.java");

        int click = catalog.indexOf("entry.addListener(new ClickListener(){");
        int end = catalog.indexOf("float u = DesktopLayout.scale();", click);
        assertTrue(click >= 0 && end > click, "the card click listener must still exist");
        String body = catalog.substring(click, end);

        assertFalse(body.contains("control.input.block ="),
            "tapping a card must not arm the build tool directly");
        assertFalse(body.contains("hide();"),
            "tapping a card must not close the catalogue");
        assertTrue(body.contains("selected = selected == block ? null : block;"),
            "tapping a card selects it (and tapping it again clears the selection)");
        assertTrue(body.contains("rebuild();"), "the selection must repaint the grid and the preview bar");
        assertTrue(catalog.contains("border(selected == block ? Pal.accent : Pal.gray)"),
            "the selected card must be framed in the accent colour");
    }

    @Test
    void previewBarCarriesTheConstruirButton() throws Exception{
        String catalog = read("core/src/orbital/ui/dialogs/BuildCatalogDialog.java");

        assertTrue(catalog.contains("private void rebuildPreview()"), "the preview bar must be built from the selection");
        assertTrue(catalog.contains("Core.bundle.get(\"tablet.order.build\")"), "the button reads Construir/Build");
        assertTrue(catalog.contains("this::buildSelected"), "the button must arm the selected block");
        assertTrue(catalog.contains("ConstructionCost.summary(block)"), "the preview bar shows the construction cost");
        assertTrue(catalog.contains("rebuildPreview();"), "every rebuild refreshes the preview bar");

        int build = catalog.indexOf("private void buildSelected()");
        assertTrue(build >= 0, "buildSelected must exist");
        String body = catalog.substring(build, Math.min(catalog.length(), build + 500));
        assertTrue(body.contains("control.input.block = block;"), "Construir arms the selected block");
        assertTrue(body.contains("ConstructionCost.warnAttempt(block)"), "missing resources are reported right away");
        assertTrue(body.contains("hide();"), "Construir closes the catalogue so the map stays clear");
        assertTrue(catalog.contains("selected = control.input.block;"),
            "reopening the catalogue keeps the already armed block selected");
    }
}

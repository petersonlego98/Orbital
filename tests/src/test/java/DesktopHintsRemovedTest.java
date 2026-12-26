import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * O painel de dicas de construção do desktop (caixa preta no centro de baixo, com
 * "[tecla] para habilitar/pausar/cancelar a construção") ficava por cima dos botões
 * Amigos e Chat. Ele foi removido junto com essas dicas.
 */
public class DesktopHintsRemovedTest{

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
    void desktopNoLongerShowsTheBuildingHintsPanel() throws Exception{
        String desktop = read("core/src/orbital/input/DesktopInput.java");

        assertFalse(desktop.contains("boolean showHint()"), "the hint state must be gone");
        assertFalse(desktop.contains("\"enablebuilding\""), "the enable-build hint must be gone");
        assertFalse(desktop.contains("\"pausebuilding\""), "the pause-build hint must be gone");
        assertFalse(desktop.contains("\"resumebuilding\""), "the resume-build hint must be gone");
        assertFalse(desktop.contains("\"cancelbuilding\""), "the cancel-build hint must be gone");
        assertFalse(desktop.contains("//building hints"), "the bottom-center hints box must be gone");
    }

    @Test
    void pauseAndCancelBindingsStillWorkWithoutThePanel() throws Exception{
        String desktop = read("core/src/orbital/input/DesktopInput.java");

        assertTrue(desktop.contains("Core.input.keyTap(Binding.pauseBuilding)"),
            "the pause/resume construction key must keep working");
        assertTrue(desktop.contains("Core.input.keyTap(Binding.clearBuilding)"),
            "the clear construction key must keep working");
    }
}

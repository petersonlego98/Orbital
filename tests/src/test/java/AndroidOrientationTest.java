import org.junit.jupiter.api.*;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Verifies that Android orientation follows the game mode, never the device layout. */
class AndroidOrientationTest{

    @Test
    void orientationIgnoresDesktopUiDetection() throws Exception{
        File source = source("android/src/orbital/android/AndroidLauncher.java");
        assumeTrue(source != null, "Android launcher source not reachable from this working directory");
        String text = java.nio.file.Files.readString(source.toPath());

        assertTrue(text.contains("return orientation(false)"), "normal play starts in portrait");
        assertTrue(text.contains("setRequestedOrientation(orientation(landscape))"), "the game mode decides directly");
        assertTrue(text.contains("setRequestedOrientation(orientation(BattleRoyaleMode.active()))"),
            "leaving a forced orientation restores the game-mode one");
        assertFalse(text.contains("orientation(Vars.desktopUI)"), "device layout must not choose the orientation");
        assertFalse(text.contains("|| Vars.desktopUI"), "no device-type fallback may leak into orientation");
    }

    private static File source(String relative){
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return file;
        }
        return null;
    }
}

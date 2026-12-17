import org.junit.jupiter.api.*;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Verifies that Android orientation follows the interface layout (and 8x8), resolved in core. */
class AndroidOrientationTest{

    @Test
    void orientationFollowsTheLayoutPreference() throws Exception{
        File source = source("android/src/orbital/android/AndroidLauncher.java");
        assumeTrue(source != null, "Android launcher source not reachable from this working directory");
        String text = java.nio.file.Files.readString(source.toPath());

        assertTrue(text.contains("return orientation(UiLayoutPreference.isLandscape())"),
            "startup orientation comes from the layout (auto follows the ABI detected above)");
        assertTrue(text.contains("setRequestedOrientation(orientation(landscape))"),
            "the effective orientation computed in core is applied directly");
        assertTrue(text.contains("orientation(BattleRoyaleMode.active() || UiLayoutPreference.isLandscape())"),
            "leaving a forced orientation restores the layout one, with 8x8 still landscape");
        assertFalse(text.contains("return orientation(false)"), "orientation is no longer portrait by fiat");
    }

    @Test
    void navigationBarIsHiddenAgainAfterRotating() throws Exception{
        File source = source("android/src/orbital/android/AndroidLauncher.java");
        assumeTrue(source != null, "Android launcher source not reachable from this working directory");
        String text = java.nio.file.Files.readString(source.toPath());
        int at = text.indexOf("public void onConfigurationChanged(");
        assertTrue(at > 0 && text.indexOf("hideSystemBars();", at) > at,
            "the bar covered the bottom of the game after switching layout");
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

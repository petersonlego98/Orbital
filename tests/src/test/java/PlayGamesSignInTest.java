import org.junit.jupiter.api.*;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Contracts for the interactive Play Games sign-in and the EOS auth-code handoff. */
public class PlayGamesSignInTest{

    @Test
    void trophiesAndRankingTriggerAnInteractiveSignIn() throws Exception{
        String service = source("android/src/orbital/android/PlayGamesService.java");
        assumeTrue(service != null, "PlayGamesService not reachable from this working directory");

        assertTrue(service.contains("public void signIn()"),
            "Play Games needs an explicit sign-in entry point");
        assertTrue(service.contains(".signIn()"),
            "isAuthenticated() alone never opens the consent prompt");
        assertTrue(service.contains("pendingAfterSignIn = this::showAchievements"),
            "Trophies must retry after sign-in instead of logging a dead end");
        assertTrue(service.contains("pendingAfterSignIn = this::showLeaderboards"),
            "Ranking must retry after sign-in instead of logging a dead end");
        assertFalse(service.contains("Cannot show achievements — not authenticated"),
            "the old unauthenticated dead end must be gone");
        assertTrue(service.contains("requestAuthCode(EosIdentityBridge.googleWebClientId)"),
            "a successful sign-in must request the server auth code");
    }

    @Test
    void authCodeIsHandedToTheEosBridge() throws Exception{
        String launcher = source("android/src/orbital/android/AndroidLauncher.java");
        assumeTrue(launcher != null, "AndroidLauncher not reachable from this working directory");

        assertTrue(launcher.contains("setAuthCodeListener"),
            "the Play Games service must forward its auth code");
        assertTrue(launcher.contains("EosIdentityBridge.signInWithGoogle"),
            "the auth code must reach the EOS identity bridge");
    }

    /** @return a project source file, walking upward from the test working directory. */
    private static String source(String relative) throws Exception{
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return java.nio.file.Files.readString(file.toPath());
        }
        return null;
    }
}

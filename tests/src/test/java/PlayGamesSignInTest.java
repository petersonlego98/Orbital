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

    @Test
    void cloudSaveDecidesBySyncStateNotFileTime() throws Exception{
        String save = source("android/src/orbital/android/PlayGamesCloudSave.java");
        assumeTrue(save != null, "PlayGamesCloudSave not reachable from this working directory");

        assertTrue(save.contains("KEY_DIRTY") && save.contains("syncedTimestamp()"),
            "the direction must come from the last synced snapshot and a dirty flag");
        assertTrue(save.contains("GamesClientStatusCodes.SNAPSHOT_NOT_FOUND"),
            "only a missing snapshot may lead to an upload without comparing with the cloud");
        assertFalse(save.contains("if(remote <= local)"),
            "the file write time alone must not decide the direction (a download rewrites it)");
    }

    @Test
    void authenticationIsRevalidatedAndAccountSwitchIsDetected() throws Exception{
        String service = source("android/src/orbital/android/PlayGamesService.java");
        assumeTrue(service != null, "PlayGamesService not reachable from this working directory");

        assertTrue(service.contains("public void resume()") && service.contains("revalidate()"),
            "the authentication state must be checked again when the game resumes");
        assertTrue(service.contains("getCurrentPlayerId()"),
            "an account switch must be noticed through the player id");
        assertTrue(service.contains("EosIdentityBridge.clearIdToken()"),
            "the previous account's ID token must be dropped on sign-out or account switch");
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

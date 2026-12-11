import orbital.game.OfflineProgression;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/** Contrato puro da progressão offline: teto por nível e crédito do tempo ausente. */
class OfflineProgressionTest{
    private static final long hour = 3_600_000L;

    @Test
    void capTableMatchesTheDocumentedTiers(){
        assertEquals(4 * hour, OfflineProgression.capMillisForLevel(1));
        assertEquals(8 * hour, OfflineProgression.capMillisForLevel(2));
        assertEquals(12 * hour, OfflineProgression.capMillisForLevel(3));
        assertEquals(18 * hour, OfflineProgression.capMillisForLevel(4));
        assertEquals(24 * hour, OfflineProgression.capMillisForLevel(5));
        assertEquals(48 * hour, OfflineProgression.capMillisForLevel(6));
    }

    @Test
    void capLevelIsClampedToTheTable(){
        assertEquals(4 * hour, OfflineProgression.capMillisForLevel(0));
        assertEquals(4 * hour, OfflineProgression.capMillisForLevel(-3));
        assertEquals(48 * hour, OfflineProgression.capMillisForLevel(99));
    }

    @Test
    void capLevelFollowsTheHighestModuleLevel(){
        assertEquals(1, OfflineProgression.capLevelForHighestModuleLevel(1));
        assertEquals(2, OfflineProgression.capLevelForHighestModuleLevel(2));
        assertEquals(2, OfflineProgression.capLevelForHighestModuleLevel(3));
        assertEquals(3, OfflineProgression.capLevelForHighestModuleLevel(4));
        assertEquals(4, OfflineProgression.capLevelForHighestModuleLevel(6));
        assertEquals(5, OfflineProgression.capLevelForHighestModuleLevel(8));
        assertEquals(6, OfflineProgression.capLevelForHighestModuleLevel(10));
        assertEquals(6, OfflineProgression.capLevelForHighestModuleLevel(99));
        assertEquals(1, OfflineProgression.capLevelForHighestModuleLevel(0));
    }

    @Test
    void moduleUpgradeCompletionNotifiesWithIcon() throws Exception{
        java.io.File source = null;
        //tests run from the repo root or the tests module; walk up like ExpeditionRestorationTest
        java.io.File dir = new java.io.File(System.getProperty("user.dir")).getAbsoluteFile();
        while(dir != null && source == null){
            java.io.File candidate = new java.io.File(dir, "core/src/orbital/game/ModuleLevels.java");
            if(candidate.isFile()) source = candidate;
            dir = dir.getParentFile();
        }
        assertNotNull(source, "ModuleLevels.java not found from " + System.getProperty("user.dir"));
        String code = java.nio.file.Files.readString(source.toPath());
        assertTrue(code.contains("notifyUpgradeComplete(module, newLevel)"), "completion must notify");
        assertTrue(code.contains("showIconToast"), "notification must use the icon toast (works on the compact Android HUD)");
        assertTrue(code.contains("TextureRegionDrawable"), "notification must carry the module icon");
        assertTrue(code.contains("module-upgrade-finish-"), "finish times must be plain long settings (JSON maps corrupt above 0x7F)");

        java.io.File launcher = new java.io.File(source.getParentFile().getParentFile(), "ClientLauncher.java");
        String launcherCode = java.nio.file.Files.readString(launcher.toPath());
        assertTrue(launcherCode.indexOf("ModuleLevels.update()") > launcherCode.indexOf("super.update()"),
            "offline processing (in UI.update) must run before the module tick grants completions");

        java.io.File androidRoot = source.getParentFile().getParentFile().getParentFile().getParentFile().getParentFile();
        String androidCode = java.nio.file.Files.readString(
            new java.io.File(androidRoot, "android/src/orbital/android/AndroidLauncher.java").toPath());
        assertTrue(androidCode.contains("notifyUpgradeComplete"), "Android must post the upgrade notification");
        assertTrue(androidCode.contains("setLargeIcon"), "system notification must carry the module icon");
    }

    @Test
    void productionOnlyReportNeedsAMeaningfulAbsence(){
        assertFalse(OfflineProgression.shouldShow(4 * 60_000L, 0, 0, 21));
        assertTrue(OfflineProgression.shouldShow(5 * 60_000L, 0, 0, 21));
        assertTrue(OfflineProgression.shouldShow(60_000L, 1, 0, 0));
        assertTrue(OfflineProgression.shouldShow(60_000L, 0, 1, 0));
        assertFalse(OfflineProgression.shouldShow(3_600_000L, 0, 0, 0));
    }

    @Test
    void absenceBelowTheCapIsFullyCredited(){
        assertEquals(2 * hour, OfflineProgression.creditedMillis(1_000L, 1_000L + 2 * hour, 4 * hour));
    }

    @Test
    void absenceAboveTheCapIsCapped(){
        assertEquals(4 * hour, OfflineProgression.creditedMillis(1L, 1L + 30 * hour, 4 * hour));
    }

    @Test
    void firstRunAndBackwardsClockCreditNothing(){
        assertEquals(0L, OfflineProgression.creditedMillis(0L, 10 * hour, 4 * hour));
        assertEquals(0L, OfflineProgression.creditedMillis(-5L, 10 * hour, 4 * hour));
        assertEquals(0L, OfflineProgression.creditedMillis(10 * hour, 9 * hour, 4 * hour));
        assertEquals(0L, OfflineProgression.creditedMillis(10 * hour, 10 * hour, 4 * hour));
        assertEquals(0L, OfflineProgression.creditedMillis(0L, 10 * hour, 0L));
    }
}

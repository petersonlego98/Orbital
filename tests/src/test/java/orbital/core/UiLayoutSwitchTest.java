package orbital.core;

import arc.*;
import org.junit.jupiter.api.*;
import orbital.Vars;

import java.lang.reflect.*;

import static orbital.core.UiLayoutPreference.*;
import static org.junit.jupiter.api.Assertions.*;

/** Switching the layout while the game runs: what happens at once and what waits for a restart. */
class UiLayoutSwitchTest{
    private Settings before;
    private boolean desktop, testMobile;

    @BeforeEach
    void start() throws Exception{
        before = Core.settings;
        desktop = Vars.desktopUI;
        testMobile = Vars.testMobile;
        Core.settings = new Settings();
        forgetStartup();
    }

    @AfterEach
    void restore() throws Exception{
        Core.settings = before;
        Vars.desktopUI = desktop;
        Vars.testMobile = testMobile;
        forgetStartup();
    }

    /** Puts the class back to "apply() never ran", as in a fresh process. */
    private static void forgetStartup() throws Exception{
        Field field = UiLayoutPreference.class.getDeclaredField("runningDesktop");
        field.setAccessible(true);
        field.set(null, null);
    }

    private static void launch(String value, boolean x86Device){
        Vars.desktopUI = x86Device;
        Vars.testMobile = false;
        set(value);
        apply();
    }

    @Test
    void verticalAndHorizontalSwitchAtOnce(){
        launch(arm, false);
        assertFalse(isLandscape());

        set(landscape);
        assertFalse(requiresRestart(landscape));
        assertTrue(isLandscape());

        set(arm);
        assertFalse(isLandscape());
    }

    @Test
    void desktopWaitsForTheRestartWithoutRotatingTheOldInterface(){
        launch(arm, false);
        set(x86);
        assertTrue(requiresRestart(x86));
        assertFalse(isLandscape(), "the vertical interface must not be shown on a rotated screen");

        //the pending request keeps the last live orientation, not the one from startup
        set(landscape);
        assertTrue(isLandscape());
        set(x86);
        assertTrue(isLandscape());

        apply();
        assertTrue(Vars.desktopUI);
        assertTrue(isLandscape());
    }

    @Test
    void desktopInterfaceStaysHorizontalUntilTheRestart(){
        launch(auto, true);
        assertTrue(Vars.desktopUI);
        set(arm);
        assertTrue(requiresRestart(arm));
        assertTrue(isLandscape());

        apply();
        assertFalse(Vars.desktopUI);
        assertFalse(isLandscape());
    }

    @Test
    void automaticGoesBackToWhatTheDeviceIs(){
        launch(x86, false);
        assertTrue(isLandscape());
        set(auto);
        assertTrue(requiresRestart(auto), "a phone leaves the desktop interface only after a restart");
        apply();
        assertFalse(Vars.desktopUI);
        assertFalse(isLandscape());
    }
}

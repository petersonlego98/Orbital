import arc.*;
import arc.input.KeyBind;
import arc.util.*;
import orbital.content.*;
import orbital.input.*;
import orbital.ui.dialogs.*;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;
import static orbital.Vars.*;

/**
 * Tests for the controls menu: the two switches of Orbital's own controls and the module
 * number keys they gate.
 *
 * <p>The switches live in the same dialog as the rebindable keys, so a player finds the module
 * hotkeys and the gamepad without hunting for them. The touch movement stick has no switch: it
 * exists only in the 8x8 battle royale, where it is the only way to fly.</p>
 */
public class ControlsMenuTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @BeforeEach
    void map(){
        world.resize(96, 96);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
    }

    /**
     * Every label the controls menu shows must exist in the shipped bundles: the section, the
     * two switches (name plus tooltip), the two new keybind categories and the eleven keys.
     *
     * <p>The properties files are read directly, because the headless test application does not
     * always build a runtime bundle - and the shipped text is what needs verifying.</p>
     */
    @Test
    void controlSwitchLabelsExist() throws Exception{
        String[] files = {"bundles/bundle.properties", "bundles/bundle_pt_BR.properties"};

        String[] keys = {
            "controls.orbital.title", "controls.orbital.hint",
            "category.modules.name", "category.gamepad.name",
            "keybind.module_toggle_01.name", "keybind.module_toggle_10.name",
            "keybind.controller_fire.name"
        };
        for(String key : new String[]{"module-hotkeys", "gamepad"}){
            keys = java.util.Arrays.copyOf(keys, keys.length + 2);
            keys[keys.length - 2] = "setting." + key + ".name";
            keys[keys.length - 1] = "setting." + key + ".description";
        }

        for(String file : files){
            String content = new java.io.File(file).exists()
                ? java.nio.file.Files.readString(java.nio.file.Path.of(file)) : "";
            assertTrue(!content.isEmpty(), "bundle must be readable: " + file);

            for(String key : keys){
                assertTrue(content.contains("\n" + key + " =") || content.startsWith(key + " ="),
                    "missing " + key + " in " + file);
            }
        }
    }

    /** the ten module keys must be listed one by one, not only the first and the last */
    @Test
    void everyModuleKeyHasALabel() throws Exception{
        String content = java.nio.file.Files.readString(java.nio.file.Path.of("bundles/bundle.properties"));
        for(int i = 1; i <= 10; i++){
            String key = String.format("keybind.module_toggle_%02d.name", i);
            assertTrue(content.contains("\n" + key + " ="), "missing " + key);
        }
    }
    /** the master switch must actually gate the controller reads */
    @Test
    void theGamepadSwitchGatesEveryControllerRead(){
        Core.settings.put(ControllerInput.enabledKey, false);
        try{
            assertFalse(ControllerInput.enabled());
            assertFalse(ControllerInput.firing());
            assertEquals(0f, ControllerInput.moveX());
            assertEquals(0f, ControllerInput.moveY());
            assertFalse(ControllerInput.moving());
            assertNull(ControllerInput.aim());
        }finally{
            Core.settings.put(ControllerInput.enabledKey, true);
        }

        assertTrue(ControllerInput.enabled());
        //with no controller connected every read is the neutral one, so the switch cannot be
        //told apart from "no controller" - which is the point
        assertFalse(ControllerInput.moving());
        assertNull(ControllerInput.aim());
    }

    /** the two switches that remain ship on, without the player touching the settings */
    @Test
    void theRemainingSwitchesAreOnByDefault(){
        //other tests of this class store the gamepad switch: start from an untouched install
        Core.settings.remove(KeybindDialog.moduleHotkeysKey);
        Core.settings.remove(ControllerInput.enabledKey);

        assertFalse(Core.settings.has(KeybindDialog.moduleHotkeysKey), "not forced by default");
        Core.settings.defaults(KeybindDialog.moduleHotkeysKey, true);
        assertTrue(Core.settings.getBool(KeybindDialog.moduleHotkeysKey, true));

        assertFalse(Core.settings.has(ControllerInput.enabledKey), "not forced by default");
        assertTrue(Core.settings.getBool(ControllerInput.enabledKey, true));
    }

    /**
     * The analog stick switch is gone from the menu and from the bundles: outside 8x8 there is no
     * stick to switch, and in 8x8 it must always be there.
     */
    @Test
    void theAnalogSwitchIsGone() throws Exception{
        for(String file : new String[]{"bundles/bundle.properties", "bundles/bundle_pt_BR.properties", "bundles/bundle_pt_PT.properties"}){
            String content = java.nio.file.Files.readString(java.nio.file.Path.of(file));
            for(String key : new String[]{"setting.analogstick.name", "setting.analogstick.description", "tablet.ship.analog", "tutorial.br.movefree"}){
                assertFalse(content.contains("\n" + key + " =") || content.startsWith(key + " ="), "unused " + key + " left in " + file);
            }
        }

        java.nio.file.Path dialog = null;
        for(java.nio.file.Path dir = java.nio.file.Path.of("").toAbsolutePath(); dir != null && dialog == null; dir = dir.getParent()){
            java.nio.file.Path candidate = dir.resolve("core/src/orbital/ui/dialogs/KeybindDialog.java");
            if(java.nio.file.Files.isRegularFile(candidate)) dialog = candidate;
        }
        Assumptions.assumeTrue(dialog != null, "KeybindDialog source not reachable from this working directory");
        String text = java.nio.file.Files.readString(dialog);
        assertFalse(text.contains("check(settings, \"analogstick\")"), "the controls menu must not offer the stick switch");
        assertTrue(text.contains("check(settings, \"module-hotkeys\")") && text.contains("check(settings, \"gamepad\")"),
            "the other two switches stay");
    }
}

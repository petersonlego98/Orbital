import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Contracts for the compact HUD buttons used by the Novidades mode on Android. */
public class CompactHudButtonsTest{

    @Test
    void compactButtonsLookLikeButtonsAndHaveStableNames() throws Exception{
        File src = source("core/src/orbital/ui/fragments/HudFragment.java");
        assumeTrue(src != null, "HUD source not reachable from this working directory");
        String text = java.nio.file.Files.readString(src.toPath());

        //a visible background instead of bare icons on the transparent HUD
        assertTrue(text.contains("Styles.cleari, 56f"), "corner buttons need a button background");
        assertTrue(text.contains("public static boolean classicHudActive()"),
            "classic widgets need a runtime visibility predicate");
        assertTrue(text.contains("return !compactHudActive();"),
            "classic HUD must hide whenever the compact HUD owns the screen");
        assertTrue(text.contains("classicLayer.visible(() -> classicHudActive() && shown())"),
            "classic widgets must live in a layer gated at runtime");
        assertFalse(text.contains("if(!android){"),
            "skipping the classic layer on Android would break the Battle Royale HUD");

        for(String name : new String[]{"compact-build", "compact-research", "compact-menu", "compact-ok",
            "turret-add", "turret-menu"}){
            assertTrue(text.contains(".name(\"" + name + "\")"), "missing stable name " + name);
        }

        File panelSource = source("core/src/orbital/ui/fragments/UnitCommandPanel.java");
        assumeTrue(panelSource != null, "panel source not reachable from this working directory");
        String panel = Files.readString(panelSource.toPath());
        for(String name : new String[]{"testfeatures-move-compact", "testfeatures-mine-compact", "unit-attack", "unit-patrol",
            "unit-follow", "unit-hold", "unit-stop", "unit-build", "unit-take", "unit-release", "unit-locate", "unit-defend-compact"}){
            assertTrue(panel.contains(".id(\"" + name + "\")"), "missing order key " + name);
        }
        assertTrue(text.contains("buildDialog != null && buildDialog.isShown()"),
            "the build button must highlight while the catalogue is open");
        assertTrue(text.contains("ui.research != null && ui.research.isShown()"),
            "the research button must highlight while its dialog is open");
        assertTrue(text.contains("control.input.deselectAndBuild()"),
            "the placement bar's third button must deselect and build instead of pausing");
        assertFalse(text.contains("togglePlacementPause"),
            "the compact placement bar must no longer offer the pause toggle");
    }

    /**
     * The tablet is exclusive to the x86 interface: on ARM a tap on a unit opens its bar, which
     * orders mining and carries the ship controls the tablet used to hold there, through the
     * tablet's own logic. With no bar open, the corner keeps TAKE and CENTRE in reach.
     */
    @Test
    void commandTabletIsExclusiveToX86() throws Exception{
        File hud = source("core/src/orbital/ui/fragments/HudFragment.java");
        File tablet = source("core/src/orbital/ui/fragments/UnitCommandTablet.java");
        assumeTrue(hud != null && tablet != null, "sources not reachable from this working directory");
        String hudText = Files.readString(hud.toPath()).replace("\r\n", "\n");
        String tabletText = Files.readString(tablet.toPath()).replace("\r\n", "\n");

        //never added to the touch HUD: no room, no taps, no armed order, no per-frame tick there
        assertTrue(hudText.contains("if(!mobile){\n            list.add(unitCommandTablet).right().row();\n        }"),
            "the command tablet must only join the HUD stack on the x86 interface");
        assertEquals(1, count(hudText, "list.add(unitCommandTablet)"), "no other route may put the tablet on the touch HUD");
        assertTrue(hudText.contains("if(!mobile){\n                    float scale"),
            "the tablet's height is not measured every frame on touch");
        //the ship controls ARM could only reach through the tablet, laid out by the tablet's code
        assertTrue(hudText.contains("new UnitCommandPanel(wide, this::rebuildCompactModules, this::mineCompact)"),
            "a tap on a unit opens the command panel on the touch interface");
        assertTrue(hudText.contains("UnitCommandTablet.fillShipBar(ship, signature[0], UnitCommandTablet.ShipRow.corner)"),
            "with no bar open the player must still be able to take a ship and recentre");
        assertEquals(2, count(hudText, "addShipCorner(t);"), "the corner buttons must exist on the vertical and the horizontal screen");
        assertTrue(tabletText.contains("shipSignature = fillShipBar(shipBar, shipSignature, ShipRow.tablet);"),
            "the x86 tablet keeps its ship row, built by the same code");
        String panelText = Files.readString(source("core/src/orbital/ui/fragments/UnitCommandPanel.java").toPath());
        assertTrue(panelText.contains("new MiningOrderDialog(target, item ->"), "the ARM panel must use the all-or-one-ore chooser");
        //both surfaces give their orders through the same code
        for(String text : new String[]{tabletText, panelText}){
            for(String order : new String[]{"UnitOrders.stop(ids)", "UnitOrders.hold(ids)", "UnitOrders.follow(ids", "UnitOrders.construct("}){
                assertTrue(text.contains(order), "order not shared between the tablet and the panel: " + order);
            }
        }
    }

    /** A tap that opens the unit bar never reaches touchUp, so it must disarm the cargo drop itself. */
    @Test
    void tappingTheLoadedShipDoesNotArmACargoDrop() throws Exception{
        File input = source("core/src/orbital/input/MobileInput.java");
        assumeTrue(input != null, "input source not reachable from this working directory");
        String text = Files.readString(input.toPath());

        int tap = text.indexOf("public boolean tap(float x, float y, int count, KeyCode button)");
        int disarm = text.indexOf("droppingItem = false;", tap), handled = text.indexOf("TestFeaturesMoveControl.handleTap(x, y, count)", tap);
        assertTrue(tap >= 0 && disarm > tap && disarm < handled, "the drop must be disarmed before the tap is consumed");
    }

    /** MobileInput empties the selection every frame, so MOVE on an ally must order the bar's own unit. */
    @Test
    void moveOnAnAllyOrdersTheUnitOfTheBar() throws Exception{
        File move = source("core/src/orbital/input/TestFeaturesMoveControl.java");
        assumeTrue(move != null, "move control source not reachable from this working directory");
        String text = Files.readString(move.toPath());

        int tap = text.indexOf("public static boolean handleTap(");
        int order = text.indexOf("UnitOrders.execute(armedOrder, armedUnits, point);", tap);
        assertTrue(tap >= 0 && order > tap, "the order must go to the units it was armed for");
        assertTrue(text.contains("armedUnits.addAll(units);"), "the armed units are copied, not read later from the selection");
    }

    /** No tablet on touch: a hint must not send the player to its panel. */
    @Test
    void touchHintsDoNotMentionTheTablet() throws Exception{
        for(String name : new String[]{"bundle.properties", "bundle_pt_BR.properties", "bundle_pt_PT.properties"}){
            File bundle = source("core/assets/bundles/" + name);
            assumeTrue(bundle != null, "bundles not reachable from this working directory");
            for(String line : Files.readAllLines(bundle.toPath())){
                if(!line.startsWith("hint.unitSelectControl.mobile") && !line.startsWith("hint.campaignMove.mobile")) continue;
                assertFalse(line.toLowerCase().contains("command") || line.toLowerCase().contains("comando"), name + ": " + line);
            }
        }
    }

    /** The move crosshair is reserved for the fixed-camera mode, not the Novidades route. */
    @Test
    void moveCrosshairIsNotDrawnForTheRoutePicker() throws Exception{
        File hud = source("core/src/orbital/ui/fragments/HudFragment.java");
        assumeTrue(hud != null, "HUD source not reachable from this working directory");
        String text = Files.readString(hud.toPath());

        assertTrue(text.contains("if(!orbital.input.FixedCameraControl.awaitingDestination()) return;"),
            "the crosshair must still serve the fixed-camera mode");
        assertFalse(text.contains("&& !orbital.input.TestFeaturesMoveControl.awaitingDestination()) return;"),
            "the route picker must not draw the crosshair");
    }

    /** The upgrade notice must clear the compact HUD's top-corner widgets on a phone. */
    @Test
    void upgradeNoticeClearsCompactTopRow() throws Exception{
        File hud = source("core/src/orbital/ui/fragments/HudFragment.java");
        assumeTrue(hud != null, "HUD source not reachable from this working directory");
        String text = Files.readString(hud.toPath());

        assertTrue(text.contains("followPad(t, t.add(upgradeNotice), 210f, 92f)"),
            "the mobile upgrade notice must be drawn below the status and core readouts");
        assertTrue(text.contains("followPad(t, prompt, 375f, 180f)"),
            "the destination hint must clear both the corner widgets and the upgrade notice");
    }

    /** Vertical and horizontal are two arrangements of the same widgets, swapped without a restart. */
    @Test
    void horizontalScreenHasItsOwnArrangement() throws Exception{
        File hud = source("core/src/orbital/ui/fragments/HudFragment.java");
        assumeTrue(hud != null, "HUD source not reachable from this working directory");
        String text = Files.readString(hud.toPath()).replace("\r\n", "\n");

        assertTrue(text.contains("return compactHudActive() && !Core.graphics.isPortrait();"),
            "the real shape of the screen decides the arrangement");
        assertTrue(text.contains("wide[0] = compactWide();") && text.contains("compact.clearChildren();"),
            "the compact layer is rebuilt when the screen changes shape");
        String wide = text.substring(text.indexOf("private void buildCompactWide("), text.indexOf("private void addCompactStatus("));
        for(String part : new String[]{"addCompactStatus", "buildFriendsWidget", "fillCoreItem", "fillCoreLiquid",
            "addPlacementButtons", "addBuildButton", "addResearchButton", "addMissingLabel"}){
            assertTrue(wide.contains(part), "the horizontal layout lost " + part);
        }
        assertTrue(wide.contains("t.name = \"compact-ship\";"),
            "the horizontal screen keeps the ship corner buttons where the stick used to be");
        assertTrue(text.contains("if(compactWide()) return 0f;"),
            "the module bar no longer spans the edge, so it must not lift the HUD stack");
    }

    /**
     * The movement stick is only the left half of the 8x8 twin-stick layout. Everywhere else
     * the touch interface has no stick and no switch for one, and nothing keeps room for it.
     */
    @Test
    void movementStickIsOnlyInBattleRoyale() throws Exception{
        File hud = source("core/src/orbital/ui/fragments/HudFragment.java");
        File tutorial = source("core/src/orbital/game/BattleRoyaleTutorial.java");
        assumeTrue(hud != null && tutorial != null, "sources not reachable from this working directory");
        String text = Files.readString(hud.toPath()).replace("\r\n", "\n");
        String tutorialText = Files.readString(tutorial.toPath()).replace("\r\n", "\n");

        assertTrue(text.contains("return mobile && BattleRoyaleMode.active() && ui.hudfrag != null"),
            "the stick shows on touch in 8x8 only");
        String rule = text.substring(text.indexOf("public static boolean analogStickShown()"), text.indexOf("private float compactStripHeight()"));
        assertFalse(rule.contains("Core.settings"), "a stored analogstick value must not hide the 8x8 stick or bring it back elsewhere");
        assertTrue(text.contains("t.bottom().left();\n            t.visible(HudFragment::analogStickShown);"),
            "the stick sits under the left thumb, the aim stick under the right one");
        assertTrue(text.contains("t.visible(() -> mobile && shown() && BattleRoyaleMode.active()"),
            "the 8x8 aim stick stays");
        for(String gone : new String[]{"stickRoom", "stickOnLeft", "analogKey"}){
            assertFalse(text.contains(gone), "room or a switch for the stick left in the HUD: " + gone);
        }
        assertFalse(tutorialText.contains("\"analogstick\", true"), "the 8x8 tutorial must not read the removed switch");
        assertTrue(tutorialText.contains("Step move = (mobile"), "the 8x8 tutorial always points at the stick on touch");
    }

    private static int count(String text, String part){
        int count = 0;
        for(int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) count++;
        return count;
    }

    /** @return a project source file, walking upward from the test working directory. */
    private static File source(String relative){
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return file;
        }
        return null;
    }
}

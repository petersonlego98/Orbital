import orbital.input.UnitOrders;
import orbital.ui.fragments.UnitCommandTablet;
import org.junit.jupiter.api.*;

import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The command tablet is pure hud, so its contract is the shipped text: every label, hint and
 * toast is looked up by key at runtime. A missing key would show a raw "??key??" inside the
 * tablet without breaking the build, so it is checked against the real bundles here.
 */
public class UnitCommandTabletTest{

    private static final String[] files = {
        "bundles/bundle.properties", "bundles/bundle_pt_BR.properties", "bundles/bundle_pt_PT.properties"
    };

    private static final String[] keys = {
        "tablet.title", "tablet.toggle", "tablet.status", "tablet.filter.all",
        "tablet.order.move", "tablet.order.attack", "tablet.order.patrol", "tablet.order.follow",
        "tablet.order.stop", "tablet.order.hold", "tablet.order.recall", "tablet.order.cancel",
        "tablet.order.build", "tablet.order.mine", "tablet.mine.all", "tablet.mine.none",
        "tablet.sent.build", "tablet.sent.mine", "tablet.build.off", "tablet.build.none",
        "tablet.hint.move", "tablet.hint.attack", "tablet.hint.patrol",
        "tablet.follow.on", "tablet.idle", "tablet.none",
        "tablet.sent.move", "tablet.sent.attack", "tablet.sent.patrol",
        "tablet.sent.stop", "tablet.sent.hold", "tablet.sent.follow", "tablet.sent.recall",
        "tablet.noTarget", "tablet.noAnchor",
        "tablet.modules",
        "tablet.ship.title", "tablet.ship.take", "tablet.ship.release", "tablet.ship.release.tooltip",
        "tablet.ship.move", "tablet.ship.fixed", "tablet.ship.centre", "tablet.ship.centre.tooltip",
        "tablet.order.locate", "tablet.order.defend", "tablet.sent.defend", "tablet.status.idle",
        "unit.panel.modules", "unit.panel.type", "unit.panel.type.tip", "unit.panel.group"
    };

    /** Locates the tablet source by walking up from the test working directory (Gradle runs from core/assets, IDEs from the repo root or core/). */
    private static Path tabletSource(){
        for(Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()){
            Path candidate = dir.resolve("core/src/orbital/ui/fragments/UnitCommandTablet.java");
            if(Files.isRegularFile(candidate)) return candidate;
            candidate = dir.resolve("src/orbital/ui/fragments/UnitCommandTablet.java");
            if(Files.isRegularFile(candidate)) return candidate;
        }
        return Path.of("core/src/orbital/ui/fragments/UnitCommandTablet.java");
    }

    private static String bundle(String file) throws Exception{
        String content = Files.readString(Path.of(file));
        assertFalse(content.isEmpty(), "bundle must be readable: " + file);
        return content;
    }

    @Test
    void everyTabletTextExistsInEveryBundle() throws Exception{
        for(String file : files){
            String content = bundle(file);

            for(String key : keys){
                assertTrue(content.contains("\n" + key + " =") || content.startsWith(key + " ="),
                    "missing " + key + " in " + file);
            }
        }
    }

    /** The hint key is built from the enum name, so a renamed constant would silently break it. */
    @Test
    void everyArmedOrderHasItsHint() throws Exception{
        for(String file : files){
            String content = bundle(file);

            for(UnitOrders.MapOrder order : UnitOrders.MapOrder.values()){
                String key = "tablet.hint." + order.name();
                assertTrue(content.contains("\n" + key + " =") || content.startsWith(key + " ="),
                    "missing " + key + " in " + file);
            }
        }
    }

    /** What a unit is doing is named from the enum too. */
    @Test
    void everyActivityHasItsName() throws Exception{
        for(String file : files){
            String content = bundle(file);
            for(UnitOrders.Activity activity : UnitOrders.Activity.values()){
                assertTrue(content.contains("\nunit.activity." + activity.name() + " ="), "missing the name of " + activity + " in " + file);
            }
        }
    }

    /** The MINE button sends the mining command and the chosen ore stance through existing RPCs. */
    @Test
    void mineButtonChoosesAllOrOneOre() throws Exception{
        Path src = tabletSource();
        assumeTrue(Files.isRegularFile(src), "tablet source not reachable from this working directory");
        String text = Files.readString(src);

        assertTrue(text.contains("UnitCommand.mineCommand.getIcon()"), "the order pad has a MINE button");
        assertTrue(text.contains("InputHandler.setUnitCommandChunked(ids, UnitCommand.mineCommand)"),
            "the group must receive the mining command");
        assertTrue(text.contains("InputHandler.setMiningStance(ids, item)"),
            "the tablet must use the same ore selection as the HUD order");
    }

    /** In the test mode the hull the player flies has a Player controller, not a CommandAI. */
    @Test
    void mineButtonAlsoReachesThePilotedHull() throws Exception{
        Path src = tabletSource();
        assumeTrue(Files.isRegularFile(src), "tablet source not reachable from this working directory");
        String text = Files.readString(src);

        assertTrue(text.contains("InputHandler.commandLocalMine(self, item)"),
            "the piloted hull must get a local mine order, the RPC ignores its id");
        assertTrue(text.contains("if(unit == player.unit()) continue;"),
            "the piloted hull must not be sent through the CommandAI RPC");
        assertTrue(text.contains("if(self != null && self.isValid() && self.team == player.team()"),
            "the pilot's hull must be included in the command tablet roster");
    }

    /**
     * The tablet's ship row is the single source of the player's ship controls: take control,
     * release it, the move mode and recentring. The x86 tablet lays it out itself; the touch
     * interface, which has no tablet, lays out the same code in the tapped-unit bar and in a
     * corner kept while no bar is open. The old duplicates elsewhere in the HUD stay gone.
     */
    @Test
    void shipControlsComeOnlyFromTheTabletRow() throws Exception{
        Path src = tabletSource();
        assumeTrue(Files.isRegularFile(src), "tablet source not reachable from this working directory");
        String tablet = Files.readString(src);
        Path hudPath = src.resolveSibling("HudFragment.java");
        assumeTrue(Files.isRegularFile(hudPath), "HUD source not reachable from this working directory");
        String hud = Files.readString(hudPath);

        for(String name : new String[]{"ship-take", "ship-release", "ship-move", "ship-fixed-camera", "ship-recentre"}){
            assertTrue(tablet.contains("\"" + name + "\""), "missing tablet ship button " + name);
        }
        //the ship row is built in both states of the tablet, collapsed included
        assertTrue(tablet.contains("add(shipBar).growX()"), "the ship row must not depend on the expanded deck");
        //every former entry point is reachable from the tablet
        assertTrue(tablet.contains("Call.unitControl(player, unit)"), "TAKE possesses through the authoritative RPC");
        assertTrue(tablet.contains("orbital.game.TestNewFeaturesMode.takeControl(unit)"), "Novidades TAKE keeps the showcase capture");
        assertTrue(tablet.contains("Call.unitClear(player)"), "RELEASE goes through the authoritative RPC");
        assertTrue(tablet.contains("FixedCameraControl::toggle") && tablet.contains("FixedCameraControl.armMove()"), "fixed camera and its move order");
        assertTrue(tablet.contains("TestFeaturesMoveControl.armMove()"), "the own-ship route");
        //the stick switch is gone: outside 8x8 there is no stick, in 8x8 it is always there
        assertFalse(tablet.contains("ship-analog") || tablet.contains("analogKey"), "the tablet must not switch the stick");
        //the touch interface has no fixed camera: its MOVE lived only in the tablet
        assertTrue(tablet.contains("if(row == ShipRow.tablet && fixedCameraOffered()) signature |= 8;"),
            "the fixed-camera switch is offered by the x86 tablet only");
        Path mobilePath = src.getParent().getParent().getParent().resolve("input/MobileInput.java");
        assumeTrue(Files.isRegularFile(mobilePath), "mobile input source not reachable from this working directory");
        assertFalse(Files.readString(mobilePath).contains("FixedCameraControl.select(tapped)"),
            "a stored fixed-camera switch must not swallow ally taps on touch, where nothing can turn it off");
        //...and gone from the rest of the HUD, on both layouts
        for(String gone : new String[]{"\"fixed-camera-toggle\"", "\"fixed-camera-move\"", "\"unit-control-compact\"",
            "\"testfeatures-move\"", "@mode.testfeatures.control\""}){
            assertFalse(hud.contains(gone), "duplicate ship control left in the HUD: " + gone);
        }
        //the 8x8 stick keeps its own visibility rule; the tablet joins the HUD on x86 only
        assertTrue(hud.contains("t.visible(HudFragment::analogStickShown);"), "the stick needs its own visibility rule");
        assertTrue(hud.contains("ShipRow.corner"), "the touch interface must lay out the tablet's ship row in the corner");
        String panel = Files.readString(src.resolveSibling("UnitCommandPanel.java"));
        for(String call : new String[]{"UnitCommandTablet::takeShip", "UnitCommandTablet::releaseShip", "UnitCommandTablet::shipMove"}){
            assertTrue(panel.contains(call), "the tapped-unit panel must use the tablet's own ship control: " + call);
        }
    }

    /** All the orders the user asked for are offered by the tablet. */
    @Test
    void tabletOffersMoveAttackAndPatrolAsMapOrders(){
        var names = new java.util.HashSet<String>();
        for(UnitOrders.MapOrder order : UnitOrders.MapOrder.values()){
            names.add(order.name());
        }

        assertTrue(names.containsAll(java.util.List.of("move", "attack", "patrol")),
            "map orders must stay available: " + names);
    }

    /** The expanded tablet may never grow into a menu below it or past the screen edge. */
    @Test
    void tabletRespectsTheRoomItHas(){
        assertEquals(300f, UnitCommandTablet.fit(432f, 300f), 0.001f);
        assertEquals(432f, UnitCommandTablet.fit(432f, 1000f), 0.001f);
        assertEquals(0f, UnitCommandTablet.fit(432f, -20f), 0.001f);
        assertEquals(0f, UnitCommandTablet.fit(432f, Float.NaN), 0.001f);
    }
}

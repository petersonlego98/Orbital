import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Contracts for the floating menu that follows the placement ghost after a construction is armed. */
public class PlacementMenuTest{

    @Test
    void menuHasCancelMoveAndRotateButtons() throws Exception{
        String text = read("core/src/orbital/input/InputHandler.java");
        assumeTrue(text != null, "InputHandler source not reachable from this working directory");

        assertTrue(text.contains("placementMenu.name = \"placement-menu\""), "floating menu needs a stable name");
        for(String name : new String[]{"placement-cancel", "placement-move", "placement-rotate", "placement-confirm"}){
            assertTrue(text.contains("\"" + name + "\""), "missing stable name " + name);
        }
        for(String label : new String[]{"\"CANC\"", "\"MOVER\"", "\"GIRAR\"", "\"CONSTRUIR\""}){
            assertTrue(text.contains(label), "missing menu label " + label);
        }
        assertTrue(text.contains("this::confirmPlacement"), "the CONSTRUIR button must send the previewed construction");
        assertTrue(text.contains("canConfirmPlacement()"), "CONSTRUIR must be disabled when nothing is pending");
        assertTrue(text.contains("buildPlacementMenu(ui.hudGroup)"), "menu must join the HUD when the input handler is added");
        assertTrue(text.contains("placementMenu.remove()"), "menu must leave the HUD when the input handler is removed");
        assertTrue(text.contains("this::cancelPlacement"), "cancel button must unmark the placement");
        assertTrue(text.contains("this::togglePlacementMove"), "move button must arm the map-drag move");
        assertTrue(text.contains("this::rotatePlacement"), "rotate button must rotate the ghost");
        assertTrue(text.contains("placementMenuShown()"), "menu visibility must follow the ghost state");
        assertTrue(text.contains("Core.input.mouseScreen(world.x, world.y)"), "menu must be projected from the ghost world position");
        assertTrue(text.contains("updatePlacementMenu();"), "menu must be positioned from the input update, every frame");
        assertFalse(text.contains("placementMenu.update("),
            "a hidden panel never acts, so its own update must not be the thing that shows it");
        assertTrue(text.contains("drawPlacementConnector()") && text.contains("Lines.line(") && text.contains("Fill.circle("),
            "the menu must draw a tether line to the construction footprint");
        assertTrue(text.contains("anchored.drawArrow"), "the menu must keep extra clear of the direction arrow");
        assertTrue(text.contains("touchDragged(InputEvent event, float x, float y, int pointer)"),
            "holding the move button must drag the construction");
        assertTrue(text.contains("shiftPlacement(dx, dy)"), "the hold-drag must shift the plans by whole tiles");
        int place = text.indexOf("private void updatePlacementMenu()");
        assertTrue(place >= 0 && text.substring(place, place + 900).contains("Core.input.isTouched(0)"),
            "the menu must not reposition while the pointer is down, or the release misses the button");
    }

    @Test
    void mobileMenuFollowsLastPlacedAndMovesOnMapDrag() throws Exception{
        String text = read("core/src/orbital/input/MobileInput.java");
        assumeTrue(text != null, "MobileInput source not reachable from this working directory");

        assertTrue(text.contains("selectPlans.contains(lastPlaced)"), "anchor must ignore a stale lastPlaced");
        assertTrue(text.contains("rotatePlans(selectPlans, 1)"), "mobile rotate must turn the placed plans");
        assertTrue(text.contains("!placementMoveDragged"), "a hold-drag on the move button must not also pan the plans");
        assertTrue(text.contains("(selecting || (placementMoveArmed && placementMovable()))"),
            "an armed move must shift the plans on a map drag that did not start on one");
        assertTrue(text.contains("placementMoveArmed = false;") && text.contains("lastPlaced = null;"),
            "cancelling or confirming must drop the move toggle and the stale anchor");
    }

    @Test
    void desktopMenuFollowsGrabbedPlan() throws Exception{
        String text = read("core/src/orbital/input/DesktopInput.java");
        assumeTrue(text != null, "DesktopInput source not reachable from this working directory");

        assertTrue(text.contains("return splan;"), "desktop anchor must be the plan being dragged");
        assertTrue(text.contains("splan.rotation = splan.block.planRotation(Mathf.mod(splan.rotation + 1, 4))"),
            "desktop rotate must turn the grabbed plan");
        assertTrue(text.contains("updateLine(selectX, selectY)"), "desktop rotate must rebuild an active placement line");
        assertTrue(text.contains("public void shiftPlacement(int dx, int dy)"),
            "desktop plans already follow the mouse, so the hold-drag must not shift them twice");
        assertTrue(text.contains("touchscreen() && Core.scene.hasMouse(Core.input.mouseX(), Core.input.mouseY())"),
            "pressing or releasing the select button over the floating menu must not place or break underneath it");
        int cancel = text.indexOf("public void cancelPlacement()");
        assertTrue(cancel >= 0 && text.indexOf("block = null;", cancel) > cancel && text.indexOf("mode = none;", cancel) > cancel,
            "desktop cancel must unarm the block");
    }

    @Test
    void desktopTapOnGroundPreviewsUntilConstruir() throws Exception{
        String text = read("core/src/orbital/input/DesktopInput.java");
        assumeTrue(text != null, "DesktopInput source not reachable from this working directory");

        assertTrue(text.contains("if(!linePlans.isEmpty() && !linePlans.peek().breaking) return linePlans.peek();"),
            "the previewed construction must anchor the floating menu");
        assertTrue(text.contains("public void confirmPlacement()"),
            "the menu's CONSTRUIR button must send the previewed construction");
        assertTrue(text.contains("public boolean canConfirmPlacement()"),
            "the button must know when there is a pending preview");
        assertTrue(text.contains("boolean keepPending = touchscreen() && mode == placing && block != null && !linePlans.isEmpty();"),
            "a touchscreen tap on the ground must keep the preview pending instead of flushing the plans");
        int keep = text.indexOf("boolean keepPending = touchscreen()");
        int confirm = text.indexOf("confirmPlacement();", keep);
        assertTrue(confirm > keep, "the mouse release still confirms directly, the touchscreen waits for CONSTRUIR");
        assertTrue(text.contains("if(linePlans.isEmpty()) return;"), "the hold-drag on MOVER must shift the pending preview");
        assertTrue(text.contains("lastLineX = selectX;") && text.contains("lastLineY = selectY;"),
            "shifting the preview must keep the line origin in step");
        assertTrue(text.contains("while the pointer rests over the floating menu the preview must not stretch toward the button"),
            "dragging on the menu must not rebuild the preview line toward the button");
    }

    @Test
    void mobileConstruirConfirmsQueuedPlans() throws Exception{
        String text = read("core/src/orbital/input/MobileInput.java");
        assumeTrue(text != null, "MobileInput source not reachable from this working directory");

        assertTrue(text.contains("public void confirmPlacement()") && text.contains("confirmSelectedPlans();"),
            "the floating menu's CONSTRUIR button must confirm the queued plans on mobile");
        assertTrue(text.contains("public boolean canConfirmPlacement()") && text.contains("return !player.dead() && !selectPlans.isEmpty();"),
            "CONSTRUIR is only enabled while there are queued plans");
    }

    private static String read(String relative) throws Exception{
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return Files.readString(file.toPath()).replace("\r\n", "\n");
        }
        return null;
    }
}

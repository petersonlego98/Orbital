package orbital.input;

import arc.Core;
import arc.math.geom.Vec2;
import arc.util.Nullable;
import orbital.core.World;
import orbital.game.TestNewFeaturesMode;
import orbital.gen.*;
import orbital.world.*;

import static orbital.Vars.*;

/**
 * Movement by destination for the Novidades mode on touch devices.
 *
 * <p>Novidades keeps dragging as a camera-only gesture: the unit no longer chases the centre of
 * the screen. To move it, the player taps the unit, presses the Move button in the test-tools
 * panel, then taps a destination. The unit walks there with ordinary local movement, so this
 * works in a local session and with a client-controlled unit alike. This is deliberately not the
 * {@link FixedCameraControl} pipeline: that one only orders units with a {@code CommandAI}
 * controller, and the unit in Novidades is controlled by the player.</p>
 *
 * <p>All state is transient and per client. The camera is never moved from here.</p>
 */
public final class TestFeaturesMoveControl{
    /** Distance at which the unit is considered to have arrived. */
    private static final float attractDst = 15f;

    private static @Nullable Unit selectedUnit;
    private static @Nullable Unit walkingUnit;
    private static @Nullable Vec2 destination;
    private static boolean awaitingDestination;
    /** Whether the tap-opened bottom module bar is shown on the Android compact HUD. */
    private static boolean moduleBarOpen;

    private TestFeaturesMoveControl(){
    }

    /** Drops the selection, any pending destination pick and any walk in progress. */
    public static void clear(){
        selectedUnit = null;
        walkingUnit = null;
        destination = null;
        awaitingDestination = false;
        moduleBarOpen = false;
    }

    public static boolean moduleBarOpen(){
        return moduleBarOpen;
    }

    /** One tap on the unit opens the bottom module bar; the next one closes it. */
    public static void toggleModuleBar(){
        moduleBarOpen = !moduleBarOpen;
    }

    private static @Nullable Unit playerUnit(){
        Unit unit = TestNewFeaturesMode.playerUnit();
        return unit == null || unit.dead || !unit.isValid() ? null : unit;
    }

    /** @return whether the player's current unit is selected for a move order. */
    public static boolean selected(){
        Unit unit = playerUnit();
        return unit != null && unit == selectedUnit;
    }

    /** @return whether the next map tap is a move destination. */
    public static boolean awaitingDestination(){
        return awaitingDestination && selected();
    }

    /**
     * Selects the player's own unit; any other tap deselects it and closes the tap-opened bar.
     *
     * <p>Taps on the bar's own buttons never reach here: {@link #handleTap} ignores touches over
     * UI widgets, so only a touch on the world outside the unit closes the control bar.</p>
     */
    public static void select(@Nullable Unit unit){
        if(TestNewFeaturesMode.active() && unit != null && unit == playerUnit()) selectedUnit = unit;
        else selectedUnit = null;
        if(unit == null) moduleBarOpen = false;
    }

    /** Arms the destination pick for the selected unit. */
    public static void armMove(){
        if(selected()) awaitingDestination = true;
    }

    public static void cancelMove(){
        awaitingDestination = false;
    }

    /** @return whether a map tap landed on the player's own unit. */
    public static boolean tappedUnit(float x, float y, int count){
        if(!TestNewFeaturesMode.active() || count >= 2 || Core.scene == null || Core.scene.hasMouse(x, y)) return false;
        Unit unit = playerUnit();
        return unit != null && unit.within(Core.input.mouseWorld(x, y), Math.max(unit.hitSize / 2f, 17f) + 6f);
    }

    /**
     * Consumes a touch tap that belongs to this control: one on the unit selects it, one after
     * Move sets the destination. Taps elsewhere are left to the normal input handling.
     */
    public static boolean handleTap(float x, float y, int count){
        if(!TestNewFeaturesMode.active() || count >= 2 || Core.scene == null || Core.scene.hasMouse(x, y)) return false;

        if(awaitingDestination()){
            Unit unit = playerUnit();
            if(unit != null){
                Vec2 point = Core.input.mouseWorld(x, y);
                order(unit, destinationFor(point.x, point.y));
            }
            //keep the unit selected so the Move button stays available for another order
            awaitingDestination = false;
            return true;
        }

        boolean tapped = tappedUnit(x, y, count);
        select(tapped ? playerUnit() : null);
        return tapped;
    }

    /**
     * Resolves a world point to an actual destination: buildings and ore tiles are snapped to
     * their centre so tapping them is a precise order, while empty ground keeps the raw point.
     * Purely geometric - it never changes the camera or the world.
     */
    public static Vec2 destinationFor(float worldx, float worldy){
        Vec2 out = new Vec2(worldx, worldy);
        if(world == null) return out;
        Tile tile = world.tile(World.toTile(worldx), World.toTile(worldy));
        if(tile == null) return out;
        if(tile.build != null){
            out.set(tile.build.x, tile.build.y);
        }else if(tile.drop() != null || tile.wallDrop() != null || tile.overlay().itemDrop != null){
            out.set(tile.worldx(), tile.worldy());
        }
        return out;
    }

    /** Sends {@code unit} to {@code pos} using local movement. */
    public static void order(Unit unit, Vec2 pos){
        if(unit == null || pos == null) return;
        walkingUnit = unit;
        destination = pos.cpy();
        if(ui != null) ui.showInfoToast(Core.bundle.get("testfeatures.move.sent"), 2f);
    }

    /**
     * @return the pending destination for {@code unit}, or null when it holds position. Arrival
     * clears the order, so a finished walk never pulls the unit back.
     */
    public static @Nullable Vec2 destination(Unit unit){
        if(destination == null || walkingUnit == null || unit == null || unit != walkingUnit) return null;
        if(unit.dead || !unit.isValid() || unit.within(destination, attractDst)){
            walkingUnit = null;
            destination = null;
            return null;
        }
        return destination;
    }
}

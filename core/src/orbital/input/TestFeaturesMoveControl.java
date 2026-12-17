package orbital.input;

import arc.Core;
import arc.Events;
import arc.graphics.g2d.TextureRegion;
import arc.math.*;
import arc.math.geom.Vec2;
import arc.struct.*;
import arc.util.*;
import arc.util.Nullable;
import orbital.core.World;
import orbital.entities.units.BuildPlan;
import orbital.game.*;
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
    /** Stops a player may plan before the course is locked; transport movement costs are a later step. */
    private static final int maxStops = 15;

    private static @Nullable Unit selectedUnit;
    private static @Nullable Unit walkingUnit;
    private static final Seq<Vec2> stops = new Seq<>();
    private static boolean awaitingDestination;

    //scratch state for the arrival simulation; the HUD asks for it every frame
    private static final Vec2 simPos = new Vec2(), simVel = new Vec2(), simMove = new Vec2(), simDelta = new Vec2();
    private static long etaKey;
    private static float etaTime, etaSeconds, invalidHintUntil;
    /** Whether the tap-opened bottom module bar is shown on the Android compact HUD. */
    private static boolean moduleBarOpen;
    /** Unit whose modules the bar shows; falls back to the player's unit (Novidades tap). */
    private static @Nullable Unit barUnit;
    /** Whether the next map tap issues a move order to the bar's allied unit. */
    private static boolean awaitingCommand;
    private static UnitOrders.MapOrder armedOrder = UnitOrders.MapOrder.move;
    private static final IntSeq armedUnits = new IntSeq();

    private TestFeaturesMoveControl(){
    }

    /** Drops the selection, any pending destination pick and any walk in progress. */
    public static void clear(){
        selectedUnit = null;
        walkingUnit = null;
        stops.clear();
        awaitingDestination = false;
        moduleBarOpen = false;
        barUnit = null;
        awaitingCommand = false;
        invalidHintUntil = 0f;
    }

    public static boolean moduleBarOpen(){
        return moduleBarOpen;
    }

    /** One tap on the unit opens the bottom module bar; the next one closes it (and deselects). */
    public static void toggleModuleBar(){
        if(moduleBarOpen){
            closeModuleBar();
        }else{
            moduleBarOpen = true;
            barUnit = playerUnit();
        }
    }

    /** Opens the bottom module bar for the given unit (selection click and HUD menu together). */
    public static void openModuleBarFor(@Nullable Unit unit){
        barUnit = unit;
        moduleBarOpen = unit != null;
    }

    /** Closes the bottom module bar and deselects its unit, keeping HUD and selection in sync. */
    public static void closeModuleBar(){
        moduleBarOpen = false;
        barUnit = null;
        awaitingCommand = false;
        selectedUnit = null;
        awaitingDestination = false;
        if(control != null && control.input != null){
            control.input.selectedUnits.clear();
            control.input.commandBuildings.clear();
            Events.fire(orbital.game.EventType.Trigger.unitCommandChange);
        }
    }

    /** @return whether the next map tap issues a move order to the bar's allied unit. */
    public static boolean awaitingCommandDestination(){
        return awaitingCommand && moduleBarUnit() != null;
    }

    /**
     * Arms a map order for these units: the next map tap is its place or target. They are kept
     * here, not read from the selection, which touch empties every frame outside command mode.
     */
    public static void armCommand(UnitOrders.MapOrder order, IntSeq units){
        awaitingDestination = false;
        armedOrder = order;
        armedUnits.clear();
        armedUnits.addAll(units);
        awaitingCommand = true;
    }

    public static void cancelCommand(){
        awaitingCommand = false;
    }

    /** @return the order that waits for its map tap, or null. */
    public static @Nullable UnitOrders.MapOrder armedOrder(){
        return awaitingCommandDestination() ? armedOrder : null;
    }

    /** @return whether the own ship is travelling a route right now. */
    public static boolean walking(){
        return walkingUnit != null;
    }

    /** @return the unit whose modules the bar shows, or the player's unit in Novidades. */
    public static @Nullable Unit moduleBarUnit(){
        Unit unit = barUnit;
        return unit != null && !unit.dead && unit.isValid() ? unit : playerUnit();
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
        if(compactControls() && unit != null && unit == playerUnit()) selectedUnit = unit;
        else selectedUnit = null;
        if(unit == null) closeModuleBar();
    }

    /**
     * Starts a new route, or sends the planned one. Taps add stops until this button is pressed
     * again; once the unit departs its course stays locked until the last stop is reached.
     */
    public static void armMove(){
        if(!selected() || walkingUnit != null) return;
        if(awaitingDestination){
            awaitingDestination = false;
            dispatch(playerUnit());
        }else{
            stops.clear();
            awaitingDestination = true;
            invalidHintUntil = 0f;
        }
    }

    /** Confirms and dispatches the planned route. */
    public static void confirmMove(){
        if(!awaitingDestination() || stops.isEmpty()) return;
        awaitingDestination = false;
        dispatch(playerUnit());
    }

    public static void cancelMove(){
        awaitingDestination = false;
        stops.clear();
        walkingUnit = null;
    }

    /** @return the number of stops in the current route. */
    public static int stopCount(){
        return stops.size;
    }

    /** Adds a stop to the route being planned; ignored after departure or at the stop limit. */
    public static void addStop(Vec2 pos){
        if(!awaitingDestination() || pos == null || stops.size >= maxStops) return;
        stops.add(pos.cpy());
    }

    /** @return the pick hint with an estimate for the next stop. */
    public static String hintText(){
        if(Time.time < invalidHintUntil) return Core.bundle.get("testfeatures.move.invalid");

        String hint = Core.bundle.get("testfeatures.move.choose");
        if(!awaitingDestination()) return hint;

        Unit unit = playerUnit();
        if(unit == null) return hint;

        Vec2 cursor = Core.input.mouseWorld();
        Vec2 point = destinationFor(cursor.x, cursor.y);
        if(point == null) return hint;

        float dist = Mathf.dst(unit.x, unit.y, point.x, point.y) / tilesize;
        return hint + "\n[lightgray]" + Core.bundle.format("testfeatures.move.preview",
            Mathf.round(dist), Mathf.round(routeSeconds(unit, point)), stops.size + 1, maxStops);
    }

    /**
     * Seconds until the last stop of the planned route, including the stop under the cursor.
     * Steps the same acceleration, drag and direction smoothing the movement code uses, from the
     * unit's current position and velocity. Floors and boosts are assumed constant for the trip.
     */
    public static float routeSeconds(Unit unit, Vec2 next){
        if(unit == null || next == null) return 0f;

        long key = Mathf.round(unit.x) * 31L + Mathf.round(unit.y);
        key = key * 31L + Mathf.round(next.x) * 17L + Mathf.round(next.y);
        for(int i = 0; i < stops.size; i++){
            key = key * 31L + Mathf.round(stops.get(i).x) * 17L + Mathf.round(stops.get(i).y);
        }
        if(key != etaKey || Time.time - etaTime > 0.2f){
            etaKey = key;
            etaTime = Time.time;
            etaSeconds = simulateRoute(unit, next);
        }
        return etaSeconds;
    }

    private static float simulateRoute(Unit unit, Vec2 next){
        float speed = unit.speed();
        if(speed <= 0f) return 0f;

        float step = 1f / 60f, seconds = 0f;
        float accel = unit.type().accel;
        float drag = unit.drag();
        float turn = unit.type().rotateSpeed * step * unit.speedMultiplier();
        float rotation = unit.rotation;
        simPos.set(unit.x, unit.y);
        simVel.set(unit.vel);

        for(int i = -1; i < stops.size && seconds < 600f; i++){
            Vec2 goal = i < 0 ? next : stops.get(i);
            while(!simPos.within(goal, attractDst) && seconds < 600f){
                simMove.set(goal).sub(simPos).limit(speed);
                if(unit.type().omniMovement){
                    simMove.setAngle(Mathf.slerp(simMove.angle(), simVel.angle(), 0.05f));
                }else{
                    rotation = Angles.moveToward(rotation, simMove.angle(), turn);
                    simMove.set(rotation, simMove.len());
                }
                simDelta.set(simMove).sub(simVel).limit(accel * simMove.len() * step);
                simVel.add(simDelta);
                simPos.add(simVel.x * step, simVel.y * step);
                simVel.scl(Math.max(1f - drag * step, 0f));
                seconds += step;
            }
        }
        return seconds;
    }

    /** @return whether the compact unit controls are active in this mode. */
    private static boolean compactControls(){
        return TestNewFeaturesMode.active() || state.rules.sector != null;
    }

    /** @return whether a map tap landed on the player's own unit. */
    public static boolean tappedUnit(float x, float y, int count){
        if(!compactControls() || count >= 2 || Core.scene == null || Core.scene.hasMouse(x, y)) return false;
        Unit unit = playerUnit();
        if(unit == null) return false;
        Vec2 point = Core.input.mouseWorld(x, y);
        return withinSprite(unit, point.x, point.y);
    }

    /**
     * @return whether a world point lands on the unit's drawn sprite, rotated with it.
     * The hit area is the sprite rectangle itself, with no halo around it.
     */
    public static boolean withinSprite(Unit unit, float worldx, float worldy){
        TextureRegion region = unit.type.region;
        if(region == null || !region.found()) return unit.within(worldx, worldy, unit.hitSize / 2f);

        float hw = region.width * region.scl() / 2f, hh = region.height * region.scl() / 2f;
        if(unit.type.outlineRegion != null && unit.type.outlineRegion.found()){
            hw = Math.max(hw, unit.type.outlineRegion.width * unit.type.outlineRegion.scl() / 2f);
            hh = Math.max(hh, unit.type.outlineRegion.height * unit.type.outlineRegion.scl() / 2f);
        }

        //the body is drawn rotated by rotation - 90, so bring the point into that same frame
        Tmp.v1.set(worldx - unit.x, worldy - unit.y).rotate(-(unit.rotation - 90f));
        return Math.abs(Tmp.v1.x) <= hw && Math.abs(Tmp.v1.y) <= hh;
    }

    /**
     * Consumes a touch tap that belongs to this control: one on the unit selects it, taps after
     * Move add stops. Taps elsewhere are left to the normal input handling.
     */
    public static boolean handleTap(float x, float y, int count){
        //a double-tap that closes the bar (tap unit open, tap unit shut) must be consumed here:
        //falling through would reach tryStopMine() and cancel an active mining order
        if(moduleBarOpen && count >= 2 && !awaitingDestination() && !awaitingCommandDestination()){
            select(null);
            return true;
        }
        if(!compactControls() || count >= 2 || Core.scene == null || Core.scene.hasMouse(x, y)) return false;

        if(awaitingCommandDestination()){
            awaitingCommand = false;
            Vec2 point = Core.input.mouseWorld(x, y).cpy();
            //a move that lands on an enemy is an attack, as a right click is on the desktop
            if(armedOrder == UnitOrders.MapOrder.move && UnitOrders.attack(armedUnits, point)){
                ui.showInfoToast("@tablet.sent.attack", 2f);
            }else{
                UnitOrders.execute(armedOrder, armedUnits, point);
            }
            return true;
        }

        if(awaitingDestination()){
            Unit unit = playerUnit();
            if(unit != null){
                Vec2 point = Core.input.mouseWorld(x, y);
                Vec2 goal = destinationFor(point.x, point.y);
                //no target under the finger: fly to the tapped spot itself, as the tutorial says
                if(goal == null && world.tileWorld(point.x, point.y) != null) goal = new Vec2(point);
                if(goal != null){
                    addStop(goal);
                    //send at once: one destination tap is one move order, no second Move press needed
                    awaitingDestination = false;
                    dispatch(playerUnit());
                }else{
                    invalidHintUntil = Time.time + 2f;
                }
            }
            //keep picking: pressing Move again sends the whole route at once
            return true;
        }

        boolean wasBarOpen = moduleBarOpen;
        boolean tapped = tappedUnit(x, y, count);
        select(tapped ? playerUnit() : null);
        //Closing the compact module bar must consume the tap so MobileInput.tap() does not fall
        //through to tryStopMine() and cancel an active mining order.
        return tapped || wasBarOpen;
    }

    /**
     * Resolves a world point to an actual stop: a dropped module, an allied unit, a building,
     * an ore deposit or a liquid floor. Each snaps to its centre; empty ground is not a stop.
     */
    public static @Nullable Vec2 destinationFor(float worldx, float worldy){
        DroppedModule drop = BattleRoyaleLoot.findAt(worldx, worldy, 20f);
        if(drop != null) return new Vec2(drop.x, drop.y);

        Unit ally = alliedUnitAt(worldx, worldy);
        if(ally != null) return new Vec2(ally.x, ally.y);

        if(world == null) return null;
        Tile tile = world.tile(World.toTile(worldx), World.toTile(worldy));
        if(tile == null) return null;
        if(tile.build != null) return new Vec2(tile.build.x, tile.build.y);
        if(tile.overlay().itemDrop != null || tile.wallDrop() != null
            || tile.floor().liquidDrop != null){
            return new Vec2(tile.worldx(), tile.worldy());
        }
        return null;
    }

    /** @return the closest friendly unit under the point, never the unit being ordered. */
    private static @Nullable Unit alliedUnitAt(float worldx, float worldy){
        Unit ordered = playerUnit();
        if(player == null) return null;

        Unit best = null;
        float bestDst = 0f;
        for(Unit unit : Groups.unit){
            if(unit == null || unit == ordered || unit.dead || !unit.isValid() || unit.team() != player.team()) continue;
            float dst = Mathf.dst(worldx, worldy, unit.x, unit.y);
            if(dst > Math.max(unit.hitSize / 2f, 17f) + 6f || (best != null && dst >= bestDst)) continue;
            best = unit;
            bestDst = dst;
        }
        return best;
    }

    /**
     * Sends {@code unit} to its closest queued build plan, so a tap on another area starts the
     * construction instead of leaving the placed plan waiting out of build range.
     * @return false when the unit has no queued plan.
     */
    public static boolean orderToNearestPlan(Unit unit){
        if(unit == null || unit.dead || !unit.isValid() || unit.plans == null || unit.plans.size == 0) return false;

        BuildPlan best = null;
        float bestDst = Float.MAX_VALUE;
        for(BuildPlan plan : unit.plans){
            float dst = plan.dst2(unit);
            if(dst < bestDst){
                bestDst = dst;
                best = plan;
            }
        }
        if(best == null) return false;

        order(unit, new Vec2(best.x * tilesize + tilesize / 2f, best.y * tilesize + tilesize / 2f));
        return true;
    }

    /** Sends {@code unit} to {@code pos} as a one-stop route. */
    public static void order(Unit unit, Vec2 pos){
        if(unit == null || pos == null) return;
        stops.clear();
        stops.add(pos.cpy());
        awaitingDestination = false;
        dispatch(unit);
    }

    private static void dispatch(Unit unit){
        if(unit == null || stops.isEmpty()) return;
        walkingUnit = unit;
        //a route is another command: it replaces any mining order (the mirror of cancelMove)
        LocalMiningOrder.cancel(unit);
        if(ui != null) ui.showInfoToast(Core.bundle.get("testfeatures.move.sent"), 2f);
    }

    /**
     * @return the next stop for {@code unit}, or null when it holds position. Reaching a stop
     * advances the route; a finished one never pulls the unit back.
     */
    public static @Nullable Vec2 destination(Unit unit){
        if(stops.isEmpty() || walkingUnit == null || unit == null || unit != walkingUnit) return null;
        if(unit.dead || !unit.isValid()){
            walkingUnit = null;
            stops.clear();
            return null;
        }

        Vec2 goal = stops.first();
        if(unit.within(goal, attractDst)){
            stops.remove(0);
            if(stops.isEmpty()) walkingUnit = null;
            return destination(unit);
        }
        return goal;
    }

    /**
     * @return true when a route owns this unit's movement; {@code movement} then holds the leg.
     *         Callers brake on false so a finished route never pulls the unit back.
     */
    public static boolean steer(Unit unit, Vec2 movement, float speed){
        Vec2 goal = destination(unit);
        if(goal == null) return false;
        movement.set(goal).sub(unit).limit(speed);
        movement.setAngle(Mathf.slerp(movement.angle(), unit.vel.angle(), 0.05f));
        return true;
    }
}

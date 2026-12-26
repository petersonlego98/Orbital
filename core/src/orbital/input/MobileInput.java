package orbital.input;

import arc.*;
import arc.graphics.g2d.*;
import arc.input.GestureDetector.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.ui.ImageButton.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.*;
import orbital.content.*;
import orbital.core.*;
import orbital.entities.*;
import orbital.entities.units.*;
import orbital.game.EventType.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.ui.dialogs.TransportDestinationDialog;
import orbital.ui.fragments.HudFragment;
import orbital.world.*;
import orbital.world.blocks.*;

import static arc.Core.*;
import static orbital.Vars.*;
import static orbital.input.PlaceMode.*;

public class MobileInput extends InputHandler implements GestureListener{
    /** Maximum speed the player can pan. */
    private static final float maxPanSpeed = 1.3f;
    /** Distance to edge of screen to start panning. */
    public final float edgePan = Scl.scl(60f);

    //gesture data
    public Vec2 vector = new Vec2(), movement = new Vec2(), targetPos = new Vec2();
    public float lastZoom = -1;

    /** Position where the player started dragging a line. */
    public int lineStartX, lineStartY, lastLineX, lastLineY;

    /** Animation scale for line. */
    public float lineScale;
    /** Animation data for crosshair. */
    public float crosshairScale;
    public Teamc lastTarget;
    /** Used for shifting build plans. */
    public float shiftDeltaX, shiftDeltaY;

    /** Place plans to be removed. */
    public Seq<BuildPlan> removals = new Seq<>();
    /** Whether the player is currently shifting all placed tiles. */
    public boolean selecting;
    /** Various modes that aren't enums for some reason. This should be cleaned up. */
    public boolean lineMode, rebuildMode, queueCommandMode;
    /** Current place mode. */
    public PlaceMode mode = none;
    /** Whether no recipe was available when switching to break mode. */
    public @Nullable Block lastBlock;
    /** Last placed plan. Used for drawing block overlay. */
    public @Nullable BuildPlan lastPlaced;
    /** First tile of a transport line whose free destination the next map tap will pick. */
    private @Nullable BuildPlan pendingTransportStart;
    /** Down tracking for panning. */
    public boolean down = false;
    /** Whether manual shooting (point with finger) is enabled. */
    public boolean manualShooting = false;

    /**
     * Analog stick state, written by the HUD widget while a finger is on it. The vector is
     * local to the stick: (0, -1) is fully up, unit length is full tilt.
     */
    public final Vec2 analogVector = new Vec2();
    /** Whether a finger is on the analog stick right now. */
    public boolean analogActive;
    /** Reused scratch vector for the direct-steering read, so no vector is allocated per frame. */
    private final Vec2 directVec = new Vec2();
    /** Reused drag delta of {@link #pan}. */
    private final Vec2 panDelta = new Vec2();

    /**
     * Right-hand stick (battle royale): aims and fires the hull's weapons while a finger is on
     * it. Healing modules ignore it and pick their own ally target.
     */
    public final Vec2 aimVector = new Vec2();
    /** Whether a finger is on the aim stick right now. */
    public boolean aimActive;

    /** Called by the stick widget when a finger lands on it or leaves it. */
    public void syncAnalog(){
        boolean was = analogActive;
        analogActive = analogVector.len2() > 0.0001f;
        //steering again hands the camera back to the follow, after a manual drag or pinch
        if(analogActive && !was) cameraHeld = false;
    }

    /** Called by the aim stick widget when a finger lands on it or leaves it. */
    public void syncAim(){
        aimActive = aimVector.len2() > 0.0001f;
    }

    /**
     * @return whether the unit is being steered directly this frame - by the analog stick or
     * by the gamepad's left stick/d-pad. When it is, the unit answers the input instead of
     * chasing the camera, which is what removes the lag of dragging the map around.
     *
     * <p>In the 8x8 battle royale this is the <b>only</b> way to move the unit: dragging the
     * screen moves the camera alone. The stick therefore stays live there.</p>
     */
    public boolean directSteering(){
        return analogActive || ControllerInput.moving();
    }

    /**
     * Novidades has no hull stick: dragging is a camera gesture and the unit only walks to a
     * destination ordered by a tap, so neither the touch stick nor a gamepad steers it there.
     */
    private boolean steersUnit(){
        return !TestNewFeaturesMode.active() && directSteering();
    }

    /** Writes the steering vector into {@code out}: the stick when it is live, otherwise the gamepad. */
    public Vec2 directVector(Vec2 out){
        if(analogActive){
            out.set(analogVector);
        }else{
            ControllerInput.movement(out);
        }
        return out;
    }

    /**
     * Keeps the hull inside the camera while it is steered directly.
     *
     * <p>The camera only moves once the hull leaves a box in the middle of the screen, and then
     * by exactly the overshoot (it used to ease in with a 0.25 lerp per frame, so the hull ran
     * ahead of the view). A camera the player dragged or pinched stays where it was put
     * ({@link #cameraHeld}) until the stick is touched again - or until the hull leaves the
     * view while no other finger is on the screen, so the ship is never steered blind.</p>
     */
    protected void followCameraBox(Posc unit){
        if(!releaseHeldCamera(unit)) return;
        Vec2 cameraPos = Core.camera.position;
        float limitX = Core.camera.width * 0.28f, limitY = Core.camera.height * 0.28f;
        cameraPos.set(CameraGestures.followBox(cameraPos.x, unit.getX(), limitX), CameraGestures.followBox(cameraPos.y, unit.getY(), limitY));
    }

    /** @return whether the follow camera may move this frame; drops a stale manual hold first. */
    private boolean releaseHeldCamera(Posc unit){
        if(!cameraHeld) return true;
        int fingers = (Core.input.isTouched(0) ? 1 : 0) + (Core.input.isTouched(1) ? 1 : 0) + (Core.input.isTouched(2) ? 1 : 0);
        if(fingers <= 1 && !Core.camera.bounds(Tmp.r1).contains(unit.getX(), unit.getY())){
            cameraHeld = false;
            return true;
        }
        return false;
    }

    /** Current thing being shot at. */
    public @Nullable Teamc target;
    /** Payload target being moved to. Can be a position (for dropping), or a unit/block. */
    public @Nullable Position payloadTarget;
    /** Unit last tapped, or null if last tap was not on a unit. */
    public @Nullable Unit unitTapped;
    /** Control building last tapped. */
    public @Nullable Building buildingTapped;

    {
        Events.on(UnitDestroyEvent.class, e -> {
            if(e.unit != null && e.unit.isPlayer() && e.unit.getPlayer().isLocal() && e.unit.type.weapons.contains(w -> w.bullet.killShooter)){
                manualShooting = false;
            }
        });
    }

    //region utility methods

    /** Check and assign targets for a specific position. */
    void checkTargets(float x, float y){
        if(player.dead()) return;

        Unit unit = Units.closestEnemy(player.team(), x, y, 20f, u -> !u.dead);

        if(unit != null && player.unit().type.canAttack){
            LocalMiningOrder.cancel(player.unit());
            target = unit;
        }else{
            Building tile = world.buildWorld(x, y);

            if((tile != null && (player.team() != tile.team && (tile.team != Team.derelict || state.rules.coreCapture)) && player.unit().type.canAttack) || (tile != null && player.unit().type.canHeal && tile.team == player.team() && tile.damaged())){
                LocalMiningOrder.cancel(player.unit());
                target = tile;
            }
        }
    }

    /** Returns whether this tile is in the list of plans, or at least colliding with one. */
    boolean hasPlan(Tile tile){
        return getPlan(tile) != null;
    }

    /** Returns whether this block overlaps any selection plans. */
    boolean checkOverlapPlacement(int x, int y, Block block){
        r2.setSize(block.size * tilesize);
        r2.setCenter(x * tilesize + block.offset, y * tilesize + block.offset);

        for(var plan : selectPlans){
            Tile other = plan.tile();

            if(other == null || plan.breaking) continue;

            r1.setSize(plan.block.size * tilesize);
            r1.setCenter(other.worldx() + plan.block.offset, other.worldy() + plan.block.offset);

            if(r2.overlaps(r1)){
                return true;
            }
        }

        if(!player.dead()){
            for(var plan : player.unit().plans()){
                Tile other = world.tile(plan.x, plan.y);

                if(other == null || plan.breaking) continue;

                r1.setSize(plan.block.size * tilesize);
                r1.setCenter(other.worldx() + plan.block.offset, other.worldy() + plan.block.offset);

                if(r2.overlaps(r1)){
                    return true;
                }
            }
        }

        return false;
    }

    /** Returns the selection plan that overlaps this tile, or null. */
    BuildPlan getPlan(Tile tile){
        r2.setSize(tilesize);
        r2.setCenter(tile.worldx(), tile.worldy());

        for(var plan : selectPlans){
            Tile other = plan.tile();

            if(other == null) continue;

            if(!plan.breaking){
                r1.setSize(plan.block.size * tilesize);
                r1.setCenter(other.worldx() + plan.block.offset, other.worldy() + plan.block.offset);

            }else{
                r1.setSize(other.block().size * tilesize);
                r1.setCenter(other.worldx() + other.block().offset, other.worldy() + other.block().offset);
            }

            if(r2.overlaps(r1)) return plan;
        }
        return null;
    }

    void removePlan(BuildPlan plan){
        selectPlans.remove(plan, true);
        if(!plan.breaking){
            removals.add(plan);
        }
    }

    boolean isLinePlacing(){
        return mode == placing && lineMode && Mathf.dst(lineStartX * tilesize, lineStartY * tilesize, Core.input.mouseWorld().x, Core.input.mouseWorld().y) >= 3 * tilesize;
    }

    boolean isAreaBreaking(){
        return mode == breaking && lineMode && Mathf.dst(lineStartX * tilesize, lineStartY * tilesize, Core.input.mouseWorld().x, Core.input.mouseWorld().y) >= 2 * tilesize;
    }

    //endregion
    //region UI and drawing

    @Override
    public void buildPlacementUI(Table table){
        table.left().margin(0f).defaults().size(48f);

        table.button(Icon.hammer, Styles.clearNoneTogglei, () -> {
            mode = mode == breaking ? block == null ? none : placing : breaking;
            lastBlock = block;
        }).update(l -> l.setChecked(mode == breaking)).name("breakmode");

        //diagonal swap button
        table.button(Icon.diagonal, Styles.clearNoneTogglei, () -> {
            Core.settings.put("swapdiagonal", !Core.settings.getBool("swapdiagonal"));
        }).update(l -> l.setChecked(Core.settings.getBool("swapdiagonal")));

        //rotate button
        table.button(Icon.right, Styles.clearNoneTogglei, () -> {
            if(block != null && block.rotate){
                rotation = Mathf.mod(rotation + 1, 4);
            }else{
                rebuildMode = !rebuildMode;
                block = null;
                mode = none;
            }
        }).update(i -> {
            boolean arrow = block != null && block.rotate;

            i.getImage().setRotationOrigin(!arrow ? 0 : rotation * 90, Align.center);
            i.getStyle().imageUp = arrow ? Icon.right : Icon.copy;
            i.setChecked(!arrow && rebuildMode);
        });

        //confirm button
        table.button(Icon.ok, Styles.clearNoneTogglei, () -> {
            if(rebuildMode){
                rebuildMode = false;
            }else if(!player.dead()){
                confirmSelectedPlans();
            }
        }).visible(() -> !selectPlans.isEmpty() || rebuildMode).update(i -> {
            i.getStyle().imageUp = rebuildMode ? Icon.wrench : Icon.ok;
            i.setChecked(rebuildMode);
            i.setDisabled(() -> player.dead());

        }).name("confirmplace");
    }

    /** Hands every selected plan to the player's unit, exactly like the confirm button does. */
    private void confirmSelectedPlans(){
        for(BuildPlan plan : selectPlans){
            Tile tile = plan.tile();

            //actually place/break all selected blocks
            if(tile != null){
                if(!plan.breaking){
                    if(validPlace(plan.x, plan.y, plan.block, plan.rotation, null, true)){
                        BuildPlan other = getPlan(plan.x, plan.y, plan.block.size, null);
                        BuildPlan copy = plan.copy();
                        plan.block.onNewPlan(copy);

                        if(other == null){
                            player.unit().addBuild(copy);
                            sharePlanWithBuilders(copy);
                        }else if(!other.breaking && other.x == plan.x && other.y == plan.y && other.block.size == plan.block.size){
                            player.unit().plans().remove(other);
                            player.unit().addBuild(copy);
                            sharePlanWithBuilders(copy);
                        }
                    }

                    rotation = plan.rotation;
                }else{
                    tryBreakBlock(tile.x, tile.y);
                }
            }
        }

        //move all current plans to removal array so they fade out
        removals.addAll(selectPlans.select(r -> !r.breaking));
        selectPlans.clear();
        selecting = false;
        placementMoveArmed = false;
        lastPlaced = null;
        pendingTransportStart = null;
    }

    /** Queues the transport line from the first placed plan to the reachable edge tile of {@code dest}. */
    private void autoTransportLine(BuildPlan start, Building dest){
        addTransportPlans(start, transportLinePlans(start, dest.tileX(), dest.tileY(), dest.block.size));
    }

    /** Adds generated line plans to the selection queue, retargeting the already-placed start tile. */
    private void addTransportPlans(BuildPlan start, Seq<BuildPlan> plans){
        if(plans.isEmpty()){
            selectPlans.remove(start, true);
            return;
        }
        for(BuildPlan plan : plans){
            if(plan.x == start.x && plan.y == start.y){
                start.rotation = plan.rotation;
            }else if(getPlan(plan.x, plan.y, start.block.size, null) == null){
                selectPlans.add(plan);
            }
        }
    }

    /** Confirms any selected plans, then sends the player's unit to build its nearest queued construction. */
    private boolean buildNearestPlan(){
        if(!selectPlans.isEmpty() && !player.dead()) confirmSelectedPlans();
        return TestFeaturesMoveControl.orderToNearestPlan(player.unit());
    }

    public boolean showCancel(){
        return !player.dead() && (player.unit().isBuilding() || block != null || mode == breaking || !selectPlans.isEmpty()) && !ui.consolefrag.shown();
    }

    @Override
    public void cancelPlacement(){
        if(!player.dead()){
            player.unit().clearBuilding();
        }
        selectPlans.clear();
        placementMoveArmed = false;
        lastPlaced = null;
        pendingTransportStart = null;
        mode = none;
        block = null;
    }

    @Override
    public void togglePlacementPause(){
        isBuilding = !isBuilding;
    }

    @Override
    public void rotatePlacement(){
        if(block != null && block.rotate) rotation = Mathf.mod(rotation + 1, 4);
        if(!selectPlans.isEmpty()){
            rotatePlans(selectPlans, 1);
            if(placementAnchorPlan() != null) rotation = placementAnchorPlan().rotation;
        }
    }

    @Override
    public BuildPlan placementAnchorPlan(){
        return lastPlaced != null && !lastPlaced.breaking && selectPlans.contains(lastPlaced) ? lastPlaced : null;
    }

    /** @return whether there are queued plans the floating menu's CONSTRUIR button can send to the unit. */
    @Override
    public boolean canConfirmPlacement(){
        return !player.dead() && !selectPlans.isEmpty();
    }

    /** Confirms the queued plans (same as the check button of the placement UI). */
    @Override
    public void confirmPlacement(){
        if(!player.dead() && !selectPlans.isEmpty()){
            confirmSelectedPlans();
        }
    }

    @Override
    public void deselectAndBuild(){
        if(player.dead()) return;

        //drop the armed block without cancelling the queued plans, then go build the nearest one
        placementMoveArmed = false;
        block = null;
        mode = none;
        buildNearestPlan();
    }

    @Override
    public void buildUI(Group group){

        group.fill(t -> {
            //the compact HUD keeps these attached to the build icon, so only the classic layout needs them here
            t.visible(() -> showCancel() && !HudFragment.compactHudActive());
            t.bottom().left();
            t.button(Icon.cancel, Styles.cleari, this::cancelPlacement).width(155f/2f).height(50f).margin(12f);

            t.button(Icon.pause, Styles.clearTogglei, this::togglePlacementPause).width(155f/2f).checked(b -> {
                boolean paused = !isBuilding;
                b.getStyle().imageUp = !paused ? Icon.pause : Icon.play;
                return paused;
            }).height(50f).margin(12f);
        });

        group.fill(t -> {
            //Battle royale has no command palette: the squad fights on its own.
            t.visible(() -> !BattleRoyaleMode.active() && !HudFragment.compactHudActive()
                && !ui.consolefrag.shown()
                && !(state.isEditor() && Core.settings.getBool("editor-blocks-shown")));
            t.bottom().left();

            t.button("@command.queue", Icon.rightOpen, Styles.clearTogglet, () -> {
                queueCommandMode = !queueCommandMode;
            }).width(155f).height(48f).margin(12f).checked(b -> queueCommandMode).visible(() -> commandMode).row();

            t.button("@command", Icon.units, Styles.clearTogglet, () -> {
                commandMode = !commandMode;
                if(commandMode){
                    block = null;
                    rebuildMode = false;
                    mode = none;
                }
            }).width(155f).height(48f).margin(12f).checked(b -> commandMode).visible(() -> !control.input.logicHideHud).row();

            t.spacerY(() -> showCancel() ? 50f : 0f).row();

            //the dorsal module bar owns the bottom-left corner, so the command buttons are a
            //column above it: the stack is pinned to the bottom, and this spacer sits between the
            //buttons and the inset below, so it lifts them clear of the module cells
            t.spacerY(() -> mobile && ui.hudfrag != null ? ui.hudfrag.moduleBarHeight() + 12f : 0f).row();

            //for better looking insets
            t.rect((x, y, w, h) -> {
                if(Core.scene.marginBottom > 0){
                    Styles.black6.draw(x, 0, w, y);
                }
            }).fillX().row();
        });


    }

    @Override
    public void drawBottom(){
        Lines.stroke(1f);

        //draw plans about to be removed
        for(BuildPlan plan : removals){
            Tile tile = plan.tile();

            if(tile == null) continue;

            plan.animScale = Mathf.lerpDelta(plan.animScale, 0f, 0.2f);

            if(plan.breaking){
                drawSelected(plan.x, plan.y, tile.block(), Pal.remove);
            }else{
                plan.block.drawPlan(plan, allPlans, true);
            }
        }

        Draw.mixcol();
        Draw.color(Pal.accent);

        //Draw lines
        if(lineMode){
            int tileX = tileX(Core.input.mouseX());
            int tileY = tileY(Core.input.mouseY());

            if(mode == placing && block != null){
                //draw placing
                for(int i = 0; i < linePlans.size; i++){
                    BuildPlan plan = linePlans.get(i);
                    if(i == linePlans.size - 1 && plan.block.rotate && plan.block.drawArrow){
                        drawArrow(block, plan.x, plan.y, plan.rotation);
                    }
                    plan.block.drawPlan(plan, allPlans, validPlace(plan.x, plan.y, plan.block, plan.rotation) && getPlan(plan.x, plan.y, plan.block.size, null) == null);
                    drawSelected(plan.x, plan.y, plan.block, Pal.accent);
                }
                linePlans.each(this::drawOverPlan);
            }else if(mode == breaking){
                drawBreakSelection(lineStartX, lineStartY, tileX, tileY);
            }
        }

        Draw.reset();
    }

    @Override
    public void drawTop(){
        if(mode == rebuildSelect){
            drawRebuildSelection(lineStartX, lineStartY, lastLineX, lastLineY);
        }
    }

    @Override
    public void drawOverSelect(){
        //draw list of plans
        for(BuildPlan plan : selectPlans){
            Tile tile = plan.tile();

            if(tile == null) continue;

            if((!plan.breaking && validPlace(tile.x, tile.y, plan.block, plan.rotation))
            || (plan.breaking && validBreak(tile.x, tile.y))){
                plan.animScale = Mathf.lerpDelta(plan.animScale, 1f, 0.2f);
            }else{
                plan.animScale = Mathf.lerpDelta(plan.animScale, 0.6f, 0.1f);
            }

            Tmp.c1.set(Draw.getMixColor());

            if(!plan.breaking && plan == lastPlaced && plan.block != null){
                Draw.mixcol();
                if(plan.block.rotate && plan.block.drawArrow) drawArrow(plan.block, tile.x, tile.y, plan.rotation);
            }

            Draw.reset();
            drawPlan(plan);
            if(!plan.breaking){
                drawOverPlan(plan);
            }

            //draw last placed plan
            if(!plan.breaking && plan == lastPlaced && plan.block != null){
                int rot = plan.block.planRotation(plan.rotation);
                boolean valid = validPlace(tile.x, tile.y, plan.block, rot);
                Draw.mixcol();
                plan.block.drawPlace(tile.x, tile.y, rot, valid);

                drawOverlapCheck(plan.block, tile.x, tile.y, valid);
            }
        }

        //draw targeting crosshair
        if(target != null && !state.isEditor() && !manualShooting){
            if(target != lastTarget){
                crosshairScale = 0f;
                lastTarget = target;
            }

            crosshairScale = Mathf.lerpDelta(crosshairScale, 1f, 0.2f);

            Drawf.target(target.getX(), target.getY(), 7f * Interp.swingIn.apply(crosshairScale), Pal.remove);
        }

        Draw.reset();
    }

    @Override
    protected void drawPlan(BuildPlan plan){
        if(plan.tile() == null) return;
        bplan.animScale = plan.animScale = Mathf.lerpDelta(plan.animScale, 1f, 0.1f);

        if(plan.breaking){
            drawSelected(plan.x, plan.y, plan.tile().block(), Pal.remove);
        }else{
            plan.block.drawPlan(plan, allPlans, validPlace(plan.x, plan.y, plan.block, plan.rotation));
            drawSelected(plan.x, plan.y, plan.block, Pal.accent);
        }
    }

    //endregion
    //region input events, overrides

    @Override
    public boolean isRebuildSelecting(){
        return rebuildMode;
    }

    @Override
    protected int schemOriginX(){
        Tmp.v1.setZero();
        selectPlans.each(r -> Tmp.v1.add(r.drawx(), r.drawy()));
        return World.toTile(Tmp.v1.scl(1f / selectPlans.size).x);
    }

    @Override
    protected int schemOriginY(){
        Tmp.v1.setZero();
        selectPlans.each(r -> Tmp.v1.add(r.drawx(), r.drawy()));
        return World.toTile(Tmp.v1.scl(1f / selectPlans.size).y);
    }

    @Override
    public boolean isPlacing(){
        return super.isPlacing() && mode == placing;
    }

    @Override
    public boolean isBreaking(){
        return mode == breaking;
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, KeyCode button){
        if(state.isMenu() || locked()) return false;

        down = true;

        if(player.dead()) return false;

        //get tile on cursor
        Tile cursor = tileAt(screenX, screenY);

        float worldx = Core.input.mouseWorld(screenX, screenY).x, worldy = Core.input.mouseWorld(screenX, screenY).y;

        //ignore off-screen taps
        if(cursor == null || Core.scene.hasMouse(screenX, screenY)) return false;

        //only begin selecting if the tapped block is a plan
        selecting = hasPlan(cursor) && !commandMode;

        //call tap events
        if(pointer == 0 && !selecting){
            if(rebuildMode && block == null){
                mode = rebuildSelect;

                int tileX = tileX(screenX);
                int tileY = tileY(screenY);
                lineStartX = tileX;
                lineStartY = tileY;
                lastLineX = tileX;
                lastLineY = tileY;
            }else if(!tryTapPlayer(worldx, worldy) && Core.settings.getBool("keyboard")
                //8x8: a tap never makes the unit shoot. Only the analog stick moves it
                //and the modules pick their own targets.
                && !BattleRoyaleMode.active()){
                //touch down no longer shoots in keyboard mode either (autotarget still fires)
            }
        }

        return false;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, KeyCode button){
        lastZoom = renderer.getScale();

        if(!Core.input.isTouched()){
            down = false;
        }

        manualShooting = false;
        selecting = false;

        //place down a line if in line mode
        if(lineMode){
            int tileX = tileX(screenX);
            int tileY = tileY(screenY);

            if(mode == placing && isPlacing()){
                flushSelectPlans(linePlans);
                Events.fire(new LineConfirmEvent());
            }else if(mode == breaking){
                removeSelection(lineStartX, lineStartY, tileX, tileY, true);
            }

            lineMode = false;
        }else if(mode == rebuildSelect){
            rebuildArea(lineStartX, lineStartY, lastLineX, lastLineY);
            mode = none;
        }else if(!player.dead()){
            Tile tile = tileAt(screenX, screenY);

            tryDropItems(tile == null ? null : tile.build, Core.input.mouseWorld(screenX, screenY).x, Core.input.mouseWorld(screenX, screenY).y);
        }

        //select some units
        selectUnitsRect();

        return false;
    }

    @Override
    public boolean longPress(float x, float y){
        if(state.isMenu()|| player.dead() || locked()) return false;

        //get tile on cursor
        Tile cursor = tileAt(x, y);

        if(Core.scene.hasMouse(x, y)) return false;

        //handle long tap when player isn't building
        if(mode == none){
            Vec2 pos = Core.input.mouseWorld(x, y);

            //8x8: a long press is not a manual-aim gesture here. Touching the screen never
            //aims or fires the unit; the stick moves it and the modules fire on their own.
            if(BattleRoyaleMode.active()){
                //the dropped-module info tooltip was removed: a long press is just a selection
                //ping again, and a short tap is the only way to install a module
                if(!state.isPaused()) Fx.select.at(pos);
                return false;
            }

            if(commandMode){

                //long press begins rect selection.
                commandRect = true;
                commandRectX = input.mouseWorldX();
                commandRectY = input.mouseWorldY();

            }else{

                if(player.unit() instanceof Payloadc pay){
                    Unit target = Units.closest(player.team(), pos.x, pos.y, 8f, u -> u.isAI() && u.isGrounded() && pay.canPickup(u) && u.within(pos, u.hitSize + 8f));
                    if(target != null){
                        payloadTarget = target;
                    }else{
                        Building build = world.buildWorld(pos.x, pos.y);

                        if(build != null && build.team == player.team() && (pay.canPickup(build) || build.getPayload() != null && pay.canPickupPayload(build.getPayload()))){
                            payloadTarget = build;
                        }else if(pay.hasPayload()){
                            //drop off at position
                            payloadTarget = new Vec2(pos);
                        }else{
                            //touch-and-hold no longer manual-shoots: autotarget/modules still fire
                            this.target = null;
                        }
                    }
                }else{
                    //touch-and-hold no longer manual-shoots (see above)
                    this.target = null;
                }
            }

            if(!state.isPaused()) Fx.select.at(pos);
        }else{

            //ignore off-screen taps
            if(cursor == null) return false;

            //remove plan if it's there
            //long pressing enables line mode otherwise
            lineStartX = cursor.x;
            lineStartY = cursor.y;
            lastLineX = cursor.x;
            lastLineY = cursor.y;
            lineMode = true;

            if(mode == breaking){
                if(!state.isPaused()) Fx.tapBlock.at(cursor.worldx(), cursor.worldy(), 1f);
            }else if(block != null){
                updateLine(lineStartX, lineStartY, cursor.x, cursor.y);
                if(!state.isPaused()) Fx.tapBlock.at(cursor.worldx() + block.offset, cursor.worldy() + block.offset, block.size);
            }
        }

        return false;
    }

    @Override
    public boolean tap(float x, float y, int count, KeyCode button){
        if(state.isMenu() || lineMode || locked()) return false;

        //only a drag from the ship drops its cargo. A tap handled below never reaches touchUp, which
        //would otherwise leave the drop armed: the next drag threw the cargo away instead of panning
        droppingItem = false;

        float worldx = Core.input.mouseWorld(x, y).x, worldy = Core.input.mouseWorld(x, y).y;

        //an order armed on the command tablet owns this tap (the tablet reads it itself): the
        //map under it must not open a building or move the unit as well
        if(ui != null && ui.hudfrag != null && ui.hudfrag.awaitingMapOrder() && !Core.scene.hasMouse(x, y)) return true;

        //a tap on a building's own tiles opens its config, before unit/build-plan handling can
        //swallow the tap (Novidades move taps included); taps on the player unit itself still
        //select the unit first, and taps on mineable ore still mine. The hit test is
        //InputHandler.tapBuilding (no margin around the footprint). A quick second tap on the
        //same spot arrives as count 2 and is still a tap on that building.
        //While a popup is open, a tap on the empty map just closes it.
        if(count <= 2 && !isPlacing() && mode != breaking && !Core.scene.hasMouse(x, y) && !TestFeaturesMoveControl.awaitingCommandDestination()
            //with MOVE armed the building is the destination, not something to open
            && !TestFeaturesMoveControl.awaitingDestination()){
            Tile tapTile = tileAt(x, y);
            boolean mineable = tapTile != null && canMine(tapTile);
            Building visual = tapBuilding(worldx, worldy);
            if(visual != null && !mineable && !canTapPlayer(worldx, worldy)){
                // The second tap of a double tap must not undo the first.
                if(count == 2 && config.isShown() && config.getSelected() == visual) return true;
                if(tileTapped(visual)) return true;
            }
            if(config.isShown()){
                config.hideConfig();
                return true;
            }
        }

        //Novidades: tapping the unit selects it and toggles the bottom module bar on Android;
        //tapping a destination afterwards sends it there. Dragging never moves the unit in that
        //mode - it only pans the camera.
        boolean tappedUnit = TestFeaturesMoveControl.tappedUnit(x, y, count);
        boolean wasAwaitingDestination = TestFeaturesMoveControl.awaitingDestination();
        if(TestFeaturesMoveControl.handleTap(x, y, count)){
            if(tappedUnit && !wasAwaitingDestination && ui != null && HudFragment.compactHudActive()){
                ui.hudfrag.toggleCompactModuleBar();
            }
            return true;
        }

        //No fixed-camera mode on touch: its switch and MOVE lived in the x86-only command tablet.
        //A tap on an ally selects it and opens its bar (tapCommandUnit below), whose Move orders it.

        //8x8: a short tap on a dropped module installs it. Double tap (possession) and
        //triple tap (ping) keep their original behaviour.
        if(BattleRoyaleMode.active() && count == 1 && !Core.scene.hasMouse(x, y)
            && LootInput.tryInstall(worldx, worldy, count, true)){
            return true;
        }

        //get tile on cursor
        Tile cursor = tileAt(x, y);

        //ignore off-screen taps
        if(cursor == null || Core.scene.hasMouse(x, y)) return false;

        //free transport destination armed from the menu: this tap ends the line there,
        //connected to nothing - the line builds ready for a future connection
        if(pendingTransportStart != null && mode == placing && isPlacing()
            && block == pendingTransportStart.block && selectPlans.contains(pendingTransportStart)){
            addTransportPlans(pendingTransportStart, transportLinePlans(pendingTransportStart, cursor.x, cursor.y, 0));
            pendingTransportStart = null;
            return true;
        }

        Call.tileTap(player, cursor);

        Tile linked = cursor.build == null ? cursor : cursor.build.tile;

        //8x8: a tap only pings (three fingers) - it does not pick a shooting target, which
        //is what makes a tap fire in the other modes.
        if(!player.dead() && !BattleRoyaleMode.active()){
            checkTargets(worldx, worldy);
        }

        //remove if plan present
        if(hasPlan(cursor) && !commandMode){
            removePlan(getPlan(cursor));
        }else if(mode == placing && isPlacing() && validPlace(cursor.x, cursor.y, block, rotation) && !checkOverlapPlacement(cursor.x, cursor.y, block)){
            //add to selection queue if it's a valid place position
            boolean firstPlan = true;
            for(BuildPlan plan : selectPlans){
                if(isTransportLineBlock(plan.block)){
                    firstPlan = false;
                    break;
                }
            }
            selectPlans.add(lastPlaced = new BuildPlan(cursor.x, cursor.y, rotation, block, block.nextConfig()));
            //first tile of an item/liquid transport line: offer the player's finished
            //constructions as destinations; choosing one queues the whole line at once
            if(firstPlan && isTransportLineBlock(block)){
                BuildPlan start = lastPlaced;
                new TransportDestinationDialog(cursor.x, cursor.y, block, dest -> {
                    if(dest == null) pendingTransportStart = start;
                    else autoTransportLine(start, dest);
                }).show();
            }
        }else if(mode == breaking && validBreak(linked.x,linked.y) && !hasPlan(linked)){
            //add to selection queue if it's a valid BREAK position
            selectPlans.add(new BuildPlan(linked.x, linked.y));
        }else if(selectedUnits.size > 0 || commandBuildings.size > 0){
            //handle selecting units with command mode
            commandTap(x, y, queueCommandMode);
        }else if(selectedCommandUnit(worldx, worldy) != null){
            //single tap on a commandable unit selects it, no command mode needed
            tapCommandUnit();
        }else if(count == 3 && net.active()){
            Call.pingLocation(Vars.player, worldx, worldy, null);
        }else{
            //control units (double-tap possession is disabled: a second tap is just another single tap)
            unitTapped = selectedUnit();
            buildingTapped = selectedControlBuild();

            //tap on another area: confirm the placed plans and send the unit to build the nearest one
            if(!isPlacing() && mode != breaking && linked.build == null && !player.dead() && !canTapPlayer(worldx, worldy) && !checkConfigTap()
                && buildNearestPlan()){
                return false;
            }

            //mining only stops for another command (a route, an attack target, a new ore):
            //a plain tap - on the hull (HUD toggle) or on empty ground - never cancels it
            if(!tryRepairDerelict(cursor) && !canTapPlayer(worldx, worldy) && !checkConfigTap() && !tileTapped(linked.build) && mode == none && !Core.settings.getBool("doubletapmine")){
                tryBeginMine(cursor);
            }
        }

        return false;
    }

    @Override
    public void updateState(){
        super.updateState();

        if(state.isMenu()){
            selectPlans.clear();
            placementMoveArmed = false;
            lastPlaced = null;
            removals.clear();
            mode = none;
            manualShooting = false;
            payloadTarget = null;
        }
    }

    @Override
    public void reset(){
        super.reset();
        placementMoveArmed = false;
        lastPlaced = null;
        manualShooting = down = false;
        analogActive = false;
        analogVector.setZero();
        aimActive = false;
        aimVector.setZero();
    }

    @Override
    public void getSyncedPlans(Seq<BuildPlan> out){
        super.getSyncedPlans(out);
        for(var plan : selectPlans){
            if(!plan.breaking){
                out.add(plan);
            }
        }
    }

    @Override
    public void update(){
        super.update();

        boolean locked = locked();

        if(!commandMode){
            queueCommandMode = false;
        }else{
            mode = none;
        }

        //cannot rebuild and place at the same time
        if(block != null){
            rebuildMode = false;
        }

        if(player.dead()){
            mode = none;
            manualShooting = false;
            payloadTarget = null;
        }

        if(locked || block != null || scene.hasField()){
            commandMode = false;
        }

        //validate commanding units
        selectedUnits.removeAll(u -> !u.allowCommand() || !u.isValid() || u.team != player.team());

        if(!commandMode){
            commandBuildings.clear();
            selectedUnits.clear();
        }

        //zoom camera. On desktop the wheel is read from the zoom binding; on touch devices
        //it is handled in scrolled() instead, because the Android backend puts a vertical
        //wheel in the X component of the scroll event while KeyCode.scroll reads Y.
        if(!mobile && !locked && !scene.hasKeyboard() && !scene.hasScroll()
            && Math.abs(Core.input.axisTap(Binding.zoom)) > 0 && !Core.input.keyDown(Binding.rotatePlaced)
            && (Core.input.keyDown(Binding.diagonalPlacement)
            || ((!player.isBuilder() || !isPlacing() || !block.rotate) && selectPlans.isEmpty()))){
            zoomStepAt(Core.input.mouseX(), Core.input.mouseY(), Core.input.axisTap(Binding.zoom));
        }

        if(!Core.settings.getBool("keyboard") && !locked && !scene.hasKeyboard()){
            //move camera around
            float camSpeed = 6f;
            //a connected controller reports the same axes: its left stick pans the view when
            //the hull is not being steered by it
            ControllerInput.movement(Tmp.v2);
            Vec2 delta = Tmp.v1.setZero().add(
                Core.input.axis(Binding.moveX) + (steersUnit() ? 0f : Tmp.v2.x),
                Core.input.axis(Binding.moveY) + (steersUnit() ? 0f : Tmp.v2.y)
            ).nor().scl(Time.delta * camSpeed);
            Core.camera.position.add(delta);
            if(!delta.isZero()){
                spectating = null;
            }
        }

        if(Core.settings.getBool("keyboard")){
            if(Core.input.keyRelease(Binding.select)){
                player.shooting = false;
            }

            if(player.shooting && !canShoot()){
                player.shooting = false;
            }
        }

        if(!player.dead() && !state.isPaused() && !locked){
            updateMovement(player.unit());
        }

        //reset state when not placing
        if(mode == none){
            lineMode = false;
        }

        if(lineMode && mode == placing && block == null){
            lineMode = false;
        }

        //if there is no mode and there's a recipe, switch to placing
        if(block != null && mode == none){
            mode = placing;
        }

        if(block == null && mode == placing){
            mode = none;
        }

        if(mode == rebuildSelect && block != null){
            mode = none;
        }

        if(!rebuildMode && mode == rebuildSelect){
            mode = none;
        }

        if(mode == rebuildSelect){
            lastLineX = rawTileX();
            lastLineY = rawTileY();
            autoPan();
        }

        //automatically switch to placing after a new recipe is selected
        if(lastBlock != block && mode == breaking && block != null){
            mode = placing;
            lastBlock = block;
        }

        if(lineMode){
            lineScale = Mathf.lerpDelta(lineScale, 1f, 0.1f);

            //When in line mode, pan when near screen edges automatically
            if(Core.input.isTouched(0)){
                autoPan();
            }

            int lx = tileX(Core.input.mouseX()), ly = tileY(Core.input.mouseY());

            if((lastLineX != lx || lastLineY != ly) && isPlacing()){
                lastLineX = lx;
                lastLineY = ly;
                updateLine(lineStartX, lineStartY, lx, ly);
            }
        }else{
            linePlans.clear();
            lineScale = 0f;
        }

        //remove place plans that have disappeared
        for(int i = removals.size - 1; i >= 0; i--){

            if(removals.get(i).animScale <= 0.0001f){
                removals.remove(i);
                i--;
            }
        }

        if(player.shooting && !player.dead() && (player.unit().activelyBuilding() || player.unit().mining())){
            player.shooting = false;
        }
    }

    protected void autoPan(){
        float screenX = Core.input.mouseX(), screenY = Core.input.mouseY();

        float panX = 0, panY = 0;

        if(screenX <= edgePan){
            panX = -(edgePan - screenX);
        }

        if(screenX >= Core.graphics.getWidth() - edgePan){
            panX = (screenX - Core.graphics.getWidth()) + edgePan;
        }

        if(screenY <= edgePan){
            panY = -(edgePan - screenY);
        }

        if(screenY >= Core.graphics.getHeight() - edgePan){
            panY = (screenY - Core.graphics.getHeight()) + edgePan;
        }

        vector.set(panX, panY).scl((Core.camera.width) / Core.graphics.getWidth());
        vector.limit(maxPanSpeed);

        //pan view
        Core.camera.position.x += vector.x;
        Core.camera.position.y += vector.y;
    }

    @Override
    public boolean pan(float x, float y, float deltaX, float deltaY){
        //measured before any early return, so a drag that resumes later never jumps
        Vec2 drag = dragDelta(x, y, deltaX, deltaY, panDelta);
        if(Core.scene == null || Core.scene.hasDialog() || Core.settings.getBool("keyboard") || locked() || commandRect) return false;

        float scale = Core.camera.width / Core.graphics.getWidth();
        deltaX = drag.x * scale;
        deltaY = drag.y * scale;

        //can't pan in line mode with one finger or while dropping items!
        if((lineMode && !Core.input.isTouched(1)) || droppingItem){
            return false;
        }

        //do not pan with manual shooting enabled
        if(!down || manualShooting) return false;

        //8x8: dragging is a camera gesture only - no plans to shift, and no change to the
        //unit's position. In the other modes a plan under the finger is dragged instead.
        if((selecting || (placementMoveArmed && placementMovable())) && !placementMoveDragged && !BattleRoyaleMode.active()){ //pan all plans
            shiftDeltaX += deltaX;
            shiftDeltaY += deltaY;

            int shiftedX = (int)(shiftDeltaX / tilesize);
            int shiftedY = (int)(shiftDeltaY / tilesize);

            if(Math.abs(shiftedX) > 0 || Math.abs(shiftedY) > 0){
                for(var plan : selectPlans){
                    if(plan.breaking) continue; //don't shift removal plans
                    plan.x += shiftedX;
                    plan.y += shiftedY;
                }

                shiftDeltaX %= tilesize;
                shiftDeltaY %= tilesize;
            }
        }else{
            //pan the camera 1:1 with the finger (clamped to the map, held against the follow)
            dragCamera(drag.x, drag.y);
        }

        return false;
    }

    @Override
    public boolean panStop(float x, float y, int pointer, KeyCode button){
        shiftDeltaX = shiftDeltaY = 0f;
        return false;
    }

    /**
     * The scene is registered before the game input handler, so a scroll over the map could be
     * swallowed by a stale HUD focus. This processor is inserted first and only yields to a
     * visible dialog, so a mouse wheel over the map always reaches the camera.
     */
    private final InputProcessor wheelZoom = new InputProcessor(){
        @Override
        public boolean scrolled(float amountX, float amountY){
            if(!mobile) return false;
            //Arc's Android backend puts a vertical wheel in X, while desktop/some mice put it in Y
            float wheel = Math.abs(amountY) > Math.abs(amountX) ? amountY : amountX;
            if(wheel == 0f || state.isMenu() || locked() || player == null) return false;
            //a stale HUD scroll focus must not steal the wheel; only a visible dialog does
            arc.scene.ui.Dialog dialog = scene.getDialog();
            if(dialog != null && dialog.isShown()) return false;
            if(Core.input.keyDown(Binding.rotatePlaced)) return false;
            if(!Core.input.keyDown(Binding.diagonalPlacement)
                && (player.isBuilder() && isPlacing() && block != null && block.rotate || !selectPlans.isEmpty())) return false;
            //towards the cursor, at once
            zoomStepAt(Core.input.mouseX(), Core.input.mouseY(), wheel);
            return true;
        }
    };

    @Override
    public void add(){
        super.add();
        Core.input.getInputProcessors().remove(wheelZoom, true);
        Core.input.getInputProcessors().insert(0, wheelZoom);
    }

    /** The pinch is handled by {@link InputHandler#pinch}: anchored between the fingers and applied at once. */
    @Override
    public boolean zoom(float initialDistance, float distance){
        return false;
    }

    //endregion
    //region movement

    protected void updateMovement(Unit unit){
        Rect rect = Tmp.r3;

        UnitType type = unit.type;
        if(type == null) return;

        boolean omni = unit.type.omniMovement;
        boolean allowHealing = type.canHeal;
        boolean validHealTarget = allowHealing && target instanceof Building b && b.isValid() && target.team() == unit.team && b.damaged() && target.within(unit, type.range);
        boolean boosted = (unit instanceof Mechc && unit.isFlying());
        //reset target if:
        // - in the editor, or...
        // - it's both an invalid standard target and an invalid heal target
        if((Units.invalidateTarget(target, unit, type.range) && !validHealTarget) || state.isEditor()){
            target = null;
        }

        targetPos.set(Core.camera.position);

        float attractDst = 15f;
        float speed = unit.speed();
        float range = unit.hasWeapons() ? unit.range() : 0f;
        float mouseAngle = unit.angleTo(unit.aimX(), unit.aimY());
        boolean aimCursor = omni && player.shooting && type.hasWeapons() && !boosted && type.faceTarget;

        if(aimCursor){
            unit.lookAt(mouseAngle);
        }else{
            unit.lookAt(unit.prefRotation());
        }

        //validate payload, if it's a destroyed unit/building, remove it
        if(payloadTarget instanceof Healthc h && !h.isValid()){
            payloadTarget = null;
        }

        if(payloadTarget != null && unit instanceof Payloadc pay){
            targetPos.set(payloadTarget);
            attractDst = 0f;

            if(unit.within(payloadTarget, 3f * Time.delta)){
                if(pay.hasPayload() && (payloadTarget instanceof Vec2 || (payloadTarget instanceof Building b && b.team == player.team() && b.acceptPayload(b, pay.payloads().peek())))){
                    //vec -> dropping something
                    tryDropPayload();
                }else if(payloadTarget instanceof Building build && build.team == unit.team){
                    //building -> picking building up
                    Call.requestBuildPayload(player, build);
                }else if(payloadTarget instanceof Unit other && pay.canPickup(other)){
                    //unit -> picking unit up
                    Call.requestUnitPayload(player, other);
                }

                payloadTarget = null;
            }
        }else{
            payloadTarget = null;
        }

        //direct steering (analog stick or gamepad): the hull answers the input at once, with
        //no camera step in between and no direction smoothing, so the ship feels like it has
        //no delay. The tilt is the throttle: half tilt is half speed.
        boolean direct = steersUnit();
        if(direct){
            directVector(directVec);
            float tilt = Math.min(directVec.len(), 1f);
            movement.set(directVec).setLength(speed * tilt);
            //8x8: the stick is the only way to move, so the camera is locked on the unit while it
            //is being steered (it used to ease in with a 0.25 lerp, trailing the hull).
            //The other modes, star-map sectors included, keep the dead-zone follow, which leaves
            //the middle of the screen free for the finger that is dragging. A camera moved by
            //hand is never pulled back until the stick is touched again (cameraHeld).
            if(BattleRoyaleMode.active()){
                if(releaseHeldCamera(unit)) Core.camera.position.set(unit.getX(), unit.getY());
            }else{
                followCameraBox(unit);
            }
        }else if(LocalMiningOrder.active(unit)){
            movement.setZero();
        }else if(BattleRoyaleMode.active()){
            //8x8: dragging moves the camera alone - the unit is never pulled toward it. With
            //the stick idle the unit simply holds its position; when the stick is tilted the
            //direct branch above moves it instead.
            movement.setZero();
            unit.vel.approachDelta(Vec2.ZERO, unit.speed() * type.accel / 2f);
        }else if(state.rules.sector != null){
            //star-map sectors: dragging only pans the camera; a planned route is the only
            //thing allowed to move the unit
            if(!TestFeaturesMoveControl.steer(unit, movement, speed)){
                movement.setZero();
                unit.vel.approachDelta(Vec2.ZERO, unit.speed() * type.accel / 2f);
            }
        }else if(TestNewFeaturesMode.active()){
            //Novidades: the camera is free and the unit holds position until the player plans a
            //route by tapping it, pressing Move and tapping the stops; the last press sends it.
            if(!TestFeaturesMoveControl.steer(unit, movement, speed)){
                movement.setZero();
                unit.vel.approachDelta(Vec2.ZERO, unit.speed() * type.accel / 2f);
            }
        }else{
            //original control: drag the map, the hull chases the middle of the screen
            movement.set(targetPos).sub(player).limit(speed);
            movement.setAngle(Mathf.slerp(movement.angle(), unit.vel.angle(), 0.05f));

            if(player.within(targetPos, attractDst)){
                movement.setZero();
                unit.vel.approachDelta(Vec2.ZERO, unit.speed() * type.accel / 2f);
            }
        }

        unit.hitbox(rect);
        rect.grow(4f);

        if(direct){
            //a fully tilted stick reads as a boost, like a held boost key
            player.boosting = directVec.len() > 0.9f;
        }else if(BattleRoyaleMode.active()){
            //dragging never boosts the unit in 8x8: the camera and the unit are independent
            player.boosting = false;
        }else if(TestNewFeaturesMode.active()){
            //the ordered walk is deliberately plain movement: no boost from camera gestures
            player.boosting = false;
        }else{
            player.boosting = collisions.overlapsTile(rect, EntityCollisions::solid) || !unit.within(targetPos, 85f);
        }

        steerToMine(unit, movement);
        unit.movePref(movement);

        //update shooting if not building + not mining
        if(!unit.activelyBuilding() && unit.mineTile == null && !state.isEditor()){

            //the right stick aims, at the hull's own range: a manual module fires exactly
            //where the stick points, which is the desktop mouse behaviour on a controller
            Vec2 stickAim = ControllerInput.aim();
            boolean controllerFire = ControllerInput.firing();

            //autofire targeting
            //8x8: the right-hand stick aims and fires the damage weapons. Healing modules
            //self-target allies in Weapon.update and ignore this aim.
            if(BattleRoyaleMode.active() && aimActive){
                float distance = Math.max(unit.range(), 80f);
                player.shooting = !boosted;
                unit.aim(player.mouseX = unit.x + aimVector.x * distance,
                    player.mouseY = unit.y + aimVector.y * distance, true);
                //twin-stick: the hull faces the aim so non-rotating weapons clear their shoot
                //cone; without this the guns stay pointed along the movement and never fire
                unit.lookAt(player.mouseX, player.mouseY);
            }else if(BattleRoyaleMode.active()){
                //no finger on the aim stick: damage weapons hold fire; healing still self-targets
                player.shooting = false;
            }else if(manualShooting || (TestNewFeaturesMode.active() && TestNewFeaturesMode.testShoot)){
                player.shooting = !boosted;
                unit.aim(player.mouseX = Core.input.mouseWorldX(), player.mouseY = Core.input.mouseWorldY(), true);
            }else if(stickAim != null || controllerFire){
                //controller: the aim point is the stick direction, and the face button fires
                float distance = Math.max(unit.range(), 80f);
                player.shooting = !boosted && (controllerFire || stickAim != null);
                if(stickAim != null){
                    unit.aim(player.mouseX = unit.x + stickAim.x * distance,
                        player.mouseY = unit.y + stickAim.y * distance, true);
                }else{
                    unit.aim(player.mouseX = Core.input.mouseWorldX(), player.mouseY = Core.input.mouseWorldY(), true);
                }
            }else if(target == null){
                player.shooting = false;
                //8x8: the modules pick their own targets. The type's canAttack was computed
                //when the content was made, so it knows nothing about the dorsal modules the
                //pilot mounted later - the live mounts are what count there.
                boolean canShoot = unit.type.canAttack
                    || (BattleRoyaleMode.active() && unit.hasMountedGun());
                if(Core.settings.getBool("autotarget") && !(player.unit() instanceof BlockUnitUnit u && u.tile() instanceof ControlBlock c && !c.shouldAutoTarget())){
                    if(canShoot){
                        target = Units.closestTarget(unit.team, unit.x, unit.y, range, u -> u.checkTarget(type.targetAir, type.targetGround), u -> type.targetGround && type.targetBuildingsMobile);
                    }

                    if(allowHealing && target == null){
                        target = Geometry.findClosest(unit.x, unit.y, indexer.getDamaged(player.team()));
                        if(target != null && !unit.within(target, range)){
                            target = null;
                        }
                    }
                }

                //when not shooting, aim at mouse cursor
                //this may be a bad idea, aiming for a point far in front could work better, test it out
                //8x8: a finger on the screen is not an aim point - touching never aims or
                //fires the unit. The stick moves it; the modules pick their own targets.
                if(!BattleRoyaleMode.active()){
                    unit.aim(Core.input.mouseWorldX(), Core.input.mouseWorldY(), true);
                }
            }else{
                Vec2 intercept = player.unit().type.weapons.contains(w -> w.predictTarget) ? Predict.intercept(unit, target, type.weapons.first().bullet) : Tmp.v1.set(target);

                player.mouseX = intercept.x;
                player.mouseY = intercept.y;
                player.shooting = !boosted;

                unit.aim(player.mouseX, player.mouseY, true);
            }
        }

        unit.controlWeapons(player.shooting && !boosted);
    }

    //endregion
}

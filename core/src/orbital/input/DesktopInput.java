package orbital.input;

import arc.*;
import arc.Graphics.*;
import arc.Graphics.Cursor.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.input.KeyCode.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.*;
import orbital.content.*;
import orbital.core.*;
import orbital.entities.units.*;
import orbital.game.EventType.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.ui.*;
import orbital.ui.dialogs.TransportDestinationDialog;
import orbital.world.*;

import static arc.Core.*;
import static orbital.Vars.*;
import static orbital.input.PlaceMode.*;

public class DesktopInput extends InputHandler{
    public Vec2 movement = new Vec2();
    /** Current cursor type. */
    public Cursor cursorType = SystemCursor.arrow;
    /** Position where the player started dragging a line. */
    public int selectX = -1, selectY = -1, schemX = -1, schemY = -1;
    /** Preview anchored by a click/tap: it (and the floating menu) must not follow the mouse until confirmed or cancelled. */
    public boolean previewAnchored;
    /** Last known line positions.*/
    public int lastLineX, lastLineY, schematicX, schematicY;
    /** Whether selecting mode is active. */
    public PlaceMode mode;
    /** Animation scale for line. */
    public float selectScale;
    /** Selected build plan for movement. */
    public @Nullable BuildPlan splan;
    /** First tile of a transport line whose free destination the next click will pick. */
    private @Nullable BuildPlan pendingTransportStart;
    /** Whether player is currently deleting removal plans. */
    public boolean deleting = false, shouldShoot = false, panning = false, movedPlan = false;
    /** Mouse pan speed. */
    public float panScale = 0.005f, panSpeed = 4.5f, panBoostSpeed = 15f;
    /** Delta time between consecutive clicks. */
    public long selectMillis = 0;
    /** Previously selected tile. */
    public Tile prevSelected;

    /** Most recently selected control group by index */
    public int lastCtrlGroup;
    /** Time of most recent control group selection */
    public long lastCtrlGroupSelectMillis;

    /** Time of most recent payload pickup/drop key press*/
    public long lastPayloadKeyTapMillis;
    /** Time of most recent payload pickup/drop key hold*/
    public long lastPayloadKeyHoldMillis;

    private float buildPlanMouseOffsetX, buildPlanMouseOffsetY;
    /** Cursor position of the previous frame, for the 1:1 grab of the pan button. */
    private float grabLastX, grabLastY;
    /** Reused drag delta of {@link #pan}. */
    private final Vec2 panDelta = new Vec2();
    private boolean changedCursor, pressedCommandRect;
    /** Renderer scale when the current pinch started; negative while no pinch is in progress. */
    private float lastZoom = -1f;
    /**
     * BlueStacks (the usual x86 Android host) turns a plain mouse wheel notch into a synthetic
     * one-finger swipe: straight down or up from the cursor, with the X coordinate exactly
     * constant, ~270px in ~0.3s. A finger or a mouse drag never keeps X identical, so while a
     * drag stays perfectly vertical its camera motion is held back; any sideways movement
     * releases it as a normal pan, and a short, fast, perfectly vertical swipe becomes one wheel
     * step of zoom instead (see {@link #panStop}).
     */
    private boolean wheelSwipe;
    private float wheelSwipeDy;
    private long wheelSwipeStart;
    private static final long wheelSwipeMaxMillis = 500;
    private static final float wheelSwipeMinPixels = 80f;

    /**
     * @return whether this desktop layout is driven by a touchscreen. x86 Android (Chromebooks,
     * handhelds, emulators) runs the desktop layout with {@code Vars.mobile} false, so the touch
     * gestures have to come from here: a drag pans, a pinch zooms, a long press starts the
     * selection rectangle and a tap on the ground orders the selected units. A real mouse on
     * desktop keeps the classic behaviour (drag = selection rectangle, right click = order).
     */
    public static boolean touchscreen(){
        return Core.app != null && Core.app.isMobile();
    }

    @Override
    public void reset(){
        super.reset();
        shouldShoot = false;
        deleting = false;
    }

    @Override
    public BuildPlan placementAnchorPlan(){
        //a previewed construction (touchscreen tap on the ground) anchors the floating menu first
        if(!linePlans.isEmpty() && !linePlans.peek().breaking) return linePlans.peek();
        return splan;
    }

    /** Unmarks the preview: clears the armed block, the selected plans and the plan grabbed by the mouse. */
    @Override
    public void cancelPlacement(){
        placementMoveArmed = false;
        block = null;
        mode = none;
        selectPlans.clear();
        linePlans.clear();
        splan = null;
        previewAnchored = false;
        selectX = selectY = -1;
    }

    /** Shifts the previewed construction by whole tiles; the grabbed plan and schematics already follow the mouse. */
    @Override
    public void shiftPlacement(int dx, int dy){
        if(linePlans.isEmpty()) return;
        for(BuildPlan plan : linePlans){
            plan.x += dx;
            plan.y += dy;
        }
        if(selectX != -1){
            selectX += dx;
            selectY += dy;
            lastLineX = selectX;
            lastLineY = selectY;
        }
    }

    /** @return whether there is a previewed construction the floating menu's CONSTRUIR button can send. */
    @Override
    public boolean canConfirmPlacement(){
        return block != null && !linePlans.isEmpty();
    }

    /**
     * Sends the previewed construction (left by a tap on the ground) to the unit. On the desktop
     * mouse this is what releasing the button does; on a touchscreen the floating menu's
     * CONSTRUIR button calls it, so a tap on the map never builds straight away.
     */
    @Override
    public void confirmPlacement(){
        if(block == null || linePlans.isEmpty()) return;

        if(linePlans.size == 1 && isTransportLineBlock(block) && !player.dead()){
            //single transport tile: offer destinations before building; a drag keeps vanilla line placement
            BuildPlan start = linePlans.first().copy();
            boolean[] chosen = {false};
            var dialog = new TransportDestinationDialog(start.x, start.y, block, dest -> {
                chosen[0] = true;
                if(dest == null){
                    pendingTransportStart = start;
                }else{
                    flushPlans(transportLinePlans(start, dest.tileX(), dest.tileY(), dest.block.size));
                }
            });
            dialog.hidden(() -> {
                if(!chosen[0]) flushPlans(Seq.with(start));
            });
            dialog.show();
        }else{
            flushPlans(linePlans);
        }

        linePlans.clear();
        previewAnchored = false;
        selectX = selectY = -1;
        mode = none;
        Events.fire(new LineConfirmEvent());
    }

    @Override
    public void rotatePlacement(){
        rotation = Mathf.mod(rotation + 1, 4);
        if(splan != null && splan.block != null){
            splan.rotation = splan.block.planRotation(Mathf.mod(splan.rotation + 1, 4));
        }else if(mode == placing && block != null){
            updateLine(selectX, selectY);
        }else if(!selectPlans.isEmpty()){
            rotatePlans(selectPlans, 1);
        }
    }

    @Override
    public void drawTop(){
        if(cursorType != SystemCursor.arrow && scene.hasMouse()){
           graphics.cursor(cursorType = SystemCursor.arrow);
        }

        Lines.stroke(1f);
        int cursorX = tileX(Core.input.mouseX());
        int cursorY = tileY(Core.input.mouseY());

        //draw break selection
        if(mode == breaking){
            drawBreakSelection(selectX, selectY, cursorX, cursorY, maxLength, false);
        }

        if(!Core.scene.hasKeyboard() && mode != breaking){

            if(Core.input.keyDown(Binding.rebuildSelect)){
                drawRebuildSelection(schemX, schemY, cursorX, cursorY);
            }
        }

        Draw.reset();
    }

    @Override
    public void drawBottom(){
        int cursorX = tileX(Core.input.mouseX());
        int cursorY = tileY(Core.input.mouseY());

        //draw plan being moved
        if(splan != null){
            boolean valid = validPlace(splan.x, splan.y, splan.block, splan.rotation, splan);
            if(splan.block.rotate && splan.block.drawArrow){
                drawArrow(splan.block, splan.x, splan.y, splan.rotation, valid);
            }

            splan.block.drawPlan(splan, allPlans, valid);

            drawSelected(splan.x, splan.y, splan.block, getPlan(splan.x, splan.y, splan.block.size, splan) != null ? Pal.remove : Pal.accent);
        }

        //draw hover plans
        if(mode == none && !isPlacing()){
            var plan = getPlan(cursorX, cursorY);
            if(plan != null){
                drawSelected(plan.x, plan.y, plan.breaking ? plan.tile().block() : plan.block, Pal.accent);
            }
        }

        var items = selectPlans.items;
        int size = selectPlans.size;

        //draw schematic plans
        for(int i = 0; i < size; i++){
            var plan = items[i];
            plan.animScale = 1f;
            drawPlan(plan);
        }

        //draw schematic plans - over version, cached results
        for(int i = 0; i < size; i++){
            var plan = items[i];
            //use cached value from previous invocation
            drawOverPlan(plan, plan.cachedValid);
        }

        if(player.isBuilder()){
            //draw things that may be placed soon
            if(mode == placing && block != null){
                for(int i = 0; i < linePlans.size; i++){
                    var plan = linePlans.get(i);
                    if(i == linePlans.size - 1 && plan.block.rotate && plan.block.drawArrow){
                        drawArrow(block, plan.x, plan.y, plan.rotation);
                    }
                    drawPlan(linePlans.get(i));
                }
                linePlans.each(this::drawOverPlan);
            }else if(isPlacing()){
                int rot = block == null ? rotation : block.planRotation(rotation);
                if(block.rotate && block.drawArrow){
                    drawArrow(block, cursorX, cursorY, rot);
                }
                Draw.color();
                boolean valid = validPlace(cursorX, cursorY, block, rot);
                drawPlan(cursorX, cursorY, block, rot);
                block.drawPlace(cursorX, cursorY, rot, valid);

                if(block.saveConfig){
                    Draw.mixcol(!valid ? Pal.breakInvalid : Color.white, (!valid ? 0.4f : 0.24f) + Mathf.absin(Time.globalTime, 6f, 0.28f));
                    bplan.set(cursorX, cursorY, rot, block);
                    bplan.config = block.lastConfig;
                    block.drawPlanConfig(bplan, allPlans);
                    bplan.config = null;
                    Draw.reset();
                }

                drawOverlapCheck(block, cursorX, cursorY, valid);
            }
        }

        Draw.reset();
    }

    @Override
    public void update(){
        super.update();

        if(net.active() && Core.input.keyTap(Binding.playerList) && (scene.getKeyboardFocus() == null || scene.getKeyboardFocus().isDescendantOf(ui.listfrag.content) || scene.getKeyboardFocus().isDescendantOf(ui.minimapfrag.elem))){
            ui.listfrag.toggle();
        }

        boolean locked = locked();
        boolean panCam = false;
        //key panning covers the same share of the view at every zoom: zoomed out it used to crawl
        float viewFactor = Math.max(1f, camera.width * Scl.scl(4f) / Math.max(1f, Core.graphics.getWidth()));
        float camSpeed = (!Core.input.keyDown(Binding.boost) ? panSpeed : panBoostSpeed) * Time.delta * viewFactor;
        boolean detached = settings.getBool("detach-camera", false);
        boolean fixedCamera = FixedCameraControl.enabled() && !TestNewFeaturesMode.active();

        if(!scene.hasField() && !scene.hasDialog()){
            if(input.keyTap(Binding.debugHitboxes)) Core.settings.toggle("drawhitboxes");

            if(input.keyTap(Binding.teleportCursor) && (state.rules.editor || state.rules.infiniteResources) && !net.client()){
                if(player.dead()){
                    camera.position.set(input.mouseWorld());
                }else{
                    player.unit().set(input.mouseWorld());
                }
            }

            if(input.keyTap(Binding.detachCamera)){
                settings.put("detach-camera", detached = !detached);
                if(!detached){
                    panning = false;
                }
                spectating = null;
            }

            //the pan button grabs the map: it moves 1:1 with the cursor while held
            if(input.keyDown(Binding.pan)){
                if(!input.keyTap(Binding.pan) && !locked()){
                    dragCamera(Core.input.mouseX() - grabLastX, Core.input.mouseY() - grabLastY);
                }
                panning = true;
                spectating = null;
            }
            grabLastX = Core.input.mouseX();
            grabLastY = Core.input.mouseY();

            if((Math.abs(Core.input.axis(Binding.moveX)) > 0 || Math.abs(Core.input.axis(Binding.moveY)) > 0 || input.keyDown(Binding.mouseMove))){
                panning = false;
                spectating = null;
            }
        }

        //Fixed camera: never follow the controlled unit; the player pans by dragging instead.
        panning |= detached || fixedCamera;


        if(!locked){
            if(((player.dead() || state.isPaused() || detached) && !ui.chatfrag.shown()) && !scene.hasField() && !scene.hasDialog()){
                if(input.keyDown(Binding.mouseMove)){
                    panCam = true;
                }

                Core.camera.position.add(Tmp.v1.setZero().add(Core.input.axis(Binding.moveX), Core.input.axis(Binding.moveY)).nor().scl(camSpeed));
            }else if((!player.dead() || spectating != null) && !panning && state.rules.sector == null){
                //TODO do not pan
                Team corePanTeam = state.won ? state.rules.waveTeam : player.team();
                Position coreTarget = state.gameOver && !state.rules.pvp && corePanTeam.data().lastCore != null ? corePanTeam.data().lastCore : null;
                Position panTarget = coreTarget != null ? coreTarget : spectating != null ? spectating : player;

                Core.camera.position.lerpDelta(panTarget, Core.settings.getBool("smoothcamera") ? 0.08f : 1f);
            }

            if(panCam){
                Core.camera.position.x += Mathf.clamp((Core.input.mouseX() - Core.graphics.getWidth() / 2f) * panScale, -1, 1) * camSpeed;
                Core.camera.position.y += Mathf.clamp((Core.input.mouseY() - Core.graphics.getHeight() / 2f) * panScale, -1, 1) * camSpeed;
            }
        }

        shouldShoot = !scene.hasMouse() && !locked && !state.isEditor();

        //no Shift command mode on desktop: units are selected with the left button directly
        //(click a unit, or drag a rectangle from empty ground; see the select branches below)
        commandMode = false;

        //validate commanding units
        selectedUnits.removeAll(u -> !u.allowCommand() || !u.isValid() || u.team != player.team());

        if(!scene.hasField() && !scene.hasDialog()){
            if(input.keyTap(Binding.selectAllUnits)){
                selectedUnits.clear();
                commandBuildings.clear();
                if(input.keyDown(Binding.selectAcrossScreen)){
                    camera.bounds(Tmp.r1);
                    selectedUnits.set(selectedCommandUnits(Tmp.r1.x, Tmp.r1.y, Tmp.r1.width, Tmp.r1.height).removeAll(u -> !u.type.controlSelectGlobal));
                }else {
                    for(var unit : player.team().data().units){
                        if(unit.isCommandable() && unit.type.controlSelectGlobal){
                            selectedUnits.add(unit);
                        }
                    }
                }
            }

            if(input.keyTap(Binding.selectAllUnitTransport)){
                selectedUnits.clear();
                commandBuildings.clear();
                if(input.keyDown(Binding.selectAcrossScreen)){
                    camera.bounds(Tmp.r1);
                    selectedUnits.set(selectedCommandUnits(Tmp.r1.x, Tmp.r1.y, Tmp.r1.width, Tmp.r1.height, u -> u instanceof Payloadc));
                }else {
                    for(var unit : player.team().data().units){
                        if(unit.isCommandable() && unit instanceof Payloadc){
                            selectedUnits.add(unit);
                        }
                    }
                }
            }

            if(input.keyTap(Binding.selectAllUnitFactories)){
                selectedUnits.clear();
                commandBuildings.clear();
                for(var build : player.team().data().buildings){
                    if(build.isCommandable()){
                        commandBuildings.add(build);
                    }
                }
                if(input.keyDown(Binding.selectAcrossScreen)){
                    camera.bounds(Tmp.r1);
                    commandBuildings.retainAll(b -> Tmp.r1.overlaps(b.x - (b.hitSize() /2), b.y - (b.hitSize() /2), b.hitSize(), b.hitSize()));
                }
            }

            for(int i = 0; i < controlGroupBindings.length; i++){
                if(input.keyTap(controlGroupBindings[i])){

                    //create control group if it doesn't exist yet
                    if(controlGroups[i] == null) controlGroups[i] = new IntSeq();

                    IntSeq group = controlGroups[i];
                    boolean creating = input.keyDown(Binding.createControlGroup);

                    //clear existing if making a new control group
                    //if any of the control group edit buttons are pressed take the current selection
                    if(creating){
                        group.clear();

                        IntSeq selectedUnitIds = selectedUnits.mapInt(u -> u.id);
                        if(Core.settings.getBool("distinctcontrolgroups", true)){
                            for(IntSeq cg : controlGroups){
                                if(cg != null){
                                    cg.removeAll(selectedUnitIds);
                                }
                            }
                        }
                        group.addAll(selectedUnitIds);
                    }

                    //remove invalid units
                    for(int j = 0; j < group.size; j++){
                        Unit u = Groups.unit.getByID(group.get(j));
                        if(u == null || !u.isCommandable() || !u.isValid()){
                            group.removeIndex(j);
                            j --;
                        }
                    }

                    //replace the selected units with the current control group
                    if(!group.isEmpty() && !creating){
                        selectedUnits.clear();
                        commandBuildings.clear();

                        group.each(id -> {
                            var unit = Groups.unit.getByID(id);
                            if(unit != null){
                                selectedUnits.addAll(unit);
                            }
                        });

                        //double tap to center camera
                        if(lastCtrlGroup == i && Time.timeSinceMillis(lastCtrlGroupSelectMillis) < 400){
                            float totalX = 0, totalY = 0;
                            for(Unit unit : selectedUnits){
                                totalX += unit.x;
                                totalY += unit.y;
                            }
                            panning = true;
                            Core.camera.position.set(totalX / selectedUnits.size, totalY / selectedUnits.size);
                        }
                        lastCtrlGroup = i;
                        lastCtrlGroupSelectMillis = Time.millis();
                    }
                }
            }
        }

        if(!scene.hasMouse() && !locked && state.rules.possessionAllowed && !BattleRoyaleMode.active() && state.rules.sector == null){
            if(Core.input.keyDown(Binding.control) && Core.input.keyTap(Binding.select)){
                Unit on = selectedUnit();
                var build = selectedControlBuild();
                if(on != null){
                    Call.unitControl(player, on);
                    shouldShoot = false;
                    recentRespawnTimer = 1f;
                }else if(build != null){
                    Call.buildingControlSelect(player, build);
                    recentRespawnTimer = 1f;
                }
            }
        }

        if(!player.dead() && !state.isPaused() && !scene.hasField() && !locked){
            updateMovement(player.unit());

        }

        if(state.isGame() && !scene.hasDialog() && !scene.hasField()){
            if(Core.input.keyTap(Binding.minimap)) ui.minimapfrag.toggle();
            if(Core.input.keyTap(Binding.planetMap) && state.isCampaign()) ui.planet.toggle();
            if(Core.input.keyTap(Binding.research) && state.isCampaign()) ui.research.toggle();

            if(Core.input.keyTap(Binding.toggleBlockStatus)){
                Core.settings.put("blockstatus", !Core.settings.getBool("blockstatus"));
            }

            if(Core.input.keyTap(Binding.togglePowerLines)){
                if(Core.settings.getInt("lasersopacity") == 0){
                    Core.settings.put("lasersopacity", Core.settings.getInt("preferredlaseropacity", 100));
                }else{
                    Core.settings.put("preferredlaseropacity", Core.settings.getInt("lasersopacity"));
                    Core.settings.put("lasersopacity", 0);
                }
            }
        }

        if(state.isMenu() || Core.scene.hasDialog()){
            if(!Core.input.keyDown(Binding.select)) player.shooting = false;
            if(mode == breaking && !Core.input.keyDown(Binding.breakBlock)) mode = none;
            if(mode == placing && !Core.input.keyDown(Binding.select)) mode = none;

            return;
        }

        //zoom camera
        if(!touchscreen() && (!Core.scene.hasScroll() || Core.input.keyDown(Binding.diagonalPlacement)) && !ui.chatfrag.shown() && !ui.consolefrag.shown() && Math.abs(Core.input.axisTap(Binding.zoom)) > 0
            && !Core.input.keyDown(Binding.rotatePlaced) && (Core.input.keyDown(Binding.diagonalPlacement) ||
                !Binding.zoom.value.equals(Binding.rotate.value) || ((!player.isBuilder() || !isPlacing() || !block.rotate) && selectPlans.isEmpty()))){
            wheelZoomAt(Core.input.mouseX(), Core.input.mouseY(), Core.input.axisTap(Binding.zoom));
        }

        if(Core.input.keyTap(Binding.select) && !Core.scene.hasMouse()){
            Tile selected = world.tileWorld(input.mouseWorldX(), input.mouseWorldY());
            if(selected != null){
                Call.tileTap(player, selected);
            }
        }

        if(input.keyTap(Binding.ping) && !Core.scene.hasMouse() && !scene.hasKeyboard()){
            if(input.ctrl()){
                ui.showTextInput("", "@ping.text", Vars.maxPingTextLength, "", result -> Call.pingLocation(Vars.player, input.mouseWorldX(), input.mouseWorldY(), UI.formatIcons(result)));
            }else{
                Call.pingLocation(Vars.player, input.mouseWorldX(), input.mouseWorldY(), null);
            }
        }

        if(Core.input.keyRelease(Binding.select) && commandRect){
            selectUnitsRect();
        }

        if(player.dead() || locked){
            cursorType = SystemCursor.arrow;
            if(!locked){
                pollInputNoPlayer();
            }
        }else{
            pollInputPlayer();
        }

        if(Core.input.keyRelease(Binding.select)){
            player.shooting = false;
        }

        if(!Core.scene.hasMouse() && !ui.minimapfrag.shown()){
            Core.graphics.cursor(cursorType);
            changedCursor = cursorType != SystemCursor.arrow;
        }else{
            cursorType = SystemCursor.arrow;
            if(changedCursor){
                graphics.cursor(SystemCursor.arrow);
                changedCursor = false;
            }
        }
    }

    @Override
    public boolean isBreaking(){
        return mode == breaking;
    }

    @Override
    public void buildPlacementUI(Table table){
        table.left().margin(0f).defaults().size(48f).left();

        table.button(Icon.book, Styles.clearNonei, () -> {
            ui.database.show();
        }).tooltip("@database");

        table.button(Icon.tree, Styles.clearNonei, () -> {
            ui.research.show();
        }).visible(() -> state.isCampaign()).tooltip("@research");

        table.button(Icon.map, Styles.clearNonei, () -> {
            ui.planet.show();
        }).visible(() -> state.isCampaign()).tooltip("@planetmap");
    }

    void pollInputNoPlayer(){
        if(Core.input.keyTap(Binding.select) && !Core.scene.hasMouse()){
            tappedOne = false;

            Tile selected = tileAt(Core.input.mouseX(), Core.input.mouseY());

            if(selected != null && selected.build == null){
                //on a touchscreen a drag on the ground is the camera; the rectangle needs a long press
                if(!touchscreen()){
                    commandRect = true;
                    commandRectX = input.mouseWorldX();
                    commandRectY = input.mouseWorldY();
                }
            }else if(selected != null && !touchscreen()){
                //a touchscreen answers the building on the tap (release), see tap()
                tileTapped(selected.build);
            }
        }
    }

    //player input: for controlling the player unit (will crash if the unit is not present)
    void pollInputPlayer(){
        if(scene.hasField()) return;

        Tile selected = tileAt(Core.input.mouseX(), Core.input.mouseY());
        int cursorX = tileX(Core.input.mouseX());
        int cursorY = tileY(Core.input.mouseY());
        int rawCursorX = World.toTile(Core.input.mouseWorld().x), rawCursorY = World.toTile(Core.input.mouseWorld().y);

        //automatically pause building if the current build queue is empty
        if(Core.settings.getBool("buildautopause") && isBuilding && !player.unit().isBuilding()){
            isBuilding = false;
            buildWasAutoPaused = true;
        }

        if(!selectPlans.isEmpty()){
            int shiftX = rawCursorX - schematicX, shiftY = rawCursorY - schematicY;

            selectPlans.each(s -> {
                s.x += shiftX;
                s.y += shiftY;
            });

            schematicX += shiftX;
            schematicY += shiftY;
        }

        if(Core.input.keyTap(Binding.deselect) && !ui.minimapfrag.shown() && !isPlacing() && player.unit().plans.isEmpty() && !commandMode){
            LocalMiningOrder.cancel(player.unit());
        }

        if(Core.input.keyTap(Binding.clearBuilding) && !player.dead()){
            player.unit().clearBuilding();
        }

        if(Core.input.keyTap(Binding.rebuildSelect) && !Core.scene.hasKeyboard() && mode != breaking){
            schemX = rawCursorX;
            schemY = rawCursorY;
        }

        if(Core.input.keyTap(Binding.clearBuilding) || isPlacing()){
            selectPlans.clear();
        }

        if(!Core.scene.hasKeyboard() && selectX == -1 && selectY == -1 && schemX != -1 && schemY != -1
            && input.keyRelease(Binding.rebuildSelect)){
            rebuildArea(schemX, schemY, rawCursorX, rawCursorY);
            schemX = -1;
            schemY = -1;
        }

        if(splan != null){
            int x = Math.round((Core.input.mouseWorld().x + buildPlanMouseOffsetX) / tilesize);
            int y = Math.round((Core.input.mouseWorld().y + buildPlanMouseOffsetY) / tilesize);
            if(splan.x != x || splan.y != y){
                splan.x = x;
                splan.y = y;
                movedPlan = true;
            }
        }

        if(block == null || mode != placing){
            linePlans.clear();
        }

        if(pendingTransportStart != null && block != pendingTransportStart.block){
            pendingTransportStart = null;
        }

        if(Core.input.keyTap(Binding.pauseBuilding)){
            isBuilding = !isBuilding;
            buildWasAutoPaused = false;

            if(isBuilding){
                player.shooting = false;
            }
        }

        //while the pointer rests over the floating menu the preview must not stretch toward the button
        if(isPlacing() && mode == placing && !previewAnchored && !(touchscreen() && Core.scene.hasMouse(Core.input.mouseX(), Core.input.mouseY()))
            && (cursorX != lastLineX || cursorY != lastLineY || Core.input.keyTap(Binding.diagonalPlacement) || Core.input.keyRelease(Binding.diagonalPlacement))){
            updateLine(selectX, selectY);
            lastLineX = cursorX;
            lastLineY = cursorY;
        }

        if(Core.input.keyRelease(Binding.select) && !Core.scene.hasMouse()){
            BuildPlan plan = getPlan(cursorX, cursorY);

            if(plan != null && !movedPlan){
                //move selected to front
                int index = player.unit().plans.indexOf(plan, true);
                if(index != -1){
                    player.unit().plans.removeIndex(index);
                    player.unit().plans.addFirst(plan);
                }
            }
        }

        //on a touchscreen there is no hover, so hasMouse() alone misses presses on UI (the floating menu included)
        if(Core.input.keyTap(Binding.select) && !Core.scene.hasMouse() && !(touchscreen() && Core.scene.hasMouse(Core.input.mouseX(), Core.input.mouseY()))){
            tappedOne = false;
            //8x8: clicking a dropped module installs it and consumes the click, so the unit
            //never shoots or mines underneath the pickup.
            boolean lootTap = BattleRoyaleMode.active()
                && LootInput.tryInstall(input.mouseWorldX(), input.mouseWorldY(), 1, false);
            if(lootTap){
                player.shooting = false;
            }else{
            BuildPlan plan = getPlan(cursorX, cursorY);

            if(Core.input.keyDown(Binding.breakBlock)){
                mode = none;
            }else if(!selectPlans.isEmpty()){
                flushPlans(selectPlans);
                movedPlan = true;
            }else if(pendingTransportStart != null && isTransportLineBlock(block) && block == pendingTransportStart.block){
                //free destination pick: finish the deferred line at the cursor
                flushPlans(transportLinePlans(pendingTransportStart, cursorX, cursorY, 0));
                pendingTransportStart = null;
                mode = none;
                movedPlan = true;
            }else if(isPlacing()){
                previewAnchored = false;
                selectX = cursorX;
                selectY = cursorY;
                lastLineX = cursorX;
                lastLineY = cursorY;
                mode = placing;
                updateLine(selectX, selectY);
            }else if(plan != null && !plan.breaking && mode == none && !plan.initialized && plan.progress <= 0f){
                splan = plan;
                movedPlan = false;
                buildPlanMouseOffsetX = splan.x * tilesize - Core.input.mouseWorld().x;
                buildPlanMouseOffsetY = splan.y * tilesize - Core.input.mouseWorld().y;
            }else if(plan != null && plan.breaking){
                deleting = true;
            }else if(selected != null && selected.build == null && !canMine(selected) && !touchscreen()){
                //dragging from empty ground selects units in a rectangle (mining keeps its own branch below);
                //on a touchscreen that drag pans the camera and a long press starts the rectangle instead
                commandRect = true;
                commandRectX = input.mouseWorldX();
                commandRectY = input.mouseWorldY();
            }else if((touchscreen() || !checkConfigTap()) && selected != null && !tryRepairDerelict(selected)){
                //only begin shooting if there's no cursor event
                //a touchscreen answers the building (and the open panel) on the tap - the release -
                //not on the touch-down that may start a drag of the map: see tap()
                if(!tryTapPlayer(Core.input.mouseWorld().x, Core.input.mouseWorld().y) && (touchscreen() || !tileTapped(selected.build)) && !player.unit().activelyBuilding() && !droppingItem
                    && !((!settings.getBool("doubletapmine") || selected == prevSelected && Time.timeSinceMillis(selectMillis) < 500) && tryBeginMine(selected)) && !Core.scene.hasKeyboard()){
                    //holding left mouse no longer shoots: autotarget/modules still fire on their own
                }
            }else if(!Core.scene.hasKeyboard()){ //if it's out of bounds, shooting is just fine
                //no hold-to-shoot here either (see above)
            }
            }
            selectMillis = Time.millis();
            prevSelected = selected;
        }else if(Core.input.keyTap(Binding.deselect) && isPlacing()){
            block = null;
            mode = none;
        }else if(Core.input.keyTap(Binding.deselect) && !selectPlans.isEmpty()){
            selectPlans.clear();
        }else if(Core.input.keyTap(Binding.breakBlock) && !Core.scene.hasMouse() && player.isBuilder() && !commandMode){
            //is recalculated because setting the mode to breaking removes potential multiblock cursor offset
            deleting = false;
            mode = breaking;
            selectX = tileX(Core.input.mouseX());
            selectY = tileY(Core.input.mouseY());
            schemX = rawCursorX;
            schemY = rawCursorY;
        }

        if(Core.input.keyDown(Binding.select) && mode == none && !isPlacing() && deleting){
            var plan = getPlan(cursorX, cursorY);
            if(plan != null && plan.breaking){
                player.unit().plans().remove(plan);
            }
        }else{
            deleting = false;
        }

        if(mode == placing && block != null){
            if(!overrideLineRotation && !Core.input.keyDown(Binding.diagonalPlacement) && (selectX != cursorX || selectY != cursorY) && ((int)Core.input.axisTap(Binding.rotate) != 0)){
                rotation = ((int)((Angles.angle(selectX, selectY, cursorX, cursorY) + 45) / 90f)) % 4;
                overrideLineRotation = true;
            }
        }else{
            overrideLineRotation = false;
        }

        if(Core.input.keyRelease(Binding.breakBlock) || Core.input.keyRelease(Binding.select)){

            boolean overUi = Core.scene.hasMouse() || (touchscreen() && Core.scene.hasMouse(Core.input.mouseX(), Core.input.mouseY()));
            //a construction previewed on a touchscreen tap survives taps on the floating menu
            boolean keepPending = touchscreen() && mode == placing && block != null && !linePlans.isEmpty();
            if(keepPending) previewAnchored = true;

            //a release over a UI button (the floating placement menu included) must not place underneath it
            if(mode == placing && block != null && !overUi){ //touch up while placing
                if(input.keyDown(Binding.boost)){
                    flushPlansReverse(linePlans);
                    linePlans.clear();
                    Events.fire(new LineConfirmEvent());
                    keepPending = false;
                }else if(touchscreen()){
                    //on touch the tap only previews the construction beside the floating menu; its
                    //CONSTRUIR button sends the plans to the unit (see confirmPlacement)
                }else{
                    confirmPlacement();
                    keepPending = false;
                }
            }else if(mode == breaking && !overUi){ //touch up while breaking, break everything in selection
                removeSelection(selectX, selectY, cursorX, cursorY, maxLength);
            }

            if(!keepPending){
                selectX = -1;
                selectY = -1;
            }

            tryDropItems(selected == null ? null : selected.build, Core.input.mouseWorld().x, Core.input.mouseWorld().y);

            if(splan != null){
                if(getPlan(splan.x, splan.y, splan.block.size, splan) != null){
                    player.unit().plans().remove(splan, true);
                }

                if(input.ctrl()){
                    inv.hide();
                    config.hideConfig();
                    planConfig.showConfig(splan);
                }else{
                    planConfig.hide();
                }

                splan = null;
            }

            if(!keepPending){
                mode = none;
            }
        }


        //deselect if not placing
        if(!isPlacing() && mode == placing){
            mode = none;
        }

        if(player.shooting && !canShoot()){
            player.shooting = false;
        }

        if(isPlacing() && player.isBuilder()){
            cursorType = SystemCursor.hand;
            selectScale = Mathf.lerpDelta(selectScale, 1f, 0.2f);
        }else{
            selectScale = 0f;
        }

        if(!Core.input.keyDown(Binding.diagonalPlacement) && Math.abs((int)Core.input.axisTap(Binding.rotate)) > 0){
            rotation = Mathf.mod(rotation + (int)Core.input.axisTap(Binding.rotate), 4);

            if(splan != null){
                splan.rotation = Mathf.mod(splan.rotation + (int)Core.input.axisTap(Binding.rotate), 4);
            }

            if(isPlacing() && mode == placing){
                updateLine(selectX, selectY);
            }else if(!selectPlans.isEmpty() && !ui.chatfrag.shown()){
                rotatePlans(selectPlans, Mathf.sign(Core.input.axisTap(Binding.rotate)));
            }
        }

        Tile cursor = tileAt(Core.input.mouseX(), Core.input.mouseY());

        cursorType = SystemCursor.arrow;

        if(cursor != null){
            if(cursor.build != null && cursor.build.interactable(player.team())){
                cursorType = cursor.build.getCursor();
            }

            if(canRepairDerelict(cursor) && !player.dead() && player.unit().canBuild()){
                cursorType = ui.repairCursor;
            }

            if((isPlacing() && player.isBuilder()) || !selectPlans.isEmpty()){
                cursorType = SystemCursor.hand;
            }

            if(!isPlacing() && canMine(cursor)){
                cursorType = ui.drillCursor;
            }

            if(selectedUnits.any()){
                boolean canAttack = (cursor.build != null && !cursor.build.inFogTo(player.team()) && cursor.build.team != player.team());

                if(!canAttack){
                    var unit = selectedEnemyUnit(input.mouseWorldX(), input.mouseWorldY());
                    if(unit != null){
                        canAttack = selectedUnits.contains(u -> u.canTarget(unit));
                    }
                }

                if(canAttack){
                    cursorType = ui.targetCursor;
                }

                if(input.keyTap(Binding.commandQueue) && Binding.commandQueue.value.key.type != KeyType.mouse){
                    commandTap(input.mouseX(), input.mouseY(), true);
                }
            }

            if(getPlan(cursor.x, cursor.y) != null && mode == none){
                cursorType = SystemCursor.hand;
            }

            if(canTapPlayer(Core.input.mouseWorld().x, Core.input.mouseWorld().y)){
                cursorType = ui.unloadCursor;
            }

            if(cursor.build != null && cursor.interactable(player.team()) && !isPlacing() && Math.abs(Core.input.axisTap(Binding.rotate)) > 0 && Core.input.keyDown(Binding.rotatePlaced) && cursor.block().rotate && cursor.block().quickRotate){
                Call.rotateBlock(player, cursor.build, Core.input.axisTap(Binding.rotate) > 0);
            }
        }

        if(BattleRoyaleMode.active()) LootInput.hover(input.mouseWorldX(), input.mouseWorldY());
    }

    @Override
    public boolean tap(float x, float y, int count, KeyCode button){
        //touchscreen: there is no right click, so a tap on the map that does not land on one of
        //our units orders the current selection there (same as MobileInput). It runs before the
        //sector tap handling below, which would otherwise drop the selection on any map tap. An
        //armed tablet/module-bar order or route pick owns that tap, and building keeps its taps.
        if(touchscreen() && button == KeyCode.mouseLeft && count < 2 && (selectedUnits.any() || commandBuildings.any())
            && !scene.hasMouse() && !locked() && !isPlacing() && mode == none && selectPlans.isEmpty() && splan == null
            && !TestFeaturesMoveControl.awaitingDestination() && !TestFeaturesMoveControl.awaitingCommandDestination()
            && !FixedCameraControl.awaitingDestination()
            && (ui.hudfrag == null || !ui.hudfrag.awaitingMapOrder())){
            Vec2 world = input.mouseWorld(x, y);
            if(selectedCommandUnit(world.x, world.y) == null && !TestFeaturesMoveControl.tappedUnit(x, y, count)){
                tappedOne = true;
                commandTap(x, y);
                return true;
            }
        }

        //Novidades: left click selects the unit or confirms its destination. Wheel zoom and
        //camera pan keep working because they never reach tap().
        if(button == KeyCode.mouseLeft && TestFeaturesMoveControl.handleTap(x, y, count)) return true;

        //Fixed-camera mode: a tap either picks the move destination or selects an allied unit.
        if(FixedCameraControl.enabled() && !TestNewFeaturesMode.active() && !scene.hasMouse() && button == KeyCode.mouseLeft && count < 2){
            Vec2 world = input.mouseWorld(x, y);
            if(FixedCameraControl.awaitingDestination()){
                FixedCameraControl.moveTo(world.cpy());
                return true;
            }
            Unit tapped = selectedCommandUnit(world.x, world.y);
            FixedCameraControl.select(tapped);
            return tapped != null;
        }

        if(scene.hasMouse()) return false;

        tappedOne = true;

        //click: select a single unit (double-clicks no longer select by type)
        if(button == KeyCode.mouseLeft){
            tapCommandUnit();

            //touchscreen (BlueStacks): the building under the finger answers here, on a real tap,
            //so a drag that starts on a building only moves the map. An order armed on the
            //tablet owns the tap; a tap on the empty map closes the open panels.
            Vec2 world = input.mouseWorld(x, y);
            if(touchscreen() && count < 3 && !isPlacing() && mode == none && selectPlans.isEmpty() && splan == null
                && selectedCommandUnit(world.x, world.y) == null && !(ui.hudfrag != null && ui.hudfrag.awaitingMapOrder())
                && (player.dead() || !canTapPlayer(world.x, world.y)) && !checkConfigTap()){
                tileTapped(tapBuilding(world.x, world.y));
            }
        }

        return super.tap(x, y, count, button);
    }

    /**
     * Android (x86 layout) mouse wheel. Arc's Android backend reports the vertical wheel on the X
     * axis, so the polled {@link Binding#zoom} axis stays at zero there, and a HUD scroll pane
     * holding scroll focus would block it anyway. Same handling as MobileInput's wheel processor:
     * inserted first, it only yields to a visible dialog.
     */
    private final InputProcessor wheelZoom = new InputProcessor(){
        @Override
        public boolean scrolled(float amountX, float amountY){
            if(!touchscreen()) return false;
            float wheel = Math.abs(amountY) > Math.abs(amountX) ? amountY : amountX;
            if(wheel == 0f || state.isMenu() || locked() || player == null) return false;
            arc.scene.ui.Dialog dialog = scene.getDialog();
            if(dialog != null && dialog.isShown()) return false;
            if(ui.chatfrag.shown() || ui.consolefrag.shown() || Core.input.keyDown(Binding.rotatePlaced)) return false;
            //over a HUD widget the wheel scrolls that widget
            if(scene.hasMouse()) return false;
            if(!Core.input.keyDown(Binding.diagonalPlacement)
                && (player.isBuilder() && isPlacing() && block != null && block.rotate || !selectPlans.isEmpty())) return false;
            wheelZoomAt(Core.input.mouseX(), Core.input.mouseY(), wheel);
            return true;
        }
    };

    @Override
    public void add(){
        super.add();
        Core.input.getInputProcessors().remove(wheelZoom, true);
        if(touchscreen()){
            Core.input.getInputProcessors().insert(0, wheelZoom);
        }
    }

    @Override
    public void remove(){
        super.remove();
        Core.input.getInputProcessors().remove(wheelZoom, true);
    }

    @Override
    public boolean longPress(float x, float y){
        //touchscreen: a long press on the map starts the unit selection rectangle (a mouse drags it)
        if(!touchscreen() || state.isMenu() || scene.hasDialog() || scene.hasMouse(x, y) || locked()) return false;
        if(isPlacing() || mode != none || !selectPlans.isEmpty() || splan != null || commandRect || deleting || droppingItem) return false;
        if(!Core.input.isTouched() || Core.input.isTouched(1)) return false;

        Vec2 world = input.mouseWorld(x, y);
        tappedOne = false;
        commandRect = true;
        commandRectX = world.x;
        commandRectY = world.y;
        if(!state.isPaused()) Fx.select.at(world.x, world.y);
        return false;
    }

    /**
     * Touchscreen pinch (BlueStacks): zooms at once around the point between the fingers, see
     * {@link InputHandler#pinch}. The mouse wheel zooms through Binding.zoom in update().
     */
    @Override
    public boolean pinch(Vec2 initialPointer1, Vec2 initialPointer2, Vec2 pointer1, Vec2 pointer2){
        if(!touchscreen() || state.isMenu() || scene.hasDialog() || locked()) return false;
        //a pinch must not turn into a selection rectangle or a camera drag
        commandRect = false;
        if(!super.pinch(initialPointer1, initialPointer2, pointer1, pointer2)) return false;
        panning = true;
        return true;
    }

    @Override
    public boolean zoom(float initialDistance, float distance){
        return false;
    }

    /**
     * One wheel notch towards the cursor, applied at once. Zooming at a point away from the
     * middle detaches the camera from the ship there (like a drag); moving with the keys
     * follows the ship again.
     */
    private void wheelZoomAt(float screenX, float screenY, float amount){
        zoomStepAt(screenX, screenY, amount);
        if(Math.abs(screenX - Core.graphics.getWidth() / 2f) > 2f || Math.abs(screenY - Core.graphics.getHeight() / 2f) > 2f){
            panning = true;
            spectating = null;
        }
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, KeyCode button){
        //a finger lifted ends this pinch; the next one starts again from the current scale
        lastZoom = -1f;
        return super.touchUp(screenX, screenY, pointer, button);
    }

    @Override
    public boolean touchDown(float x, float y, int pointer, KeyCode button){
        //stops a glide and restarts the 1:1 drag measure, even for a touch that lands on the hud
        super.touchDown(x, y, pointer, button);
        //a second finger is a pinch, never a wheel notch
        wheelSwipe = touchscreen() && pointer == 0 && !Core.input.isTouched(1);
        wheelSwipeDy = 0f;
        wheelSwipeStart = Time.millis();
        if(scene.hasMouse()) return false;

        if(button == KeyCode.mouseRight){
            commandTap(x, y);
        }

        if(button == Binding.commandQueue.value.key){
            commandTap(x, y, true);
        }

        return super.touchDown(x, y, pointer, button);
    }

    @Override
    public boolean pan(float x, float y, float deltaX, float deltaY){
        //1:1 from the touch-down point, measured before any early return so a drag never jumps
        Vec2 drag = dragDelta(x, y, deltaX, deltaY, panDelta);
        deltaX = drag.x;
        deltaY = drag.y;
        if(Core.scene == null || state.isMenu() || Core.scene.hasDialog() || Core.scene.hasField() || locked()) return false;
        if(!Core.input.keyDown(Binding.select)) return false;
        //a block armed for placement turns the drag into a line, unless the player cannot build at all
        //(no unit, as in sectors, or a unit without a builder): then the drag would place nothing and
        //the camera would be stuck, since a touchscreen has no right click to drop the block
        boolean placingDrag = (isPlacing() || mode != none) && !(touchscreen() && !player.isBuilder());
        if(!selectPlans.isEmpty() || placingDrag || splan != null || deleting || commandRect || droppingItem) return false;

        if(wheelSwipe){
            if(deltaX == 0f){
                //still perfectly vertical: could be a BlueStacks wheel notch, hold the motion
                wheelSwipeDy += deltaY;
                return false;
            }
            //sideways motion: a real drag, release what was held
            wheelSwipe = false;
            deltaY += wheelSwipeDy;
            wheelSwipeDy = 0f;
        }

        movePan(deltaX, deltaY);
        return false;
    }

    private void movePan(float deltaX, float deltaY){
        dragCamera(deltaX, deltaY);

        panning = true;
        player.shooting = false;
    }

    @Override
    public boolean panStop(float x, float y, int pointer, KeyCode button){
        if(wheelSwipe && wheelSwipeDy != 0f){
            if(Time.timeSinceMillis(wheelSwipeStart) <= wheelSwipeMaxMillis && Math.abs(wheelSwipeDy) >= wheelSwipeMinPixels){
                //finger up the screen = wheel towards the player = zoom out, as with a desktop wheel
                wheelZoomAt(x, y, -Mathf.sign(wheelSwipeDy));
            }else{
                //a slow, perfectly vertical drag is still a drag
                movePan(0f, wheelSwipeDy);
            }
        }
        wheelSwipe = false;
        wheelSwipeDy = 0f;
        return false;
    }

    @Override
    public boolean selectedBlock(){
        return isPlacing() && mode != breaking;
    }

    @Override
    public float getMouseX(){
        return Core.input.mouseX();
    }

    @Override
    public float getMouseY(){
        return Core.input.mouseY();
    }

    @Override
    public void updateState(){
        super.updateState();

        if(state.isMenu()){
            droppingItem = false;
            mode = none;
            block = null;
            splan = null;
            selectPlans.clear();
        }
    }

    @Override
    public void recentreCamera(){
        super.recentreCamera();
        panning = false;
    }

    @Override
    public void panCamera(Vec2 position){
        if(!locked()){
            panning = true;
            camera.position.set(position);
        }
    }

    protected void updateMovement(Unit unit){
        boolean omni = unit.type.omniMovement;

        float speed = unit.speed();
        float xa = Core.input.axis(Binding.moveX);
        float ya = Core.input.axis(Binding.moveY);
        boolean boosted = (unit instanceof Mechc && unit.isFlying());

        //a planned route owns the movement until its last stop; WASD cannot divert it mid-course
        if((TestNewFeaturesMode.active() || state.rules.sector != null) && orbital.input.TestFeaturesMoveControl.steer(unit, movement, speed)){
            //route leg already in movement
        }else if(LocalMiningOrder.active(unit) && Mathf.zero(xa) && Mathf.zero(ya) && !Core.input.keyDown(Binding.mouseMove)){
            movement.setZero();
        }else if(settings.getBool("detach-camera") && state.rules.sector == null && !(FixedCameraControl.enabled() && !TestNewFeaturesMode.active())){
            Vec2 targetPos = camera.position;

            movement.set(targetPos).sub(player).limit(speed);

            if(player.within(targetPos, 15f)){
                movement.setZero();
                unit.vel.approachDelta(Vec2.ZERO, unit.speed() * unit.type().accel / 2f);
            }
        }else{
            movement.set(xa, ya).nor().scl(speed);
            if(Core.input.keyDown(Binding.mouseMove)){
                movement.add(input.mouseWorld().sub(player).scl(1f / 25f * speed)).limit(speed);
            }
        }

        float mouseAngle = Angles.mouseAngle(unit.x, unit.y);
        boolean aimCursor = omni && player.shooting && unit.type.hasWeapons() && unit.type.faceTarget && !boosted;

        if(aimCursor){
            unit.lookAt(mouseAngle);
        }else{
            unit.lookAt(unit.prefRotation());
        }

        player.boosting = Core.input.keyDown(Binding.boost);
        steerToMine(unit, movement);
        unit.movePref(movement);

        unit.aim(input.mouseWorldX(), input.mouseWorldY(), true);
        if(TestNewFeaturesMode.active() && TestNewFeaturesMode.testShoot) player.shooting = true;
        unit.controlWeapons(true, player.shooting && !boosted);

        player.mouseX = unit.aimX();
        player.mouseY = unit.aimY();

        //update payload input
        if(unit instanceof Payloadc){
            if(Core.input.keyTap(Binding.pickupCargo)){
                tryPickupPayload();
                lastPayloadKeyTapMillis = Time.millis();
            }

            if(Core.input.keyDown(Binding.pickupCargo)
            && Time.timeSinceMillis(lastPayloadKeyHoldMillis) > 20
            && Time.timeSinceMillis(lastPayloadKeyTapMillis) > 200){
                tryPickupPayload();
                lastPayloadKeyHoldMillis = Time.millis();
            }

            if(Core.input.keyTap(Binding.dropCargo)){
                tryDropPayload();
                lastPayloadKeyTapMillis = Time.millis();
            }

            if(Core.input.keyDown(Binding.dropCargo)
            && Time.timeSinceMillis(lastPayloadKeyHoldMillis) > 20
            && Time.timeSinceMillis(lastPayloadKeyTapMillis) > 200){
                tryDropPayload();
                lastPayloadKeyHoldMillis = Time.millis();
            }
        }
    }
}

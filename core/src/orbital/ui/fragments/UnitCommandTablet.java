package orbital.ui.fragments;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.actions.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.ai.*;
import orbital.ai.types.*;
import orbital.gen.*;
import orbital.input.*;
import orbital.input.UnitOrders.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.ui.dialogs.*;

import static orbital.Vars.*;

/**
 * Command tablet of the HUD, exclusive to the x86 (desktop) interface. The touch interface has
 * none: a tap on a unit opens {@link UnitCommandPanel} instead, which gives the same orders
 * through the same code ({@link UnitOrders}) and the same look ({@link TechUI}).
 *
 * <p>From top to bottom: the title with the live status, the controls of the player's own ship, a
 * strip with one chip per unit type (ALL first) and - while expanded - the console of the chosen
 * group: who they are, what they are doing, their health, and one named key per order. Choosing a
 * chip is choosing who obeys, so nothing is repeated per group and nothing has to be scrolled to.</p>
 *
 * <p>Orders that need a point on the map (move, attack, patrol) arm the tablet together with the
 * group they belong to; the next tap outside the ui sends the order only to that group. A drag is
 * ignored, so panning the camera does not fire a command by accident.</p>
 */
public class UnitCommandTablet extends TechUI.Panel{
    private static final float maxWidth = 432f, margin = 8f, gap = 4f, keyHeight = 50f;
    private static final int columns = 4;

    private final Table chips = new Table();
    private final Table console = new Table();
    /** Ship control row, shown in both states of the tablet; see {@link #updateShipBar}. */
    private final Table shipBar = new Table();
    private final Label status, hint;

    /** Every commandable unit owned by the player, refreshed every frame. */
    private final Seq<Unit> units = new Seq<>();
    /** Scratch list of ids for one group, reused by the actions. */
    private final IntSeq actionIds = new IntSeq();
    /** Types present among the player's units, in discovery order. */
    private final Seq<UnitType> present = new Seq<>();
    /** Types of the previous frame, so the strip is only rebuilt when it really changes. */
    private final Seq<UnitType> lastPresent = new Seq<>();

    private @Nullable TurretLoadoutDialog loadout;
    /** Vertical space available to the expanded tablet, in ui units. */
    private float availableHeight = Float.NaN;
    private float lastWidth;
    private @Nullable MapOrder pending;
    /** Group the armed order belongs to; null means ALL. */
    private @Nullable UnitType pendingGroup;
    /** Group the console commands; null means ALL. */
    private @Nullable UnitType group;
    private boolean expanded, tapTracking;
    private int shipSignature = -1, locateIndex;
    private float tapX, tapY;

    public UnitCommandTablet(){
        name = "command-tablet";
        touchable = arc.scene.event.Touchable.enabled;
        status = new Label("", Styles.outlineLabel);
        hint = new Label("", Styles.outlineLabel);

        buildLayout();
        update(this::tick);
    }

    //region layout

    /** @return the part of {@code desired} that fits in {@code available}; 0 while that is not known. */
    public static float fit(float desired, float available){
        if(Float.isNaN(available) || Float.isInfinite(available)) return 0f;
        return Mathf.clamp(available, 0f, desired);
    }

    private float tabletWidth(){
        float screen = Core.scene == null ? 800f : Core.scene.getWidth() / Math.max(0.01f, Scl.scl(1f));
        return fit(maxWidth, screen - 16f);
    }

    private float inner(){
        return Math.max(0f, lastWidth - margin * 2f);
    }

    /**
     * Sets the vertical space available to the expanded tablet, in ui units. The value already
     * excludes the build menu, test-tools panel and the gaps between them.
     */
    public void setAvailableHeight(float height){
        float next = Math.max(0f, height);
        boolean resized = Math.abs(tabletWidth() - lastWidth) >= 0.5f;
        if(Math.abs(next - availableHeight) < 0.5f && !resized) return;
        availableHeight = next;
        if(resized) buildLayout();
        else invalidateHierarchy();
    }

    /** A short screen scrolls the console instead of pushing the title off the top. */
    @Override
    public float getPrefHeight(){
        float pref = super.getPrefHeight();
        return Float.isNaN(availableHeight) || !expanded ? pref : Math.min(pref, Scl.scl(Math.max(120f, availableHeight)));
    }

    public boolean isExpanded(){
        return expanded;
    }

    /**
     * Builds the tablet for its current state: collapsed it stops at the group strip, so its
     * preferred size really shrinks. A Table caches its cells, hence a rebuild on every toggle.
     */
    private void buildLayout(){
        clearChildren();
        margin(margin);
        top().left();
        lastWidth = tabletWidth();
        float inner = inner();

        Table header = new Table();
        header.left();
        header.add(new TechUI.Dot(() -> units.isEmpty() ? Color.gray : idle(null) > 0 ? TechUI.armed : TechUI.accent)).size(13f).padLeft(4f).padRight(8f);
        header.add("@tablet.title").style(Styles.techLabel).color(TechUI.accent);
        header.add().growX().minWidth(8f);
        status.setFontScale(0.6f);
        header.add(status).padRight(4f);
        header.add(TechUI.plain(expanded ? Icon.downOpen : Icon.upOpen, this::toggle)).size(40f, 34f).tooltip("@tablet.toggle").name("tablet-toggle");
        add(header).width(inner).height(34f).row();

        //the ship controls stay in reach with the tablet collapsed
        add(shipBar).growX().padTop(4f).row();
        shipSignature = -1;

        buildChips();
        pane(Styles.noBarPane, chips).scrollY(false).width(inner).height(50f).left().padTop(6f).row();

        if(expanded){
            buildConsole();
            pane(Styles.noBarPane, console).scrollX(false).width(inner).left().padTop(6f).row();

            Table footer = new Table();
            footer.left();
            hint.setFontScale(0.6f);
            hint.setEllipsis(true);
            footer.add(hint).growX().minWidth(0f).left();
            add(footer).width(inner).height(22f).padTop(2f);
        }

        invalidateHierarchy();
    }

    private void toggle(){
        expanded = !expanded;
        if(!expanded) cancelPendingOrder();
        buildLayout();
        if(expanded) console.actions(Actions.alpha(0f), Actions.fadeIn(0.18f, Interp.fade));
    }

    /** Puts a group on the console, opening the tablet when it is folded. */
    private void select(@Nullable UnitType type){
        if(type != group){
            group = type;
            locateIndex = 0;
            cancelPendingOrder();
        }
        if(!expanded) toggle();
        else buildConsole();
    }

    private void buildChips(){
        chips.clearChildren();
        chips.left();
        chips.add(new Chip(null)).size(62f, 48f).padRight(gap);
        for(UnitType type : present){
            chips.add(new Chip(type)).size(62f, 48f).padRight(gap);
        }
    }

    /** The chosen group: identity and state on top, one named key per order below. */
    private void buildConsole(){
        console.clearChildren();
        console.top().left();
        float inner = inner();
        UnitType shown = group;

        Table info = new Table();
        info.left();
        info.add(new TechUI.Portrait(() -> shown == null ? Icon.units.getRegion() : shown.uiIcon, () -> averageHealth(shown))).size(50f).padRight(8f);
        info.table(text -> {
            text.left();
            Label name = text.label(() -> groupName(shown) + " [#4ad7ff]×" + countOf(shown)).style(Styles.outlineLabel).growX().left().minWidth(0f).get();
            name.setFontScale(0.9f);
            name.setEllipsis(true);
            text.row();
            Label doing = text.label(() -> summary(shown)).style(Styles.outlineLabel).growX().left().minWidth(0f).get();
            doing.setFontScale(0.6f);
            doing.setEllipsis(true);
            text.row();
            text.table(hull -> {
                hull.left();
                hull.add(new TechUI.Meter(() -> averageHealth(shown), () -> TechUI.health(averageHealth(shown)))).growX().height(7f);
                hull.label(() -> Mathf.round(averageHealth(shown) * 100f) + "%").style(Styles.outlineLabel).fontScale(0.6f).padLeft(6f);
            }).growX().padTop(2f);
        }).growX().minWidth(0f);
        info.add(key(Icon.eye, "tablet.order.locate", this::locate).enabledIf(() -> !noUnits(group)).id("tablet-locate")).size(66f, 46f).padLeft(6f);
        if(shown != null){
            info.add(key(Icon.settings, "unit.panel.modules", () -> openModules(shown)).tip(Core.bundle.get("tablet.modules")).id("tablet-modules")).size(66f, 46f).padLeft(gap);
        }
        console.add(info).width(inner).padBottom(6f).row();

        Table pad = new Table();
        pad.left();
        float size = (inner - gap * (columns - 1)) / columns;
        Seq<TechUI.Key> keys = orderKeys();
        for(int i = 0; i < keys.size; i++){
            boolean last = i % columns == columns - 1;
            pad.add(keys.get(i)).size(size, keyHeight).padRight(last ? 0f : gap).padBottom(gap);
            if(last) pad.row();
        }
        console.add(pad).width(inner);
    }

    /** The pad always has the same keys in the same place; the ones nobody in the group can obey are dimmed. */
    private Seq<TechUI.Key> orderKeys(){
        Seq<TechUI.Key> keys = new Seq<>();
        keys.add(mapKey(Icon.move, MapOrder.move).enabledIf(this::orderable));
        //attack is automatic: the group hunts the closest enemy of the sector as soon as it exists
        keys.add(key(Icon.commandAttack, "tablet.order.attack", this::attackGroup)
            .active(() -> UnitOrders.attacking(idsFor(group))).text(UnitOrders::attackLabel)
            .enabledIf(() -> any(u -> u != player.unit() && UnitOrders.isDefender(u))).id("tablet-attack"));
        keys.add(mapKey(Icon.refresh, MapOrder.patrol).enabledIf(this::orderable));
        keys.add(key(Icon.players, "tablet.order.follow", this::toggleFollow).active(() -> UnitOrders.following(idsFor(group))).enabledIf(this::orderable).id("tablet-follow"));

        keys.add(key(Icon.pause, "tablet.order.stop", this::stopOrders).enabledIf(() -> !noUnits(group)).id("tablet-stop"));
        keys.add(key(Icon.lock, "tablet.order.hold", this::holdPosition).active(() -> all(u -> UnitOrders.activity(u) == Activity.holding))
            .enabledIf(() -> any(u -> u != player.unit() && u.type.allowStance(u, UnitStance.holdPosition))).id("tablet-hold"));
        keys.add(key(Icon.home, "tablet.order.recall", this::recall).enabledIf(this::orderable).id("tablet-recall"));
        keys.add(key(Icon.defense, "tablet.order.defend", this::defend)
            .active(UnitOrders::autoDefendEnabled).text(UnitOrders::autoDefendLabel)
            .enabledIf(() -> can(UnitCommand.defendCommand) || UnitOrders.autoDefendEnabled()).id("tablet-defend"));

        //construction mode: the group takes the rebuild command and executes the team's queued
        //build plans. Toggling off returns it to the move command, which clears the plans it held
        keys.add(key(Icon.hammer, "tablet.order.build", this::toggleConstruction).active(() -> commanded(UnitCommand.rebuildCommand))
            .enabledIf(() -> can(UnitCommand.rebuildCommand)).id("tablet-build"));
        //mining is a command plus a stance: the button opens a chooser for all or one ore
        keys.add(key(UnitCommand.mineCommand.getIcon(), "tablet.order.mine", this::openMine).active(() -> commanded(UnitCommand.mineCommand))
            .enabledIf(() -> any(u -> u.type.allowCommand(u, UnitCommand.mineCommand))).id("tablet-mine"));
        //take over a hull of this group (ALL: the one waiting at the core first). The x86 layout
        //had no button for it, only Ctrl+click, which a touchscreen (BlueStacks) cannot do: in a
        //sector the first hull spawns uncontrolled, so without this the player had no unit and
        //every build plan was dropped (player.unit() is where plans go)
        keys.add(key(Icon.play, "tablet.ship.take", this::takeControl).active(this::controlling).enabledIf(() -> controlCandidate(group) != null)
            .tip(Core.bundle.get("unit.control")).id("tablet-control"));
        keys.add(key(Icon.cancel, "tablet.order.cancel", this::cancelOrder).enabledIf(() -> pending != null || UnitOrders.following(idsFor(group))).id("tablet-cancel"));
        return keys;
    }

    private static TechUI.Key key(Drawable icon, String text, Runnable action){
        return new TechUI.Key(icon, Core.bundle.get(text), 22f, action);
    }

    /** An order that needs a place: the first press arms it, a second one gives up. */
    private TechUI.Key mapKey(Drawable icon, MapOrder order){
        TechUI.Key key = key(icon, "tablet.order." + order.name(), () -> arm(order)).armedIf(() -> pending == order && pendingGroup == group).id("tablet-" + order.name());
        if(order == MapOrder.attack) key.text(UnitOrders::attackLabel);
        return key;
    }

    //endregion
    //region ship controls

    /** Where a row of ship buttons sits; each place shows the subset of {@link #fillShipBar} that fits it. */
    enum ShipRow{
        /** The tablet's own row (x86 only): every ship control. */
        tablet,
        /** The touch interface's corner, while no unit panel is open: take a ship when there is none, recentre. */
        corner
    }

    /** The tablet's ship row, the single place for the player's own ship on the x86 interface. */
    private void updateShipBar(){
        shipSignature = fillShipBar(shipBar, shipSignature, ShipRow.tablet);
    }

    /**
     * Ship controls: take control of a hull, release it, the move mode (route by taps, fixed
     * camera) and recentring the camera on the ship. Only the buttons that apply right now, in
     * this place, are laid out, so the row never has gaps; it is rebuilt only when that set changes.
     * @param last the signature returned by the previous call for this row, -1 the first time
     * @return the signature of the buttons now in the row
     */
    static int fillShipBar(Table bar, int last, ShipRow row){
        int signature = 0;
        //the touch layout of the editor has no ship controls
        if(row == ShipRow.tablet || !state.isEditor()){
            if(shipCandidate() != null) signature |= 1;
            if(canReleaseShip() && row == ShipRow.tablet) signature |= 2;
            if(canShipMove() && row == ShipRow.tablet) signature |= 4;
            //touch has no fixed camera: its switch lived only here
            if(row == ShipRow.tablet && fixedCameraOffered()) signature |= 8;
            if(playerAlive()) signature |= 32;
        }
        if(signature == last) return last;

        bar.clearChildren();
        bar.left();
        if(signature == 0) return signature;

        Seq<TechUI.Key> keys = new Seq<>();
        if((signature & 1) != 0) keys.add(key(Icon.play, "tablet.ship.take", UnitCommandTablet::takeShip).tip(Core.bundle.get("unit.control")).id("ship-take"));
        if((signature & 2) != 0) keys.add(key(Icon.exit, "tablet.ship.release", UnitCommandTablet::releaseShip).tip(Core.bundle.get("tablet.ship.release.tooltip")).id("ship-release"));
        if((signature & 4) != 0) keys.add(key(Icon.move, "tablet.ship.move", UnitCommandTablet::shipMove).armedIf(UnitCommandTablet::shipMoveArmed)
            .active(TestFeaturesMoveControl::walking).tip(Core.bundle.get("testfeatures.move.tooltip")).id("ship-move"));
        if((signature & 8) != 0) keys.add(key(Icon.lockOpen, "tablet.ship.fixed", FixedCameraControl::toggle).active(FixedCameraControl::enabled)
            .tip(Core.bundle.get("fixedcamera.toggle")).id("ship-fixed-camera"));
        if((signature & 32) != 0) keys.add(key(Icon.eye, "tablet.ship.centre", () -> control.input.recentreCamera()).tip(Core.bundle.get("tablet.ship.centre.tooltip")).id("ship-recentre"));

        if(row == ShipRow.tablet){
            bar.add(TechUI.section(Core.bundle.get("tablet.ship.title"))).growX().padBottom(3f).row();
            Table line = new Table();
            for(int i = 0; i < keys.size; i++) line.add(keys.get(i)).growX().uniformX().height(46f).padRight(i == keys.size - 1 ? 0f : gap);
            bar.add(line).growX();
        }else{
            for(TechUI.Key key : keys) bar.add(key).size(68f, 54f).padRight(gap);
        }
        return signature;
    }

    private static boolean playerAlive(){
        return player != null && !player.dead() && player.unit() != null && player.unit().isValid();
    }

    /** @return whether the route-by-taps move control applies (Novidades and star-map sectors). */
    private static boolean routeMode(){
        return orbital.game.TestNewFeaturesMode.active() || (state != null && state.rules.sector != null);
    }

    /**
     * The hull TAKE flies: the unit selected on the map (its module bar is open), otherwise - when
     * the player has no ship yet - the hull waiting at the core or the nearest one. Novidades also
     * offers the nearest ship of any kind, boss included, like its old control button.
     */
    static @Nullable Unit shipCandidate(){
        if(player == null || state == null || !state.isGame()) return null;
        Unit self = player.unit();
        Unit bar = TestFeaturesMoveControl.moduleBarOpen() ? TestFeaturesMoveControl.moduleBarUnit() : null;
        if(bar != null && bar != self && !bar.dead && bar.isValid() && bar.team == player.team() && bar.isAI() && bar.playerControllable()) return bar;
        for(Unit unit : control.input.selectedUnits){
            if(unit != null && unit != self && !unit.dead && unit.isValid() && unit.team == player.team() && unit.isAI() && unit.playerControllable()) return unit;
        }
        if(orbital.game.TestNewFeaturesMode.active()){
            if(!playerAlive()) return null;
            return orbital.entities.Units.closest(player.team(), player.x, player.y, 800f, unit -> !unit.dead && unit != self && !unit.type.internal);
        }
        return playerAlive() ? null : controlCandidate(null);
    }

    static void takeShip(){
        Unit unit = shipCandidate();
        if(unit == null) return;
        if(orbital.game.TestNewFeaturesMode.active()){
            if(!orbital.game.TestNewFeaturesMode.takeControl(unit)){
                ui.showInfoToast(Core.bundle.get("mode.testfeatures.control.invalid"), 3f);
            }
        }else{
            Call.unitControl(player, unit);
        }
    }

    /** @return whether the player flies a hull it took over, which RELEASE hands back to the AI. */
    static boolean canReleaseShip(){
        return playerAlive() && !player.unit().spawnedByCore && state.rules.possessionAllowed;
    }

    /** Leaves the hull (it goes back to its AI) and respawns the player at the core. */
    static void releaseShip(){
        if(!canReleaseShip()) return;
        Unit own = player.unit();
        boolean barFollowsOwn = TestFeaturesMoveControl.moduleBarOpen() && TestFeaturesMoveControl.moduleBarUnit() == own;
        //the released hull must not keep a route or an armed order of the piloted ship
        TestFeaturesMoveControl.cancelMove();
        TestFeaturesMoveControl.cancelCommand();
        Call.unitClear(player);
        //the new controlled hull takes the place of the released one on the open unit bar
        if(barFollowsOwn){
            Unit next = player.unit();
            if(next != null && next != own && next.isValid()) TestFeaturesMoveControl.openModuleBarFor(next);
            else TestFeaturesMoveControl.closeModuleBar();
        }
    }

    private static boolean fixedMoveOffered(){
        return FixedCameraControl.enabled() && !orbital.game.TestNewFeaturesMode.active() && FixedCameraControl.selected() != null;
    }

    /** @return whether MOVE applies: a route for the own ship, or the fixed-camera order for the clicked ally. */
    static boolean canShipMove(){
        return fixedMoveOffered() || (routeMode() && playerAlive());
    }

    private static boolean shipMoveArmed(){
        return FixedCameraControl.awaitingDestination() || TestFeaturesMoveControl.awaitingDestination();
    }

    /** MOVE: arms the next map tap as the destination; pressing it again while armed cancels. */
    static void shipMove(){
        if(fixedMoveOffered()){
            if(FixedCameraControl.awaitingDestination()) FixedCameraControl.cancelMove();
            else FixedCameraControl.armMove();
            return;
        }
        if(TestFeaturesMoveControl.awaitingDestination()){
            TestFeaturesMoveControl.cancelMove();
            return;
        }
        //a ship under way ignored MOVE until it arrived: stop it, so a new place can be chosen
        if(TestFeaturesMoveControl.walking()) TestFeaturesMoveControl.cancelMove();
        TestFeaturesMoveControl.select(player.unit());
        TestFeaturesMoveControl.armMove();
    }

    private static boolean fixedCameraOffered(){
        return !orbital.game.TestNewFeaturesMode.active();
    }

    //endregion
    //region state

    /**
     * The hull the control button takes over: for ALL, the one spawned at the core that still
     * waits for its first pilot; otherwise the AI unit of the group nearest the camera.
     * Scans every unit, not the tablet roster, which skips hulls that are not commandable.
     */
    static @Nullable Unit controlCandidate(@Nullable UnitType group){
        if(player == null) return null;
        Unit self = player.unit(), best = null, bestBuilder = null;
        float bestDst = Float.MAX_VALUE, builderDst = Float.MAX_VALUE;
        boolean waiting = orbital.world.blocks.storage.CoreBlock.awaitingFirstControl(player);
        for(Unit unit : Groups.unit){
            if(unit == self || unit.dead || unit.team != player.team() || !unit.isAI() || !unit.playerControllable()) continue;
            if(group != null && unit.type != group) continue;
            if(waiting && unit.spawnedByCore) return unit;
            float dst = unit.dst2(Core.camera.position.x, Core.camera.position.y);
            if(dst < bestDst){
                best = unit;
                bestDst = dst;
            }
            //ALL prefers a hull that can build: taking over a pure miner (mono) still left the
            //player unable to place anything
            if(unit.canBuild() && dst < builderDst){
                bestBuilder = unit;
                builderDst = dst;
            }
        }
        return group == null && bestBuilder != null ? bestBuilder : best;
    }

    private void takeControl(){
        Unit unit = controlCandidate(group);
        if(unit != null) Call.unitControl(player, unit);
    }

    /** @return whether the player already flies a hull of this group (ALL: any hull). */
    private boolean controlling(){
        Unit self = player == null ? null : player.unit();
        return self != null && !self.dead && self.isValid() && (group == null || self.type == group);
    }

    private boolean any(Boolf<Unit> check){
        for(Unit unit : units){
            if((group == null || unit.type == group) && check.get(unit)) return true;
        }
        return false;
    }

    private boolean all(Boolf<Unit> check){
        boolean any = false;
        for(Unit unit : units){
            if(unit == player.unit() || (group != null && unit.type != group)) continue;
            if(!check.get(unit)) return false;
            any = true;
        }
        return any;
    }

    /** @return whether somebody other than the pilot's own hull is there to obey. */
    private boolean orderable(){
        return any(u -> u != player.unit());
    }

    private boolean can(UnitCommand command){
        return any(u -> u != player.unit() && u.type.allowCommand(u, command));
    }

    /** @return whether every unit of the group that can take this command already has it. */
    private boolean commanded(UnitCommand command){
        return can(command) && !any(u -> u != player.unit() && u.type.allowCommand(u, command)
            && !(u.controller() instanceof CommandAI ai && ai.currentCommand() == command));
    }

    private boolean noUnits(@Nullable UnitType type){
        return countOf(type) == 0;
    }

    private int countOf(@Nullable UnitType type){
        return type == null ? units.size : units.count(u -> u.type == type);
    }

    private int idle(@Nullable UnitType type){
        return units.count(u -> (type == null || u.type == type) && UnitOrders.activity(u) == Activity.idle);
    }

    private float averageHealth(@Nullable UnitType type){
        float sum = 0f;
        int count = 0;

        for(Unit unit : units){
            if(type != null && unit.type != type) continue;
            if(unit.maxHealth <= 0f) continue;
            sum += Mathf.clamp(unit.health / unit.maxHealth);
            count++;
        }

        return count == 0 ? 0f : sum / count;
    }

    /** What the group is doing, by number of units: "2 Mining · 1 Idle". */
    private String summary(@Nullable UnitType type){
        StringBuilder text = new StringBuilder();
        for(Activity activity : Activity.values()){
            int count = units.count(u -> (type == null || u.type == type) && UnitOrders.activity(u) == activity);
            if(count == 0) continue;
            if(text.length() > 0) text.append("[gray]  ·  ");
            text.append("[#").append(activity.color).append("]").append(count).append(" ").append(activity.localized());
        }
        return text.toString();
    }

    /** Rebuilds the current view of the player's units and of the type groups. */
    private void collect(){
        units.clear();
        present.clear();

        Unit self = player.unit();

        //The hull the pilot is flying keeps the Player controller, not a CommandAI, so it was
        //excluded from the tablet entirely. In the feature-test mode that is the hull the player
        //wants to command most often (e.g. the oct). Include it in the roster: map orders still go
        //only to the commandable group, but the local orders (mine, modules) work on it too.
        //Every piloted hull joins the roster, core-spawned ones included, so the tablet always
        //shows the hull the player controls after a release.
        if(self != null && self.isValid() && self.team == player.team()){
            units.add(self);
            present.add(self.type);
        }

        for(Unit unit : Groups.unit){
            if(unit.team != player.team() || unit == self || !unit.isCommandable()) continue;
            present.addUnique(unit.type);
            units.add(unit);
        }
        present.sort(type -> type.id);

        if(!present.equals(lastPresent)){
            lastPresent.set(present);
            //an armed order or the console must not stay on a group that is gone
            if(pendingGroup != null && !present.contains(pendingGroup)) cancelPendingOrder();
            buildChips();
            if(group != null && !present.contains(group)){
                group = null;
                if(expanded) buildConsole();
            }
        }
    }

    private void tick(){
        if(state == null || !state.isGame()) return;

        updateShipBar();
        collect();

        int idle = idle(null);
        status.setText(idle > 0 ? Core.bundle.format("tablet.status.idle", units.size, idle) : Core.bundle.format("tablet.status", units.size, present.size));
        status.setColor(idle > 0 ? TechUI.armed : TechUI.dim);

        if(pending != null) handleTap();
        updateHint();
    }

    private void updateHint(){
        if(pending != null){
            hint.setColor(TechUI.armed);
            hint.setText(groupName(pendingGroup) + " — " + Core.bundle.get("tablet.hint." + pending.name()));
        }else if(UnitOrders.following(idsFor(group))){
            hint.setColor(TechUI.accent);
            hint.setText(Core.bundle.get("tablet.follow.on"));
        }else{
            hint.setColor(TechUI.dim);
            hint.setText(Core.bundle.get(units.isEmpty() ? "tablet.none" : "tablet.idle"));
        }
    }

    private String groupName(@Nullable UnitType type){
        return type == null ? Core.bundle.get("tablet.filter.all") : type.localizedName;
    }

    /** Opens the regular loadout editor for a live unit of this group. */
    private void openModules(UnitType type){
        Unit pick = representative(type);
        if(pick == null){
            ui.showInfoToast("@tablet.none", 2f);
            return;
        }

        openModules(pick);
    }

    /** Opens the same equipment screen for one concrete hull, including the piloted hull. */
    private void openModules(Unit pick){
        if(loadout == null){
            loadout = new TurretLoadoutDialog();
        }
        loadout.show(pick, () -> {});
    }

    private @Nullable Unit representative(UnitType type){
        for(Unit unit : units){
            if(unit.type == type && unit.isValid()) return unit;
        }
        return null;
    }

    /** @return the ids that can take an order, without the pilot's own hull, which no command reaches. */
    private IntSeq idsFor(@Nullable UnitType type){
        actionIds.clear();
        for(Unit unit : units){
            if(unit != player.unit() && (type == null || unit.type == type)) actionIds.add(unit.id);
        }
        return actionIds;
    }

    //endregion
    //region orders

    /** @return the group's ids, refreshed, after dropping an armed order; empty (with a notice) when nobody is there. */
    private IntSeq target(){
        cancelPendingOrder();
        collect();
        IntSeq ids = idsFor(group);
        if(ids.isEmpty()) ui.showInfoToast("@tablet.none", 2f);
        return ids;
    }

    private void arm(MapOrder order){
        boolean same = pending == order && pendingGroup == group;
        if(target().isEmpty() || same) return;
        pending = order;
        pendingGroup = group;
    }

    private void stopOrders(){
        cancelPendingOrder();
        collect();
        if(noUnits(group)) return;
        UnitOrders.stop(idsFor(group));
        Unit self = player.unit();
        if(self != null && units.contains(self) && (group == null || self.type == group)) UnitOrders.stopOwn();
        ui.showInfoToast("@tablet.sent.stop", 2f);
    }

    private void holdPosition(){
        IntSeq ids = target();
        if(ids.isEmpty()) return;
        UnitOrders.hold(ids);
        ui.showInfoToast("@tablet.sent.hold", 2f);
    }

    private void defend(){
        UnitOrders.toggleAutoDefend();
    }

    private void attackGroup(){
        cancelPendingOrder();
        collect();
        IntSeq ids = idsFor(group);
        if(ids.isEmpty()){
            ui.showInfoToast("@tablet.none", 2f);
            return;
        }
        UnitOrders.attackOrder(ids);
    }

    private void toggleFollow(){
        IntSeq ids = target();
        if(ids.isEmpty()) return;
        boolean on = !UnitOrders.following(ids);
        UnitOrders.follow(ids, on);
        ui.showInfoToast(on ? "@tablet.sent.follow" : "@tablet.sent.stop", 2f);
    }

    /** Puts the group's builders into construction mode (rebuild command) or takes them out again. */
    private void toggleConstruction(){
        if(!can(UnitCommand.rebuildCommand)){
            ui.showInfoToast("@tablet.build.none", 2f);
            return;
        }
        boolean on = !commanded(UnitCommand.rebuildCommand);
        UnitOrders.construct(target(), on);
        ui.showInfoToast(Core.bundle.get(on ? "tablet.sent.build" : "tablet.build.off"), 2f);
    }

    /** Opens the ore chooser: every mineral, or one specific ore for the group. */
    private void openMine(){
        cancelPendingOrder();
        collect();
        UnitType chosen = group;
        Unit sample = units.find(u -> (chosen == null || u.type == chosen) && u.type.allowCommand(u, UnitCommand.mineCommand));
        if(sample == null){
            ui.showInfoToast("@tablet.mine.none", 2f);
            return;
        }
        new MiningOrderDialog(sample, item -> sendMine(chosen, item)).show();
    }

    /** Sends the mining command to the group; a null item means automatic mining of every ore. */
    private void sendMine(@Nullable UnitType group, @Nullable Item item){
        collect();
        IntSeq ids = minerIdsFor(group);
        Unit self = player.unit();

        //The piloted hull is not controlled by CommandAI, so the RPC cannot reach it. Apply the
        //same order locally before reporting failure: in the feature-test mode it is usually the
        //only hull the player has, and it must mine when the tablet says so.
        boolean selfMined = self != null && self.isValid() && self.team == player.team()
            && (group == null || self.type == group)
            && self.type.allowCommand(self, UnitCommand.mineCommand)
            && InputHandler.commandLocalMine(self, item) != null;

        if(ids.isEmpty() && !selfMined){
            ui.showInfoToast("@tablet.mine.none", 2f);
            return;
        }

        if(ids.size > 0){
            UnitOrders.release(ids);
            InputHandler.setUnitCommandChunked(ids, UnitCommand.mineCommand);
            InputHandler.setMiningStance(ids, item);
        }

        ui.showInfoToast(Core.bundle.format("tablet.sent.mine",
            item == null ? Core.bundle.get("tablet.mine.all") : item.localizedName), 2f);
    }

    private IntSeq minerIdsFor(@Nullable UnitType group){
        actionIds.clear();
        for(Unit unit : units){
            if(unit == player.unit()) continue;
            if((group == null || unit.type == group) && unit.type.allowCommand(unit, UnitCommand.mineCommand)) actionIds.add(unit.id);
        }
        return actionIds;
    }

    private void recall(){
        Vec2 anchor = UnitOrders.anchor();
        if(anchor == null){
            ui.showInfoToast("@tablet.noAnchor", 2f);
            return;
        }
        IntSeq ids = target();
        if(ids.isEmpty()) return;
        UnitOrders.move(ids, anchor);
        ui.showInfoToast("@tablet.sent.recall", 2f);
    }

    /** Shows the units of the group one after the other. */
    private void locate(){
        collect();
        Seq<Unit> found = units.select(u -> group == null || u.type == group);
        if(found.isEmpty()) return;
        Unit unit = found.get(locateIndex++ % found.size);
        control.input.panCamera(new Vec2(unit.x, unit.y));
    }

    private void cancelOrder(){
        if(cancelPendingOrder()) return;
        IntSeq ids = idsFor(group);
        if(UnitOrders.following(ids)) UnitOrders.stop(ids);
    }

    /** @return whether a map order is armed and the next tap on the world belongs to it. */
    public boolean awaitingMapTap(){
        return pending != null;
    }

    /** Drops an armed map order (Esc/Back). @return whether there was one to drop. */
    public boolean cancelPendingOrder(){
        if(pending == null) return false;
        pending = null;
        pendingGroup = null;
        tapTracking = false;
        return true;
    }

    private void handleTap(){
        float x = Core.input.mouseX(), y = Core.input.mouseY();

        if(Core.scene.hasDialog() || Core.scene.hasKeyboard() || Core.scene.hasMouse(x, y)){
            tapTracking = false;
            return;
        }

        if(Core.input.keyTap(KeyCode.escape)){
            cancelPendingOrder();
            return;
        }

        if(Core.input.isTouched()){
            if(!tapTracking){
                tapTracking = true;
                tapX = x;
                tapY = y;
            }
        }else if(tapTracking){
            tapTracking = false;

            //a drag is the camera, only a short tap is an order
            float limit = Scl.scl(14f);
            if(Mathf.dst2(tapX, tapY, x, y) <= limit * limit){
                execute(Core.input.mouseWorld(x, y).cpy());
            }
        }
    }

    private void execute(Vec2 pos){
        MapOrder order = pending;
        IntSeq ids = idsFor(pendingGroup);
        cancelPendingOrder();
        UnitOrders.execute(order, ids, pos);
    }

    //endregion

    /** One group of the strip: icon, count, health, and an amber light while some of it stands idle. */
    private class Chip extends Button{
        private final @Nullable UnitType type;

        Chip(@Nullable UnitType type){
            super(new ButtonStyle());
            this.type = type;
            name = "tablet-group-" + (type == null ? "all" : type.name);
            margin(4f);
            table(row -> {
                row.add(new TechUI.Glyph(type == null ? Icon.units : new TextureRegionDrawable(type.uiIcon))).size(24f);
                row.label(() -> "×" + countOf(type)).style(Styles.outlineLabel).fontScale(0.65f).padLeft(4f);
            }).grow().row();
            add(new TechUI.Meter(() -> averageHealth(type), () -> TechUI.health(averageHealth(type)))).growX().height(4f);
            clicked(() -> select(type));
            addListener(Tooltip.Tooltips.getInstance().create(groupName(type), true));
        }

        @Override
        public void draw(){
            boolean on = expanded && group == type;
            float a = parentAlpha, cut = Scl.scl(7f);
            TechUI.glass(x, y, width, height, cut, 0.8f * a);
            TechUI.fill(x, y, width, height, cut, TechUI.accent, (on ? 0.28f : isOver() ? 0.14f : 0f) * a);
            TechUI.frame(x, y, width, height, cut, TechUI.accent, (on ? 0.95f : 0.35f) * a, on ? 1.8f : 1f);
            if(type != null && idle(type) > 0) TechUI.light(x + width - Scl.scl(7f), y + height - Scl.scl(7f), Scl.scl(2.6f), TechUI.armed, a);
            super.draw();
        }
    }
}

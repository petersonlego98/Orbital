package orbital.ui.fragments;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.ai.*;
import orbital.ai.types.*;
import orbital.core.UI;
import orbital.gen.*;
import orbital.input.*;
import orbital.input.UnitOrders.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.ui.dialogs.*;

import static orbital.Vars.*;

/**
 * Command panel of the touch interface: a tap on a unit opens it at the bottom of the screen. It
 * is the touch counterpart of {@link UnitCommandTablet} and gives the same orders through the same
 * code ({@link UnitOrders}).
 *
 * <p>The title bar identifies the hull and says what it is doing; under it come the orders that
 * apply to it - and only those, so there is never a dead key - and its modules. For an ally with
 * siblings a switch sends the orders to the whole type. The panel folds to its title bar, so it
 * can stay open without covering the battle.</p>
 */
class UnitCommandPanel extends TechUI.Panel{
    private static final float gap = 4f;

    private final boolean wide;
    /** Fills the module strip; owned by the HUD, which shares it with the classic bar. */
    private final Cons2<Table, Unit> modules;
    private final Cons2<Unit, Item> mine;

    private final IntSeq ids = new IntSeq();
    private @Nullable Unit unit;
    private boolean wholeType, folded;
    private float room = 400f;
    private long signature = Long.MIN_VALUE;

    /** @param wide horizontal screen: the modules sit beside the orders, the height is scarce. */
    UnitCommandPanel(boolean wide, Cons2<Table, Unit> modules, Cons2<Unit, Item> mine){
        this.wide = wide;
        this.modules = modules;
        this.mine = mine;
        name = "unit-command-panel";
        touchable = arc.scene.event.Touchable.enabled;
        margin(8f);
        left();
        update(this::refresh);
    }

    /** Sets the width the panel may take, in ui units. */
    void setRoom(float room){
        this.room = room;
    }

    private boolean own(){
        return unit != null && unit == player.unit();
    }

    /** Rebuilds only when what must be on the panel changed; live values are read by the widgets. */
    private void refresh(){
        Unit next = TestFeaturesMoveControl.moduleBarOpen() ? TestFeaturesMoveControl.moduleBarUnit() : null;
        if(next != unit){
            unit = next;
            wholeType = false;
            signature = Long.MIN_VALUE;
        }
        if(unit == null){
            clearChildren();
            return;
        }

        collect();
        long state = own() ? 1 : 0;
        for(boolean bit : new boolean[]{folded, siblings() > 1, UnitCommandTablet.canReleaseShip(), UnitCommandTablet.canShipMove(),
            canTake(), unit.canMine(), threatened(), canHold()}){
            state = state * 2 + (bit ? 1 : 0);
        }
        state = state * 4096 + Math.round(room);
        if(state != signature){
            signature = state;
            rebuild();
        }
    }

    /** The units the orders go to: this one, or every commandable unit of its type. */
    private void collect(){
        ids.clear();
        if(!wholeType){
            ids.add(unit.id);
            return;
        }
        for(Unit other : Groups.unit){
            if(other.type == unit.type && other.team == player.team() && other != player.unit() && other.isCommandable()) ids.add(other.id);
        }
    }

    private int siblings(){
        if(own()) return 1;
        int count = 0;
        for(Unit other : Groups.unit){
            if(other.type == unit.type && other.team == player.team() && other != player.unit() && other.isCommandable()) count++;
        }
        return count;
    }

    private boolean canTake(){
        return !own() && UnitCommandTablet.shipCandidate() == unit;
    }

    private boolean canHold(){
        return !own() && unit.type.allowStance(unit, UnitStance.holdPosition);
    }

    private static boolean threatened(){
        return !net.active() && HintsFragment.hasHostileUnits();
    }

    private void rebuild(){
        clearChildren();
        float inner = Math.max(200f, (wide ? Math.min(room, 760f) : room) - 16f);
        float orders = wide ? Math.min(inner, 400f) : inner;

        Table main = new Table();
        main.left().top();
        title(main, orders);
        if(!folded){
            main.row();
            main.add(orderKeys(orders)).left().padTop(6f);
        }
        add(main).left().top();

        if(folded) return;

        Table strip = new Table();
        Unit shown = unit;
        modules.get(strip, shown);
        if(wide){
            pane(Styles.noBarPane, strip).scrollY(false).maxWidth(Math.max(0f, inner - orders - 12f)).padLeft(12f).top();
        }else{
            row();
            add(TechUI.section(Core.bundle.get("unit.panel.modules"))).width(inner).padTop(6f).padBottom(3f).row();
            pane(Styles.noBarPane, strip).scrollY(false).width(inner).left();
        }
    }

    private void title(Table main, float width){
        Unit shown = unit;
        Table bar = new Table();
        bar.left();

        bar.add(new TechUI.Portrait(() -> shown.type.uiIcon, () -> shown.health / Math.max(1f, shown.maxHealth))).size(54f).padRight(8f);

        Table info = new Table();
        info.left();
        Label name = info.add(shown.type.localizedName).style(Styles.outlineLabel).growX().left().minWidth(0f).get();
        name.setEllipsis(true);
        name.setFontScale(0.95f);
        info.row();

        //what it is doing, replaced by the instruction while an order waits for its map tap
        //(the colour goes in the text: an update of its own would replace the one that refreshes it)
        Label doing = info.label(() -> "[#" + (armed() ? TechUI.armed : UnitOrders.refusal() != null ? TechUI.bad : UnitOrders.activity(shown).color) + "]" + statusText()).style(Styles.outlineLabel).growX().left().minWidth(0f).get();
        doing.setFontScale(0.65f);
        doing.setEllipsis(true);
        info.row();

        info.table(hull -> {
            hull.left();
            hull.add(new TechUI.Meter(() -> shown.health / Math.max(1f, shown.maxHealth), () -> TechUI.health(shown.health / Math.max(1f, shown.maxHealth)))
                .extra(() -> shown.shield / Math.max(1f, shown.maxHealth))).growX().height(7f);
            hull.label(() -> UI.formatAmount((long)Math.max(0f, shown.health)) + "/" + UI.formatAmount((long)shown.maxHealth)
                + (shown.shield >= 1f ? " [#4ad7ff]+" + UI.formatAmount((long)shown.shield) : ""))
                .style(Styles.outlineLabel).fontScale(0.6f).padLeft(6f);
        }).growX().padTop(2f);
        bar.add(info).growX().minWidth(0f);

        if(siblings() > 1){
            bar.add(new TechUI.Key(Icon.units, Core.bundle.get("unit.panel.type"), 20f, () -> {
                wholeType = !wholeType;
                TestFeaturesMoveControl.cancelCommand();
            }).active(() -> wholeType).tip(Core.bundle.get("unit.panel.type.tip")).id("unit-scope")).size(62f, 48f).padLeft(6f);
        }
        bar.add(TechUI.plain(folded ? Icon.upOpen : Icon.downOpen, () -> folded = !folded)).size(44f, 48f).padLeft(4f).name("unit-fold");
        bar.add(TechUI.plain(Icon.cancel, TestFeaturesMoveControl::closeModuleBar)).size(44f, 48f).name("unit-close");
        main.add(bar).width(width).left();
    }

    private static boolean armed(){
        return TestFeaturesMoveControl.armedOrder() != null || TestFeaturesMoveControl.awaitingDestination();
    }

    private CharSequence statusText(){
        MapOrder order = TestFeaturesMoveControl.armedOrder();
        if(order != null) return Core.bundle.get("tablet.hint." + order.name());
        if(TestFeaturesMoveControl.awaitingDestination()) return Core.bundle.get("tablet.hint.move");
        if(unit == null) return "";
        if(UnitOrders.refusal() != null) return Core.bundle.get(UnitOrders.refusal());
        String text = own() && TestFeaturesMoveControl.walking() ? Activity.moving.localized() : UnitOrders.activity(unit).localized();
        return wholeType ? text + "  ·  " + Core.bundle.format("unit.panel.group", ids.size) : text;
    }

    private Table orderKeys(float width){
        Seq<TechUI.Key> keys = new Seq<>();
        if(own()) ownKeys(keys);
        else allyKeys(keys);
        if(!net.active()){
            keys.add(key(Icon.defense, "tablet.order.defend", HudFragment::defendAllies)
                .active(UnitOrders::autoDefendEnabled).text(UnitOrders::autoDefendLabel).id("unit-defend-compact"));
        }

        //the keys fill the row evenly: 4 to 6 of them across, whatever the screen and the orders
        int columns = Mathf.clamp((int)(width / (wide ? 64f : 84f)), 4, 6);
        columns = Math.min(columns, Math.max(4, keys.size > columns ? (keys.size + 1) / 2 : keys.size));
        float size = (width - gap * (columns - 1)) / columns;
        Table grid = new Table();
        grid.left();
        for(int i = 0; i < keys.size; i++){
            boolean last = i % columns == columns - 1;
            grid.add(keys.get(i)).size(size, wide ? 50f : 54f).padRight(last ? 0f : gap).padBottom(gap);
            if(last) grid.row();
        }
        return grid;
    }

    /** The own ship is flown, not commanded: its orders act on the pilot's hull. */
    private void ownKeys(Seq<TechUI.Key> keys){
        if(UnitCommandTablet.canShipMove()){
            keys.add(key(Icon.move, "tablet.order.move", UnitCommandTablet::shipMove)
                .active(TestFeaturesMoveControl::walking).armedIf(TestFeaturesMoveControl::awaitingDestination).id("testfeatures-move-compact"));
        }
        if(unit.canMine()) keys.add(mineKey());
        keys.add(key(Icon.pause, "tablet.order.stop", UnitOrders::stopOwn).id("unit-stop"));
        keys.add(key(Icon.eye, "tablet.ship.centre", () -> control.input.recentreCamera()).id("unit-locate"));
        if(UnitCommandTablet.canReleaseShip()) keys.add(key(Icon.exit, "tablet.ship.release", UnitCommandTablet::releaseShip).id("unit-release"));
    }

    private void allyKeys(Seq<TechUI.Key> keys){
        if(canTake()) keys.add(key(Icon.play, "tablet.ship.take", UnitCommandTablet::takeShip).id("unit-take"));
        keys.add(mapKey(Icon.move, MapOrder.move).id("testfeatures-move-compact"));
        if(UnitOrders.isDefender(unit)){
            keys.add(key(Icon.commandAttack, "tablet.order.attack", () -> {
                TestFeaturesMoveControl.cancelCommand();
                UnitOrders.attackOrder(ids);
            }).active(() -> UnitOrders.attacking(ids)).text(UnitOrders::attackLabel).id("unit-attack"));
        }
        keys.add(mapKey(Icon.refresh, MapOrder.patrol).id("unit-patrol"));
        keys.add(key(Icon.players, "tablet.order.follow", () -> {
            TestFeaturesMoveControl.cancelCommand();
            UnitOrders.follow(ids, !UnitOrders.following(ids));
        }).active(() -> UnitOrders.following(ids)).id("unit-follow"));
        if(unit.canMine()) keys.add(mineKey());
        if(unit.type.allowCommand(unit, UnitCommand.rebuildCommand)){
            keys.add(key(Icon.hammer, "tablet.order.build", () -> UnitOrders.construct(ids, !doing(UnitCommand.rebuildCommand)))
                .active(() -> doing(UnitCommand.rebuildCommand)).id("unit-build"));
        }
        if(canHold()) keys.add(key(Icon.lock, "tablet.order.hold", () -> UnitOrders.hold(ids)).active(() -> UnitOrders.activity(unit) == Activity.holding).id("unit-hold"));
        keys.add(key(Icon.pause, "tablet.order.stop", () -> {
            TestFeaturesMoveControl.cancelCommand();
            UnitOrders.stop(ids);
        }).id("unit-stop"));
        keys.add(key(Icon.eye, "tablet.order.locate", () -> control.input.panCamera(new Vec2(unit.x, unit.y))).id("unit-locate"));
    }

    private boolean doing(UnitCommand command){
        return unit != null && unit.controller() instanceof CommandAI ai && ai.currentCommand() == command;
    }

    private TechUI.Key mineKey(){
        return key(UnitCommand.mineCommand.getIcon(), "tablet.order.mine", () -> {
            Unit target = unit;
            new MiningOrderDialog(target, item -> {
                if(!wholeType){
                    UnitOrders.release(IntSeq.with(target.id));
                    mine.get(target, item);
                    return;
                }
                UnitOrders.release(ids);
                InputHandler.setUnitCommandChunked(ids, UnitCommand.mineCommand);
                InputHandler.setMiningStance(ids, item);
                ui.showInfoToast(Core.bundle.format("tablet.sent.mine", item == null ? Core.bundle.get("tablet.mine.all") : item.localizedName), 2f);
            }).show();
        }).active(() -> unit != null && UnitOrders.activity(unit) == Activity.mining).id("testfeatures-mine-compact");
    }

    /** An order that needs a place: the first press arms it, a second one gives up. */
    private TechUI.Key mapKey(arc.scene.style.Drawable icon, MapOrder order){
        TechUI.Key key = key(icon, "tablet.order." + order.name(), () -> {
            if(TestFeaturesMoveControl.armedOrder() == order) TestFeaturesMoveControl.cancelCommand();
            else TestFeaturesMoveControl.armCommand(order, ids);
        }).armedIf(() -> TestFeaturesMoveControl.armedOrder() == order);
        if(order == MapOrder.attack) key.text(UnitOrders::attackLabel);
        return key;
    }

    private static TechUI.Key key(arc.scene.style.Drawable icon, String text, Runnable action){
        return new TechUI.Key(icon, Core.bundle.get(text), 26f, action);
    }
}

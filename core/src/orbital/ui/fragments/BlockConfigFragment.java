package orbital.ui.fragments;

import arc.*;
import arc.graphics.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.actions.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.content.*;
import orbital.game.*;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;

import static orbital.Vars.*;

/**
 * Unified building popup shown after tapping the player's building.
 *
 * <p>It holds the building's own configuration controls (when it has any), its name, level,
 * health/status bars, current state and the minerals required for the next evolution together
 * with the evolve button. This replaces the old pair of a separate status panel and a level-only
 * configuration popup.</p>
 */
public class BlockConfigFragment{
    Table table = new Table();
    Building selected;

    public void build(Group parent){
        table.visible = false;
        parent.addChild(table);

        Events.on(ResetEvent.class, e -> forceHide());
    }

    public void forceHide(){
        table.clearActions();
        table.visible = false;
        selected = null;
    }

    public boolean isShown(){
        return table.visible && selected != null;
    }

    public Building getSelected(){
        return selected;
    }

    public void showConfig(Building tile){
        if(selected != null) selected.onConfigureClosed();
        if(tile.configTapped()){
            selected = tile;

            // A pending close must never hide the new selection.
            table.clearActions();
            table.visible = true;
            table.clearChildren();
            table.top().left();
            table.background(Styles.black9);
            float u = DesktopLayout.active() ? DesktopLayout.scale() : 1f;

            //build the block-specific controls first so the card can take the widest section
            Table config = new Table();
            tile.buildConfiguration(config);
            config.pack();
            float screenWidth = Core.scene.getWidth() / Scl.scl(1f) - 24f;
            float baseWidth = DesktopLayout.active() ? DesktopLayout.s(310f) : 300f;
            float width = Math.min(screenWidth, Math.max(baseWidth, config.getPrefWidth()));

            table.margin(DesktopLayout.s(10f));

            //header: icon, name, level and close
            Table head = new Table();
            head.left();
            head.image(tile.block.getDisplayIcon(tile.tile)).scaling(Scaling.fit)
                .size(DesktopLayout.s(40f)).padRight(DesktopLayout.s(8f));
            head.table(info -> {
                info.left();
                info.add(tile.block.getDisplayName(tile.tile), Styles.outlineLabel).left().wrap().growX().row();
                info.label(() -> Core.bundle.format("building.level.label", tile.level, BuildingLevels.maxLevel))
                    .color(Color.lightGray).fontScale(0.8f * u).left();
            }).growX();
            float closeSize = DesktopLayout.s(36f);
            ImageButton close = head.button(Icon.cancel, Styles.clearNonei, this::hideConfig)
                .size(closeSize).top().right().get();
            close.resizeImage(closeSize * 0.58f);
            DesktopLayout.scaleLabels(head, u);
            table.add(head).width(width).row();

            //the block's own bars: health, items, liquids, power, progress
            Table bars = new Table();
            bars.defaults().growX().height(DesktopLayout.s(18f)).pad(DesktopLayout.s(2f));
            tile.displayBars(bars);
            if(bars.getChildren().size > 0){
                table.add(bars).width(width).padTop(DesktopLayout.s(4f)).row();
            }

            Label stateLabel = new Label(() -> BuildingStatusFragment.stateText(tile));
            stateLabel.setFontScale(0.85f * u);
            stateLabel.setWrap(true);
            stateLabel.setAlignment(Align.left);
            stateLabel.visible(() -> !BuildingStatusFragment.stateText(tile).isEmpty());
            table.add(stateLabel).width(width).left().padTop(DesktopLayout.s(2f)).row();

            if(config.getChildren().size > 0){
                table.image().color(Pal.gray).height(DesktopLayout.s(2f)).width(width)
                    .padTop(DesktopLayout.s(8f)).padBottom(DesktopLayout.s(6f)).row();
                table.add(config).left().growX().row();
            }

            //items stored in this building (e.g. the core's minerals), with click-to-withdraw
            if(tile.block.hasItems && tile.items != null && tile.items.total() > 0 && tile.block.isAccessible()){
                Table inv = new Table();
                inv.left();
                inv.add("@category.items").style(Styles.outlineLabel).color(TechUI.accent).left()
                    .padBottom(DesktopLayout.s(4f)).row();
                Table grid = new Table();
                grid.left();
                float rowWidth = width - DesktopLayout.s(20f);
                float colWidth = rowWidth / 3f;
                int itemCount = 0;
                for(Item item : content.items()){
                    if(tile.items.get(item) <= 0) continue;
                    Table entry = new Table(Styles.black6);
                    entry.touchable = Touchable.enabled;
                    entry.left();
                    entry.margin(DesktopLayout.s(4f));
                    entry.image(item.uiIcon).size(DesktopLayout.s(22f)).padRight(DesktopLayout.s(5f));
                    entry.label(() -> orbital.core.UI.formatAmount(tile.items.get(item)))
                        .color(Color.lightGray).left().growX();
                    entry.addListener(new ClickListener(){
                        @Override
                        public void clicked(InputEvent event, float x, float y){
                            if(player.dead() || state.isPaused() || !tile.isValid() || !tile.canWithdraw()
                                || !player.within(tile, itemTransferRange) || !player.unit().acceptsItem(item)) return;
                            int amount = Math.min(tile.items.get(item), player.unit().maxAccepted(item));
                            if(amount > 0){
                                Call.requestItem(player, tile, item, amount);
                                if(net.client()) Events.fire(new WithdrawEvent(tile, player, item, amount));
                            }
                        }
                    });
                    grid.add(entry).width(colWidth).pad(DesktopLayout.s(2f)).left();
                    if(++itemCount % 3 == 0) grid.row();
                }
                if(itemCount % 3 != 0) grid.row();
                inv.add(grid).width(rowWidth).left().row();

                table.image().color(Pal.gray).height(DesktopLayout.s(2f)).width(width)
                    .padTop(DesktopLayout.s(8f)).padBottom(DesktopLayout.s(6f)).row();
                table.add(inv).width(width).row();
            }

            //evolution: progress, required minerals and evolve action
            Table evolution = new Table();
            evolution.left();

            Table evolve = new Table();
            evolve.add(new Bar(() -> Core.bundle.format("building.level.evolving", tile.level, tile.evolveTarget),
                () -> Pal.accent, () -> Math.max(0f, tile.evolutionProgress())))
                .growX().height(DesktopLayout.s(18f)).pad(DesktopLayout.s(2f));
            evolve.visible(() -> tile.evolving);
            evolution.add(evolve).width(width - DesktopLayout.s(20f)).row();

            if(BuildingLevels.isComplete(tile) && tile.level < BuildingLevels.maxLevel){
                evolution.image().color(Pal.gray).height(DesktopLayout.s(2f)).width(width - DesktopLayout.s(20f))
                    .padTop(DesktopLayout.s(6f)).padBottom(DesktopLayout.s(4f)).row();
                evolution.add("@research.detail.requirements").style(Styles.outlineLabel)
                    .color(TechUI.accent).left().padBottom(DesktopLayout.s(4f)).row();

                ItemStack[] cost = BuildingLevels.upgradeCost(tile.block, tile.level + 1);
                if(cost.length == 0){
                    evolution.add("@building.level.free").color(Color.lightGray).left().row();
                }else{
                    float rowWidth = width - DesktopLayout.s(20f);
                    for(ItemStack stack : cost){
                        Table row = new Table();
                        row.left();
                        row.image(stack.item.uiIcon).size(DesktopLayout.s(20f)).padRight(DesktopLayout.s(5f));
                        row.label(() -> {
                            Building core = player.core();
                            int have = core == null ? 0 : core.items.get(stack.item);
                            return stack.item.localizedName + "  "
                                + (have >= stack.amount ? "[lightgray]" : "[scarlet]")
                                + have + " / " + stack.amount + "[]";
                        }).color(Color.lightGray).left().growX();
                        evolution.add(row).width(rowWidth).left().padTop(DesktopLayout.s(2f)).row();
                    }
                }

                DesktopLayout.scaleLabels(evolution, u);
                TextButton upgrade = evolution.button(Core.bundle.get("research.modules.upgrade"), Icon.upOpen,
                    Styles.defaultt, () -> {
                        if(BuildingLevels.upgrade(tile, player.team())) showConfig(tile);
                    }).growX().height(DesktopLayout.s(50f)).padTop(DesktopLayout.s(8f)).get();
                upgrade.setDisabled(!BuildingLevels.canUpgrade(tile, player.team()));
                upgrade.update(() -> upgrade.setDisabled(!BuildingLevels.canUpgrade(tile, player.team())));
                DesktopLayout.scaleButton(upgrade, u, DesktopLayout.s(26f));
            }else if(BuildingLevels.isComplete(tile) && tile.level >= BuildingLevels.maxLevel){
                DesktopLayout.scaleLabels(evolution, u);
                evolution.add("@building.level.max").fontScale(u).color(Color.lightGray).left().padTop(DesktopLayout.s(4f)).row();
            }

            table.add(evolution).width(width).padTop(DesktopLayout.s(8f)).row();

            table.pack();
            placeFixed();
            table.setTransform(true);
            table.actions(Actions.scaleTo(0f, 1f), Actions.visible(true),
            Actions.scaleTo(1f, 1f, 0.07f, Interp.pow3Out));

            table.update(() -> {
                if(selected != null && selected.shouldHideConfigure(player)){
                    hideConfig();
                    return;
                }

                table.setOrigin(Align.center);
                if(selected == null || selected.block == Blocks.air || !selected.isValid()
                    || state.isMenu() || ui.hudfrag == null || !ui.hudfrag.shown()){
                    hideConfig();
                }else{
                    placeFixed();
                }
            });
        }
    }

    /** Keeps the popup fixed on screen so panning the camera never hides it. */
    private void placeFixed(){
        float sh = Core.scene.getHeight() - Core.scene.marginBottom - Core.scene.marginTop;
        float margin = DesktopLayout.s(12f);
        float x = margin;
        float y = Math.max(margin, (sh - table.getHeight()) / 2f);
        table.setPosition(x, y);
    }

    public boolean hasConfigMouse(){
        Element e = Core.scene.getHoverElement();
        return e != null && (e == table || e.isDescendantOf(table));
    }

    public void hideConfig(){
        if(selected == null) return;
        table.clearActions();
        selected.onConfigureClosed();
        selected = null;
        table.actions(Actions.scaleTo(0f, 1f, 0.06f, Interp.pow3Out), Actions.visible(false));
    }
}

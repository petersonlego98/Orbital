package orbital.ui.fragments;

import arc.*;
import arc.graphics.*;
import arc.math.*;
import arc.math.geom.*;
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
 *
 * <p>It is anchored to the right edge of the screen and its height is kept between the build
 * button (above) and the unit HUD (below), on both the ARM and x86 layouts. A building whose
 * popup is taller than that band scrolls its body instead of growing off the screen, so no
 * control is ever placed where it cannot be tapped.</p>
 */
public class BlockConfigFragment{
    private static final float popupMargin = 12f;
    Table table = new Table();
    Building selected;
    /** Scrollable body below the fixed header, present while the popup is shown. */
    private @Nullable ScrollPane bodyPane;
    private @Nullable Cell<?> bodyCell;
    private float headerHeightUi, lastBodyMaxUi = -1f;
    /** HUD widgets used as vertical anchors, resolved once and reused every frame. */
    private @Nullable Element buildCompact, buildClassic, buildWaves, unitTablet, unitPanel;
    private boolean anchorsResolved;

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
            float scale = Math.max(0.01f, Scl.scl(1f));

            //build the block-specific controls first so the card can take the widest section
            Table config = new Table();
            tile.buildConfiguration(config);
            config.pack();
            float marginUi = DesktopLayout.s(10f);
            float usableWidth = Core.scene.getWidth() - Core.scene.marginLeft - Core.scene.marginRight;
            //outer margins and the 12-unit gap on both sides of the screen
            float screenWidth = Math.max(120f, usableWidth / scale - marginUi * 2f - popupMargin * 2f);
            float baseWidth = DesktopLayout.active() ? DesktopLayout.s(310f) : 300f;
            float width = Math.min(screenWidth, Math.max(baseWidth, config.getPrefWidth()));

            table.margin(marginUi);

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
            head.pack();
            headerHeightUi = head.getHeight() / scale;
            table.add(head).width(width).row();

            //everything below the header scrolls inside the vertical band so the popup never
            //overflows the screen or covers the build button / unit HUD
            Table body = new Table();
            body.top().left();

            //the block's own bars: health, items, liquids, power, progress
            Table bars = new Table();
            bars.defaults().growX().height(DesktopLayout.s(18f)).pad(DesktopLayout.s(2f));
            tile.displayBars(bars);
            if(bars.getChildren().size > 0){
                body.add(bars).width(width).padTop(DesktopLayout.s(4f)).row();
            }

            Label stateLabel = new Label(() -> BuildingStatusFragment.stateText(tile));
            stateLabel.setFontScale(0.85f * u);
            stateLabel.setWrap(true);
            stateLabel.setAlignment(Align.left);
            stateLabel.visible(() -> !BuildingStatusFragment.stateText(tile).isEmpty());
            body.add(stateLabel).width(width).left().padTop(DesktopLayout.s(2f)).row();

            if(config.getChildren().size > 0){
                body.image().color(Pal.gray).height(DesktopLayout.s(2f)).width(width)
                    .padTop(DesktopLayout.s(8f)).padBottom(DesktopLayout.s(6f)).row();
                body.add(config).left().growX().row();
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

            //the core's long item list would push the evolve button off the visible part of the
            //popup, so for the Núcleo the evolution goes right at the top, above the items
            boolean coreBuilding = tile.block instanceof orbital.world.blocks.storage.CoreBlock;
            if(coreBuilding){
                body.image().color(Pal.gray).height(DesktopLayout.s(2f)).width(width)
                    .padTop(DesktopLayout.s(8f)).padBottom(DesktopLayout.s(6f)).row();
                body.add(evolution).width(width).row();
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

                body.image().color(Pal.gray).height(DesktopLayout.s(2f)).width(width)
                    .padTop(DesktopLayout.s(8f)).padBottom(DesktopLayout.s(6f)).row();
                body.add(inv).width(width).row();
            }

            if(!coreBuilding){
                body.add(evolution).width(width).padTop(DesktopLayout.s(8f)).row();
            }

            ScrollPane.ScrollPaneStyle paneStyle = new ScrollPane.ScrollPaneStyle(Styles.smallPane);
            paneStyle.vScroll = Styles.none;
            paneStyle.vScrollKnob = Styles.none;
            paneStyle.hScroll = Styles.none;
            paneStyle.hScrollKnob = Styles.none;
            bodyPane = new ScrollPane(body, paneStyle);
            bodyPane.setScrollingDisabled(true, false);
            bodyPane.setFadeScrollBars(false);
            bodyPane.setOverscroll(false, false);
            bodyPane.setClamp(true);

            float[] band = verticalBand();
            float bandUi = Math.max(0f, (band[1] - band[0]) / scale);
            lastBodyMaxUi = Math.max(60f, bandUi - marginUi * 2f - headerHeightUi - 2f);
            bodyCell = table.add(bodyPane).width(width).maxHeight(lastBodyMaxUi).left();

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

    /**
     * Keeps the popup fixed on the right edge, vertically between the build button and the unit
     * HUD, so panning the camera never hides it and a tall popup never leaves the screen.
     */
    private void placeFixed(){
        if(table.parent == null) return;
        float scale = Math.max(0.01f, Scl.scl(1f));
        float margin = DesktopLayout.s(popupMargin) * scale;
        float[] band = verticalBand();
        float bandUi = Math.max(0f, (band[1] - band[0]) / scale);
        float maxUi = Math.max(60f, bandUi - DesktopLayout.s(10f) * 2f - headerHeightUi - 2f);
        if(bodyCell != null && Math.abs(maxUi - lastBodyMaxUi) > 0.5f){
            lastBodyMaxUi = maxUi;
            bodyCell.maxHeight(maxUi);
            table.invalidateHierarchy();
        }
        table.pack();

        float sw = Core.scene.getWidth() - Core.scene.marginLeft - Core.scene.marginRight;
        float x = Math.max(margin, sw - table.getWidth() - margin);
        float y = band[0] + (band[1] - band[0] - table.getHeight()) / 2f;
        y = Mathf.clamp(y, band[0], Math.max(band[0], band[1] - table.getHeight()));
        table.setPosition(x, y);
    }

    /**
     * @return the vertical band the popup may occupy, in scene coordinates (y up):
     * {@code {bottom, top}}, where bottom is the top of the unit HUD and top is the bottom of the
     * build button. Falls back to the whole usable screen when the anchors leave no room.
     */
    private float[] verticalBand(){
        float scale = Math.max(0.01f, Scl.scl(1f));
        float gap = 6f * scale;
        float sh = Core.scene.getHeight() - Core.scene.marginBottom - Core.scene.marginTop;
        float margin = DesktopLayout.s(popupMargin) * scale;
        float bottom = margin, top = sh - margin;

        resolveAnchors();
        Element units = visibleAnchor(unitTablet, unitPanel);
        if(units != null){
            Vec2 pos = units.localToStageCoordinates(Tmp.v1.set(0f, units.getHeight()));
            bottom = Math.max(bottom, pos.y - Core.scene.marginBottom + gap);
        }

        Element build = visibleAnchor(buildCompact, buildClassic, buildWaves);
        if(build != null){
            Vec2 pos = build.localToStageCoordinates(Tmp.v1.set(0f, 0f));
            top = Math.min(top, pos.y - Core.scene.marginBottom - gap);
        }

        if(top - bottom < 120f * scale){
            bottom = margin;
            top = sh - margin;
        }
        return new float[]{bottom, top};
    }

    /** Finds the HUD anchor widgets once; the compact layer rebuilds on rotation, so detached ones are re-found. */
    private void resolveAnchors(){
        if(anchorsResolved){
            boolean any = false, detached = false;
            for(Element e : new Element[]{buildCompact, buildClassic, buildWaves, unitTablet, unitPanel}){
                if(e == null) continue;
                any = true;
                if(e.parent == null) detached = true;
            }
            if(any && !detached) return;
        }
        buildCompact = Core.scene.find("compact-build");
        buildClassic = Core.scene.find("classic-build");
        buildWaves = Core.scene.find("waves");
        unitTablet = Core.scene.find("command-tablet");
        unitPanel = Core.scene.find("unit-command-panel");
        anchorsResolved = true;
    }

    /** @return the first candidate whose whole ancestor chain is visible, or null. */
    private static @Nullable Element visibleAnchor(Element... candidates){
        for(Element e : candidates){
            if(e != null && effectivelyVisible(e)) return e;
        }
        return null;
    }

    /** @return whether the element and every ancestor are currently visible. */
    private static boolean effectivelyVisible(Element e){
        if(e.parent == null) return false;
        for(Element at = e; at != null; at = at.parent){
            if(!at.visible) return false;
            if(at.visibility != null && !at.visibility.get()) return false;
        }
        return true;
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

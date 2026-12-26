package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.Blocks;
import orbital.game.BuildingLevels;
import orbital.game.ExpeditionClock;
import orbital.game.CampaignConstruction;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.*;
import orbital.world.meta.Stat;

import static orbital.Vars.*;
import static orbital.gen.Tex.*;

/**
 * Construction information screen, built like the module menu: a category grid of cards first,
 * and clicking a card opens its detail (the in-game info panel plus its build cost).
 * Opened from a build card's info button; placing from here arms the block and closes everything.
 */
public class ConstructionInfoDialog extends BaseDialog{
    private final @Nullable Runnable afterPick;
    /** Runs when a direct detail view closes without placing, to return to the menu that opened it. */
    private final @Nullable Runnable onBack;
    private float contentWidth;
    private ScrollPane.ScrollPaneStyle paneStyle;
    private @Nullable Block selected;
    /** True after showBlock(): the detail was opened straight from a build card, with no list behind it. */
    private boolean direct;
    /** True while placing from the detail, so closing it must not return to the previous menu. */
    private boolean suppressBack;

    public ConstructionInfoDialog(){
        this(null, null);
    }

    /** @param afterPick run after a construction is armed from the detail, e.g. to close the catalogue behind this dialog. */
    public ConstructionInfoDialog(@Nullable Runnable afterPick){
        this(afterPick, null);
    }

    /**
     * @param afterPick run after a construction is armed from the detail, e.g. to close the catalogue behind this dialog.
     * @param onBack run when a detail opened by showBlock() is left with Voltar or closed without placing.
     */
    public ConstructionInfoDialog(@Nullable Runnable afterPick, @Nullable Runnable onBack){
        super("@building.info.title");
        this.afterPick = afterPick;
        this.onBack = onBack;
        //reading the data does not pause the game, like the evolution screen
        shouldPause = false;

        paneStyle = new ScrollPane.ScrollPaneStyle(Styles.smallPane);
        paneStyle.vScroll = Styles.none;
        paneStyle.vScrollKnob = Styles.none;
        paneStyle.hScroll = Styles.none;
        paneStyle.hScrollKnob = Styles.none;

        addCloseListener();
        onResize(this::rebuild);
        //closing the dialog (X or hardware back) after a card's detail returns to the menu that opened it
        hidden(() -> {
            if(direct && !suppressBack && onBack != null){
                direct = false;
                onBack.run();
            }
        });
    }

    /** Returns to the construction list, dropping any open detail. */
    public void reset(){
        selected = null;
        direct = false;
        suppressBack = false;
    }

    /** Voltar: drops the detail, or returns to the opening menu when there is no list behind it. */
    public void back(){
        if(direct){
            //the hidden listener runs onBack
            hide();
            return;
        }
        selected = null;
        rebuild();
    }

    @Override
    public Dialog show(){
        reset();
        rebuild();
        return super.show();
    }

    /** Opens the detail view directly for one construction, as if its card had been clicked. */
    public void showBlock(Block block){
        selected = block;
        direct = true;
        suppressBack = false;
        rebuild();
        super.show();
    }

    /** Rebuilds the list or the detail view, exactly as the module menu does. */
    private void rebuild(){
        if(selected == null || !BuildCatalogDialog.isBuildable(selected)) selected = null;
        contentWidth = ResearchLayout.contentWidth();
        cont.clear();
        cont.background(TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.panel));
        cont.top().left();
        if(selected == null) buildList();
        else buildDetail();
    }

    /** Lists every buildable construction, grouped by category. */
    private void buildList(){
        cont.pane(paneStyle, pane -> {
            pane.top().left();
            Table header = new Table();
            header.left();
            header.add("@building.info.title").style(Styles.outlineLabel).color(ResearchDialog.cyan).left();
            header.add().growX();
            float closeSize = DesktopLayout.s(44f);
            header.button(Icon.cancel, Styles.clearNonei, this::hide).size(closeSize).tooltip("@close")
                .get().resizeImage(closeSize * 0.62f);
            pane.add(header).width(contentWidth).padBottom(DesktopLayout.s(8f)).row();

            renderList(pane, contentWidth);
        }).grow().with(pane -> pane.setScrollingDisabled(true, false));
    }

    /** Adds the category cards to the list pane. */
    private void renderList(Table pane, float width){
        contentWidth = width;
        float u = DesktopLayout.scale();
        int columns = gridColumns();
        float pad = DesktopLayout.s(5f);
        float cardWidth = contentWidth / columns - pad * 2f;
        float cardHeight = DesktopLayout.active() ? DesktopLayout.s(154f) : 162f;

        for(Category cat : Category.all){
            Seq<Block> blocks = content.blocks().select(b -> b.category == cat && BuildCatalogDialog.isBuildable(b));
            if(blocks.isEmpty()) continue;

            Table catHeader = new Table(ResearchDialog.framed(
                TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cyan), ResearchDialog.cyan));
            catHeader.margin(DesktopLayout.s(6f));
            catHeader.add(Core.bundle.get("category." + cat.name(), cat.name()))
                .style(Styles.outlineLabel).color(ResearchDialog.cyan).center();
            pane.add(catHeader).width(contentWidth).height(DesktopLayout.s(42f))
                .padTop(DesktopLayout.s(10f)).padBottom(DesktopLayout.s(6f)).row();

            Table grid = new Table();
            grid.left();
            int index = 0;
            for(Block block : blocks){
                grid.add(blockCard(block)).size(cardWidth, cardHeight).pad(pad).left();
                if(++index % columns == 0) grid.row();
            }
            if(index % columns != 0) grid.row();
            pane.add(grid).width(contentWidth).left().row();
        }
        DesktopLayout.scaleLabels(pane, u);
    }

    private int gridColumns(){
        if(!DesktopLayout.active()) return 2;
        return Mathf.clamp((int)(contentWidth / DesktopLayout.s(205f)), 2, 6);
    }

    /** @return one construction card; the whole rectangle opens its detail. */
    private Stack blockCard(Block block){
        Table card = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        //the whole body must be touchable, not only its icon
        card.touchable = Touchable.childrenOnly;
        card.top().left();
        card.defaults().left();
        card.margin(DesktopLayout.s(8f));

        Image icon = new Image(new TextureRegionDrawable(block.uiIcon));
        icon.setScaling(Scaling.fit);
        icon.touchable = Touchable.disabled;
        icon.update(() -> icon.setColor(CampaignConstruction.locked(block) ? Color.gray : Color.white));

        Table top = new Table();
        top.left();
        top.add(icon).size(DesktopLayout.s(52f));
        top.add().growX();
        top.image(Icon.lockSmall).size(DesktopLayout.s(24f)).color(Pal.accent)
            .right().top().visible(() -> CampaignConstruction.locked(block));
        card.add(top).growX().row();

        card.add(block.localizedName == null ? block.name : block.localizedName)
            .left().top().growX().wrap().labelAlign(Align.topLeft)
            .height(DesktopLayout.s(62f)).padTop(DesktopLayout.s(4f)).row();
        card.add().growY().row();
        card.add(block.size + "x" + block.size).right().growX().color(Color.lightGray).row();

        //an invisible layer above the whole card catches every tap, including the gaps
        final boolean[] pressed = {false};
        Element hit = new Element(){
            @Override
            public void draw(){
                if(pressed[0] && !Core.input.isTouched()) pressed[0] = false;
                if(pressed[0]){
                    Draw.color(ResearchDialog.cyan, 0.25f);
                    Fill.rect(x, y, width, height);
                    Draw.reset();
                }
            }
        };
        hit.touchable = Touchable.enabled;
        hit.addListener(new ElementGestureListener(){
            @Override
            public void touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                pressed[0] = true;
                super.touchDown(event, x, y, pointer, button);
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                pressed[0] = false;
                super.touchUp(event, x, y, pointer, button);
            }

            @Override
            public void pan(InputEvent event, float x, float y, float deltaX, float deltaY){
                pressed[0] = false;
                super.pan(event, x, y, deltaX, deltaY);
            }

            @Override
            public void tap(InputEvent event, float x, float y, int count, KeyCode button){
                pressed[0] = false;
                selected = block;
                rebuild();
            }
        });
        hit.addListener(new InputListener(){
            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer){
                pressed[0] = false;
            }
        });
        Stack stack = new Stack();
        stack.add(card);
        stack.add(hit);
        return stack;
    }

    /** Replaces the list with the construction detail view. */
    private void buildDetail(){
        renderDetail(cont);
    }

    /** Adds the detail view (bar, information and build action) to the container. */
    private void renderDetail(Table target){
        contentWidth = ResearchLayout.contentWidth();
        float u = DesktopLayout.scale();
        float barPad = DesktopLayout.s(6f);
        float barButtonWidth = DesktopLayout.active() ? DesktopLayout.s(170f) : 0f;
        Table bar = new Table();
        bar.left();
        bar.button("@research.detail.back", Icon.left, this::back).left().pad(barPad).height(DesktopLayout.s(48f)).minWidth(barButtonWidth);
        bar.add().growX();
        bar.button("@research.detail.close", Icon.cancel, this::hide).right().pad(barPad).height(DesktopLayout.s(48f))
            .minWidth(barButtonWidth);
        DesktopLayout.scaleLabels(bar, u);
        target.add(bar).growX().row();

        if(DesktopLayout.active()){
            float sideWidth = Mathf.clamp(contentWidth * 0.33f, 430f, 560f);
            float infoWidth = contentWidth - sideWidth - DesktopLayout.s(26f);
            target.table(body -> {
                body.top().left();
                body.pane(paneStyle, pane -> {
                    pane.top().left();
                    pane.margin(DesktopLayout.s(8f));
                    pane.add(headCard()).width(infoWidth).row();
                    pane.add(infoBox(infoWidth)).left().width(infoWidth).padTop(DesktopLayout.s(10f)).row();
                }).grow().with(pane -> pane.setScrollingDisabled(true, false));

                body.pane(paneStyle, pane -> {
                    pane.top().left();
                    pane.margin(DesktopLayout.s(8f));
                    float inner = sideWidth - DesktopLayout.s(16f);
                    pane.add(actionCard(inner)).width(inner).row();
                }).width(sideWidth).growY().with(pane -> pane.setScrollingDisabled(true, false));
            }).grow().pad(DesktopLayout.s(4f)).row();
        }else{
            target.pane(paneStyle, pane -> {
                pane.top().left();
                pane.margin(DesktopLayout.s(8f));
                pane.add(headCard()).width(contentWidth).row();
                pane.add(infoBox(contentWidth)).left().width(contentWidth).padTop(DesktopLayout.s(10f)).row();
            }).grow().with(pane -> pane.setScrollingDisabled(true, false)).row();

            Table footer = new Table();
            footer.margin(DesktopLayout.s(4f));
            footer.add(actionCard(contentWidth)).growX();
            target.add(footer).growX();
        }
    }

    private Table headCard(){
        float u = DesktopLayout.scale();
        Table head = new Table();
        head.left();
        Image icon = new Image(new TextureRegionDrawable(selected.uiIcon));
        icon.setScaling(Scaling.fit);
        head.add(icon).size(DesktopLayout.s(72f)).padRight(DesktopLayout.s(10f));
        head.table(info -> {
            info.left();
            info.add(selected.localizedName == null ? selected.name : selected.localizedName)
                .style(Styles.outlineLabel).color(ResearchDialog.cyan).left().row();
            String category = selected.category == null ? "" : Core.bundle.get("category." + selected.category.name(), selected.category.name());
            info.add(category + (category.isEmpty() ? "" : " · ") + selected.size + "x" + selected.size)
                .color(Color.lightGray).left().row();
            int level = sharedLevel();
            if(level > 1){
                info.add(Core.bundle.format("building.level.label", level, BuildingLevels.maxLevel))
                    .color(Color.lightGray).left().row();
            }
        }).growX();
        DesktopLayout.scaleLabels(head, u);

        Table card = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        card.left();
        card.margin(DesktopLayout.s(10f));
        card.add(head).growX();
        return card;
    }

    private Table infoBox(float width){
        //the same information the game shows when inspecting a block, in the module frame
        Table infoBox = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        infoBox.left();
        infoBox.margin(DesktopLayout.s(8f));
        infoBox.setClip(true);
        int level = sharedLevel();
        arc.func.Floatf<Stat> scale = BuildingLevels.statScales(selected, level);
        new ContentInfoDialog().buildInfo(infoBox, selected, width - DesktopLayout.s(80f), false,
            null, null, scale, scale.get(Stat.damage), level);
        return infoBox;
    }

    /** @return the shared level of the selected block for the player's team, or 1. */
    private int sharedLevel(){
        return selected == null ? 1 : BuildingLevels.sharedLevel(selected, player == null ? null : player.team(), null);
    }

    private Table actionCard(float width){
        float u = DesktopLayout.scale();
        Table card = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        card.top().left();
        card.margin(DesktopLayout.s(10f));
        card.add("@research.detail.requirements").style(Styles.outlineLabel).color(ResearchDialog.cyan).left().row();
        addRequirements(card, width - DesktopLayout.s(20f));
        card.button("@building.info.place", Icon.hammer, Styles.defaultt, () -> {
            if(!CampaignConstruction.selectable(selected)) return;
            control.input.block = selected;
            ConstructionCost.warnAttempt(selected);
            suppressBack = true;
            hide();
            if(afterPick != null) afterPick.run();
        }).disabled(b -> !CampaignConstruction.selectable(selected)).growX().height(DesktopLayout.s(56f))
            .padTop(DesktopLayout.s(10f));
        DesktopLayout.scaleLabels(card, u);
        return card;
    }

    /** Adds the build cost, or the green GRÁTIS tag on the still-free first expedition pad. */
    private void addRequirements(Table table, float width){
        if(selected == Blocks.launchPad && !ExpeditionClock.padFreeUsed()){
            table.add(Styles.newBadge("GRÁTIS", Color.valueOf("52ff52"))).left().padTop(DesktopLayout.s(4f)).row();
            return;
        }
        if(selected.requirements.length == 0){
            table.add("@building.level.free").color(Color.lightGray).left().padTop(DesktopLayout.s(4f)).row();
            return;
        }
        for(ItemStack stack : selected.requirements){
            Label name = new Label(() -> ConstructionCost.line(stack));
            name.setFontScale(0.85f);
            name.setAlignment(Align.left);
            name.setWrap(true);
            name.setWidth(DesktopLayout.active() ? Math.max(120f, width) : Math.min(180f, width));
            table.add(name).left().growX().padTop(DesktopLayout.s(2f)).row();
        }
        //red line naming what the core still lacks; placing stays allowed (plans wait for items)
        Block block = selected;
        Label missing = new Label(() -> ConstructionCost.missingText(block));
        missing.setFontScale(0.85f);
        missing.setWrap(true);
        missing.setColor(Color.scarlet);
        missing.visible(() -> !ConstructionCost.missing(block).isEmpty());
        table.add(missing).left().growX().padTop(DesktopLayout.s(4f)).row();
    }
}

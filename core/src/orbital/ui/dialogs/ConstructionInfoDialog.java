package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.Blocks;
import orbital.game.ExpeditionClock;
import orbital.game.CampaignConstruction;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.*;

import static orbital.Vars.*;
import static orbital.gen.Tex.*;

/**
 * Construction information screen, built like the module menu: a category list of cards first,
 * and clicking a card opens its detail (the in-game info panel plus its build cost).
 * Opened from the build catalogue header; placing from here arms the block and closes everything.
 */
public class ConstructionInfoDialog extends BaseDialog{
    private final @Nullable Runnable afterPick;
    private float contentWidth;
    private ScrollPane.ScrollPaneStyle paneStyle;
    private @Nullable Block selected;

    public ConstructionInfoDialog(){
        this(null);
    }

    /** @param afterPick run after a construction is armed from the detail, e.g. to close the catalogue behind this dialog. */
    public ConstructionInfoDialog(@Nullable Runnable afterPick){
        super("@building.info.title");
        this.afterPick = afterPick;
        //reading the data does not pause the game, like the evolution screen
        shouldPause = false;

        paneStyle = new ScrollPane.ScrollPaneStyle(Styles.smallPane);
        paneStyle.vScroll = Styles.none;
        paneStyle.vScrollKnob = Styles.none;
        paneStyle.hScroll = Styles.none;
        paneStyle.hScrollKnob = Styles.none;

        addCloseListener();
        onResize(this::rebuild);
    }

    @Override
    public Dialog show(){
        selected = null;
        rebuild();
        return super.show();
    }

    /** Opens the detail view directly for one construction, as if its card had been clicked. */
    public void showBlock(Block block){
        selected = block;
        rebuild();
        super.show();
    }

    /** Rebuilds the list or the detail view, exactly as the module menu does. */
    private void rebuild(){
        if(selected == null || !BuildCatalogDialog.isBuildable(selected)) selected = null;
        contentWidth = Core.scene.getWidth() / Scl.scl(1f) - 60f;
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
            header.button(Icon.cancel, Styles.clearNonei, this::hide).size(44f).tooltip("@close");
            pane.add(header).width(contentWidth).padBottom(8f).row();

            for(Category cat : Category.all){
                Seq<Block> blocks = content.blocks().select(b -> b.category == cat && BuildCatalogDialog.isBuildable(b));
                if(blocks.isEmpty()) continue;

                pane.add(Core.bundle.get("category." + cat.name(), cat.name()))
                    .style(Styles.outlineLabel).color(ResearchDialog.cyan).left().padTop(10f).padBottom(4f).row();
                for(Block block : blocks){
                    pane.add(blockCard(block)).width(contentWidth).padBottom(4f).row();
                }
            }
        }).grow().with(pane -> pane.setScrollingDisabled(true, false));
    }

    /** @return one construction row; the whole rectangle opens its detail. */
    private Stack blockCard(Block block){
        Table card = new Table(ResearchDialog.framed(
            TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
        //the whole body must be touchable, not only its icon
        card.touchable = Touchable.childrenOnly;
        card.left();
        card.defaults().left();
        card.margin(5f);

        Image icon = new Image(new TextureRegionDrawable(block.uiIcon));
        icon.setScaling(Scaling.fit);
        icon.touchable = Touchable.disabled;
        card.add(icon).size(42f).padRight(4f);

        card.add(block.localizedName == null ? block.name : block.localizedName)
            .left().growX().wrap();
        card.image(Icon.lockSmall).size(18f).color(Pal.accent).visible(() -> CampaignConstruction.locked(block));
        card.add(block.size + "x" + block.size).right().color(Color.lightGray).padLeft(6f);

        //an invisible layer above the whole card catches every tap, including the gaps
        final boolean[] pressed = {false};
        Element hit = new Element(){
            @Override
            public void draw(){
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
            public void tap(InputEvent event, float x, float y, int count, KeyCode button){
                selected = block;
                rebuild();
            }
        });
        Stack stack = new Stack();
        stack.add(card);
        stack.add(hit);
        return stack;
    }

    /** Replaces the list with the construction detail view. Top bar and place footer are fixed. */
    private void buildDetail(){
        Table bar = new Table();
        bar.left();
        bar.button("@research.detail.back", Icon.left, () -> {
            selected = null;
            rebuild();
        }).left().pad(6f);
        bar.add().growX();
        bar.button("@research.detail.close", Icon.cancel, this::hide).right().pad(6f);
        cont.add(bar).growX().row();

        cont.pane(paneStyle, pane -> {
            pane.top().left();
            pane.margin(8f);

            Table head = new Table();
            head.left();
            Image icon = new Image(new TextureRegionDrawable(selected.uiIcon));
            icon.setScaling(Scaling.fit);
            head.add(icon).size(72f).padRight(10f);
            head.table(info -> {
                info.left();
                info.add(selected.localizedName == null ? selected.name : selected.localizedName)
                    .style(Styles.outlineLabel).color(ResearchDialog.cyan).left().row();
                String category = selected.category == null ? "" : Core.bundle.get("category." + selected.category.name(), selected.category.name());
                info.add(category + (category.isEmpty() ? "" : " · ") + selected.size + "x" + selected.size)
                    .color(Color.lightGray).left().row();
            }).growX();
            pane.add(head).width(contentWidth).row();

            //the same information the game shows when inspecting a block, in the module frame
            Table infoBox = new Table(ResearchDialog.framed(
                TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.cardBg), ResearchDialog.cyan));
            infoBox.left();
            infoBox.margin(8f);
            infoBox.setClip(true);
            new ContentInfoDialog().buildInfo(infoBox, selected, contentWidth - 80f, false);
            pane.add(infoBox).left().width(contentWidth).padTop(10f).row();
        }).grow().with(pane -> pane.setScrollingDisabled(true, false)).row();

        Table footer = new Table();
        footer.margin(4f);
        addRequirements(footer);
        footer.button("@building.info.place", Icon.hammer, Styles.defaultt, () -> {
            if(!CampaignConstruction.selectable(selected)) return;
            control.input.block = selected;
            ConstructionCost.warnAttempt(selected);
            hide();
            if(afterPick != null) afterPick.run();
        }).disabled(b -> !CampaignConstruction.selectable(selected)).growX().height(54f).padTop(6f);
        cont.add(footer).growX();
    }

    /** Adds the build cost, or the green GRÁTIS tag on the still-free first expedition pad. */
    private void addRequirements(Table table){
        if(selected == Blocks.launchPad && !ExpeditionClock.padFreeUsed()){
            table.add(Styles.newBadge("GRÁTIS", Color.valueOf("52ff52"))).left().row();
            return;
        }
        if(selected.requirements.length == 0){
            table.add("@building.level.free").color(Color.lightGray).left().row();
            return;
        }
        for(ItemStack stack : selected.requirements){
            Label name = new Label(() -> ConstructionCost.line(stack));
            name.setFontScale(0.85f);
            name.setAlignment(Align.left);
            name.setWrap(true);
            name.setWidth(Math.min(180f, contentWidth - 40f));
            table.add(name).left().growX().row();
        }
        //red line naming what the core still lacks; placing stays allowed (plans wait for items)
        Block block = selected;
        Label missing = new Label(() -> ConstructionCost.missingText(block));
        missing.setFontScale(0.85f);
        missing.setWrap(true);
        missing.setColor(Color.scarlet);
        missing.visible(() -> !ConstructionCost.missing(block).isEmpty());
        table.add(missing).left().growX().row();
    }
}

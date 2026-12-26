package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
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
import orbital.game.GlobalInventory;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.ui.fragments.HudFragment;
import orbital.world.*;

import java.util.Locale;

import static orbital.Vars.*;

/**
 * Construction catalogue opened by the hammer in the top-left corner of the compact HUD.
 *
 * <p>It follows the same rules as the module menu: the close button lives in the header, the
 * bottom row stays empty, and Escape/hardware back closes the dialog. Tapping a block selects it
 * and shows its details with a "Construir" button in the preview bar; only that button arms the
 * block as the player's build tool and closes the menu, so browsing the catalogue never starts a
 * placement by accident.</p>
 */
public class BuildCatalogDialog extends BaseDialog{
    private final Table preview = new Table(), cats = new Table();
    private final Table list = new Table();
    private final ScrollPane pane, catsPane;
    /** arrangement on screen: categories beside the blocks instead of above them */
    private boolean wide;
    private final Table[] categoryCards = new Table[Category.all.length];
    private @Nullable BuildingEvolutionDialog evolutionDialog;
    private @Nullable ConstructionInfoDialog infoDialog;
    private Category category = Category.power;
    private String search = "";
    private float lastPaneWidth = -1f;
    /** Block picked in the grid, waiting for the preview bar's "Construir" button. */
    private @Nullable Block selected;

    public BuildCatalogDialog(){
        super("@settings.constructions");
        //the catalogue scrolls by touch, but the visible scrollbar strip is removed
        ScrollPane.ScrollPaneStyle paneStyle = new ScrollPane.ScrollPaneStyle(Styles.smallPane);
        paneStyle.vScroll = null;
        paneStyle.vScrollKnob = null;
        pane = new ScrollPane(list, paneStyle);
        pane.setFadeScrollBars(false);
        catsPane = new ScrollPane(cats, paneStyle);
        catsPane.setFadeScrollBars(false);
        catsPane.setScrollingDisabled(true, false);
        arrange();

        addCloseListener();
        onResize(() -> {
            if(wide != wideLayout()){
                arrange();
                refreshFilters();
            }
            rebuild();
        });
    }

    private static boolean wideLayout(){
        return HudFragment.compactWide() || DesktopLayout.active();
    }

    /**
     * Lays the dialog out for the screen. Vertical: categories, search and blocks stacked.
     * Horizontal: categories in a column of their own and the blocks beside them, because stacked
     * categories alone would fill the short screen. Desktop uses the same horizontal version as
     * the wide touch layout, scaled to the window.
     */
    private void arrange(){
        wide = wideLayout();
        cont.clearChildren();
        cont.top();

        //evolution and close live in the header; the construction info menu moved to the research screen
        float headerSize = DesktopLayout.s(44f);
        Table header = new Table();
        header.top().right();
        header.button(Icon.tree, Styles.clearNonei, this::openEvolution)
            .size(headerSize).tooltip("@building.level.evolution")
            .get().resizeImage(headerSize * 0.62f);
        header.button(Icon.cancel, Styles.clearNonei, this::hide).size(headerSize).tooltip("@close")
            .get().resizeImage(headerSize * 0.62f);

        Table find = new Table();
        find.image(Icon.zoom).size(DesktopLayout.s(20f)).padRight(DesktopLayout.s(8f));
        find.field(search, text -> {
            search = normalize(text);
            rebuild();
        }).growX().height(DesktopLayout.s(34f)).maxTextLength(maxNameLength).get().setMessageText("@players.search");

        if(wide){
            cats.remove();
            catsPane.setWidget(cats);
            //two cards of 130 units and their pads
            cont.add(catsPane).growY().width(DesktopLayout.s(276f)).padRight(DesktopLayout.s(8f));
            cont.table(blocks -> {
                blocks.top();
                blocks.table(top -> {
                    top.add(find).growX().padRight(DesktopLayout.s(8f));
                    top.add(header);
                }).growX().padBottom(DesktopLayout.s(6f)).row();
                blocks.add(preview).growX().row();
                blocks.add(pane).grow();
            }).grow();
        }else{
            catsPane.setWidget(null);
            cont.add(header).growX().row();
            cont.add(cats).growX().row();
            cont.add(find).growX().pad(4f).padBottom(10f).row();
            cont.add(preview).growX().row();
            cont.add(pane).grow();
        }
    }

    private void refreshFilters(){
        cats.clearChildren();
        java.util.Arrays.fill(categoryCards, null);
        cats.top().left();
        float u = DesktopLayout.scale();
        int shown = 0;
        for(Category cat : Category.all){
            //Only show module categories if this sector has a placeable block in them.
            if((cat == Category.turret || cat == Category.defense) && !content.blocks().contains(b -> b.category == cat && CampaignConstruction.listed(b))) continue;
            final Category picked = cat;
            Table filter = new Table(border(picked == category ? Pal.accent : Pal.gray));
            filter.touchable = Touchable.enabled;
            filter.addListener(new ClickListener(){
                @Override
                public void clicked(InputEvent event, float x, float y){
                    selectCategory(picked);
                }
            });
            Image icon = new Image(ui.getIcon(cat.name()));
            icon.touchable = Touchable.disabled;
            filter.add(icon).size(DesktopLayout.s(40f)).row();
            if(mobile){
                filter.label(() -> Core.bundle.get("category." + picked.name(), picked.name())
                        .replace("/", "\n"))
                    .style(Styles.outlineLabel).fontScale(0.6f).center()
                    .width(122f).height(38f);
            }else{
                filter.label(() -> Core.bundle.get("category." + picked.name(), picked.name())
                        .replace("/", "\n"))
                    .style(Styles.outlineLabel).fontScale(0.6f * u).center()
                    .width(DesktopLayout.s(122f)).height(DesktopLayout.s(38f));
            }
            cats.add(filter).width(DesktopLayout.s(130f)).pad(DesktopLayout.s(2f));
            categoryCards[picked.ordinal()] = filter;
            //three per row gives each full name room without splitting words
            //(two in the side column of a horizontal screen)
            if(wide ? ++shown % 2 == 0 : ++shown % 3 == 0) cats.row();
        }
        if(categoryCards[category.ordinal()] == null) selectCategory(Category.power);
    }

    /** Opens the catalogue with the player's current build category. */
    @Override
    public Dialog show(){
        CampaignConstruction.refresh();
        if(wide != wideLayout()) arrange();
        //a block already armed stays picked so its "Construir" button is one tap away
        selected = control.input.block;
        refreshFilters();
        rebuild();
        Dialog result = super.show();
        //the pane width is only known after layout; rebuild only when it actually changed
        Core.app.post(() -> {
            if(isShown() && Math.abs(pane.getWidth() - lastPaneWidth) > 1f) rebuild();
        });
        return result;
    }

    private void rebuild(){
        rebuildPreview();
        list.clear();
        list.top().left().margin(DesktopLayout.s(10f));

        float u = DesktopLayout.scale();
        float scale = Math.max(0.01f, Scl.scl(1f));
        lastPaneWidth = pane.getWidth();
        float width = pane.getWidth();
        if(width <= 1f) width = list.getWidth();
        if(width <= 1f) width = Core.graphics.getWidth() - Scl.scl(80f);
        //Both list margins and the two pads around each card occupy pane width.
        float available = Math.max(1f, width / scale - DesktopLayout.s(20f));
        float preferred = (mobile ? 132f : 124f) * u;
        float[] layout = TestFeaturesCatalogDialog.catalogGridLayout(available, preferred + DesktopLayout.s(4f), 0f);
        int columns = (int)layout[0];
        //at most four columns on mobile: five squeezed the card names under the info button
        //and broke long block names mid-word at phone widths
        if(mobile && !wide) columns = Math.min(columns, 4);
        float maxCell = TestFeaturesCatalogDialog.maxCell * u;
        float cell = Math.max(1f, Math.min((float)Math.floor(available / columns) - DesktopLayout.s(4f), maxCell));

        //the category icons are a real filter: only the chosen category is listed
        Seq<Block> blocks = new Seq<>();
        for(Block block : content.blocks()){
            if(block.category != category || !isBuildable(block) || !matches(block)) continue;
            blocks.add(block);
        }

        list.add(Core.bundle.get("category." + category.name(), category.name()))
            .style(Styles.outlineLabel).fontScale(DesktopLayout.active() ? u : 1f).left()
            .padBottom(DesktopLayout.s(4f)).colspan(columns).row();

        int index = 0;
        for(Block block : blocks){
            addEntry(block, cell);
            index++;
            if(index % columns == 0) list.row();
        }
        if(index % columns != 0) list.row();

        if(blocks.isEmpty()) list.add("@none.found").padLeft(DesktopLayout.s(54f)).padTop(DesktopLayout.s(10f));
    }

    /** Adds one buildable block; tapping the framed card selects it, the preview's button builds it. */
    private void addEntry(Block block, float cell){
        Table entry = new Table(border(selected == block ? Pal.accent : Pal.gray));
        entry.touchable = Touchable.enabled;
        entry.addListener(new ClickListener(){
            @Override
            public void clicked(InputEvent event, float x, float y){
                if(!CampaignConstruction.selectable(block)){
                    selected = null;
                    preview.clearChildren();
                    Table details = new Table();
                    preview.add(details).growX();
                    details.image(Icon.lock).size(DesktopLayout.s(22f)).color(Pal.accent).padRight(DesktopLayout.s(6f));
                    details.label(() -> ConstructionCost.summary(block)).fontScale(DesktopLayout.active() ? DesktopLayout.scale() : 1f).wrap().growX().left();
                    float infoSize = DesktopLayout.s(42f);
                    details.button(Icon.info, Styles.cleari, () -> openConstructionInfo(block)).size(infoSize)
                        .get().resizeImage(infoSize * 0.62f);
                    details.update(() -> {
                        if(!CampaignConstruction.locked(block)) preview.clearChildren();
                    });
                    return;
                }
                //picking a card only selects it: the preview bar carries the "Construir" button
                selected = selected == block ? null : block;
                rebuild();
            }
        });
        float u = DesktopLayout.scale();
        Image icon = new Image(blockIcon(block));
        icon.touchable = Touchable.disabled;
        icon.update(() -> {
            if(CampaignConstruction.locked(block) || !canAfford(block)) icon.setColor(Color.gray);
            else icon.setColor(Color.white);
        });
        entry.add(icon).size(Math.max(1f, cell - DesktopLayout.s(6f)) * 0.72f).row();
        entry.label(() -> block.localizedName == null ? block.name : block.localizedName)
            .style(Styles.outlineLabel).fontScale(DesktopLayout.active() ? 0.55f * u : 0.55f).center().wrap()
            .width(cell - DesktopLayout.s(52f)).height(DesktopLayout.s(34f));

        boolean freePad = block == Blocks.launchPad && !ExpeditionClock.padFreeUsed();
        Stack stack = new Stack();
        stack.add(entry);
        Label badge = freePad ? Styles.newBadge("GRÁTIS", Color.valueOf("52ff52")) : Styles.newBadge();
        if(DesktopLayout.active()) badge.setFontScale(0.55f * u);
        badge.visible(() -> !CampaignConstruction.locked(block) && (freePad ||
            (state.stats.placedBlockCount.get(block, 0) == 0 && canAfford(block))));
        badge.setAlignment(Align.topRight);
        stack.add(badge);
        stack.add(ConstructionLock.overlay(block, DesktopLayout.s(19f)));
        //info button on the card corner: opens this construction's detail instead of arming it
        float cornerSize = DesktopLayout.s(34f);
        ImageButton info = new ImageButton(Icon.info, Styles.cleari);
        info.resizeImage(cornerSize * 0.62f);
        info.clicked(() -> openConstructionInfo(block));
        Table corner = new Table();
        corner.touchable = Touchable.childrenOnly;
        corner.setFillParent(true);
        corner.add(info).size(cornerSize).right().bottom().grow();
        stack.add(corner);
        list.add(stack).size(cell).pad(DesktopLayout.s(2f));
    }

    /** Fills the preview bar above the grid with the selected block and its "Construir" button. */
    private void rebuildPreview(){
        preview.clearChildren();
        Block block = selected;
        if(block == null) return;
        float u = DesktopLayout.active() ? DesktopLayout.scale() : 1f;
        preview.table(Styles.black6, details -> {
            details.left();
            details.image(blockIcon(block)).size(DesktopLayout.s(40f)).scaling(Scaling.fit).padRight(DesktopLayout.s(8f));
            details.label(() -> ConstructionCost.summary(block)).fontScale(u * 0.85f).wrap().growX().left();
            TextButton build = details.button(Core.bundle.get("tablet.order.build"), Icon.hammer, Styles.defaultt, this::buildSelected)
                .height(DesktopLayout.s(46f)).minWidth(DesktopLayout.s(170f)).padLeft(DesktopLayout.s(8f)).get();
            build.getLabel().setWrap(false);
            build.setDisabled(!CampaignConstruction.selectable(block));
            DesktopLayout.scaleButton(build, u, DesktopLayout.s(24f));
        }).growX().margin(DesktopLayout.s(6f));
    }

    /** Arms the selected block (the menu's "Construir" action) and closes the catalogue. */
    private void buildSelected(){
        Block block = selected;
        if(block == null || !CampaignConstruction.selectable(block)) return;
        control.input.block = block;
        //plans still wait for items, but the player learns right away what is missing
        ConstructionCost.warnAttempt(block);
        hide();
    }

    /** @return whether the player's core (plus global inventory) covers this block's cost right now. */
    private static boolean canAfford(Block block){
        if(block == Blocks.launchPad && !ExpeditionClock.padFreeUsed()) return true;

        Building core = player.core();
        return core != null && (state.rules.isInfiniteResources(player.team())
            || GlobalInventory.canPay(core.items, block.requirements, state.rules.buildCostMultiplier, player.team()));
    }

    /** Selects a category and refreshes every card's frame so the active one stands out. */
    private void selectCategory(Category picked){
        category = picked;
        for(Category cat : Category.all){
            Table card = categoryCards[cat.ordinal()];
            if(card != null) card.setBackground(border(cat == picked ? Pal.accent : Pal.gray));
        }
        rebuild();
    }

    /** @return a thin frame drawable in {@code color}, used around every selectable card. */
    private static Drawable border(Color color){
        return new BaseDrawable(){
            @Override
            public void draw(float x, float y, float width, float height){
                Draw.color(color);
                Lines.stroke(Scl.scl(DesktopLayout.s(2f)));
                float inset = DesktopLayout.s(1f);
                Lines.rect(x + inset, y + inset, width - inset * 2f, height - inset * 2f);
                Draw.reset();
            }
        };
    }

    /** Opens the detail view of one construction from its card's info button. */
    private void openConstructionInfo(Block block){
        if(infoDialog == null) infoDialog = new ConstructionInfoDialog(this::hide, this::reopenAfterInfo);
        hide();
        infoDialog.showBlock(block);
    }

    /** Voltar/close in the card's detail returns to this build menu, not the info catalogue. */
    private void reopenAfterInfo(){
        if(!isShown()) show();
    }

    /** Opens the construction evolution screen, mirroring the module research button. */
    private void openEvolution(){
        if(evolutionDialog == null) evolutionDialog = new BuildingEvolutionDialog();
        evolutionDialog.show();
    }

    /** @return whether this block may be shown in the player's construction menu. */
    public static boolean isBuildable(Block block){
        return CampaignConstruction.listed(block);
    }

    private boolean matches(Block block){
        if(search.isEmpty()) return true;
        String value = block.localizedName == null ? "" : block.localizedName.toLowerCase(Locale.ROOT);
        return value.contains(search) || block.name.toLowerCase(Locale.ROOT).contains(search);
    }

    private static String normalize(String value){
        return value == null ? "" : value.trim().replaceAll(" +", " ").toLowerCase(Locale.ROOT);
    }

    private static Drawable blockIcon(Block block){
        if(block.uiIcon != null && block.uiIcon.found()) return new TextureRegionDrawable(block.uiIcon);
        if(block.fullIcon != null && block.fullIcon.found()) return new TextureRegionDrawable(block.fullIcon);
        return Icon.distribution;
    }
}

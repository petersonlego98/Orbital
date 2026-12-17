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
 * bottom row stays empty, and Escape/hardware back closes the dialog. Picking a block arms it
 * as the player's build tool and closes the menu so the map stays clear.</p>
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
            if(wide != HudFragment.compactWide()){
                arrange();
                refreshFilters();
            }
            rebuild();
        });
    }

    /**
     * Lays the dialog out for the screen. Vertical: categories, search and blocks stacked.
     * Horizontal: categories in a column of their own and the blocks beside them, because stacked
     * categories alone would fill the short screen.
     */
    private void arrange(){
        wide = HudFragment.compactWide();
        cont.clearChildren();
        cont.top();

        //info, evolution and close live in the header; the footer has no Back or X
        Table header = new Table();
        header.top().right();
        header.button(Icon.info, Styles.clearNonei, this::openConstructionInfo)
            .size(44f).tooltip("@building.info.title").name("construction-info");
        header.button(Icon.tree, Styles.clearNonei, this::openEvolution)
            .size(44f).tooltip("@building.level.evolution");
        header.button(Icon.cancel, Styles.clearNonei, this::hide).size(44f).tooltip("@close");

        Table find = new Table();
        find.image(Icon.zoom).padRight(8f);
        find.field(search, text -> {
            search = normalize(text);
            rebuild();
        }).growX().maxTextLength(maxNameLength).get().setMessageText("@players.search");

        if(wide){
            cats.remove();
            catsPane.setWidget(cats);
            //two cards of 130 units and their pads
            cont.add(catsPane).growY().width(276f).padRight(8f);
            cont.table(blocks -> {
                blocks.top();
                blocks.table(top -> {
                    top.add(find).growX().padRight(8f);
                    top.add(header);
                }).growX().padBottom(6f).row();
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
            filter.add(icon).size(40f).row();
            filter.label(() -> Core.bundle.get("category." + picked.name(), picked.name())
                    .replace("/", "\n"))
                .style(Styles.outlineLabel).fontScale(0.6f).center()
                .width(122f).height(38f);
            cats.add(filter).width(130f).pad(2f);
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
        if(wide != HudFragment.compactWide()) arrange();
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
        preview.clearChildren();
        list.clear();
        list.top().left().margin(10f);

        float scale = Math.max(0.01f, Scl.scl(1f));
        lastPaneWidth = pane.getWidth();
        float width = pane.getWidth();
        if(width <= 1f) width = list.getWidth();
        if(width <= 1f) width = Core.graphics.getWidth() - Scl.scl(80f);
        //Both list margins and the two pads around each card occupy pane width.
        float available = Math.max(1f, width / scale - 20f);
        float preferred = mobile ? 132f : 124f;
        float[] layout = TestFeaturesCatalogDialog.catalogGridLayout(available, preferred + 4f, 0f);
        int columns = (int)layout[0];
        //at most four columns on mobile: five squeezed the card names under the info button
        //and broke long block names mid-word at phone widths
        if(mobile && !wide) columns = Math.min(columns, 4);
        float cell = Math.max(1f, Math.min((float)Math.floor(available / columns) - 4f, TestFeaturesCatalogDialog.maxCell));

        //the category icons are a real filter: only the chosen category is listed
        Seq<Block> blocks = new Seq<>();
        for(Block block : content.blocks()){
            if(block.category != category || !isBuildable(block) || !matches(block)) continue;
            blocks.add(block);
        }

        list.add(Core.bundle.get("category." + category.name(), category.name()))
            .style(Styles.outlineLabel).left().padBottom(4f).colspan(columns).row();

        int index = 0;
        for(Block block : blocks){
            addEntry(block, cell);
            index++;
            if(index % columns == 0) list.row();
        }
        if(index % columns != 0) list.row();

        if(blocks.isEmpty()) list.add("@none.found").padLeft(54f).padTop(10f);
    }

    /** Adds one buildable block; the whole framed card arms the build tool and closes the menu. */
    private void addEntry(Block block, float cell){
        Table entry = new Table(border(control.input.block == block ? Pal.accent : Pal.gray));
        entry.touchable = Touchable.enabled;
        entry.addListener(new ClickListener(){
            @Override
            public void clicked(InputEvent event, float x, float y){
                if(!CampaignConstruction.selectable(block)){
                    preview.clearChildren();
                    Table details = new Table();
                    preview.add(details).growX();
                    details.image(Icon.lock).size(22f).color(Pal.accent).padRight(6f);
                    details.label(() -> ConstructionCost.summary(block)).wrap().growX().left();
                    details.button(Icon.info, Styles.cleari, () -> openConstructionInfo(block)).size(42f);
                    details.update(() -> {
                        if(!CampaignConstruction.locked(block)) preview.clearChildren();
                    });
                    return;
                }
                control.input.block = control.input.block == block ? null : block;
                //plans still wait for items, but the player learns right away what is missing
                if(control.input.block == block) ConstructionCost.warnAttempt(block);
                hide();
            }
        });
        Image icon = new Image(blockIcon(block));
        icon.touchable = Touchable.disabled;
        icon.update(() -> {
            if(CampaignConstruction.locked(block) || !canAfford(block)) icon.setColor(Color.gray);
            else icon.setColor(Color.white);
        });
        entry.add(icon).size(Math.max(1f, cell - 6f) * 0.72f).row();
        entry.label(() -> block.localizedName == null ? block.name : block.localizedName)
            .style(Styles.outlineLabel).fontScale(0.55f).center().wrap()
            .width(cell - 52f).height(34f);

        boolean freePad = block == Blocks.launchPad && !ExpeditionClock.padFreeUsed();
        Stack stack = new Stack();
        stack.add(entry);
        Label badge = freePad ? Styles.newBadge("GRÁTIS", Color.valueOf("52ff52")) : Styles.newBadge();
        badge.visible(() -> !CampaignConstruction.locked(block) && (freePad ||
            (state.stats.placedBlockCount.get(block, 0) == 0 && canAfford(block))));
        badge.setAlignment(Align.topRight);
        stack.add(badge);
        stack.add(ConstructionLock.overlay(block, 19f));
        //info button on the card corner: opens this construction's detail instead of arming it
        ImageButton info = new ImageButton(Icon.info, Styles.cleari);
        info.clicked(() -> openConstructionInfo(block));
        Table corner = new Table();
        corner.touchable = Touchable.childrenOnly;
        corner.setFillParent(true);
        corner.add(info).size(34f).right().bottom().grow();
        stack.add(corner);
        list.add(stack).size(cell).pad(2f);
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
                Lines.stroke(Scl.scl(2f));
                Lines.rect(x + 1f, y + 1f, width - 2f, height - 2f);
                Draw.reset();
            }
        };
    }

    /** Opens the detail view of one construction from its card's info button. */
    private void openConstructionInfo(Block block){
        if(infoDialog == null) infoDialog = new ConstructionInfoDialog(this::hide);
        infoDialog.showBlock(block);
    }

    /** Opens the construction information screen, mirroring the module research button. */
    private void openConstructionInfo(){
        if(infoDialog == null) infoDialog = new ConstructionInfoDialog(this::hide);
        infoDialog.show();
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

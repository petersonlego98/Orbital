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
import orbital.game.GlobalInventory;
import orbital.game.TestNewFeaturesMode;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;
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
    private final Table list = new Table();
    private final ScrollPane pane;
    private final Table[] categoryCards = new Table[Category.all.length];
    private @Nullable BuildingEvolutionDialog evolutionDialog;
    private @Nullable ConstructionInfoDialog infoDialog;
    private Category category = Category.power;
    private String search = "";
    private float lastPaneWidth = -1f;

    public BuildCatalogDialog(){
        super("@settings.constructions");
        cont.top();

        //info, evolution and close live in the header; the footer has no Back or X
        cont.table(header -> {
            header.top().right();
            header.button(Icon.info, Styles.clearNonei, this::openConstructionInfo)
                .size(44f).tooltip("@building.info.title").name("construction-info");
            header.button(Icon.tree, Styles.clearNonei, this::openEvolution)
                .size(44f).tooltip("@building.level.evolution");
            header.button(Icon.cancel, Styles.clearNonei, this::hide).size(44f).tooltip("@close");
        }).growX().row();

        //one aligned row of filters, each with its icon and name; no per-frame updates, which
        //otherwise rechecked every icon and made the catalogue jitter while scrolling
        cont.table(cats -> {
            cats.top().left();
            int shown = 0;
            for(Category cat : Category.all){
                //turret and defense are module-only in this fork; distribution is hidden
                if(cat == Category.turret || cat == Category.defense || cat == Category.distribution) continue;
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
                if(++shown % 3 == 0) cats.row();
            }
        }).growX().row();

        cont.table(t -> {
            t.image(Icon.zoom).padRight(8f);
            t.field("", text -> {
                search = normalize(text);
                rebuild();
            }).growX().maxTextLength(maxNameLength).get().setMessageText("@players.search");
        }).growX().pad(4f).padBottom(10f).row();

        //the catalogue scrolls by touch, but the visible scrollbar strip is removed
        ScrollPane.ScrollPaneStyle paneStyle = new ScrollPane.ScrollPaneStyle(Styles.smallPane);
        paneStyle.vScroll = null;
        paneStyle.vScrollKnob = null;
        pane = new ScrollPane(list, paneStyle);
        pane.setFadeScrollBars(false);
        cont.add(pane).grow();

        addCloseListener();
        onResize(this::rebuild);
    }

    /** Opens the catalogue with the player's current build category. */
    @Override
    public Dialog show(){
        rebuild();
        Dialog result = super.show();
        //the pane width is only known after layout; rebuild only when it actually changed
        Core.app.post(() -> {
            if(isShown() && Math.abs(pane.getWidth() - lastPaneWidth) > 1f) rebuild();
        });
        return result;
    }

    private void rebuild(){
        list.clear();
        list.top().left().margin(10f);

        float scale = Math.max(0.01f, Scl.scl(1f));
        lastPaneWidth = pane.getWidth();
        float width = pane.getWidth();
        if(width <= 1f) width = list.getWidth();
        if(width <= 1f) width = Core.graphics.getWidth() - Scl.scl(80f);
        float[] layout = TestFeaturesCatalogDialog.catalogGridLayout(width / scale,
            mobile ? 132f : 124f, 0f);
        int columns = (int)layout[0];
        float cell = layout[1];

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
                control.input.block = control.input.block == block ? null : block;
                hide();
            }
        });
        Image icon = new Image(blockIcon(block));
        icon.touchable = Touchable.disabled;
        boolean affordable = canAfford(block);
        if(!affordable) icon.setColor(Color.gray);
        entry.add(icon).size(Math.max(1f, cell - 6f) * 0.72f).row();
        entry.label(() -> block.localizedName == null ? block.name : block.localizedName)
            .style(Styles.outlineLabel).fontScale(0.6f).center().wrap()
            .width(cell - 6f).height(30f);

        boolean freePad = block == Blocks.launchPad && !ExpeditionClock.padFreeUsed();
        Stack stack = new Stack();
        stack.add(entry);
        if(freePad || (affordable && state.stats.placedBlockCount.get(block, 0) == 0)){
            //first construction the player can pay for: flag it NEW until built once;
            //the very first expedition pad is free instead, flagged GRÁTIS in green
            Label badge = freePad ? Styles.newBadge("GRÁTIS", Color.valueOf("52ff52")) : Styles.newBadge();
            badge.setAlignment(Align.topRight);
            stack.add(badge);
        }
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
        if(block == null || !block.isVisible()) return false;
        if(TestNewFeaturesMode.active()) return TestNewFeaturesMode.blockAvailable(block);
        return block.unlockedNowHost() && block.placeablePlayer
            && block.environmentBuildable() && block.supportsEnv(state.rules.env);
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

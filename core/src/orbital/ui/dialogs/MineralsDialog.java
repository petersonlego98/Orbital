package orbital.ui.dialogs;

import arc.*;
import arc.Core;
import arc.graphics.*;
import arc.util.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.Seq;
import orbital.graphics.*;
import orbital.type.Item;
import orbital.type.ItemRarity;
import orbital.ui.*;
import orbital.world.Block;

import static orbital.Vars.*;

/** Codex of every naturally mineable mineral, grouped by rarity. */
public class MineralsDialog extends BaseDialog{
    public MineralsDialog(){
        super("@minerals.title");
        shown(this::setup);
        onResize(this::setup);
    }

    void setup(){
        cont.clear();
        buttons.clear();

        //One grid for every row: each row used to be its own table with a fixed 150-unit name
        //column, so long names ("Casulo de Esporos", "Petrônio Vermelho") ran into "Dureza" and
        //the columns never lined up between rows. Shared columns size to the widest cell.
        Table root = new Table();
        root.top().margin(12f);
        root.defaults().left();
        root.add("@minerals.subtitle").color(Pal.accent).colspan(4).row();
        root.add("@minerals.text").wrap().width(520f).colspan(4).padBottom(10f).row();

        boolean any = false;
        for(ItemRarity rarity : ItemRarity.values()){
            Seq<Item> items = content.items().select(i -> !i.hidden && i.hardness > 0 && ItemRarity.of(i) == rarity);
            if(items.isEmpty()) continue;
            any = true;

            root.add(rarity.localized().toUpperCase()).color(rarity.color()).colspan(4).padTop(10f).padBottom(4f).row();
            for(Item item : items){
                root.image(item.uiIcon).size(24f).scaling(Scaling.fit).padRight(8f);
                root.add(item.localizedName).color(rarity.color()).padRight(24f);
                root.add(Core.bundle.get("minerals.hardness") + ": " + item.hardness)
                    .color(Pal.lightishGray).padRight(24f);
                Block deposit = depositFor(item);
                root.add(deposit == null ? "" : Core.bundle.get("minerals.deposit") + " " + deposit.localizedName)
                    .color(Pal.lightishGray);
                root.row();
            }
        }

        if(!any){
            root.add("@minerals.none").color(Pal.lightishGray).colspan(4).row();
        }

        ScrollPane pane = new ScrollPane(root);
        pane.setFadeScrollBars(false);
        cont.add(pane).grow();
        addCloseButton();
    }

    private Block depositFor(Item item){
        Block wall = null;
        for(Block block : content.blocks()){
            if(block == null || block.itemDrop != item) continue;
            if(block.isFloor() && !block.isOverlay()) return block;
            if(block.isOverlay() && !block.name.contains("wall")) return block;
            if(block.isOverlay()) wall = block;
        }
        return wall;
    }
}

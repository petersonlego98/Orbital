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

        Table root = new Table();
        root.top().left().margin(12f);
        root.add("@minerals.subtitle").color(Pal.accent).left().row();
        root.add("@minerals.text").wrap().width(520f).left().padBottom(10f).row();

        boolean any = false;
        for(ItemRarity rarity : ItemRarity.values()){
            Seq<Item> items = content.items().select(i -> !i.hidden && i.hardness > 0 && ItemRarity.of(i) == rarity);
            if(items.isEmpty()) continue;
            any = true;

            root.add(rarity.localized().toUpperCase()).color(rarity.color()).left().padTop(10f).padBottom(4f).row();
            for(Item item : items){
                Table row = new Table();
                row.left();
                row.image(item.uiIcon).size(24f).scaling(Scaling.fit).padRight(8f);
                row.add(item.localizedName).color(rarity.color()).width(150f).left();
                row.add(Core.bundle.get("minerals.hardness") + ": " + item.hardness)
                    .color(Pal.lightishGray).padRight(12f);
                Block deposit = depositFor(item);
                if(deposit != null){
                    row.add("@minerals.deposit").color(Pal.lightishGray).padRight(4f);
                    row.add(deposit.localizedName).color(Pal.lightishGray).left();
                }
                root.add(row).left().row();
            }
        }

        if(!any){
            root.add("@minerals.none").color(Pal.lightishGray).left().row();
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

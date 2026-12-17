package orbital.ui;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import orbital.*;
import orbital.core.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.world.blocks.storage.CoreBlock.*;

import static orbital.Vars.*;

public class CoreItemsDisplay extends Table{
    private final ObjectSet<Item> usedItems = new ObjectSet<>();
    private final ObjectSet<Liquid> usedLiquids = new ObjectSet<>();
    private CoreBuild core;

    public CoreItemsDisplay(){
        rebuild();
    }

    public void resetUsed(){
        usedItems.clear();
        usedLiquids.clear();
        background(null);
    }

    void rebuild(){
        clear();
        if(usedItems.size > 0 || usedLiquids.size > 0){
            background(Styles.black6);
            margin(4);
        }

        update(() -> {
            core = Vars.player.team().core();
            if(core == null) return;

            boolean changed = false;
            for(Item item : content.items()){
                if(core.items.get(item) > 0 && usedItems.add(item)) changed = true;
            }
            if(core.liquids != null){
                for(Liquid liquid : content.liquids()){
                    if(core.liquids.get(liquid) > 0.01f && usedLiquids.add(liquid)) changed = true;
                }
            }

            if(changed){
                rebuild();
            }
        });

        if(usedItems.size == 0 && usedLiquids.size == 0) return;

        //capacity per item / per liquid, grown by containers, vaults and liquid tanks placed next to the core
        label(() -> core == null ? "" : Core.bundle.format("coreitems.capacity",
            UI.formatAmount(core.storageCapacity), UI.formatAmount((long)core.liquidStorageCapacity)))
            .style(Styles.outlineLabel).color(Color.lightGray).left().padBottom(2f).with(l -> l.setFontScale(0.8f)).row();

        table(grid -> {
            grid.left();
            int i = 0;

            for(Item item : content.items()){
                if(usedItems.contains(item)){
                    grid.image(item.uiIcon).size(iconSmall).padRight(3).tooltip(t -> t.background(Styles.black6).margin(4f).add(item.localizedName).style(Styles.outlineLabel));
                    //TODO leaks garbage
                    Label amount = new Label("0");
                    amount.update(() -> {
                        amount.setText(core == null ? "0" : UI.formatAmount(core.items.get(item)));
                        //highlight items that reached the core capacity (more of them is burned)
                        amount.setColor(itemFull(item) ? Pal.remove : Color.white);
                    });
                    grid.add(amount).padRight(3).minWidth(52f).left()
                        .tooltip(t -> t.background(Styles.black6).margin(4f).label(() -> core == null ? "0" : core.items.get(item) + "/" + core.storageCapacity).style(Styles.outlineLabel));

                    if(++i % 4 == 0){
                        grid.row();
                    }
                }
            }
        }).left().row();

        if(usedLiquids.size > 0){
            //liquids show amount/capacity: there are few of them and the cap is what the tanks change
            table(grid -> {
                grid.left();
                int i = 0;

                for(Liquid liquid : content.liquids()){
                    if(usedLiquids.contains(liquid)){
                        grid.image(liquid.uiIcon).size(iconSmall).padRight(3).tooltip(t -> t.background(Styles.black6).margin(4f).add(liquid.localizedName).style(Styles.outlineLabel));
                        Label amount = new Label("0");
                        amount.update(() -> {
                            amount.setText(core == null || core.liquids == null ? "0" :
                                UI.formatAmount((long)core.liquids.get(liquid)) + "/" + UI.formatAmount((long)core.liquidStorageCapacity));
                            amount.setColor(liquidFull(liquid) ? Pal.remove : Color.white);
                        });
                        grid.add(amount).padRight(6).minWidth(72f).left();

                        if(++i % 3 == 0){
                            grid.row();
                        }
                    }
                }
            }).left().padTop(2f).row();
        }
    }

    private boolean itemFull(Item item){
        return core != null && core.storageCapacity > 0 && core.items.get(item) >= core.storageCapacity;
    }

    private boolean liquidFull(Liquid liquid){
        return core != null && core.liquids != null && core.liquidStorageCapacity > 0f && core.liquids.get(liquid) >= core.liquidStorageCapacity - 0.5f;
    }
}

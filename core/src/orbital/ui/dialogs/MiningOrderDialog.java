package orbital.ui.dialogs;

import arc.*;
import arc.func.*;
import arc.math.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.ai.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.*;

import static orbital.Vars.*;

/**
 * Ore chooser shared by the x86 command tablet and the Android compact module bar.
 *
 * <p>A null item means "all minerals"; the consumer applies the choice to its own units.</p>
 */
public class MiningOrderDialog extends BaseDialog{
    private final Unit target;

    public MiningOrderDialog(Unit target, Cons<Item> consumer){
        super("@tablet.order.mine");
        this.target = target;

        cont.top().left();
        cont.pane(pane -> {
            pane.top().left();
            pane.button("@tablet.mine.all", Styles.defaultt, () -> {
                consumer.get(null);
                hide();
            }).growX().height(52f).padBottom(10f).row();

            Table grid = new Table();
            grid.left();
            float cell = 132f;
            int columns = Mathf.clamp((int)((Core.graphics.getWidth() / Scl.scl(1f) - 60f) / cell), 2, 6);
            int index = 0;
            for(Item item : indexer.getAllPresentOres()){
                if(!target.canMine(item)) continue;
                if(!((target.type.mineFloor && indexer.hasOre(item)) || (target.type.mineWalls && indexer.hasWallOre(item)))) continue;
                Tile ore = target.type.mineFloor ? indexer.findClosestOre(target.x, target.y, item) : null;
                if(ore == null && target.type.mineWalls) ore = indexer.findClosestWallOre(target.x, target.y, item);
                if(ore == null || !target.validMine(ore, false)) continue;
                UnitStance stance = ItemUnitStance.getByItem(item);
                if(stance == null) continue;

                Table entry = new Table();
                ImageButton button = entry.button(stance.getIcon(), Styles.clearNonei, () -> {
                    consumer.get(item);
                    hide();
                }).size(80f).tooltip(stance.localized()).get();
                button.resizeImage(64f);
                entry.row();
                entry.add(item.localizedName).style(Styles.outlineLabel).fontScale(0.75f)
                    .wrap().labelAlign(Align.center).width(cell - 12f).padTop(4f);
                grid.add(entry).size(cell, 132f).pad(4f);
                if(++index % columns == 0) grid.row();
            }
            if(index % columns != 0) grid.row();
            if(index == 0) grid.add("@none.found").left().pad(8f);
            pane.add(grid).left().growX();
        }).grow();
        addCloseButton();
        addCloseListener();
    }
}

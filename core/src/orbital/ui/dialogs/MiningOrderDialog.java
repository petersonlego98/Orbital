package orbital.ui.dialogs;

import arc.*;
import arc.func.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.ai.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.ui.*;

import static orbital.Vars.*;

/**
 * Ore chooser shared by the x86 command tablet and the Android compact module bar.
 *
 * <p>A null item means "all minerals"; the consumer applies the choice to its own units.</p>
 */
public class MiningOrderDialog extends BaseDialog{
    public MiningOrderDialog(Unit target, Cons<Item> consumer){
        super("@tablet.order.mine");

        cont.top().left();
        cont.pane(pane -> {
            pane.top().left();
            pane.button("@tablet.mine.all", Styles.defaultt, () -> {
                consumer.get(null);
                hide();
            }).growX().height(52f).padBottom(10f).row();

            Table grid = new Table();
            grid.left();
            float available = Math.max(1f, (Core.scene.getWidth() - Core.scene.marginLeft - Core.scene.marginRight) / Scl.scl(1f) - 24f);
            float cell = Math.min(132f, Math.max(1f, available - 8f));
            int columns = Mathf.clamp((int)(available / (cell + 8f)), 1, 6);
            int index = 0;
            for(Item item : indexer.getAllPresentOres()){
                if(!target.canMine(item)) continue;
                if(MiningCycle.findOre(target, item) == null) continue;
                UnitStance stance = ItemUnitStance.getByItem(item);
                if(stance == null) continue;

                grid.button(entry -> {
                    entry.image(stance.getIcon()).size(64f).center().row();
                    entry.add(item.localizedName).style(Styles.outlineLabel).fontScale(0.75f)
                        .wrap().labelAlign(Align.center).width(Math.max(1f, cell - 16f)).padTop(4f);
                }, Styles.defaultb, () -> {
                    consumer.get(item);
                    hide();
                }).size(cell, 132f).pad(4f).tooltip(stance.localized()).name("mine-" + item.name);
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

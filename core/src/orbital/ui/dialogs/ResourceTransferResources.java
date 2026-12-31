package orbital.ui.dialogs;

import arc.*;
import arc.scene.ui.layout.*;
import orbital.gen.*;
import orbital.core.UI;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.blocks.campaign.*;
import orbital.world.blocks.campaign.LaunchPad.LaunchPadBuild;

import static orbital.Vars.*;

/** Resource list of the resource-only send menu: send once or turn the automatic send on. */
final class ResourceTransferResources{
    private final LaunchPadBuild pad;
    private final ItemSeq selected;
    private final boolean single;

    ResourceTransferResources(LaunchPadBuild pad, ItemSeq selected){
        this.pad = pad;
        this.selected = selected;
        single = !((LaunchPad)pad.block).acceptMultipleItems;
    }

    void build(Table table, String destination, Runnable back, Runnable send, Runnable toggleAuto){
        table.add("[accent]" + destination).growX().ellipsis(true).row();
        table.label(() -> Core.bundle.format("launch.cargo.total", selected.total, pad.cargoRoom())).row();
        table.label(() -> Core.bundle.format("launch.capacity.bonus", pad.sendCapacity(), pad.sendBonus()))
            .color(arc.graphics.Color.lightGray).row();

        Table rows = new Table();
        rows.top();
        boolean empty = true;
        for(Item item : content.items()){
            if(stock(item) <= 0 && selected.get(item) == 0) continue;
            empty = false;
            rows.table(Styles.black6, row -> {
                row.image(item.uiIcon).size(28f).pad(4f);
                row.add(item.localizedName).growX().minWidth(0f).ellipsis(true).left();
                row.button("-", Styles.flatt, () -> selected.set(item, Math.max(0, selected.get(item) - 50)))
                    .size(46f).disabled(b -> selected.get(item) == 0);
                row.label(() -> selected.get(item) + " / " + UI.formatAmount(stock(item))).width(108f).center();
                row.button("+", Styles.flatt, () -> {
                    int amount = Math.min(limit(item), selected.get(item) + 50);
                    if(single) selected.clear();
                    selected.set(item, amount);
                }).size(46f).disabled(b -> selected.get(item) >= limit(item));
            }).growX().padBottom(3f).row();
        }
        if(empty) rows.add("@launch.cargo.empty").wrap().growX();
        table.pane(rows).scrollX(false).grow().minHeight(0f).pad(4f).row();
        table.table(actions -> {
            actions.button("Trocar setor", Icon.left, Styles.cleart, back).growX().height(48f);
            actions.button("@launch.send", Icon.upOpen, Styles.cleart, send).growX().height(48f)
                .disabled(b -> !valid());
        }).growX();
        table.row();
        table.button("@launch.auto", Styles.togglet, toggleAuto).growX().height(44f).padTop(4f)
            .checked(b -> pad.autoSend);
    }

    private int stock(Item item){
        var core = state.rules.defaultTeam.core();
        return pad.cargo.get(item) + (core == null ? 0 : core.items.get(item));
    }

    private int limit(Item item){
        int others = single ? 0 : selected.total - selected.get(item);
        return Math.min(stock(item), pad.cargoRoom() - others);
    }

    private boolean valid(){
        if(!pad.isValid() || selected.total <= 0 || selected.total > pad.cargoRoom()) return false;
        for(Item item : content.items()){
            if(selected.get(item) > stock(item)) return false;
        }
        return true;
    }
}

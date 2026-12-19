package orbital.ui.dialogs;

import arc.Core;
import arc.graphics.Color;
import orbital.game.*;
import orbital.type.ItemStack;
import orbital.ui.DesktopLayout;
import orbital.world.blocks.production.*;
import static orbital.Vars.*;

final class EvolutionBatchDialog extends BaseDialog{
    EvolutionBatchDialog(BuildingGroup group, Runnable refresh){
        super(Core.bundle.get("batch.title"));
        EvolutionBatch batch = new EvolutionBatch(group);
        addCloseButton();
        cont.pane(t -> {
            t.defaults().pad(DesktopLayout.s(5f));
            t.add(group.block.localizedName + " × " + batch.count).color(Color.white).row();
            t.add(Core.bundle.format("batch.summary", batch.from, batch.target, batch.seconds)).row();
            t.add("@batch.rule").width(DesktopLayout.s(430f)).wrap().row();
            if(group.block instanceof InterplanetaryDrill drill){
                t.add(Core.bundle.format("batch.drill", drill.restoration(batch.from), drill.restoration(batch.target)))
                    .width(DesktopLayout.s(430f)).wrap().row();
            }
            t.add("@research.detail.requirements").row();
            if(batch.overflow) t.add("@batch.overflow").row();
            else for(ItemStack stack : batch.cost){
                t.label(() -> {
                    var core = player.core();
                    int have = core == null ? 0 : core.items.get(stack.item);
                    return stack.item.emoji() + " " + stack.item.localizedName + "  " +
                        (have < stack.amount ? "[scarlet]" : "[green]") + have + " / " + stack.amount + "[]";
                }).row();
            }
            DesktopLayout.scaleLabels(t, DesktopLayout.scale());
        }).grow();
        buttons.button("@batch.start", () -> {
            boolean started = player.team() == group.team() && batch.start();
            hide();
            refresh.run();
            if(!started) ui.showInfo("@batch.changed");
        }).size(DesktopLayout.s(200f), DesktopLayout.s(54f)).disabled(b -> !batch.affordable() || net.active())
            .get().getLabel().setFontScale(DesktopLayout.scale());
    }
}

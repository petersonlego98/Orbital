package orbital.ui.dialogs;

import arc.*;
import arc.graphics.Color;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.layout.*;
import arc.util.Align;
import orbital.core.UI;
import orbital.game.*;
import orbital.graphics.Pal;
import orbital.type.*;
import orbital.ui.Styles;

import static orbital.Vars.*;

/** A read-only summary of the offline pass. Only the map button changes screens. */
public class OfflineReturnDialog extends BaseDialog{
    public OfflineReturnDialog(){
        super("@offline.title");
        addCloseButton();
    }

    public void display(OfflineProgression.Report report){
        cont.clear();
        float width = Math.min(560f, Core.graphics.getWidth() / Scl.scl() - 54f);
        Table body = new Table();
        body.top().left().defaults().left().padBottom(8f);
        body.add(Core.bundle.format("offline.time", duration(report.absentMillis), duration(report.creditedMillis)))
            .width(width).wrap().row();
        if(report.creditedMillis < report.absentMillis){
            body.add("@offline.limit").color(Color.lightGray).width(width).wrap().row();
        }
        if(!report.fullStocks.isEmpty()){
            OfflineStockPanel.add(body, report.fullStocks, width, this::hide);
        }
        if(report.artifactsCompleted + report.moduleUpgradesCompleted > 0){
            body.add(Core.bundle.format("offline.completed", report.artifactsCompleted, report.moduleUpgradesCompleted))
                .width(width).wrap().row();
        }
        body.add("@offline.production").color(Pal.accent).row();
        if(report.itemsProduced.total == 0){
            body.add("@offline.none").color(Color.lightGray).width(width).wrap().row();
        }
        for(ItemStack stack : report.itemsProduced){
            body.table(Styles.black6, row -> {
                row.margin(8f);
                row.image(stack.item.uiIcon).size(32f).padRight(10f);
                row.add(stack.item.localizedName).wrap().growX().labelAlign(Align.left);
                row.add("+" + UI.formatAmount(stack.amount)).color(Pal.accent).padLeft(6f);
            }).width(width).row();
        }
        ScrollPane pane = new ScrollPane(body);
        pane.setScrollingDisabled(true, false);
        pane.setFadeScrollBars(false);
        cont.add(pane).growY().width(width + 18f);
        show();
        Events.fire(EventType.FunnelEvent.offlineReport);
    }

    private static String duration(long millis){
        if(millis < 60_000L) return millis / 1000L + "s";
        long hours = millis / 3_600_000L;
        long minutes = (millis % 3_600_000L) / 60_000L;
        return (hours > 0 ? hours + "h " : "") + minutes + "min";
    }
}

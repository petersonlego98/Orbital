package orbital.ui.dialogs;

import arc.*;
import arc.scene.ui.layout.Table;
import arc.struct.Seq;
import orbital.game.*;
import orbital.game.OfflineStorage.FullStock;
import orbital.gen.Icon;
import orbital.graphics.Pal;
import orbital.type.Sector;
import orbital.ui.Styles;

import static orbital.Vars.*;

final class OfflineStockPanel{
    private OfflineStockPanel(){}

    static void add(Table body, Seq<FullStock> full, float width, Runnable close){
        FullStock top = full.first();
        Sector sector = top.sector();
        body.table(Styles.black6, panel -> {
            panel.margin(12f);
            panel.defaults().left().padBottom(6f);
            panel.add(Core.bundle.format("offline.full", full.size)).color(Pal.accent).row();
            panel.add(summary(top)).width(width - 24f).wrap().row();
            panel.add("@offline.help").width(width - 24f).wrap().row();
            panel.button(Core.bundle.format("offline.open", sector.id), Icon.planet, () -> {
                if(!state.isMenu() || net.active() || !sector.hasBase() || !LaunchPadProgression.visible(sector.planet)){
                    ui.showInfo("@offline.unavailable");
                    return;
                }
                close.run();
                Core.app.post(() -> {
                    if(!ui.planet.isShown()) ui.planet.show();
                    ui.planet.lookAt(sector);
                    ui.planet.selectSector(sector);
                    Events.fire(EventType.FunnelEvent.offlineSectorOpened);
                });
            }).width(width - 24f).height(58f).row();
            for(int i = 1; i < full.size; i++){
                panel.add(summary(full.get(i))).width(width - 24f).wrap().row();
            }
        }).width(width).row();
    }

    private static String summary(FullStock stock){
        Sector sector = stock.sector();
        String label = Core.bundle.format("offline.stock", sector.planet.localizedName, sector.id,
            stock.item().localizedName, stock.capacity());
        return stock.blocked() == 0 ? label : label + "\n" + Core.bundle.format("offline.blocked", stock.blocked());
    }
}

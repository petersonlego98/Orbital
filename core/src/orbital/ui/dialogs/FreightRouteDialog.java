package orbital.ui.dialogs;

import arc.Core;
import arc.scene.ui.layout.Table;
import orbital.content.Items;
import orbital.game.*;
import orbital.gen.Building;
import orbital.type.*;
import static orbital.Vars.*;

final class FreightRouteDialog extends BaseDialog{
    private final Sector from, to;
    private final Item item;
    private final int requested, reserve;
    private final Building command;
    private final Runnable sent;

    FreightRouteDialog(Building command, Sector from, Sector to, Item item, int requested, int reserve, Runnable sent){
        super(Core.bundle.get("route.title"));
        this.command = command;
        this.from = from;
        this.to = to;
        this.item = item;
        this.requested = requested;
        this.reserve = reserve;
        this.sent = sent;
        addCloseButton();
        rebuild();
    }

    private int balance(){
        return FreightFuel.available(from.info, System.currentTimeMillis());
    }

    private void rebuild(){
        cont.clearChildren();
        int stock = from.items().get(item);
        int capacity = FreightNetwork.capacity(to, item);
        int load = FreightTrip.load(stock, reserve, requested, capacity);
        cont.pane(t -> {
            t.defaults().pad(4f);
            t.add(from.planet.localizedName + " #" + from.id + "  >  " + to.planet.localizedName + " #" + to.id).row();
            t.add(Core.bundle.format("route.load", load, item.localizedName, capacity, stock - load)).row();
            t.label(() -> Core.bundle.format("route.tank", balance(), FreightFuel.capacity, FreightFuel.interval / 1000)).row();
            if(load == 0) t.add(capacity == 0 ? "@route.nospace" : "@route.nostock").row();
            for(FreightRoute route : FreightRoute.values()) row(t, route, load, stock);
        }).grow();
    }

    private void row(Table t, FreightRoute route, int load, int stock){
        int distance = route.distance(from, to);
        int seconds = FreightRoute.seconds(distance);
        int cost = route.fuel(distance, load);
        String name = Core.bundle.get("route." + route.name());
        boolean planned = route == FreightRoute.corridor && !FreightCorridor.built(from, to);
        String details = Core.bundle.format("route.details", distance, seconds, cost);
        t.table(a -> {
            a.label(() -> (planned ? "[accent][[+] " : load == 0 || balance() < cost ? "[scarlet][[x] " : "[green][[>] ")
                + name + "[]\n" + details + "\n" + (planned ? Core.bundle.format("route.price", FreightCorridor.price)
                : balance() < cost ? Core.bundle.format("route.short", cost - balance())
                : Core.bundle.format("route.remaining", balance() - cost))).width(335f).wrap().left();
            if(planned){
                int keep = item == Items.copper ? reserve : 0;
                a.button("@route.build", () -> ui.showConfirm(Core.bundle.format("route.construct", FreightCorridor.price,
                    from.planet.localizedName, from.id, to.planet.localizedName, to.id), () -> {
                    if(!command.isValid() || !FreightCorridor.build(from, to, keep)) ui.showInfo("@route.buildfailed");
                    rebuild();
                })).size(140f, 54f);
            }else{
                a.button("@colony.send", () -> ui.showConfirm(Core.bundle.format("route.confirm", load, item.localizedName,
                    name, cost, seconds, to.planet.localizedName, to.id), () -> {
                    if(!command.isValid() || from.items().get(item) != stock || FreightTrip.load(stock, reserve, requested, FreightNetwork.capacity(to, item)) != load
                        || !FreightNetwork.send(from, to, item, load, reserve, route)){
                        ui.showInfo("@route.changed");
                        rebuild();
                        return;
                    }
                    hide();
                    sent.run();
                })).size(140f, 54f).disabled(b -> load == 0 || balance() < cost);
            }
        }).row();
    }
}

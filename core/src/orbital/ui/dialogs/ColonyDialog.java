package orbital.ui.dialogs;

import arc.*;
import arc.scene.ui.layout.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.type.*;
import static orbital.Vars.*;

public class ColonyDialog extends BaseDialog{
    private final Building command;
    private final Sector origin;
    private final boolean global;

    public ColonyDialog(Building command, boolean global){
        super(command.block.localizedName);
        this.command = command;
        this.global = global;
        origin = state.getSector();
        addCloseButton();
        cont.pane(this::overview).grow();
    }

    private void overview(Table t){
        t.defaults().pad(4f);
        for(Planet p : content.planets()){
            if(!global && p != origin.planet) continue;
            long stock = 0;
            int count = 0;
            for(Sector s : p.sectors){
                if(!s.hasBase() || !FreightNetwork.colonizable(s)) continue;
                if(count++ == 0) t.add("[accent]" + p.localizedName).colspan(3).left().row();
                ItemSeq items = s.items();
                stock += items.total;
                String status = s.isAttacked() ? "alert" : !FreightNetwork.connected(s) ? "offline" : "ready";
                t.add("#" + s.id + "  " + Core.bundle.get("colony." + status) + "\n" +
                    Core.bundle.format("colony.stock", items.total)).left();
                t.button("@stats", () -> ui.planet.showStats(s)).height(52f);
                if(s != origin && FreightNetwork.connected(s) && FreightNetwork.connected(origin)){
                    t.table(actions -> {
                        actions.button("@colony.send", () -> chooseCargo(origin, s)).disabled(b -> origin.info.freight != null).height(42f).row();
                        actions.button("@colony.receive", () -> chooseCargo(s, origin)).disabled(b -> s.info.freight != null).height(42f);
                    });
                }else t.add();
                t.row();
                if(s.info.freight != null){
                    FreightTrip trip = s.info.freight;
                    t.label(() -> FreightStatus.describe(trip)).colspan(2).left();
                    Sector to = FreightNetwork.target(trip);
                    if(to != null){
                        t.button("@colony.follow", () -> {
                            hide();
                            new FreightView(s, to, trip).show();
                        }).height(48f);
                    }
                    t.row();
                }
            }
            if(count > 0) t.add(Core.bundle.format("colony.summary", count, stock)).colspan(3).left().padBottom(12f).row();
        }
    }

    private void chooseCargo(Sector source, Sector target){
        BaseDialog d = new BaseDialog(source.planet.localizedName + " #" + source.id + " → " + target.planet.localizedName + " #" + target.id);
        d.addCloseButton();
        d.cont.add("@colony.amount");
        var amount = d.cont.field("500", v -> {}).width(105f).get();
        d.cont.row();
        d.cont.add("@colony.reserve");
        var reserve = d.cont.field("100", v -> {}).width(105f).get();
        d.cont.row();
        d.cont.pane(list -> source.items().each((item, available) -> {
            if(available <= 0) return;
            list.button(item.localizedName + "  × " + available, () -> {
                int quantity = arc.util.Strings.parseInt(amount.getText(), -1);
                int keep = arc.util.Strings.parseInt(reserve.getText(), -1);
                if(!command.isValid() || !FreightNetwork.send(source, target, item, quantity, keep)){
                    ui.showInfo("@colony.failed");
                    return;
                }
                d.hide();
                hide();
                //the whole trip in 3D; closing it leaves the cargo on its way
                if(!Core.settings.getBool("skipcoreanimation")){
                    if(source == origin) FreightEffects.takeOff();
                    new FreightView(source, target, source.info.freight).show();
                }else if(source == origin) FreightEffects.play(command, false);
            }).width(290f).height(50f).row();
        })).colspan(2).grow();
        d.show();
    }
}

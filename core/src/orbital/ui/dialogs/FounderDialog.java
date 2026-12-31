package orbital.ui.dialogs;

import arc.*;
import arc.scene.ui.layout.Scl;
import orbital.game.EventType.FunnelEvent;
import orbital.game.metrics.FunnelTracker;
import orbital.service.FounderInventory;
import orbital.service.FounderInventory.Status;
import orbital.Vars;
import orbital.graphics.FounderLivery;

public final class FounderDialog extends BaseDialog{
    private Status status;
    private Runnable cancel;
    private int request;

    public FounderDialog(){
        super("@founder.preview");
        addCloseButton();
        shown(() -> {
            Events.fire(FunnelEvent.founderPreview);
            status = FounderLivery.session.status();
            setup();
        });
        update(() -> {
            if(status == Status.entitled && !FounderLivery.session.active()){
                status = FounderLivery.session.status();
                setup();
            }
        });
        hidden(() -> {
            request++;
            if(cancel != null) cancel.run();
            cancel = null;
            status = null;
        });
        onResize(this::setup);
    }

    private void check(FounderInventory inventory, boolean login){
        if(status == Status.checking) return;
        if(login) FounderLivery.session.reset();
        int id = ++request;
        status = Status.checking;
        setup();
        arc.func.Cons<Status> callback = result -> {
            if(id != request) return;
            cancel = null;
            if(!login && FounderLivery.session.active()){
                if(result == Status.unverified) result = Status.entitled;
                else FounderLivery.session.reset();
            }
            status = result;
            setup();
        };
        cancel = login ? inventory.verify(callback) : inventory.query(callback);
    }

    private void setup(){
        cont.clear();
        float width = Math.min(510f, Core.graphics.getWidth() / Scl.scl(1f) - 76f);
        cont.pane(table -> {
            table.add(new FounderArt()).width(width).height(width * 0.38f).row();
            table.add("@founder.collection").width(width).wrap().center().padTop(8f).row();
            table.add("@founder.notice").width(width).wrap().center().pad(10f).row();
            FounderInventory inventory = Vars.platform.founderInventory();
            if(inventory != null){
                table.button("@founder.check", () -> check(inventory, false)).width(width).height(54f)
                    .disabled(status == Status.checking).row();
                table.button("@founder.login", () -> check(inventory, true)).width(width).height(54f)
                    .disabled(status == Status.checking).row();
                if(status != null) table.add("@founder." + status).width(width).wrap().padTop(6f).row();
            }
            if(Core.settings.getBool(FunnelTracker.preference, false)){
                boolean interested = FunnelTracker.recorded(FunnelEvent.founderInterest);
                table.button(interested ? "@founder.thanks" : "@founder.interest", () -> {
                    Events.fire(FunnelEvent.founderInterest);
                    setup();
                }).width(width).height(54f).disabled(interested).row();
            }else{
                table.add("@founder.off").width(width).wrap().center().row();
            }
        }).grow();
    }
}

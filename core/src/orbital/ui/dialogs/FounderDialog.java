package orbital.ui.dialogs;

import arc.*;
import arc.scene.ui.layout.Scl;
import orbital.game.EventType.FunnelEvent;
import orbital.game.metrics.FunnelTracker;

public final class FounderDialog extends BaseDialog{
    public FounderDialog(){
        super("@founder.preview");
        addCloseButton();
        shown(() -> {
            Events.fire(FunnelEvent.founderPreview);
            setup();
        });
        onResize(this::setup);
    }

    private void setup(){
        cont.clear();
        float width = Math.min(510f, Core.graphics.getWidth() / Scl.scl(1f) - 76f);
        cont.pane(table -> {
            table.add(new FounderArt()).width(width).height(width * 0.38f).row();
            table.add("@founder.collection").width(width).wrap().center().padTop(8f).row();
            table.add("@founder.notice").width(width).wrap().center().pad(10f).row();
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

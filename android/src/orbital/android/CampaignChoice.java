package orbital.android;

import arc.Core;
import orbital.game.cloud.*;
import orbital.ui.dialogs.BaseDialog;
import java.text.DateFormat;
import java.util.Date;
import java.util.concurrent.*;
import static orbital.Vars.*;

/** Conflict UI runs on the game thread. Back or leaving the menu defers the decision. */
final class CampaignChoice{
    private CampaignChoice(){}

    static boolean chooseSecond(PlayGamesCampaignSave session, CampaignStore slot,
                                CampaignPacket first, CampaignPacket second, boolean twoCloud) throws Exception{
        CompletableFuture<Boolean> answer = new CompletableFuture<>();
        session.game(() -> {
            if(!state.isMenu() || net.active() || ui == null) throw new CancellationException();
            BaseDialog dialog = new BaseDialog("@campaign.cloud.title");
            dialog.setFillParent(false);
            var bundle = Core.bundle;
            String label = slot.sector == null ? bundle.get("campaign.cloud.inventory")
                : slot.sector.planet.localizedName + " #" + slot.sector.id;
            String text = bundle.format(first == null ? "campaign.cloud.deleted" : "campaign.cloud.conflict", label);
            if(first != null){
                text += "\n\n" + bundle.get(twoCloud ? "campaign.cloud.first" : "campaign.cloud.device")
                    + " — " + describe(slot, first);
            }
            text += "\n" + bundle.get(twoCloud ? "campaign.cloud.second" : "campaign.cloud.remote")
                + " — " + describe(slot, second);
            dialog.cont.add(text).width(385f).wrap().pad(12f);
            dialog.buttons.defaults().width(185f).height(58f).pad(3f);
            dialog.buttons.button(first == null ? "@campaign.cloud.keepdeleted" :
                twoCloud ? "@campaign.cloud.first" : "@campaign.cloud.device", () -> {
                answer.complete(false);
                dialog.hide();
            });
            dialog.buttons.button(first == null ? "@campaign.cloud.restore" :
                twoCloud ? "@campaign.cloud.second" : "@campaign.cloud.remote", () -> {
                answer.complete(true);
                dialog.hide();
            });
            dialog.addCloseListener();
            dialog.hidden(() -> answer.cancel(false));
            dialog.update(() -> {
                if(!state.isMenu() || answer.isCancelled()) dialog.hide();
            });
            dialog.show();
            return null;
        });
        try{
            while(true){
                session.check();
                try{
                    return answer.get(1, TimeUnit.SECONDS);
                }catch(TimeoutException ignored){}
            }
        }finally{
            answer.cancel(false);
        }
    }

    private static String describe(CampaignStore slot, CampaignPacket packet) throws Exception{
        if(slot.sector != null) return DateFormat.getDateTimeInstance().format(new Date(packet.time));
        var values = CampaignProfile.read(packet);
        int total = 0;
        for(int amount : values.values()) total += amount;
        return Core.bundle.format("campaign.cloud.amount", total, values.size());
    }
}

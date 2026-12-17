package orbital.ui.dialogs;

import arc.*;
import orbital.gen.*;
import orbital.net.*;
import orbital.ui.Friends;
import static orbital.Vars.*;

public final class ColonyVisitorsDialog{
    public static void invite(Friends.Friend friend){
        if(!ColonyVisits.canInvite()) return;
        String room = EosLobbies.id();
        String recipient = friend.puid;
        ui.showConfirm("@colony.invite", Core.bundle.format("colony.confirm", friend.name), () -> {
            if(!ColonyVisits.canInvite() || !room.equals(EosLobbies.id())) return;
            boolean sent = FriendsChat.send(recipient, Core.bundle.format("colony.code", room));
            ui.showInfoFade(sent ? "@colony.sent" : "@colony.unsent");
        });
    }

    public static void open(){
        BaseDialog dialog = new BaseDialog("@colony.visitors");
        dialog.addCloseButton();
        dialog.cont.add("@colony.limit").width(360f).wrap().row();
        dialog.cont.check("@colony.restrict", ColonyVisits.enabled(), ColonyVisits::enable).row();
        dialog.cont.pane(list -> {
            for(Player guest : Groups.player){
                if(guest.isLocal()) continue;
                list.check(guest.name, ColonyVisits.allowed(guest), value -> ColonyVisits.allow(guest, value))
                    .disabled(b -> !ColonyVisits.enabled()).left().height(46f).row();
            }
        }).grow();
        dialog.show();
    }
}

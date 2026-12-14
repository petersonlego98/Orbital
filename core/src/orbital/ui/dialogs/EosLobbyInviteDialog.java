package orbital.ui.dialogs;

import arc.*;
import arc.scene.ui.layout.*;
import orbital.gen.*;

import static orbital.Vars.*;

/** Shows the join code for the current online match. */
public final class EosLobbyInviteDialog{
    private EosLobbyInviteDialog(){
    }

    public static void show(String lobbyId){
        if(lobbyId.isEmpty()) return;
        BaseDialog dialog = new BaseDialog("@eos.lobby.id");
        float width = Math.min(Core.graphics.getWidth() / Scl.scl(1f) * 0.86f, 460f);
        dialog.cont.add(lobbyId).width(width).wrap().pad(8f).row();
        dialog.cont.button("@copy.clipboard", Icon.copy, () -> {
            Core.app.setClipboardText(lobbyId);
            ui.showInfoFade("@copied");
        }).width(width).height(54f).padTop(6f).name(orbital.game.BattleRoyaleRoomTutorial.inviteCopyName).row();
        if(platform.canShareText()){
            dialog.cont.button("@eos.lobby.share", Icon.export, () -> platform.shareText(lobbyId))
                .width(width).height(54f).padTop(6f).name(orbital.game.BattleRoyaleRoomTutorial.inviteShareName).row();
        }
        dialog.addCloseButton();
        //the code is only needed while seats are open: once the last player is in, get out of the way
        boolean[] waited = {false};
        dialog.update(() -> {
            if(orbital.game.BattleRoyaleMode.waitingForPlayers()){
                waited[0] = true;
            }else if(waited[0]){
                dialog.hide();
            }
        });
        dialog.show();
        //first hosted room: point at copy/share (see BattleRoyaleRoomTutorial)
        orbital.game.BattleRoyaleRoomTutorial.inviteShown(dialog);
    }
}

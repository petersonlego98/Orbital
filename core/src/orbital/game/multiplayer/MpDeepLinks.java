package orbital.game.multiplayer;

import arc.Core;
import orbital.ui.dialogs.MultiplayerLobbyDialog;

import static orbital.Vars.*;

/** Single entry point for cold/warm deep links from Android intents and desktop launch arguments. */
public final class MpDeepLinks{
    private MpDeepLinks(){}

    public static boolean handleLink(String raw){
        String code = InviteLink.parse(raw);
        if(code.isEmpty()) return false;
        openJoin(code);
        return true;
    }

    public static void openJoin(String code){
        String normalized = ShortCode.normalize(code);
        if(normalized.isEmpty()) return;
        if(Core.app != null) Core.app.post(() -> {
            if(orbital.ui.fragments.WelcomeFragment.showing()){
                arc.util.Time.run(6f, () -> openJoin(normalized));
            }else if(ui != null){
                MultiplayerLobbyDialog.openJoin(normalized);
            }
        });
    }
}

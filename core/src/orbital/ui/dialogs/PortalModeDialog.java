package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import orbital.ui.*;
import orbital.game.multiplayer.*;

import static orbital.Vars.*;

/** Mode picker shown when the Portal is clicked. Closing it restores the map camera/input cleanly. */
public class PortalModeDialog extends BaseDialog{
    private final Runnable onOffline;
    private MultiplayerHubDialog hub;

    public PortalModeDialog(Runnable onOffline){
        super(Core.bundle.get("portal.menu.title", "Portal"));
        this.onOffline = onOffline;
        build();
        addCloseButton();
    }

    private void build(){
        cont.clearChildren();
        cont.margin(18f);
        cont.add(Core.bundle.get("portal.menu.subtitle", "Escolha o modo de batalha 3D no espaço profundo"))
            .style(Styles.outlineLabel).padBottom(18f).row();
        cont.button(b -> b.add(Core.bundle.get("portal.mode.offline", "Batalha Offline")), Styles.flatt, () -> {
            hide();
            onOffline.run();
        }).size(360f, 72f).pad(8f).row();
        cont.button(b -> b.add(Core.bundle.get("portal.mode.multiplayer", "Batalha Multiplayer")), Styles.flatt, this::openMultiplayer)
            .size(360f, 72f).pad(8f).row();
        cont.add(Core.bundle.get("portal.mode.hint", "Offline mantém a batalha atual; Multiplayer abre sala P2P automática."))
            .style(Styles.outlineLabel).color(Color.lightGray).padTop(14f).wrap().width(380f);
    }

    private void openMultiplayer(){
        hide();
        if(hub == null) hub = new MultiplayerHubDialog();
        hub.show(Core.scene);
    }
}

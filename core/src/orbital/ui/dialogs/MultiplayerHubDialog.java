package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import orbital.game.multiplayer.*;
import orbital.ui.*;

import static orbital.Vars.*;

/** Multiplayer hub: create a zero-config room or join by short code. */
public class MultiplayerHubDialog extends BaseDialog{
    private MultiplayerLobbyDialog lobby;
    private String code = "";

    public MultiplayerHubDialog(){
        super(Core.bundle.get("portal.mp.title", "Batalha Multiplayer"));
        build();
        addCloseButton();
    }

    private void build(){
        cont.clearChildren();
        cont.margin(18f);
        cont.add(Core.bundle.get("portal.mp.subtitle", "Conexão P2P automática (LAN, IPv6, UPnP, Hole Punching e Relay)"))
            .style(Styles.outlineLabel).padBottom(14f).wrap().width(420f).row();
        cont.button(b -> b.add(Core.bundle.get("portal.mp.create", "Criar Sala")), Styles.flatt, this::createRoom)
            .size(360f, 68f).pad(6f).row();
        cont.table(join -> {
            join.add(Core.bundle.get("portal.mp.code", "Código da sala")).style(Styles.outlineLabel).padRight(8f);
            join.field(code, text -> code = ShortCode.normalize(text)).size(190f, 56f).maxTextLength(8).get();
            join.button(b -> b.add(Core.bundle.get("portal.mp.join", "Entrar")), Styles.flatt, this::joinRoom)
                .size(140f, 56f).padLeft(8f);
        }).pad(6f).row();
        cont.label(() -> Core.bundle.get("portal.mp.hint", "Sem IP, porta ou configuração manual: o código encontra a melhor rota sozinho."))
            .style(Styles.outlineLabel).color(Color.lightGray).padTop(12f).wrap().width(420f);
    }

    private void createRoom(){
        hide();
        if(lobby != null) lobby.hide();
        lobby = new MultiplayerLobbyDialog(null);
        lobby.show(Core.scene);
    }

    private void joinRoom(){
        String normalized = ShortCode.normalize(code);
        if(normalized.isEmpty()){
            ui.showInfoToast(Core.bundle.get("portal.mp.invalid_code", "Código inválido"), 2f);
            return;
        }
        openJoin(normalized);
    }

    public void openJoin(String joinCode){
        hide();
        if(lobby != null) lobby.hide();
        lobby = new MultiplayerLobbyDialog(joinCode);
        lobby.show(Core.scene);
    }
}

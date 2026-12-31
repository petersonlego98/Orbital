package orbital.ui.dialogs;

import arc.Core;
import arc.func.Cons;
import orbital.game.moba.MobaRoom;
import orbital.game.moba.MobaMatch;
import orbital.game.moba.MobaRoster;
import orbital.net.*;
import static orbital.Vars.ui;

final class MobaLobbyDialog{
    private MobaLobbyDialog(){}

    static void open(Cons<MobaRoom> begin){
        if(!EosLobbies.available()){
            ui.showInfo("Entre no Play Games e aguarde a conexão EOS.");
            return;
        }
        if(!EosLobbies.id().isEmpty()){
            ui.showInfo("Saia da sala atual antes de entrar no MOBA.");
            return;
        }
        BaseDialog menu = new BaseDialog("MOBA online");
        Cons<String> ready = id -> {
            menu.hide();
            waiting(id, begin);
        };
        menu.cont.defaults().size(340f, 56f).pad(4f);
        menu.cont.button("Criar sala", () -> EosLobbies.createMoba(ready, ui::showInfo)).row();
        var field = menu.cont.field("", value -> {}).get();
        field.setMessageText("Código da sala");
        menu.cont.row();
        menu.cont.button("Entrar", () -> EosLobbies.join(field.getText().trim(), ready, ui::showInfo));
        menu.addCloseButton();
        menu.show();
    }

    private static void waiting(String id, Cons<MobaRoom> begin){
        BaseDialog menu = new BaseDialog("MOBA 5x5");
        MobaRoom room = MobaEos.enter(id);
        boolean[] started = {false};
        menu.cont.add(id).row();
        menu.cont.button("Copiar código", () -> Core.app.setClipboardText(id)).size(300f, 50f).row();
        menu.cont.label(() -> MobaEos.count + "/10 jogadores · vagas livres com bots").pad(10f).row();
        menu.cont.pane(table -> {
            String[] units = MobaMatch.defaultBlue();
            table.add("[sky]Azul");
            table.add("[scarlet]Vermelho").row();
            for(int i = 0; i < units.length; i++){
                String name = MobaRoster.champion(units[i]).label();
                for(int team = 0; team < 2; team++){
                    int seat = 5 * team + i;
                    var button = table.button(name, () -> room.choose(seat)).size(185f, 46f).pad(2f).get();
                    button.update(() -> {
                        button.setDisabled(room.occupied(seat));
                        button.setText(room.chosen(seat) ? "[accent]" + name + " · você" :
                            room.occupied(seat) ? name + " · ocupado" : name);
                    });
                }
                table.row();
            }
        }).growY().row();
        menu.cont.button("Iniciar partida", () -> room.start(System.nanoTime()))
            .size(300f, 54f).disabled(b -> !room.host() || MobaEos.count < 2);
        menu.update(() -> {
            if(!started[0] && menu.isShown() && room.game != null){
                started[0] = true;
                menu.hide();
                begin.get(room);
            }
        });
        menu.hidden(() -> { if(!started[0]) MobaEos.leave(); });
        menu.addCloseButton();
        menu.show();
    }
}

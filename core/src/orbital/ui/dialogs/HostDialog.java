package orbital.ui.dialogs;

import arc.*;
import arc.math.*;
import arc.scene.ui.*;
import arc.util.*;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.net.*;
import orbital.ui.*;

import java.util.*;

import static orbital.Vars.*;

public class HostDialog extends BaseDialog{
    float w = 300;

    public HostDialog(){
        super("@hostserver");

        addCloseButton();

        float fw = DesktopLayout.active() ? Mathf.clamp(DesktopLayout.width() * 0.42f, 420f, 760f) : DesktopLayout.s(w);
        float rowHeight = DesktopLayout.s(70f);
        cont.table(t -> {
            t.add("@name").padRight(DesktopLayout.s(10f));
            t.field(Core.settings.getString("name"), text -> {
                player.name(text);
                Core.settings.put("name", text);
                ui.listfrag.rebuild();
            }).grow().minHeight(DesktopLayout.s(36f)).pad(DesktopLayout.s(8f)).get().setMaxLength(40);

            ImageButton button = t.button(Tex.whiteui, Styles.squarei, 40, () -> {
                new PaletteDialog().show(color -> {
                    player.color.set(color);
                    Core.settings.put("color-0", color.rgba());
                });
            }).size(DesktopLayout.s(54f)).get();
            button.resizeImage(DesktopLayout.s(30f));
            button.update(() -> button.getStyle().imageUpColor = player.color());
        }).width(fw).height(rowHeight).pad(DesktopLayout.s(4f)).colspan(3);

        if(steam){
            cont.row();

            cont.add().width(DesktopLayout.s(65f));

            cont.check("@steam.friendsonly", !Core.settings.getBool("steampublichost2"), val -> Core.settings.put("steampublichost2", !val)).colspan(2).left()
                .with(c -> ui.addDescTooltip(c, "@steam.friendsonly.tooltip")).padBottom(DesktopLayout.s(15f)).row();
        }

        cont.row();

        TextField[] portField = {null};

        cont.table(t -> {
            t.add("@server.port").padRight(DesktopLayout.s(10f));
            portField[0] = t.field(String.valueOf(Core.settings.getInt("port", port)), text -> Core.settings.put("port", Strings.parseInt(text, 6567)))
            .pad(DesktopLayout.s(8f)).grow().minHeight(DesktopLayout.s(36f)).maxTextLength(5).valid(text -> {
                int port = Strings.parseInt(text);
                return port >= 1 && port <= 65535;
            }).get();
        }).width(fw).height(rowHeight).pad(DesktopLayout.s(4f)).colspan(3);

        cont.row();

        float side = DesktopLayout.s(65f);
        cont.add().width(side);

        cont.button("@host", () -> {
            if(Core.settings.getString("name").trim().isEmpty()){
                ui.showInfo("@noname");
                return;
            }

            runHost();
        }).width(fw).height(rowHeight).disabled(b -> !portField[0].isValid());

        if(!steam){
            cont.button("?", () -> ui.showInfo("@host.info")).size(side, rowHeight).padLeft(DesktopLayout.s(6f));
        }else{
            cont.add().size(side, rowHeight).padLeft(DesktopLayout.s(6f));
        }
        DesktopLayout.scaleLabels(cont, DesktopLayout.scale());

        shown(() -> {
            if(!steam){
                Core.app.post(() -> Core.settings.getBoolOnce("hostinfo", () -> ui.showInfo("@host.info")));
            }
        });
    }

    public void runHost(){
        ui.loadfrag.show("@hosting");
        Time.runTask(5f, () -> {
            try{
                if(steam){
                    SteamAdmin.fetch();
                }

                net.host(Core.settings.getInt("port", port));
                player.admin = true;
                Events.fire(new HostEvent());
            }catch(Exception e){
                //Net already showed the localized "sign in to Play Games" message.
                if(e.getMessage() == null || !e.getMessage().equals("play games login required")){
                    ui.showException(e.getMessage() != null && e.getMessage().toLowerCase(Locale.ROOT).contains("address already in use") ? "@server.error.addressinuse" : "@server.error", e);
                }
            }
            ui.loadfrag.hide();
            hide();
        });
    }
}

package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import orbital.gen.*;
import orbital.graphics.*;

import static orbital.Vars.*;

public class DiscordDialog extends Dialog{

    public DiscordDialog(){
        super("");

        float h = 70f;

        cont.margin(12f);

        Color color = Color.valueOf("7289da");

        float w = Math.min(520f, Core.graphics.getWidth() / Scl.scl(1f) - 56f);
        float bw = Math.min(170f, (w - 16f) / 3f);

        cont.table(t -> {
            t.background(Tex.button).margin(0);

            t.table(img -> {
                img.image().height(h - 5).width(40f).color(color);
                img.row();
                img.image().height(5).width(40f).color(color.cpy().mul(0.8f, 0.8f, 0.8f, 1f));
            }).expandY();

            t.table(i -> {
                i.image(Icon.discord);
            }).size(h).left();

            t.add("@discord").color(Pal.accent).wrap().growX().padLeft(10f).padRight(8f);
        }).size(w, h).pad(10f);

        buttons.defaults().size(bw, 50).pad(2f);

        buttons.button("@back", Icon.left, this::hide);
        buttons.button("@copylink", Icon.copy, () -> {
            Core.app.setClipboardText(discordURL);
            ui.showInfoFade("@copied");
        });
        buttons.button("@openlink", Icon.discord, () -> {
            if(!Core.app.openURI(discordURL)){
                ui.showErrorMessage("@linkfail");
                Core.app.setClipboardText(discordURL);
            }
        });
    }
}

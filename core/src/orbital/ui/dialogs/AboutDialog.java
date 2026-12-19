package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.core.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.ui.*;

import static orbital.Vars.*;

public class AboutDialog extends BaseDialog{
    Seq<String> contributors = new Seq<>();

    public AboutDialog(){
        super("@about.button");

        shown(() -> {
            contributors = Seq.with(Core.files.internal("contributors").readString("UTF-8").split("\n"));
            setup();
        });

        onResize(this::setup);
    }

    void setup(){
        cont.clear();
        buttons.clear();

        //The old fixed 400f/650f ignored the pane's real width. At 165% UI scale on a
        //720px-wide phone 400f is 660px while the pane only offers ~626px, so the last
        //~34px of every paragraph was clipped ("Foca[do]", truncated repo URLs).
        //Leave room for the dialog padding, the 12f insets and the scrollbar.
        float w = Math.min(Core.graphics.getWidth() / Scl.scl(1f) - 60f,
            DesktopLayout.active() ? Math.min(DesktopLayout.width() - 160f, 1000f) : Core.graphics.isPortrait() ? 400f : 650f);

        Table in = new Table();
        in.margin(DesktopLayout.s(12f));
        ScrollPane pane = new ScrollPane(in);
        pane.setFadeScrollBars(false);

        section(in, "about.section.game", w);
        in.add(Version.combined()).color(OrbitalTheme.silver).left().padBottom(6f).row();
        body(in, "about.game.text", w);

        in.button("@founder.preview", Icon.star, Styles.flatt, () -> new FounderDialog().show())
            .width(w).height(DesktopLayout.s(54f)).row();

        section(in, "about.section.community", w);
        addLink(in, "about.links.discord", Icon.discord, discordURL);

        section(in, "about.section.credits", w);
        body(in, Core.bundle.format("about.credits.original", Links.originalRepo), w, 6f);
        body(in, Core.bundle.format("about.credits.fork", Links.forkRepo), w, 12f);

        section(in, "about.section.license", w);
        body(in, "about.license.text", w);

        section(in, "about.section.libraries", w);
        body(in, "about.libraries.text", w);

        section(in, "about.section.links", w);

        Table linksTable = new Table();
        linksTable.left();
        addLink(linksTable, "about.links.original", Icon.github, Links.originalRepo);
        addLink(linksTable, "about.links.fork", Icon.github, Links.forkRepo);
        addLink(linksTable, "about.links.license", Icon.book, Links.licenseUrl);
        in.add(linksTable).growX().padBottom(6f).row();

        section(in, "about.section.privacy", w);
        in.button(Core.bundle.get("about.privacy.button"), Icon.fileText, Styles.flatt, () -> ui.privacy.show())
            .growX().height(DesktopLayout.s(44f)).padBottom(DesktopLayout.s(16f)).row();
        DesktopLayout.scaleLabels(in, DesktopLayout.scale());

        Core.app.post(() -> {
            if(isShown() && pane.parent != null) Core.scene.setScrollFocus(pane);
        });

        //Fill the content cell in both directions: with growX() alone the pane keeps the
        //height of its content and spills over the button row on short landscape screens.
        cont.add(pane).grow();

        addCloseButton();

        TextButton credits = buttons.button("@credits", this::showCredits).size(DesktopLayout.s(200f), DesktopLayout.s(64f)).get();
        if(DesktopLayout.active()) DesktopLayout.scaleButton(credits, DesktopLayout.scale(), 0f);
    }

    private void section(Table table, String key, float width){
        table.add("[accent]" + Core.bundle.get(key) + "[]").style(Styles.outlineLabel).width(width).left().padBottom(4f).row();
    }

    private void body(Table table, String key, float width){
        body(table, Core.bundle.get(key), width, 12f);
    }

    private void body(Table table, String text, float width, float bottom){
        table.add(text).width(width).wrap().color(Color.lightGray).left().padBottom(bottom).row();
    }

    private void addLink(Table table, String key, Drawable icon, String url){
        table.button(Core.bundle.get(key), icon, Styles.flatt, () -> {
            if(!Core.app.openURI(url)){
                ui.showErrorMessage("@linkfail");
                Core.app.setClipboardText(url);
            }
        }).growX().height(DesktopLayout.s(44f)).padBottom(DesktopLayout.s(4f)).row();
    }

    public void showCredits(){
        BaseDialog dialog = new BaseDialog("@credits");
        dialog.addCloseButton();
        dialog.cont.add("@credits.text").fillX().wrap().get().setAlignment(Align.center);
        dialog.cont.row();
        if(!contributors.isEmpty()){
            dialog.cont.image().color(Pal.accent).fillX().height(3f).pad(3f);
            dialog.cont.row();
            dialog.cont.add("@contributors");
            dialog.cont.row();
            dialog.cont.pane(new Table(){{
                int i = 0;
                left();
                for(String c : contributors){
                    add("[lightgray]" + c).left().pad(3).padLeft(6).padRight(6);
                    if(++i % 3 == 0){
                        row();
                    }
                }
            }});
        }
        dialog.show();
    }
}

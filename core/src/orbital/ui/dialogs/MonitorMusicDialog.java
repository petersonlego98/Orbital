package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.audio.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.ui.*;

import static orbital.Vars.*;

/**
 * Track list of the music player exclusive to the large logic display (see {@link MonitorMusic}).
 * Tapping a track starts it on the monitor; the current track stays highlighted. Music files from
 * the device can be imported here and are kept in the library between sessions.
 */
public class MonitorMusicDialog extends BaseDialog{
    private final MonitorMusic player = control.sound.monitor;
    private final Table list = new Table();

    public MonitorMusicDialog(){
        super("@monitor.music.list");
        addCloseButton();

        cont.background(Tex.button);
        cont.margin(18f);

        list.defaults().pad(3f);
        rebuild();

        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        cont.add(pane).grow().maxWidth(520f);

        cont.row();
        cont.table(controls -> {
            controls.button("@monitor.music.import", Icon.add, () -> FileChooser.open("ogg", "mp3", "wav").submitMulti(files -> {
                int imported = MonitorMusic.importFiles(files);
                rebuild();
                if(imported > 0){
                    ui.showInfo(Core.bundle.format("monitor.music.imported", imported));
                }else if(files.length > 0){
                    ui.showErrorMessage("@monitor.music.import.fail");
                }
            })).padRight(8f);
            controls.button(Icon.left, Styles.cleari, player::prev).size(44f);
            controls.button(Icon.cancel, Styles.cleari, player::stop).size(44f);
            controls.button(Icon.right, Styles.cleari, player::next).size(44f);
        }).padTop(8f);
    }

    /** Rebuilds the playlist, including imported tracks and a remove button for each of them. */
    protected void rebuild(){
        list.clearChildren();

        Seq<String> tracks = MonitorMusic.allTracks();
        for(int i = 0; i < tracks.size; i++){
            String name = tracks.get(i);
            int index = i;

            list.table(row -> {
                row.button(MonitorMusic.displayName(name), Styles.flatt, () -> player.play(index))
                    .growX().height(38f)
                    .update(b -> b.getLabel().setColor(player.index() == index ? Pal.accent : Color.white));

                if(MonitorMusic.isExternal(name)){
                    row.button(Icon.trash, Styles.cleari, () -> {
                        MonitorMusic.remove(name);
                        rebuild();
                    }).size(38f).padLeft(4f);
                }
            }).growX().row();
        }
    }
}

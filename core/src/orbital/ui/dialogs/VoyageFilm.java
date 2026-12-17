package orbital.ui.dialogs;

import arc.*;
import arc.scene.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.gen.*;
import orbital.graphics.g3d.*;
import orbital.type.*;
import orbital.ui.*;

import static orbital.Vars.*;

/** The player's own trip to another sector, shown in 3D before that sector is loaded. Can be skipped at any time. */
public final class VoyageFilm extends BaseDialog{
    private static final float length = 17f;

    private final VoyageScene scene = new VoyageScene();
    private final Runnable arrive;
    private float seconds;
    private boolean done;

    /** Shows the trip and then calls {@code arrive}; calls it at once when there is nothing to show. */
    public static void play(@Nullable Sector from, Sector to, Runnable arrive){
        if(headless || ui == null || from == null || from == to || Core.settings.getBool("skipcoreanimation")){
            arrive.run();
            return;
        }
        new VoyageFilm(from, to, () -> {
            //the ship has already landed on screen: do not land the core again
            renderer.landedSector = to;
            arrive.run();
        }).show();
    }

    private VoyageFilm(Sector from, Sector to, Runnable arrive){
        super("");
        this.arrive = arrive;
        clearChildren();
        //nothing may happen to the sector left behind while the player is watching
        shouldPause = true;
        scene.set(from.planet, from, to.planet, to);
        Table overlay = new Table();
        overlay.add().grow().row();
        overlay.add(new FreightView.Route(from, to, () -> seconds / length)).growX().height(60f).pad(0f, 24f, 6f, 24f).row();
        overlay.button("@voyage.skip", Icon.play, this::finish).size(200f, 54f).pad(12f);
        stack(new Element(){
            @Override public void draw(){
                scene.renderAt(seconds, length, done ? 0f : Math.min(Core.graphics.getDeltaTime(), 0.1f));
            }
        }, overlay).grow();
        closeOnBack(this::finish);
        hidden(() -> {
            scene.dispose();
            finish();
        });
        update(() -> {
            if(done) return;
            seconds += Math.min(Core.graphics.getDeltaTime(), 0.1f);
            if(seconds >= length) finish();
        });
    }

    private void finish(){
        if(done) return;
        done = true;
        arrive.run();
        //stays behind the loading screen until it covers everything
        Time.runTask(12f, this::hide);
    }
}

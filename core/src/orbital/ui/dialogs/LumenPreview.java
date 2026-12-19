package orbital.ui.dialogs;

import arc.*;
import arc.scene.*;
import arc.scene.ui.layout.*;
import orbital.gen.*;
import orbital.ui.*;
import orbital.content.*;
import orbital.type.*;


/** Temporary debug-only playback. It never enters a sector or changes campaign inventory. */
public final class LumenPreview extends BaseDialog{
    public static boolean enabled;
    private final LumenScene scene = new LumenScene();
    private float seconds;
    private boolean paused, closing;
    private int level;
    private Planet destination;

    public LumenPreview(){
        super("");
        shouldPause = false;
        clearChildren();
        addCloseListener();
        shown(() -> closing = false);
        hidden(() -> {
            closing = true;
            scene.dispose();
        });
        select(10);
        addListener(scene.camera);
        Table panel = new Table();
        panel.table(Styles.black6, top -> {
            top.button(Icon.left, () -> select(level == 1 ? 100 : level - 1)).size(44f);
            top.button("Destinos", () -> new AtlasPicker(this::select).show()).height(44f);
            top.button(Icon.right, () -> select(level == 100 ? 1 : level + 1)).size(44f);
            top.button("Astros", this::extras).height(44f);
            top.label(this::phase).expandX().center();
            top.button("@back", Icon.left, this::hide).height(44f).pad(6f);
        }).growX().row();
        panel.add().grow().row();
        panel.table(Styles.black6, bar -> {
            bar.defaults().pad(3f).height(44f).growX();
            bar.button("Inspecionar", () -> scene.camera.inspecting = true);
            bar.button("Decolagem", () -> seek(0f));
            bar.button("Órbita", () -> seek(4f));
            bar.button("Pouso", () -> seek(14f));
            bar.button("Pausar", () -> {
                if(scene.camera.inspecting) seek(4.5f);
                else paused = !paused;
            }).get().getLabel().setText(() -> scene.camera.inspecting ? "Viajar" : paused ? "Continuar" : "Pausar");
            bar.button("Repetir", () -> seek(0f));
        }).growX();
        stack(new Element(){
            @Override public void draw(){
                if(!closing) scene.render(seconds);
            }
        }, panel).grow();
        update(() -> {
            if(scene.camera.inspecting || paused || !isShown()) return;
            seconds += Math.min(Core.graphics.getDeltaTime(), 0.1f);
            if(seconds >= 19f) seek(0f);
        });
    }

    private void extras(){
        BaseDialog picker = new BaseDialog("Inspecionar");
        Planet star = ExpeditionAtlas.at(level).solarSystem;
        for(Planet body : new Planet[]{star, Planets.qatia, Planets.gier}){
            String label = body == star ? "Estrela • " + star.localizedName : body.localizedName;
            picker.cont.button(label, () -> {
                picker.hide();
                scene.camera.set(body);
                scene.camera.inspecting = true;
            }).size(310f, 58f).pad(4f).row();
        }
        picker.addCloseButton();
        picker.show();
    }

    private void select(int index){
        level = index;
        destination = ExpeditionAtlas.at(level);
        scene.camera.set(destination);
        scene.camera.inspecting = true;
    }

    private void seek(float time){
        if(scene.camera.view.previewDestination != destination) scene.camera.set(destination);
        scene.camera.inspecting = false;
        seconds = time;
        paused = false;
    }

    private String phase(){
        Planet inspected = scene.camera.view.previewDestination;
        if(inspected != destination) return "[accent]" + inspected.localizedName + "[]\nArraste para girar";
        String name = "[accent]" + level + "  " + destination.localizedName + "[]";
        if(scene.camera.inspecting) return name + "\n" + AtlasPicker.kind(destination) + "  •  Arraste para girar";
        if(seconds < 4f) return name + "  •  Decolagem";
        if(seconds < 14f) return name + "  •  " + (int)((seconds - 4f) * 10f) + "%";
        return name + (seconds < 17f ? "  •  Aproximação" : "  •  Pouso concluído");
    }
}

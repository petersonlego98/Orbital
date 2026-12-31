package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.graphics.g3d.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.blocks.campaign.LaunchPad.LaunchPadBuild;

import static orbital.Vars.*;

/**
 * Resource-only send menu for the export matrix and the intersector terminal. It copies the
 * expedition menu: body preview, destination selection, resource amount and the send action.
 * The export matrix sends from body to body; the intersector terminal lists only the sectors
 * of the current body. The player never travels.
 */
public class ResourceTransferDialog extends BaseDialog{
    private final LaunchPadBuild pad;
    private final Sector origin;
    private final Table list = new Table();
    private final Table detail = new Table();
    private final ItemSeq chosenCargo = new ItemSeq();
    /** The export matrix sends resources from celestial body to celestial body. */
    private final boolean bodyToBody;
    private Planet chosenBody;
    private Sector chosenSector;
    private Preview preview;

    public ResourceTransferDialog(LaunchPadBuild pad){
        super(Core.bundle.get("launch.send"));
        this.pad = pad;
        this.origin = state.rules.sector;
        this.bodyToBody = pad.block == Blocks.exportMatrix;

        pad.cargo.each(chosenCargo::add);
        addCloseButton();
        rebuild();
        resized(this::rebuild);
        hidden(this::releasePreview);
    }

    private void releasePreview(){
        if(preview != null) preview.buffer.dispose();
        preview = null;
    }

    private void rebuild(){
        releasePreview();
        cont.clearChildren();
        cont.margin(6f);
        if(chosenSector != null){
            float width = Core.graphics.getWidth() / Scl.scl(1f);
            float height = Core.graphics.getHeight() / Scl.scl(1f);
            preview = new Preview(chosenBody, chosenSector);
            boolean stacked = width < 480f || Core.graphics.isPortrait();
            float size = Math.min(width * (stacked ? 0.7f : 0.36f), height * (stacked ? 0.38f : 0.55f));
            cont.add(preview).size(size, size * 0.625f);
            if(stacked) cont.row();
            Table resources = new Table();
            cont.add(resources).grow();
            new ResourceTransferResources(pad, chosenCargo).build(resources, chosenBody.localizedName + " - Setor " + chosenSector.id, () -> {
                chosenSector = null;
                rebuild();
            }, this::send, this::toggleAuto);
            return;
        }
        cont.marginTop(34f);
        boolean portrait = Core.graphics.isPortrait();
        float w = Core.graphics.getWidth() / Scl.scl(1f);
        float h = Core.graphics.getHeight() / Scl.scl(1f);

        //the intersector terminal only lists the sectors of the current celestial body
        if(!bodyToBody){
            chosenBody = origin.planet;
            cont.pane(detail).scrollX(false).width(w - 16f).height(h - 130f).top();
            rebuildDetail();
            return;
        }

        ScrollPane pane = new ScrollPane(list, Styles.smallPane);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);

        if(portrait){
            cont.pane(detail).scrollX(false).width(w - 16f).height((h - 150f) * 0.58f).row();
            cont.add(pane).width(w - 16f).height((h - 150f) * 0.42f).padTop(6f).row();
        }else{
            cont.add(pane).width(w * 0.44f).height(h - 130f);
            cont.pane(detail).scrollX(false).width(w * 0.54f).height(h - 130f).padLeft(8f).top();
            cont.row();
        }
        list.clearChildren();
        list.top().left();

        if(orbital.Vars.debugBuild){
            list.button("Mostrar sistemas (debug)", Icon.eye, Styles.togglet, () -> {
                PlanetDialog.debugShowSystems = !PlanetDialog.debugShowSystems;
                rebuild();
            }).width(300f).height(42f).padBottom(12f).checked(b -> PlanetDialog.debugShowSystems).row();
        }

        for(Planet star : content.planets()){
            if(star.solarSystem != star) continue;
            boolean any = false;
            for(Planet planet : content.planets()){
                if(planet.solarSystem == star && selectable(planet)) any = true;
            }
            if(!any) continue;

            Table box = new Table();
            box.background(Styles.black6);
            box.margin(10f);
            box.top().left();
            box.add("[accent]" + star.localizedName).left().padBottom(8f).row();
            for(Planet planet : content.planets()){
                if(planet.solarSystem != star || !selectable(planet)) continue;
                if(chosenBody == null) chosenBody = planet;
                box.button(planet.localizedName, Styles.togglet, () -> {
                    chosenBody = planet;
                    rebuild();
                }).width(320f).height(44f).padBottom(4f).checked(b -> chosenBody == planet).row();
            }
            list.add(box).left().padBottom(16f).row();
        }
        rebuildDetail();
    }

    private void rebuildDetail(){
        detail.clearChildren();
        detail.top().left();
        if(chosenBody == null) return;

        boolean portrait = Core.graphics.isPortrait();
        float pw = portrait ? Core.graphics.getWidth() / Scl.scl(1f) - 32f : Core.graphics.getWidth() / Scl.scl(1f) * 0.52f;
        preview = new Preview(chosenBody, chosenSector);
        detail.add(preview).size(pw, pw * 0.62f).row();
        detail.add("[accent]" + chosenBody.localizedName + (chosenSector == null ? "" : " • Setor " + chosenSector.id))
            .padTop(8f).left().row();
        if(chosenBody.description != null && chosenSector == null){
            detail.add(chosenBody.description).color(Color.lightGray).wrap().width(pw).left().padTop(4f).row();
        }

        Table sectors = new Table();
        sectors.left();
        int count = 0;
        for(Sector sector : chosenBody.sectors){
            if(!landable(sector)) continue;
            sectors.button("Setor " + sector.id, Styles.togglet, () -> {
                chosenSector = sector;
                rebuild();
            }).size(118f, 44f).pad(3f).checked(b -> chosenSector == sector);
            if(++count % Math.max(1, (int)(pw / 124f)) == 0) sectors.row();
        }
        if(count == 0) sectors.add("Nenhum setor de pouso.").color(Color.lightGray);
        detail.add(sectors).left().padTop(10f).row();
    }

    /** Sends the chosen cargo to the chosen sector without moving the player. */
    private void send(){
        Sector destination = chosenSector;
        if(destination == null) return;
        applyDestination(destination);
        ItemSeq loaded = pad.applyCargo(chosenCargo);
        if(pad.autoSend) pad.setAutoSend(true, chosenCargo);
        if(loaded.total <= 0 && chosenCargo.total > 0){
            ui.showInfo("@launch.cargo.failed");
            return;
        }
        if(loaded.total > 0){
            ui.showInfoToast(Core.bundle.format("launch.cargo.loaded", GlobalInventory.format(loaded)), 5f);
        }
        hide();
    }

    /** Turns the automatic send of the chosen resource and amount on or off. */
    private void toggleAuto(){
        if(pad.autoSend){
            pad.setAutoSend(false, null);
            return;
        }
        Sector destination = chosenSector;
        if(destination == null || chosenCargo.total <= 0){
            ui.showInfo("@launch.cargo.empty");
            return;
        }
        applyDestination(destination);
        pad.setAutoSend(true, chosenCargo);
        pad.applyCargo(chosenCargo);
    }

    private void applyDestination(@Nullable Sector destination){
        if(destination == null) return;
        var prev = origin.info.destination;
        origin.info.destination = destination;
        if(prev != null && prev != destination) prev.info.refreshImportRates(prev.planet);
        origin.saveInfo();
    }

    private boolean selectable(Planet planet){
        if(planet.removed || orbital.maps.generators.StarGenerator.is(planet)) return false;
        //body-to-body export: the destination must be another celestial body
        if(bodyToBody && origin != null && planet == origin.planet) return false;
        return PlanetDialog.debugShowSystems || LaunchPadProgression.visible(planet);
    }

    private boolean landable(Sector sector){
        if(sector == origin) return false;
        if(sector.hasBase()) return true;
        if(sector.planet instanceof ExpeditionWorld world) return sector.id < world.landingCount;
        if(sector.planet == Planets.lumen) return sector.id < 2;
        return sector.id == sector.planet.startSector;
    }

    /**
     * Remote-camera preview of one body, turning slowly, with the chosen sector marked on
     * its surface riding the rotation. Renders in act(), before the scene draws, into its
     * own buffer, restoring GL state afterwards; draw() only blits the finished texture.
     */
    static class Preview extends Element{
        final FrameBuffer buffer = new FrameBuffer(480, 300, true);
        final PlanetParams params = new PlanetParams();
        final Planet body;
        final Sector sector;
        float angle;
        int frame;

        Preview(Planet body, Sector sector){
            this.body = body;
            this.sector = sector;
            if(sector != null && body.hasGrid()) params.renderer = new ExpeditionSectorHighlight(sector);
            params.planet = body;
            params.previewDestination = body;
            params.drawUi = false;
            params.drawSkybox = true;
            params.alwaysDrawAtmosphere = true;
            params.uiAlpha = 0f;
            params.viewW = 480;
            params.viewH = 300;
            float span = body.radius + body.camRadius;
            params.zoom = Mathf.clamp(1f + (body.radius * 4.6f - span * 4f) / (span * 2f), -1.5f, 2f);
        }

        @Override
        public void act(float delta){
            super.act(delta);
            angle += delta * 12f;
            //30fps is plenty for a turning preview and keeps the menu responsive
            if((frame++ & 1) == 1) return;
            if(params.renderer != null){
                body.lookAt(sector, params.camPos);
            }else{
                params.camPos.set(Mathf.sinDeg(angle), 0.45f, Mathf.cosDeg(angle)).nor();
            }

            Draw.flush();
            buffer.begin(Color.black);
            var camera = renderer.planets.cam;
            float previousFov = camera.fov;
            float previousNear = camera.near;
            try{
                if(sector != null){
                    camera.fov = 32f;
                    camera.near = Math.min(previousNear, body.radius * 0.5f);
                }
                renderer.planets.render(params);
            }finally{
                camera.near = previousNear;
                camera.fov = previousFov;
                buffer.end();
            }
            Gl.disable(Gl.depthTest);
            Gl.disable(Gl.cullFace);
            Draw.flush();
        }

        @Override
        public void draw(){
            Draw.color(color);
            Draw.rect(Draw.wrap(buffer.getTexture()), x + width / 2f, y + height / 2f, width, -height);
            if(sector != null && !body.hasGrid()){
                ExpeditionSectorHighlight.drawMarker(x + width / 2f, y + height / 2f, height);
            }
            Draw.color();
        }
    }
}

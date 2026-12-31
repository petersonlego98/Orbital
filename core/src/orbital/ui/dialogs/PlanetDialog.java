package orbital.ui.dialogs;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.*;
import orbital.content.*;
import orbital.content.TechTree.*;
import orbital.core.*;
import orbital.ctype.*;
import orbital.game.EventType.*;
import orbital.game.Objectives.*;
import orbital.game.SectorInfo.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.graphics.g3d.PlanetGrid.*;
import orbital.graphics.g3d.*;
import orbital.input.*;
import orbital.io.*;
import orbital.maps.*;
import orbital.net.online.SquadSectorRegistry;
import orbital.type.*;
import orbital.type.Planet.*;
import orbital.ui.*;
import orbital.world.blocks.storage.*;
import orbital.world.blocks.storage.CoreBlock.*;

import static arc.Core.*;
import static orbital.Vars.*;
import static orbital.graphics.g3d.PlanetRenderer.*;
import static orbital.ui.dialogs.PlanetDialog.Mode.*;

public class PlanetDialog extends BaseDialog implements PlanetInterfaceRenderer{
    //if true, enables launching anywhere for testing
    public static boolean debugSelect = false, debugSectorAttackEdit, debugShowNumbers = false;
    /** Debug only: list every system in the expedition menu, locked or not. */
    public static boolean debugShowSystems = false;
    public static float sectorShowDuration = 60f * 2.4f;

    public final FrameBuffer buffer = new FrameBuffer(2, 2, true);
    public final LaunchLoadoutDialog loadouts = new LaunchLoadoutDialog();
    public final PlanetRenderer planets = renderer.planets;

    public PlanetParams state = new PlanetParams();
    public float zoom = 1f;
    public @Nullable Sector selected, hovered, launchSector;
    /** Must not be null in planet launch mode. */
    public @Nullable Seq<Planet> launchCandidates;
    public Mode mode = look;
    public boolean launching;
    /** In select mode, allow picking sectors on other planets (all transport pads). */
    public boolean selectOtherPlanets;
    public Cons<Sector> listener = s -> {};

    public Seq<Sector> newPresets = new Seq<>();
    public float presetShow = 0f;
    public boolean showed = false, sectorsShown;
    public String searchText = "";
    /** Sector the map keeps centred until the player drags or picks another sector. */
    private @Nullable Sector focusSector;

    public Table sectorTop = new Table(), notifs = new Table(), expandTable = new Table();
    public Label hoverLabel = new Label("");

    private SectorSelectDialog selectDialog = new SectorSelectDialog();
    private @Nullable SpaceBattleDialog spaceBattle;

    public PlanetDialog(){
        super("", Styles.fullDialog);

        state.renderer = this;
        state.drawUi = true;
        //the planet seen from outside keeps its atmosphere glow whatever the Graphics toggle says
        state.alwaysDrawAtmosphere = true;

        shouldPause = true;

        //universe time only runs inside a live sector, so planets would freeze in this dialog:
        //accumulate a visual clock here instead, sped up so the slow spin and orbit actually
        //drift while browsing (a full Quatia turn is ~2.4 minutes of looking at the map)
        update(() -> {
            float delta = Core.graphics.getDeltaTime();
            if(delta > 0 && delta < 1f){
                for(Planet planet : content.planets()) planet.visualTimeOffset += delta * 10f;
            }
        });

        state.planet = content.getByName(ContentType.planet, Core.settings.getString("lastplanet", "serpulo"));
        if(state.planet == null) state.planet = Planets.qatia;

        clampZoom();

        addListener(new InputListener(){
            @Override
            public boolean keyDown(InputEvent event, KeyCode key){
                if(event.targetActor == PlanetDialog.this && (key == KeyCode.escape || key == KeyCode.back || key == Binding.planetMap.value.key)){
                    if(showing() && newPresets.size > 1){
                        //clear all except first, which is the last sector.
                        newPresets.truncate(1);
                    }else if(selected != null){
                        selectSector(null);
                    }else{
                        Core.app.post(() -> hide());
                    }
                    return true;
                }
                return false;
            }
        });

        hoverLabel.setStyle(Styles.outlineLabel);
        hoverLabel.setAlignment(Align.center);

        rebuildButtons();

        onResize(this::rebuildButtons);

        registerInputListeners();

        shown(this::setup);
        hidden(MapGeometry::clear);
    }

    /** Camera input listeners: drag orbit, scroll zoom and pinch/tap gestures. */
    private void registerInputListeners(){
        dragged((cx, cy) -> {
            //no multitouch drag
            if(Core.input.getTouches() > 1) return;

            if(showing() && newPresets.peek() != state.planet.getLastSector()) return;

            newPresets.clear();
            //a manual spin cancels the automatic centring on the player's sector
            focusSector = null;

            //system view: orbit the star itself, and keep the view above the orbital plane
            if(state.systemView){
                Vec3 sysPos = state.camPos;
                sysPos.rotate(Vec3.Y, cx / 9f);

                float sysUp = sysPos.angle(Vec3.Y);
                float sysAmount = Mathf.clamp(sysUp + cy / 10f, 8f, 88f) - sysUp;
                sysPos.rotate(Tmp.v31.set(Vec3.Y).rotate(state.camDir, 90), sysAmount);
                return;
            }

            Vec3 pos = state.camPos;

            float upV = pos.angle(Vec3.Y);
            float xscale = 9f, yscale = 10f;
            float margin = 1;

            //scale X speed depending on polar coordinate
            float speed = 1f - Math.abs(upV - 90) / 90f;

            pos.rotate(state.camUp, cx / xscale * speed);

            //prevent user from scrolling all the way up and glitching it out
            float amount = cy / yscale;
            amount = Mathf.clamp(upV + amount, margin, 180f - margin) - upV;

            pos.rotate(Tmp.v31.set(state.camUp).rotate(state.camDir, 90), amount);
        });

        addListener(new InputListener(){
            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY){
                if(event.targetActor == PlanetDialog.this){
                    zoom = Mathf.clamp(zoom + amountY / 10f, state.planet.minZoom, state.planet.maxZoom);
                }
                return true;
            }
        });

        addCaptureListener(new ElementGestureListener(){
            float lastZoom = -1f;

            @Override
            public void zoom(InputEvent event, float initialDistance, float distance){
                if(lastZoom < 0){
                    lastZoom = zoom;
                }

                zoom = (Mathf.clamp(initialDistance / distance * lastZoom, state.planet.minZoom, state.planet.maxZoom));
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                lastZoom = zoom;
            }

        });
    }

    /** show with no limitations, just as a map. */
    @Override
    public Dialog show(){
        if(net.client()){
            ui.showInfo("@map.multiplayer");
            return this;
        }

        prepareShow();

        Dialog shownDialog = super.show();
        //first visit from the main menu: "tap here" coach towards Quatia's starting sector
        StarMapTutorial.onShow(this);
        return shownDialog;
    }

    /** Resets selection/zoom/camera state and announces newly unlocked presets before the map is shown. */
    private void prepareShow(){
        //pads already standing in this sector re-assert their unlocks (older saves, missed events)
        if(Vars.state.rules.sector != null) LaunchPadProgression.onSectorLoad();
        //view current planet by default
        if(Vars.state.rules.sector != null){
            state.planet = Vars.state.rules.sector.planet;
            settings.put("lastplanet", state.planet.name);
        }

        if(!selectable(state.planet)){
            state.planet = Planets.qatia;
        }

        rebuildButtons();
        mode = look;
        state.otherCamPos = null;
        selected = hovered = launchSector = null;
        launching = false;

        zoom = 1f;
        state.zoom = 1f;
        state.uiAlpha = 0f;
        launchSector = Vars.state.gameOver ? null : Vars.state.getSector();
        presetShow = 0f;
        showed = false;
        listener = s -> {};

        //when the map is opened from the menu and not from inside a sector, open on Quatia's
        //starting sector instead of the system view centred on the star
        if(Vars.state.rules.sector == null && Vars.state.isMenu()){
            state.planet = Planets.qatia;
            state.systemView = false;
        }else{
            state.systemView = false;
        }

        newPresets.clear();

        //announce new presets
        for(SectorPreset preset : content.sectors()){
            if(preset.unlocked() && preset.sector.preset == preset && !preset.alwaysUnlocked && !preset.sector.info.shown && preset.requireUnlock && !preset.sector.hasBase() && preset.planet == state.planet){
                newPresets.add(preset.sector);
                preset.sector.info.shown = true;
                preset.sector.saveInfo();
            }
        }

        if(newPresets.any()){
            newPresets.add(state.planet.getLastSector());
        }

        newPresets.reverse();
        updateSelected();

        //Open the map facing the sector the player is actually in, squad sectors included.
        Sector focus = Vars.state.rules.sector != null && Vars.state.rules.sector.planet == state.planet
            ? Vars.state.rules.sector
            : Vars.state.isMenu() && state.planet == Planets.qatia ? Planets.qatia.sectors.get(Planets.qatia.startSector)
            : state.planet.getLastSector();
        focusSector = state.systemView ? null : focus;
        if(!state.systemView && focus != null) lookAt(focus);
    }

    void rebuildButtons(){
        buttons.clearChildren();

        buttons.bottom();
        buttons.touchable = Touchable.childrenOnly;

        if(Core.graphics.isPortrait()){
            buttons.add(sectorTop).colspan(2).fillX().row();
            //Three 200f buttons are ~990px on a 720px phone. When System is hidden (already in
            //systemView), Back and Tech share one row; when System is shown, Back + System sit
            //on the top row and Tech is centred below them.
            Table bottomRow = new Table();
            bottomRow.touchable = Touchable.childrenOnly;
            boolean[] lastSystem = {state.systemView};
            Runnable buildPortraitRows = () -> {
                bottomRow.clearChildren();
                bottomRow.button("@back", Icon.left, this::hide).size(200f, 54f).pad(2).bottom();
                if(mode == look && !state.systemView){
                    bottomRow.button("@planets.system", Icon.planet, this::viewSystem).size(200f, 54f).pad(2).bottom();
                    bottomRow.row();
                    bottomRow.add(new Table(t -> addTech(t))).colspan(2).center();
                    bottomRow.row();
                    if(orbital.Vars.debugBuild) bottomRow.button("Exportar ícones", Icon.download, this::exportPlanetIcons).size(200f, 54f).pad(2).bottom();
                }else if(mode == look){
                    addTech(bottomRow);
                    bottomRow.row();
                    if(orbital.Vars.debugBuild) bottomRow.button("Exportar ícones", Icon.download, this::exportPlanetIcons).size(200f, 54f).pad(2).bottom();
                }
            };
            buildPortraitRows.run();
            bottomRow.update(() -> {
                if(lastSystem[0] != state.systemView){
                    lastSystem[0] = state.systemView;
                    buildPortraitRows.run();
                }
            });
            buttons.add(bottomRow).colspan(2).center().padBottom(6f);
        }else{
            addBack();
            addSystem();
            buttons.add().growX();
            buttons.add(sectorTop).minWidth(230f);
            buttons.add().growX();
            addTech();
        }
    }

    void addBack(){
        buttons.button("@back", Icon.left, this::hide).size(200f, 54f).pad(2).bottom();
    }

    void addSystem(){
        buttons.button("@planets.system", Icon.planet, this::viewSystem).size(200f, 54f).pad(2).bottom().visible(() -> mode == look && !state.systemView);
        if(orbital.Vars.debugBuild) buttons.button("Exportar ícones", Icon.download, this::exportPlanetIcons).size(200f, 54f).pad(2).bottom().visible(() -> mode == look);
    }

    /** Renders every atlas world alone at 512x512 and saves PNGs for the Play Games achievements. */
    void exportPlanetIcons(){
        arc.files.Fi dir = Core.settings.getDataDirectory().child("planet-icons");
        dir.mkdirs();
        FrameBuffer fb = new FrameBuffer(512, 512, true);
        PlanetParams params = new PlanetParams();
        params.drawUi = false;
        params.drawSkybox = true;
        params.alwaysDrawAtmosphere = true;
        params.uiAlpha = 0f;
        params.viewW = params.viewH = 512;
        int done = 0;
        for(int level = 1; level <= 100; level++){
            Planet body = orbital.content.ExpeditionAtlas.at(level);
            if(body == null) continue;
            params.planet = body;
            params.previewDestination = body;
            //frame every world at the same apparent size: distance ~4.6 radii, never inside the body
            float span = body.radius + body.camRadius;
            params.zoom = 1f + (body.radius * 4.6f - span * 4f) / (span * 2f);
            //look from the star's side so the lit face is toward the camera, not the night side
            Vec3 toStar = Tmp.v31.set(body.solarSystem.position).sub(body.position);
            if(toStar.len() < 0.001f) toStar.set(0.25f, 0.45f, 1f);
            params.camPos.set(toStar).nor().add(0f, 0.35f, 0f).nor();
            fb.begin(Color.black);
            planets.render(params);
            Pixmap pixmap = new Pixmap(512, 512);
            java.nio.ByteBuffer pixels = pixmap.getPixels();
            Gl.readPixels(0, 0, 512, 512, Gl.rgba, Gl.unsignedByte, pixels);
            fb.end();
            //GL rows come bottom-up; flip them so the PNG matches the screen
            byte[] row = new byte[512 * 4];
            for(int y = 0; y < 256; y++){
                int top = y * 512 * 4, bottom = (511 - y) * 512 * 4;
                pixels.position(top); pixels.get(row);
                byte[] other = new byte[512 * 4];
                pixels.position(bottom); pixels.get(other);
                pixels.position(top); pixels.put(other);
                pixels.position(bottom); pixels.put(row);
            }
            pixels.position(0);
            String slug = java.text.Normalizer.normalize(body.localizedName, java.text.Normalizer.Form.NFD)
                .replaceAll("[^\\p{ASCII}]", "").toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
            PixmapIO.writePng(dir.child(String.format("%03d-%s.png", level, slug)), pixmap);
            pixmap.dispose();
            done++;
        }
        fb.dispose();
        ui.showInfoFade("Ícones exportados: " + done + " em " + dir.absolutePath());
        Log.info("[planet-icons] exported @ icons to @", done, dir.absolutePath());
    }

    void addTech(){
        addTech(buttons);
    }

    void addTech(Table table){
        //"Árvore Tecnológica" wraps to two lines on a landscape phone; 54f clipped the
        //second line. Only the landscape row needs the extra height.
        table.button("@techtree", Icon.tree, () -> ui.research.show())
            .size(200f, Core.graphics.isPortrait() ? 54f : 66f).visible(() -> mode == look).pad(2).bottom();
    }

    public void showOverview(){
        //TODO implement later if necessary
        /*
        sectors.captured = Captured Sectors
        sectors.explored = Explored Sectors
        sectors.production.total = Total Production
        sectors.resources.total = Total Resources
         */
        var dialog = new BaseDialog("@overview");
        dialog.addCloseButton();

        dialog.add("@sectors.captured");
    }

    //TODO not fully implemented, cutscene needed
    public void showPlanetLaunch(Sector sector, Seq<Planet> launchCandidates, Cons<Sector> listener){
        selected = null;
        hovered = null;
        launching = false;
        this.listener = listener;
        this.launchCandidates = (launchCandidates == null ? sector.planet.launchCandidates : launchCandidates).select(LaunchPadProgression::visible);
        launchSector = sector;

        //automatically select next planets;
        if(this.launchCandidates.size == 1){
            state.planet = this.launchCandidates.first();
            state.otherCamPos = sector.planet.position;
            state.otherCamAlpha = 0f;

            //unlock and highlight sector
            var destSec = state.planet.sectors.get(state.planet.startSector);
            var preset = destSec.preset;
            if(preset != null){
                preset.unlock();
            }
            selected = destSec;
        }

        //TODO pan over to correct planet

        //update view to sector
        zoom = 1f;
        state.zoom = 1f;
        state.uiAlpha = 0f;

        mode = planetLaunch;

        updateSelected();
        rebuildExpand();

        if(sectorTop != null){
            sectorTop.color.a = 0f;
        }

        super.show();
    }

    public void showSelect(Sector sector, Cons<Sector> listener){
        showSelect(sector, listener, false);
    }

    public void showSelect(Sector sector, Cons<Sector> listener, boolean otherPlanets){
        if(!LaunchPadProgression.visible(sector.planet)) return;
        selected = null;
        hovered = null;
        launching = false;
        selectOtherPlanets = otherPlanets;
        this.listener = listener;

        //update view to sector; keep following it while the planet spins (dragging cancels)
        lookAt(sector);
        focusSector = sector;
        zoom = 1f;
        state.zoom = 1f;
        state.uiAlpha = 0f;
        state.otherCamPos = null;
        launchSector = sector;

        mode = select;

        super.show();
    }

    public void lookAt(Sector sector){
        if(sector.tile == Ptile.empty) return;

        //TODO should this even set `state.planet`? the other lookAt() doesn't, so...
        state.planet = sector.planet;
        state.systemView = false;
        sector.planet.lookAt(sector, state.camPos);

        clampZoom();
    }

    public void lookAt(Sector sector, float alpha){
        float len = state.camPos.len();
        state.camPos.slerp(sector.planet.lookAt(sector, Tmp.v33).setLength(len), alpha);
    }

    void clampZoom(){
        zoom = Mathf.clamp(zoom, state.planet.minZoom, state.planet.maxZoom);
    }

    /** @return the squad's own sector when the map is opened from squad play. */
    @Nullable Sector lockedToSector(){
        return Vars.state.rules.sector != null && Vars.state.rules.sector.squadSeed >= 0 ? Vars.state.rules.sector : null;
    }

    boolean canSelect(Sector sector){
        if(!LunarContent.open(sector)) return false;
        if(SquadSectorRegistry.travelBlocked(lockedToSector(), sector)) return false;
        //Quatia: only the sectors handed out to squads (one per group of 4 players) stay open
        if(!SquadSectorRegistry.quatiaOpen(sector)) return false;
        if(mode == select){
            if(launchSector == null) return false;
            if(!selectOtherPlanets && sector.planet != launchSector.planet) return false;
            if(ExpeditionClock.isExpedition(sector)) return false;
            //any open sector can receive cargo, even one that still has no base
            return sector.hasBase() || !isLocked(sector);
        }

        //sectors with addStartingItems = true can't be landed on, as they override the core and items of the interplanetary accelerator
        //at the moment, this is only true of Ground Zero in vanilla
        //TODO: maybe relax these restrictions and add better support for these sorts of "tutorial" starting sectors later
        if(mode == planetLaunch && (sector.hasBase() || (sector.preset != null && sector.preset.addStartingItems))) return false;

        if(sector.planet.generator == null) return false;

        if(sector.isShielded()) return false;

        if(sector.hasBase() || sector.id == sector.planet.startSector) return true;

        //preset sectors can only be selected once unlocked
        if(sector.preset != null && sector.preset.requireUnlock){
            TechNode node = sector.preset.techNode;
            return sector.preset.unlocked() || node == null || node.parent == null || (node.parent.content.unlocked() && (!(node.parent.content instanceof SectorPreset preset) || preset.sector.hasBase()));
        }

        return mode == planetLaunch ? sector.planet.generator.allowAcceleratorLanding(sector) : sector.planet.generator.allowLanding(sector);
    }

    @Nullable Sector findLauncher(Sector to){
        if(mode == planetLaunch || to.planet.generator == null) return launchSector;

        Sector actualLaunchSector = (launchSector != null && launchSector.planet == to.planet ? launchSector : null);

        Sector candidate = to.planet.generator.findLaunchCandidate(to, actualLaunchSector);
        return candidate == null && actualLaunchSector != null && (mode == planetLaunch || !actualLaunchSector.isAttacked()) ? actualLaunchSector : candidate;
    }

    boolean showing(){
        return newPresets.any();
    }

    @Override
    public void renderSectors(Planet planet){

        if(state.uiAlpha > 0.01f){
            for(Sector sec : planet.sectors){
                if(sec == selected) continue;
                if(planet == Planets.qatia && !SquadSectorRegistry.quatiaOpen(sec)) continue;

                if(canSelect(sec) || sec.unlocked() || debugSelect){

                    Color color =
                    sec.hasBase() ? Tmp.c2.set(Team.sharded.color).lerp(Team.crux.color, sec.hasEnemyBase() ? 0.5f : 0f) :
                    sec.preset != null && sec.preset.requireUnlock ?
                        sec.preset.unlocked() ? Tmp.c2.set(Team.derelict.color).lerp(Color.white, Mathf.absin(Time.time, 10f, 1f)) :
                        Color.gray :
                    sec.hasEnemyBase() ? Team.crux.color :
                    null;

                    if(color == null && mode == select && canSelect(sec)){
                        color = Tmp.c2.set(Pal.accent);
                    }

                    if(color != null){
                        var destColor = Tmp.c1.set(color).mul(0.8f).a(state.uiAlpha);
                        if(!sec.isCaptured() && sec.preset != null && sec.preset.showHidden){
                            planets.drawSpecialSelection(sec, destColor, 0.026f, -0.001f);
                        }else{
                            planets.drawSelection(sec, destColor, 0.026f, -0.001f);
                        }
                    }
                }else{
                    planets.fill(sec, Tmp.c1.set(shadowColor).mul(1, 1, 1, state.uiAlpha), -0.001f);
                }
            }
        }

        Sector current = Vars.state.getSector() != null && Vars.state.getSector().isBeingPlayed() && Vars.state.getSector().planet == state.planet ? Vars.state.getSector() : null;

        if(current != null){
            planets.fill(current, hoverColor.write(Tmp.c1).mulA(state.uiAlpha), -0.001f);
        }

        //draw hover border
        if(hovered != null){
            planets.fill(hovered, hoverColor.write(Tmp.c1).mulA(state.uiAlpha), -0.003f);
            planets.drawBorders(hovered, borderColor, state.uiAlpha);
        }

        //draw selected borders
        if(selected != null){
            planets.drawSelection(selected, state.uiAlpha);
            planets.drawBorders(selected, borderColor, state.uiAlpha);
        }

        planets.batch.flush(Gl.triangles);
    }

    @Override
    public void renderOverProjections(Planet planet){
        Sector hoverOrSelect = hovered != null ? hovered : selected;
        Sector launchFrom = hoverOrSelect != null && !hoverOrSelect.hasBase() ? findLauncher(hoverOrSelect) : null;

        if(hoverOrSelect != null && !hoverOrSelect.hasBase() && launchFrom != null && hoverOrSelect != launchFrom && canSelect(hoverOrSelect)){
            planets.drawArcLine(planet, launchFrom.tile.v, hoverOrSelect.tile.v);
        }

        if(mode == planetLaunch && launchSector != null && selected != null && hovered == null){
            planets.drawArcLine(planet, launchSector.tile.v, selected.tile.v);
        }

        if(state.uiAlpha > 0.001f){
            for(Sector sec : planet.sectors){

                //draw shield arc
                if(sec.shieldTarget != null && !sec.isCaptured() && !sec.shieldTarget.isCaptured() && (planet.generator.allowLanding(sec) || planet.generator.allowLanding(sec.shieldTarget))){
                    planets.drawArcLine(planet, sec.tile.v, sec.shieldTarget.tile.v, Team.crux.color.write(Tmp.c2).a(state.uiAlpha), Tmp.c3.set(Tmp.c2).mulA(0.5f), 0.3f, 110f, 25, 0.006f);
                }

                if(sec.hasBase()){
                    //draw vulnerable sector attack arc
                    if(planet.campaignRules.sectorInvasion){
                        for(Sector enemy : sec.near()){
                            if(enemy.hasEnemyBase() && (enemy.preset == null || !enemy.preset.requireUnlock)){
                                planets.drawArcLine(planet, enemy.tile.v, sec.tile.v, Team.crux.color.write(Tmp.c2).a(state.uiAlpha), Color.clear, 0.24f, 110f, 25, 0.005f);
                            }
                        }
                    }

                    if(selected != null && selected != sec && selected.hasBase()){
                        //imports
                        if(sec.info.destination == selected && sec.info.anyExports()){
                            planets.drawArc(planet, sec.tile.v, selected.tile.v, Color.gray.write(Tmp.c2).a(state.uiAlpha), Pal.accent.write(Tmp.c3).a(state.uiAlpha), 0.4f, 90f, 25);
                        }
                        //exports
                        if(selected.info.destination == sec && selected.info.anyExports()){
                            planets.drawArc(planet, selected.tile.v, sec.tile.v, Pal.place.write(Tmp.c2).a(state.uiAlpha), Pal.accent.write(Tmp.c3).a(state.uiAlpha), 0.4f, 90f, 25);
                        }
                    }
                }
            }
        }
    }

    @Override
    public void renderProjections(Planet planet){
        float iw = 64f/4f;
        //Quatia shows no sector names or drawings: the number is the only label on the globe
        boolean numbered = planet == Planets.qatia;

        for(Sector sec : planet.sectors){
            if(numbered){
                //Quatia hides everything but the player's own sector
                if(SquadSectorRegistry.quatiaOpen(sec)){
                    planets.drawPlane(sec, () -> drawSectorNumber(sec));
                }
                continue;
            }

            if(sec != hovered){
                var preficon = sec.icon();
                var icon =
                    sec.isAttacked() ? Fonts.getLargeIcon("warning") :
                    !sec.hasBase() && sec.preset != null && ((sec.preset.requireUnlock && sec.preset.unlocked()) || (sec.preset.showHidden && mode == planetLaunch)) && preficon == null ?
                    (sec.preset != null && ((sec.preset.requireUnlock && sec.preset.unlocked()) || sec.preset.showHidden) ? sec.preset.uiIcon : Fonts.getLargeIcon("terrain")) :
                    sec.preset != null && sec.preset.requireUnlock && sec.preset.locked() && sec.preset.techNode != null && (sec.preset.techNode.parent == null || !sec.preset.techNode.parent.content.locked()) ? Fonts.getLargeIcon("lock") :
                    preficon;
                var color = sec.isAttacked() ? Team.sharded.color : Color.white;

                if(icon != null){
                    planets.drawPlane(sec, () -> {
                        //use white for content icons
                        Draw.color(preficon == icon && sec.info.contentIcon != null ? Color.white : color, state.uiAlpha);
                        Draw.rect(icon, 0, 0, iw, iw * icon.height / icon.width);
                    });
                }
            }

            if(debugShowNumbers && (sec.hasEnemyBase() || sec.preset != null)){
                planets.drawPlane(sec, () -> drawSectorNumber(sec));
            }
        }

        Draw.reset();

        if(hovered != null && state.uiAlpha > 0.01f && !numbered){
            planets.drawPlane(hovered, () -> {
                Draw.color(hovered.isAttacked() ? Pal.remove : Color.white, Pal.accent, Mathf.absin(5f, 1f));
                Draw.alpha(state.uiAlpha);

                var icon =
                    hovered.locked() && !canSelect(hovered) && hovered.planet.generator != null ? hovered.planet.generator.getLockedIcon(hovered) :
                    hovered.isAttacked() ? Fonts.getLargeIcon("warning") :
                    hovered.icon();

                if(icon != null){
                    Draw.rect(icon, 0, 0, iw, iw * icon.height / icon.width);
                }

                Draw.reset();
            });
        }

        Draw.reset();
    }

    /** Draws a sector's number, the only label Quatia's map uses. */
    private void drawSectorNumber(Sector sec){
        Fonts.outline.getData().setScale(0.5f);
        Fonts.outline.setColor(sec.hasEnemyBase() ? Color.scarlet : Color.white);

        Fonts.outline.draw(sec.id + "", 0f, 0f, Align.center);
        Fonts.outline.setColor(Color.white);
        Fonts.outline.getData().setScale(1f);
    }

    boolean selectable(Planet planet){
        if(planet.removed || (!debugShowSystems && !LaunchPadProgression.visible(planet))) return false;
        if(mode == select){
            if(!selectOtherPlanets) return planet == state.planet;
            //destinations: any discovered world, with or without a captured sector
            return debugSelect || (planet.unlocked() && planet != Planets.gier);
        }
        if(mode == planetLaunch) return launchSector != null && (launchCandidates.contains(planet) || (planet == launchSector.planet && planet.allowSelfSectorLaunch));
        //a star only appears for selection once its system is unlocked (see StarGenerator.open);
        //before that it is scenery, not a destination
        if(orbital.maps.generators.StarGenerator.is(planet)){
            return planet.visible && (orbital.maps.generators.StarGenerator.open(planet) || planet.sectors.contains(Sector::hasBase));
        }
        if(planet instanceof ExpeditionWorld || planet == Planets.lumen || planet == Planets.krios0 || planet == Planets.gier || planet == Planets.gargantua) return planet.visible;
        if(mode == look && planet.mapView) return planet.visible;
        return (planet.alwaysUnlocked && planet.isLandable()) || planet.sectors.contains(Sector::hasBase) || debugSelect;
    }

    void setup(){
        searchText = "";
        zoom = state.zoom = 1f;
        state.uiAlpha = 1f;
        ui.minimapfrag.hide();

        clearChildren();

        margin(0f);

        stack(
        buildMainView(),
        buildInfoText(),
        buttons,

        buildPlanetSelectionTable(),

        new Table(c -> expandTable = c)).grow();
        rebuildExpand();
    }

    /** Planet/system selection table of the star map: scrollable planet buttons grouped by solar system. */
    private Element buildPlanetSelectionTable(){
        return new Table(t -> {
            t.top().left();
            t.touchable = Touchable.childrenOnly;
            ScrollPane pane = new ScrollPane(null, Styles.noBarPane);
            //cap the list above the bottom buttons: uncapped, every body ran over the back button.
            //Portrait stacks up to three button rows plus the sector panel, landscape one row;
            //recompute on resize so rotating the device keeps the list clear of the buttons.
            arc.scene.ui.layout.Cell<ScrollPane> paneCell = t.add(pane).pad(4f).top().left();
            Runnable capList = () -> paneCell.maxHeight(Math.max(Scl.scl(120f),
                Core.scene.getHeight() - Scl.scl(Core.graphics.isPortrait() ? 300f : 110f)));
            capList.run();
            pane.update(capList);
            paneCell.row();
            Table starsTable = new Table();
            starsTable.top().left();
            pane.setWidget(starsTable);
            pane.setScrollingDisabled(true, false);

            int starCount = 0;
            for(Planet star : content.planets()){
                if(star.solarSystem != star || !content.planets().contains(p -> p.solarSystem == star && selectable(p))) continue;

                starCount++;
                if(starCount > 1) starsTable.add(star.localizedName).padLeft(10f).padBottom(10f).padTop(10f).left().width(190f).row();
                Table planetTable = new Table();
                planetTable.margin(4f); //less padding
                starsTable.add(planetTable).left().row();
                for(Planet planet : content.planets()){
                    if(planet.solarSystem == star && selectable(planet)){
                        planetTable.button(planet.localizedName, Icon.icons.get(planet.icon + "Small", Icon.icons.get(planet.icon, Icon.commandRallySmall)), Styles.togglet, () -> {
                            viewPlanet(planet, false);
                        }).width(200f).height(46f).padBottom(3f).checked(b -> !state.systemView && state.planet == planet)
                            .with(b -> b.getCells().first().get().setColor(planet.iconColor)).name(StarMapTutorial.planetButtonName(planet)).row();
                    }
                }
                if(mode == look && star == Planets.qatia.solarSystem){
                    planetTable.button("@portal.name", Icon.effectSmall, Styles.cleart, this::askPortal).width(200f).height(46f).padBottom(3f)
                        .with(b -> b.getCells().first().get().setColor(StarPortal.light)).row();
                }
            }

            //first-open hint lives in this panel's flow: a floating label on top of the map gets
            //covered by this panel (and runs off portrait screens), as seen in the USB test
            starsTable.collapser(hint -> {
                hint.background(Styles.black6);
                hint.add("@planet.firstHint").style(Styles.outlineLabel).color(Pal.accent)
                    .width(190f).wrap().pad(8f).row();
                hint.button("@hint.skip", () -> Core.settings.put("orbital.starmap-hint-done", true))
                    .left().pad(8f).size(112f, 44f).row();
            }, false, this::firstMapHint).left().row();
        }).visible(() -> mode != select || selectOtherPlanets);
    }

    /** @return whether the one-time first-open hint of the star map should still show */
    boolean firstMapHint(){
        return mode == look && !Core.settings.getBool("orbital.starmap-hint-done", false)
            //the click tutorial points at the same panel: two hints with two "skip" buttons confuse
            && !orbital.ui.ClickTutorial.active();
    }

    /** Mode hint label at the top of the star map (select/launch prompts, plus the first-open hint). */
    private Table buildInfoText(){
        return new Table(t -> {
            t.touchable = Touchable.childrenOnly;
            t.top();
            t.label(() ->
                mode == select ? "@sectors.select" :
                mode == planetLaunch ? "@sectors.launchselect" :
                ""
            ).style(Styles.outlineLabel).color(Pal.accent);
        });
    }

    /** Background element of the star map: tap sector picking, debug attack editing, scroll focus and planet rendering. */
    private Element buildMainView(){
        return new Element(){
            {
                //add listener to the background rect, so it doesn't get unnecessary touch input
                addListener(new ElementGestureListener(){
                    @Override
                    public void tap(InputEvent event, float x, float y, int count, KeyCode button){
                        if(showing() || (button != KeyCode.mouseLeft && !(Core.app.isMobile() && button == null))) return;

                        float screenX = event.stageX, screenY = event.stageY;
                        if(mode == look && StarPortal.hit(state, planets.cam.getPickRay(screenX, screenY))){
                            askPortal();
                            return;
                        }
                        if(state.systemView){
                            Planet planet = getHoverPlanet(screenX, screenY);
                            if(planet != null) viewPlanet(planet, false);
                            return;
                        }

                        if(!state.planet.hasGrid()) return;
                        Sector picked = state.planet.getSector(planets.cam.getPickRay(screenX, screenY), outlineRad * state.planet.radius);
                        if(picked == null || (!canSelect(picked) && !debugSelect)) return;
                        if(selected == picked && count == 2 && canPlaySector(picked)){
                            playSelected();
                            return;
                        }

                        if(picked != selected){
                            focusSector = null;
                        }
                        selectSector(picked);
                    }

                    @Override
                    public void touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                        super.touchDown(event, x, y, pointer, button);

                        var hovered = PlanetDialog.this.hovered;

                        if(debugSectorAttackEdit && hovered != null){
                            if(button == KeyCode.mouseRight){
                                if(input.shift()){
                                    hovered.generateEnemyBase = !hovered.generateEnemyBase;
                                }else{
                                    selectDialog.show(state.planet, result -> {
                                        for(var other : state.planet.sectors){
                                            if(other.preset == result){
                                                other.preset = null;
                                            }
                                        }
                                        hovered.preset = result;
                                    });
                                }
                            }
                        }
                    }
                });
            }

            @Override
            public void act(float delta){
                if(scene.getDialog() == PlanetDialog.this && (scene.getHoverElement() == null || !scene.getHoverElement().isDescendantOf(e -> e instanceof ScrollPane))){
                    scene.setScrollFocus(PlanetDialog.this);

                    if(debugSectorAttackEdit){
                        int timeShift = input.keyDown(KeyCode.rightBracket) ? 1 : input.keyDown(KeyCode.leftBracket) ? -1 : 0;
                        if(timeShift != 0){
                            universe.setSeconds(universe.secondsf() + timeShift * Time.delta * 2.5f);
                        }

                        if(input.keyTap(KeyCode.r)){
                            state.planet.reloadMeshAsync();
                        }
                    }

                    if(debugSectorAttackEdit && input.ctrl() && input.keyTap(KeyCode.s)){
                        try{
                            PlanetData data = new PlanetData();
                            IntSeq attack = new IntSeq();
                            for(var sector : state.planet.sectors){
                                if((sector.preset == null || !sector.preset.requireUnlock) && sector.generateEnemyBase){
                                    attack.add(sector.id);
                                }

                                if(sector.preset != null && sector.preset.requireUnlock){
                                    data.presets.put(sector.preset.name, sector.id);
                                }
                            }
                            Log.info("Saving sectors for @: @ presets, @ procedural attack sectors", state.planet.name, data.presets.size, attack.size);
                            data.attackSectors = attack.toArray();
                            files.local("planets/" + state.planet.name + ".json").writeString(JsonIO.write(data));

                            ui.showInfoFade("@editor.saved");
                        }catch(Exception e){
                            Log.err(e);
                        }
                    }
                }

                super.act(delta);
            }

            @Override
            public void draw(){
                planets.render(state);
                drawPortalName();
            }
        };
    }

    /** The portal has no sector or grid, so its name is the only hint that it can be tapped. */
    private void drawPortalName(){
        if(mode != look || !StarPortal.visible(state)) return;
        Vec3 pos = StarPortal.position(state, Tmp.v31);
        if(Tmp.v32.set(pos).sub(planets.cam.position).dot(planets.cam.direction) <= 0f) return;
        //under the ring, so it does not cover the swirl
        planets.cam.project(pos.sub(Tmp.v32.set(planets.cam.up).scl(StarPortal.size(state) * 0.56f)));
        Fonts.outline.setColor(StarPortal.light);
        Fonts.outline.draw(bundle.get("portal.name"), pos.x, pos.y, Align.center);
        Fonts.outline.setColor(Color.white);
        Draw.reset();
    }

    private void askPortal(){
        new PortalModeDialog(this::enterPortal).show(Core.scene);
    }

    /** Leaves the map for the 3D battlefield and reopens it when the player comes back. */
    void enterPortal(){
        hide(null);
        battle().enter(this::show);
    }

    /** The 3D battlefield, shared by the portal of the map and the comet event of the sectors. */
    public SpaceBattleDialog battle(){
        if(spaceBattle == null) spaceBattle = new SpaceBattleDialog();
        return spaceBattle;
    }

    void rebuildExpand(){
        Table c = expandTable;
        c.clear();
        c.touchable = Touchable.childrenOnly;
        c.visible(() -> !(graphics.isPortrait() && mobile) && mode != planetLaunch);
        if(state.planet.sectors.contains(Sector::hasBase)){
            int attacked = state.planet.sectors.count(Sector::isAttacked);

            //sector notifications & search
            c.top().right();
            c.defaults().width(290f);

            c.button(bundle.get("sectorlist") +
            (attacked == 0 ? "" : "\n[red]⚠[lightgray] " + bundle.format("sectorlist.attacked", "[red]" + attacked + "[]")),
            Icon.downOpen, Styles.squareTogglet, () -> sectorsShown = !sectorsShown)
            .height(60f).checked(b -> {
                Image image = (Image)b.getCells().first().get();
                image.setDrawable(sectorsShown ? Icon.upOpen : Icon.downOpen);
                return sectorsShown;
            }).with(t -> t.left().margin(7f)).with(t -> t.getLabelCell().grow().left()).row();

            c.collapser(t -> {
                t.background(Styles.black8);

                notifs = t;
                rebuildList();
            }, false, () -> sectorsShown).padBottom(64f).row();
        }
    }

    void rebuildList(){
        if(notifs == null) return;

        notifs.clear();

        var all = state.planet.sectors.select(s -> s.hasBase() && SquadSectorRegistry.quatiaOpen(s));
        all.sort(Structs.comps(Structs.comparingBool(s -> !s.isAttacked()), Structs.comparingInt(s -> s.save == null ? 0 : -(int)s.save.meta.timePlayed)));

        notifs.pane(p -> {
            Runnable[] readd = {null};

            p.table(s -> {
                s.image(Icon.zoom).padRight(4);
                s.field(searchText, t -> {
                    searchText = t;
                    readd[0].run();
                }).growX().height(50f);
            }).growX().row();

            Table con = p.table().growX().get();
            con.touchable = Touchable.enabled;

            readd[0] = () -> {
                con.clearChildren();
                for(Sector sec : all){
                    if(sec.hasBase() && (searchText.isEmpty() || sec.name().toLowerCase().contains(searchText.toLowerCase()))){
                        addSectorListEntry(con, sec);
                        //for resources: .tooltip(sec.info.resources.toString("", u -> u.emoji()))
                    }
                }

                if(con.getChildren().isEmpty()){
                    con.add("@none.found").pad(10f);
                }
            };

            readd[0].run();
        }).grow().scrollX(false);
    }

    /** One sector row of the notifications/search list: name header, survived info and click-to-focus. */
    private void addSectorListEntry(Table con, Sector sec){
                        con.button(t -> {
                            t.marginRight(10f);
                            t.left();
                            t.defaults().growX();

                            t.table(head -> {
                                head.left().defaults();

                                if(sec.isAttacked()){
                                    head.image(Icon.warningSmall).update(i -> {
                                        i.color.set(Pal.accent).lerp(Pal.remove, Mathf.absin(Time.globalTime, 9f, 1f));
                                    }).padRight(4f);
                                }else if(sec.preset != null && sec.preset.requireUnlock && sec.planet != Planets.qatia){
                                    head.image(sec.preset.uiIcon).size(iconSmall).padRight(4f);
                                }

                                String ic = sec.planet == Planets.qatia ? "#" + sec.id :
                                    (sec.iconChar() == null ? "" : sec.iconChar() + " ") + sec.name();

                                head.add(ic).growX().wrap(true);
                            }).growX().row();

                            if(sec.isAttacked()){
                                addSurvivedInfo(sec, t, true);
                            }
                        }, Styles.underlineb, () -> {
                            lookAt(sec);
                            selected = sec;
                            focusSector = sec;
                            updateSelected();
                        }).margin(8f).marginLeft(13f).marginBottom(6f).marginTop(6f).padBottom(3f).padTop(3f).growX().checked(b -> selected == sec).row();
    }

    public Planet getHoverPlanet(float mouseX, float mouseY){
        Planet hoverPlanet = null;
        float nearest = Float.POSITIVE_INFINITY;

        Ray r = planets.cam.getPickRay(mouseX, mouseY);
        for(Planet planet : content.planets()){
            if(planet.solarSystem != state.planet.solarSystem || !selectable(planet)) continue;

            // get planet we're hovering over
            Vec3 intersect = planet.intersect(r, outlineRad * planet.radius);

            if(intersect != null && intersect.dst(r.origin) < nearest){
                nearest = intersect.dst(r.origin);
                hoverPlanet = planet;
            }
        }

        return hoverPlanet;
    }

    public void viewPlanet(Planet planet, boolean pan){
        if(!LaunchPadProgression.visible(planet)) return;
        if(state.planet != planet || state.systemView){
            focusSector = null;
            if(pan){
                state.otherCamPos = state.planet.position;
                state.otherCamAlpha = 0;
            }
            newPresets.clear();
            state.planet = planet;
            state.systemView = false;

            clampZoom();

            selected = null;

            //Quatia's map only shows the player's sector: pick it up on entry and keep it centred
            if(planet == Planets.qatia){
                Sector focus = Vars.state.rules.sector != null && Vars.state.rules.sector.planet == planet
                    ? Vars.state.rules.sector
                    : planet.sectors.find(SquadSectorRegistry::quatiaOpen);
                if(focus != null){
                    focusSector = focus;
                    selected = focus;
                    lookAt(focus);
                }
            }

            updateSelected();
            rebuildExpand();
            if(!planet.mapView){
                settings.put("lastplanet", planet.name);
            }
        }
    }

    /** Frames the whole solar system from above, centered on its star. */
    public void viewSystem(){
        selected = null;
        hovered = null;
        newPresets.clear();

        state.systemView = true;
        state.planet = state.planet.solarSystem;
        state.otherCamPos = null;
        state.otherCamAlpha = 0f;
        state.camPos.set(0.18f, 1f, 0.24f).nor();
        //frame the system by its farthest known body: the first system sits centred and
        //close, wider systems pull the camera back as more of them unlock
        float farthest = 0f;
        for(Planet body : content.planets()){
            if(body.solarSystem == state.planet && body != state.planet && (debugShowSystems || LaunchPadProgression.visible(body))){
                farthest = Math.max(farthest, body.orbitRadius);
            }
        }
        state.systemDistance = Mathf.clamp(14f + farthest * 1.6f, 18f, 60f);
        zoom = state.zoom = 1f;

        updateSelected();
        rebuildExpand();
    }

    @Override
    public void draw(){
        boolean doBuffer = color.a < 0.99f;

        if(doBuffer){
            buffer.resize(Core.graphics.getWidth(), Core.graphics.getHeight());
            buffer.begin(Color.clear);
        }

        super.draw();

        if(doBuffer){
            buffer.end();

            Draw.color(color);
            Draw.rect(Draw.wrap(buffer.getTexture()), width/2f, height/2f, width, -height);
            Draw.color();
        }
    }

    @Override
    public void act(float delta){
        super.act(delta);

        updateCameraTransition();

        updateHoverLabel();

        updateFocus();

        updatePresetShowcase();

        updateHoverSelection();

        state.zoom = Mathf.lerpDelta(state.zoom, zoom, 0.4f);
        state.uiAlpha = Mathf.lerpDelta(state.uiAlpha, Mathf.num(state.zoom < 1.9f), 0.1f);
    }

    /** Positions and fills the hovered-sector label, or removes it when nothing is hovered. */
    private void updateHoverLabel(){
        if(hovered != null && state.planet.hasGrid() && state.planet != Planets.qatia){
            addChild(hoverLabel);
            hoverLabel.toFront();
            hoverLabel.touchable = Touchable.disabled;
            hoverLabel.color.a = state.uiAlpha;

            Vec3 pos = hovered.planet.project(hovered, planets.cam, Tmp.v31);
            hoverLabel.setPosition(pos.x - Core.scene.marginLeft, pos.y - Core.scene.marginBottom, Align.center);

            hoverLabel.getText().setLength(0);
            if(hovered != null){
                StringBuilder tx = hoverLabel.getText();
                if(!canSelect(hovered)){
                    if(!(hovered.preset == null && !hovered.planet.allowLaunchToNumbered)){
                        if(mode == planetLaunch){
                            tx.append("[gray]").append(Iconc.cancel);
                        }else if(hovered.planet.generator != null && mode != select){
                            hovered.planet.generator.getLockedText(hovered, tx);
                        }
                    }
                }else{
                    tx.append("[accent][[ [white]").append(hovered.planet == Planets.qatia ? "#" + hovered.id : hovered.name()).append("[accent] ]");
                }
            }
            hoverLabel.invalidateHierarchy();
        }else{
            hoverLabel.remove();
        }
    }

    /** Camera transition between planets (otherCamPos slerp) and the sector panel fade-in after panning. */
    private void updateCameraTransition(){
        //update lerp
        if(state.otherCamPos != null){
            state.otherCamAlpha = Mathf.lerpDelta(state.otherCamAlpha, 1f, 0.05f);
            state.camPos.set(0f, camLength, 0.1f);

            if(Mathf.equal(state.otherCamAlpha, 1f, 0.01f)){
                //TODO change zoom too
                state.camPos.set(Tmp.v31.set(state.otherCamPos).slerp(state.planet.position, state.otherCamAlpha).add(state.camPos).sub(state.planet.position));

                state.otherCamPos = null;
                //announce new sector
                if(!state.planet.sectors.isEmpty()){
                    newPresets.add(state.planet.sectors.get(state.planet.startSector));
                }

            }
        }

        //fade in sector dialog after panning
        if(sectorTop != null && state.otherCamPos == null){
            sectorTop.color.a = Mathf.lerpDelta(sectorTop.color.a, 1f, 0.1f);
        }
    }

    /** New-preset showcase while the dialog is showing: keeps the camera on each new sector and announces it. */
    private void updatePresetShowcase(){
        if(showing()){
            Sector to = newPresets.peek();

            presetShow += Time.delta;

            lookAt(to, 0.11f);
            zoom = 0.75f;

            if(presetShow >= 20f && !showed && newPresets.size > 1){
                showed = true;
                ui.announce(Iconc.lockOpen + " [accent]" + to.name(), 2f);
            }

            if(presetShow > sectorShowDuration){
                newPresets.pop();
                showed = false;
                presetShow = 0f;
            }
        }
    }

    /** Picks the hovered sector for grid/landable planets (auto-selecting the first landable sector) and hides closed Quatia sectors. */
    private void updateHoverSelection(){
        if(!state.planet.mapView && state.planet.hasGrid()){
            hovered = Core.scene.getDialog() == this ? state.planet.getSector(planets.cam.getMouseRay(), PlanetRenderer.outlineRad * state.planet.radius) : null;
        }else if(!state.systemView && !state.planet.mapView && state.planet.isLandable()){
            boolean wasNull = selected == null;
            //always have the first sector selected.
            //TODO better support for multiple sectors in gridless planets?
            hovered = selected = state.planet.sectors.first();

            //autoshow
            if(wasNull){
                updateSelected();
            }
        }else{
            hovered = selected = null;
        }

        //Quatia hides locked sectors from the map: no label, no hover, no hint
        if(hovered != null && hovered.planet == Planets.qatia && !SquadSectorRegistry.quatiaOpen(hovered)){
            hovered = null;
        }
    }

    /** Keeps the camera on the launching target or the focused/selected sector until the player interacts. */
    private void updateFocus(){
        if(launching && selected != null){
            lookAt(selected, 0.1f);
        }else if(focusSector != null && !state.systemView && focusSector.planet == state.planet){
            //the preset showcase and the planet rotation both fight the initial look: re-apply
            //the focus every frame until the player drags or picks another sector
            lookAt(focusSector, 0.11f);
        }
    }

    void displayItems(Table c, ObjectMap<Item, ExportStat> stats, String name){
        displayItems(c, stats, name, t -> {});
    }

    void displayItems(Table c, ObjectMap<Item, ExportStat> stats, String name, Cons<Table> builder){
        Table t = new Table().left();

        int i = 0;
        for(var item : content.items()){
            var stat = stats.get(item);
            if(stat == null) continue;
            int total = (int)(stat.mean * 60);
            if(total > 1){
                t.image(item.uiIcon).padRight(3);
                t.add(UI.formatAmount(total) + " " + Core.bundle.get("unit.perminute")).color(Color.lightGray).padRight(3);
                if(++i % 3 == 0){
                    t.row();
                }
            }
        }

        if(t.getChildren().any()){
            c.defaults().left();
            c.add(name).row();
            builder.get(c);
            c.add(t).padLeft(10f).row();
        }
    }

    /** Sector resource icons, wrapped so a phone never clips them off the screen. */
    private void addResourceIcons(Table table, Seq<UnlockableContent> resp){
        if(resp == null || resp.isEmpty()) return;

        table.left();
        int cols = Math.max(3, (int)(Core.graphics.getWidth() / Scl.scl(52f)));
        int i = 0;
        for(UnlockableContent c : resp){
            if(c == null) continue;
            table.image(c.uiIcon).padRight(3).scaling(Scaling.fit).size(iconSmall);
            if(++i % cols == 0) table.row();
        }
    }

    public void showStats(Sector sector){
        BaseDialog dialog = new BaseDialog(sector.planet == Planets.qatia ? "#" + sector.id : sector.name());

        dialog.cont.pane(c -> {
            c.defaults().padBottom(5);

            if(sector.preset != null && sector.preset.description != null){
                c.add(sector.preset.displayDescription()).width(420f).wrap().left().row();
            }

            c.add(Core.bundle.get("sectors.time") + " [accent]" + sector.save.getPlayTime()).left().row();

            if(sector.info.attempts > 0){
                c.add(Core.bundle.get("sectors.attempts") + " [accent]" + sector.info.attempts).left().row();
            }

            if(sector.info.waves && sector.hasBase()){
                c.add(Core.bundle.get("sectors.wave") + " [accent]" + sector.info.wave).left().row();
            }

            if(sector.isAttacked() || !sector.hasBase()){
                c.add(Core.bundle.get("sectors.threat") + " [accent]" + sector.displayThreat()).left().row();
            }

            if(sector.save != null && sector.info.resources.any() && sector.planet != Planets.qatia){
                c.add("@sectors.resources").left().row();
                c.table(t -> addResourceIcons(t, sector.info.resources)).padLeft(10f).left().row();
            }

            boolean lockdown = sector.isAttacked() && !sector.isBeingPlayed();

            if(lockdown){
                c.add(UI.formatIcons(bundle.get("sector.lockdown"))).wrap().fillX().padBottom(10f).row();
            }

            //production
            displayItems(c, sector.info.production, "@sectors.production");

            //export
            displayItems(c, sector.info.export, "@sectors.export", t -> {
                if(sector.info.destination != null && sector.info.destination.hasBase()){
                    String ic = sector.info.destination.iconChar();
                    t.add(Iconc.rightOpen + " " + (ic == null || ic.isEmpty() ? "" : ic + " ") + sector.info.destination.name()).padLeft(10f).row();
                }
            });

            //import
            if(sector.hasBase()){
                displayItems(c, sector.info.imports, "@sectors.import", t -> {
                    sector.info.eachImport(sector.planet, other -> {
                        String ic = other.iconChar();
                        t.add(Iconc.rightOpen + " " + (ic == null || ic.isEmpty() ? "" : ic + " ") + other.name()).padLeft(10f).row();
                    });
                });
            }

            addStoredAndOreValues(c, sector);
        });

        dialog.addCloseButton();

        dialog.show();
    }

    /** Stored-resources grid and mined-ore value ledger of the sector stats dialog. */
    private void addStoredAndOreValues(Table c, Sector sector){
            ItemSeq items = sector.items();

            //stored resources
            if(sector.hasBase() && items.total > 0){

                c.add("@sectors.stored").left().row();
                c.table(t -> {
                    t.left();

                    t.table(res -> {

                        int i = 0;
                        for(ItemStack stack : items){
                            res.image(stack.item.uiIcon).padRight(3);
                            res.add(UI.formatAmount(Math.max(stack.amount, 0))).color(Color.lightGray);
                            if(++i % 4 == 0){
                                res.row();
                            }
                        }
                    }).padLeft(10f);
                }).left().row();
            }

            //value ledger: the grade (T) of the mined loads prices each mineral here
            if(sector.info.oreValues.size > 0){
                c.add("@sectors.oreValues").left().row();
                c.table(t -> {
                    t.left();
                    int i = 0;
                    for(Item item : content.items()){
                        int value = sector.info.oreValue(item);
                        if(value <= 0) continue;
                        t.image(item.uiIcon).padRight(3);
                        t.add(UI.formatAmount(value)).color(Color.lightGray).padRight(8f);
                        if(++i % 4 == 0) t.row();
                    }
                }).padLeft(10f).left().row();
            }
    }

    public void abandonSectorConfirm(Sector sector, Runnable listener){
        ui.showConfirm("@sector.abandon.confirm", () -> {
            if(listener != null) listener.run();

            if(sector.isBeingPlayed()){
                hide();
                //after dialog is hidden
                Time.runTask(7f, () -> {
                    //force game over in a more dramatic fashion
                    for(var core : player.team().cores().copy()){
                        core.kill();
                    }
                });
            }else{
                sector.info.items.clear();
                sector.info.hasCore = false;
                sector.info.production.clear();
                sector.saveInfo();
            }
            updateSelected();
            rebuildList();
        });
    }

    void addSurvivedInfo(Sector sector, Table table, boolean wrap){
        if(!wrap){
            table.add("@sectors.underattack").wrapLabel(wrap).row();
        }
    }

    public void selectSector(Sector sector){
        if(sector != null && !LaunchPadProgression.visible(sector.planet)) return;
        selected = sector;
        //follow the picked sector while the planet spins; dragging the map cancels this
        focusSector = sector;
        updateSelected();
    }

    void updateSelected(){
        Sector sector = selected;
        Table stable = sectorTop;

        if(sector == null){
            stable.clear();
            stable.visible = false;
            return;
        }
        stable.visible = true;

        float x = stable.getX(Align.center), y = stable.getY(Align.center);
        stable.clear();
        stable.background(Styles.black6);

        addSectorTitle(stable, sector);

        stable.image().color(Pal.accent).fillX().height(3f).pad(3f).row();

        boolean locked = isLocked(sector);

        addSectorStatus(stable, sector, locked);

        stable.row();

        addSectorActions(stable, sector, locked);

        stable.pack();
        stable.setPosition(x, y, Align.center);

        stable.act(0f);
    }

    /** Title row of the selected-sector panel: name, rename button and sector icon picker. */
    private void addSectorTitle(Table stable, Sector sector){
        stable.table(title -> {
            title.add("[accent]" + (sector.planet == Planets.qatia ? "#" + sector.id : sector.name()) + (debugSelect && (sector.info.name != null || sector.preset != null) ? " [lightgray](" + sector.id + ")" : "")).padLeft(3);
            if(sector.planet != Planets.qatia && (sector.preset == null || !sector.preset.requireUnlock)){
                title.add().growX();

                title.button(Icon.pencilSmall, Styles.clearNonei, () -> {
                   ui.showTextInput("@sectors.rename", "@name", 32, sector.name(), v -> {
                       sector.setName(v);
                       updateSelected();
                       rebuildList();
                   });
                }).size(40f).padLeft(4);
            }

            var icon = sector.info.contentIcon != null ?
                new TextureRegionDrawable(sector.info.contentIcon.uiIcon) :
                Icon.icons.get(sector.info.icon + "Small");

            title.button(icon == null ? Icon.noneSmall : icon, Styles.clearNonei, iconSmall, () -> {
                //TODO use IconSelectDialog
                new Dialog(""){{
                    closeOnBack();
                    setFillParent(true);

                    Runnable refresh = () -> {
                        sector.saveInfo();
                        hide();
                        updateSelected();
                        rebuildList();
                    };

                    cont.pane(t -> {
                        resized(true, () -> {
                            t.clearChildren();
                            t.marginRight(19f);
                            t.defaults().size(48f);

                            t.button(Icon.none, Styles.squareTogglei, () -> {
                                sector.info.icon = null;
                                sector.info.contentIcon = null;
                                refresh.run();
                            }).checked(sector.info.icon == null && sector.info.contentIcon == null);

                            int cols = (int)Math.min(20, Core.graphics.getWidth() / Scl.scl(52f));

                            int i = 1;
                            for(var key : accessibleIcons){
                                var value = Icon.icons.get(key);

                                t.button(value, Styles.squareTogglei, () -> {
                                    sector.info.icon = key;
                                    sector.info.contentIcon = null;
                                    refresh.run();
                                }).checked(key.equals(sector.info.icon));

                                if(++i % cols == 0) t.row();
                            }

                            for(ContentType ctype : defaultContentIcons){
                                t.row();
                                t.image().colspan(cols).growX().width(Float.NEGATIVE_INFINITY).height(3f).color(Pal.accent);
                                t.row();

                                i = 0;
                                for(UnlockableContent u : content.getBy(ctype).<UnlockableContent>as()){
                                    if(!u.isHidden() && u.unlocked()){
                                        t.button(new TextureRegionDrawable(u.uiIcon), Styles.squareTogglei, iconMed, () -> {
                                            sector.info.icon = null;
                                            sector.info.contentIcon = u;
                                            refresh.run();
                                        }).checked(sector.info.contentIcon == u);

                                        if(++i % cols == 0) t.row();
                                    }
                                }
                            }
                        });
                    });
                    buttons.button("@back", Icon.left, this::hide).size(210f, 64f);
                }}.show();
            }).size(40f).tooltip("@sector.changeicon").visible(() -> sector.planet != Planets.qatia);
        }).row();
    }

    /** Status rows of the selected-sector panel: locked objectives or threat, survived/vulnerable/enemy-base notices and stored resources. */
    private void addSectorStatus(Table stable, Sector sector, boolean locked){
        if(locked && (sector.preset == null || sector.preset.techNode == null)){
            //closed by the squad/Quatia rules, not by research: there is no objective list to show
            stable.add("@locked").color(Color.lightGray).row();
        }else if(locked){
            stable.table(r -> {
                r.add("@complete").colspan(2).left();
                r.row();
                for(Objective o : sector.preset.techNode.objectives){
                    if(o.complete()) continue;

                    r.add("> " + o.display()).color(Color.lightGray).left();
                    r.image(o.complete() ? Icon.ok : Icon.cancel, o.complete() ? Color.lightGray : Color.scarlet).padLeft(3);
                    r.row();
                }
            }).row();
        }else if(!sector.hasBase()){
            stable.add(Core.bundle.get("sectors.threat") + " [accent]" + sector.displayThreat()).row();
        }

        if(sector.isAttacked()){
            addSurvivedInfo(sector, stable, false);
        }else if(sector.hasBase() && sector.planet.campaignRules.sectorInvasion && sector.near().contains(s -> s.hasEnemyBase() && (s.preset == null || !s.preset.requireUnlock))){
            stable.add("@sectors.vulnerable");
            stable.row();
        }else if(!sector.hasBase() && sector.hasEnemyBase()){
            stable.add("@sectors.enemybase");
            stable.row();
        }

        if(sector.save != null && sector.info.resources.any() && sector.planet != Planets.qatia){
            stable.table(t -> {
                t.add("@sectors.resources").left().row();
                addResourceIcons(t, sector.info.resources);
            }).padLeft(10f).left().row();
        }

        if(!sector.hasBase() && sector.info.items.total > 0){
            stable.add(Core.bundle.format("sectors.waitingcargo", GlobalInventory.format(sector.info.items)))
                .color(Color.lightGray).wrap().width(220f).left().padTop(2f).row();
        }
    }

    /** Action rows of the selected-sector panel: stats, submission link and the launch/select/resume button. */
    private void addSectorActions(Table stable, Sector sector, boolean locked){
        if(sector.hasBase()){
            stable.button("@stats", Icon.info, () -> showStats(sector)).height(54f).growX().padTop(3f).row();
        }

        if((sector.hasBase() && mode == look) || canSelect(sector) || (sector.preset != null && sector.preset.alwaysUnlocked) || debugSelect){
            if(Vars.showSectorSubmissions){
                String link = SectorSubmissions.getSectorThread(sector);
                if(link != null){
                    stable.button("@sectors.viewsubmission", Icon.link, () -> {
                        Core.app.openURI(link);
                    }).growX().height(54f).minWidth(170f).padTop(2f).row();
                }
            }

            boolean noCandidate = hasNoCandidate(sector);

            stable.button(
                mode == select ? "@sectors.select" :
                sector.isBeingPlayed() ? "@sectors.resume" :
                sector.hasBase() ? "@sectors.go" :
                locked ? "@locked" :
                noCandidate ? "@sectors.nolaunchcandidate" :
                "@sectors.launch",
                locked ? Icon.lock : Icon.play, this::playSelected).name(StarMapTutorial.launchButtonName).growX().height(54f).minWidth(170f).padTop(4).disabled(locked || noCandidate);
        }
    }

    boolean hasNoCandidate(Sector sector){
        if((sector.planet == Planets.lumen || sector.planet instanceof ExpeditionWorld) && LunarContent.open(sector)) return false;
        //All Quatia sectors are directly habitable; no base or launch chain is required.
        if(sector.planet == orbital.content.Planets.qatia) return false;
        return sector != sector.planet.getStartSector() && !sector.hasBase() && findLauncher(sector) == null;
    }

    boolean isLocked(Sector sector){
        //a star's station sector only opens with its system (see StarGenerator.open); giving
        //every star a sector must not make it explorable before that unlock
        if(orbital.maps.generators.StarGenerator.is(sector.planet) && !sector.hasBase()
            && !orbital.maps.generators.StarGenerator.open(sector.planet)) return true;
        if(!LunarContent.open(sector)) return true;
        if(SquadSectorRegistry.travelBlocked(lockedToSector(), sector)) return true;
        if(!SquadSectorRegistry.quatiaOpen(sector)) return true;
        return sector.preset != null && sector.preset.locked() && !sector.hasBase() && sector.preset.techNode != null;
    }

    boolean canPlaySector(Sector sector){
        return !isLocked(sector) && !hasNoCandidate(sector);
    }

    void playSelected(){
        playSelected(false);
    }

    void playSelected(boolean asExpedition){
        if(selected == null || !LaunchPadProgression.visible(selected.planet)) return;

        //launching a sector means the first-open star map hint has served its purpose
        Core.settings.put("orbital.starmap-hint-done", true);

        //locked map: the selection cannot point at a closed sector
        if(!SquadSectorRegistry.quatiaOpen(selected) || !LunarContent.open(selected)) return;

        Sector sector = selected;

        if(sector.isBeingPlayed()){
            //already at this sector
            hide();
            return;
        }

        //Orbital: the asteroid expedition can only be entered while its clock is running
        if(ExpeditionClock.isExpedition(sector) && !ExpeditionClock.active()){
            ui.showInfo("A expedição em Gier não está ativa. Inicie uma nova expedição para entrar.");
            return;
        }

        //the star-map route also goes through the aerial unit picker
        if(ExpeditionClock.isExpedition(sector) && !ExpeditionRoster.hasPreparedEntry()){
            if(headless || ui == null || net.client()){
                ExpeditionRoster.prepareEntry(new Seq<>());
            }else{
                new ExpeditionUnitsDialog(chosen -> {
                    ExpeditionRoster.prepareEntry(chosen);
                    playSelected(asExpedition);
                }).show();
                return;
            }
        }

        if(sector.preset != null && sector.preset.requireUnlock && sector.preset.locked() && sector.preset.techNode != null && !sector.hasBase()){
            return;
        }

        if(mode != select && mode != planetLaunch){
            if(asExpedition){
                ExpeditionClock.enterSession();
            }else{
                ExpeditionClock.exitSession();
            }
        }

        boolean shouldHide = true;

        //save before launch.
        if(control.saves.getCurrent() != null && Vars.state.isGame() && mode != select){
            try{
                control.saves.getCurrent().save();
            }catch(Throwable e){
                e.printStackTrace();
                ui.showException("[accent]" + Core.bundle.get("savefail"), e);
            }
        }

        if(mode == look && !sector.hasBase()){
            shouldHide = false;
            Sector from = findLauncher(sector);

            if(from == null){
                //clear loadout information, so only the basic loadout gets used
                universe.clearLoadoutInfo();
                //free launch.
                control.playSector(sector);
            }else{
                CoreBlock block = sector.allowLaunchSchematics() ? (from.info.bestCoreType instanceof CoreBlock b ? b : (CoreBlock)from.planet.defaultCore) : (CoreBlock)from.planet.defaultCore;

                loadouts.show(block, from, sector, () -> {
                    var loadout = universe.getLastLoadout();
                    var schemCore = loadout.findCore();
                    from.removeItems(loadout.requirements());
                    from.removeItems(universe.getLaunchResources());

                    Events.fire(new SectorLaunchLoadoutEvent(sector, from, loadout));

                    if(settings.getBool("skipcoreanimation")){
                        //just... go there
                        control.playSector(from, sector);
                        //hide only after load screen is shown
                        Time.runTask(8f, this::hide);
                    }else{
                        hide();
                        VoyageFilm.play(from, sector, () -> control.playSector(from, sector));
                    }
                });
            }
        }else if(mode == select || mode == planetLaunch){
            listener.get(sector);
        }else{
            //sector should have base here
            control.playSector(sector);
        }

        if(shouldHide) hide();
    }

    public enum Mode{
        /** Look around for existing sectors. Can only deploy. */
        look,
        /** Select a sector for some purpose. */
        select,
        /** Launch between planets. */
        planetLaunch
    }
}

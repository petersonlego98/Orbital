package orbital.ui.dialogs;

import arc.*;
import arc.files.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.Texture.*;
import arc.input.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.TextButton.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import arc.util.io.*;
import orbital.content.*;
import orbital.content.TechTree.*;
import orbital.core.*;
import orbital.core.RendererPreference;
import orbital.ctype.*;
import orbital.engine.OrbitalEngine;
import orbital.engine.threading.OrbitalThreadConfig;
import orbital.engine.units.UnitMovementTick;
import orbital.engine.validation.EngineCalibration;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.input.*;
import orbital.type.*;
import orbital.ui.*;

import java.io.*;
import java.util.zip.*;

import static arc.Core.*;
import static orbital.Vars.*;

public class SettingsMenuDialog extends BaseDialog{
    public SettingsTable graphics;
    /** Desktop-only renderer settings; see {@link RendererPreference}. */
    public SettingsTable advancedgraphics;
    public SettingsTable game;
    /** construction menu and optional test-mode enemy-building tools. */
    public SettingsTable constructions;
    public SettingsTable sound;
    public SettingsTable dev;
    public SettingsTable main;

    private Table prefs;
    private Table menu;
    private BaseDialog dataDialog;
    private BaseDialog planetDataDialog;
    private Planet planet = Planets.qatia;
    private Seq<SettingsCategory> categories = new Seq<>();

    public SettingsMenuDialog(){
        super(bundle.get("settings", "Settings"));
        addCloseButton();

        cont.add(main = new SettingsTable());
        shouldPause = true;

        shown(() -> {
            back();
            rebuildMenu();
        });

        int[] lastRebuildSize = {Core.graphics.getWidth(), Core.graphics.getHeight()};
        onResize(() -> {
            if(lastRebuildSize[0] != Core.graphics.getWidth() || lastRebuildSize[1] != Core.graphics.getHeight()){
                graphics.rebuild();
                advancedgraphics.rebuild();
                sound.rebuild();
                game.rebuild();
                constructions.rebuild();
                dev.rebuild();
                updateScrollFocus();
                lastRebuildSize[0] = Core.graphics.getWidth();
                lastRebuildSize[1] = Core.graphics.getHeight();
            }
        });

        cont.clearChildren();
        //Removing cont leaves its cell behind, still set to grow: on desktop it split the height
        //with the settings pane below and left a ~180px strip of key art under the title.
        //Collapse both emptied cells so the pane fills everything between title and buttons.
        for(Element removed : new Element[]{cont, buttons}){
            Cell<?> cell = getCell(removed);
            if(cell != null) cell.expand(false, false).fill(false).size(0f).pad(0f);
        }
        cont.remove();
        buttons.remove();

        //The panel is owned by the pane's content table below. Giving it to each child
        //instead left the setting tables transparent, so the main menu showed through
        //every submenu (logo, "custom build" and the mode buttons behind the sliders).
        menu = new Table();

        game = new SettingsTable();
        constructions = new SettingsTable();
        graphics = new SettingsTable();
        advancedgraphics = new SettingsTable();
        sound = new SettingsTable();
        dev = new SettingsTable();

        prefs = new Table(OrbitalTheme.windowBackdrop());
        prefs.top();
        prefs.margin(DesktopLayout.s(mobile ? 20f : 14f));

        rebuildMenu();

        prefs.clearChildren();
        prefs.add(menu);

        planetDataDialog = new BaseDialog("@settings.data");
        planetDataDialog.addCloseButton();

        planetDataDialog.cont.table(Tex.button, t -> {
            t.defaults().size(DesktopLayout.active() ? Mathf.clamp(DesktopLayout.width() * 0.5f, 480f, 860f) : DesktopLayout.s(280f),
                DesktopLayout.s(60f)).left();
            TextButtonStyle style = Styles.flatt;

            t.button(bundle.format("settings.planetselect", "[#" + planet.iconColor + "]" + planet.localizedName), Icon.planet, style, () -> {
                BaseDialog dialog = new BaseDialog("");
                dialog.cont.pane(p -> {
                    p.background(Tex.button);
                    int i = 0;

                    for(var plan : content.planets()){
                        if(plan.generator == null || plan.sectors.size == 0 || !plan.accessible) continue;

                        p.button(plan.localizedName, Styles.flatTogglet, () -> {
                            planet = plan;
                            dialog.hide();
                        }).size(DesktopLayout.s(110f), DesktopLayout.s(45f)).checked(planet == plan);

                        if(++i % 4 == 0){
                            p.row();
                        }
                    }
                    DesktopLayout.scaleLabels(p, DesktopLayout.scale());
                });
                dialog.setFillParent(false);
                dialog.addCloseButton();
                dialog.show();
            }).marginLeft(4).get().getLabel().setText(() -> bundle.format("settings.planetselect", "[#" + planet.iconColor + "]" + planet.localizedName));

            t.row();

            t.button("@settings.clearplanetresearch", Icon.trash, style, () -> {
                ui.showConfirm("@confirm", bundle.format("settings.clearplanetresearch.confirm", planet.localizedName), () -> {
                    universe.clearLoadoutInfo();
                    for(TechNode node : TechTree.all){
                        if(node.rootNode == planet.techTree){
                            node.reset();
                        }
                    }
                    content.each(c -> {
                        if(c instanceof UnlockableContent u && u.databaseTabs.contains(planet)){
                            u.clearUnlock();
                        }
                    });
                    settings.remove("unlocks");
                });
            }).marginLeft(4);

            t.row();

            t.button("@settings.clearplanetcampaignsaves", Icon.trash, style, () -> {
                ui.showConfirm("@confirm", bundle.format("settings.clearplanetcampaignsaves.confirm", planet.localizedName), () -> {
                    planet.clearStats();
                    boolean any = false;
                    for(var sec : planet.sectors){
                        sec.clearInfo();
                        if(sec.save != null){
                            any = true;
                            sec.save.delete();
                            sec.save = null;
                        }
                    }
                    if(any){
                        planet.reloadMeshAsync();
                    }

                    for(var slot : control.saves.getSaveSlots().copy()){
                        if(slot.isSector() && slot.getSector().planet == planet){
                            slot.delete();
                        }
                    }
                });
            }).marginLeft(4);

            t.row();
            DesktopLayout.scaleLabels(t, DesktopLayout.scale());
        });

        dataDialog = new BaseDialog("@settings.data");
        dataDialog.addCloseButton();

        dataDialog.cont.table(Tex.button, t -> {
            t.defaults().size(DesktopLayout.active() ? Mathf.clamp(DesktopLayout.width() * 0.5f, 480f, 860f) : DesktopLayout.s(280f),
                DesktopLayout.s(60f)).left();
            TextButtonStyle style = Styles.flatt;

            t.button("@settings.cleardata", Icon.trash, style, () -> ui.showConfirm("@confirm", "@settings.clearall.confirm", () -> {
                ObjectMap<String, Object> map = new ObjectMap<>();
                for(String value : Core.settings.keys()){
                    if(value.contains("usid") || value.contains("uuid")){
                        map.put(value, Core.settings.get(value, null));
                    }
                }
                Core.settings.clear();
                Core.settings.putAll(map);

                for(Fi file : dataDirectory.list()){
                    file.deleteDirectory();
                }

                Core.app.exit();
            })).marginLeft(4);

            t.row();

            t.button("@settings.clearplanetdata", Icon.trash, style, () -> planetDataDialog.show()).marginLeft(4).row();
            t.button("@setting.localfunnel.name", Icon.info, style, () -> {
                BaseDialog report = new BaseDialog("@setting.localfunnel.name");
                report.cont.pane(p -> p.add(orbital.game.metrics.FunnelTracker.report()).left()).grow();
                report.addCloseButton();
                report.show();
            }).marginLeft(4).row();

            t.button("@settings.clearsaves", Icon.trash, style, () -> {
                ui.showConfirm("@confirm", "@settings.clearsaves.confirm", () -> {
                    control.saves.deleteAll();
                });
            }).marginLeft(4);

            t.row();

            t.button("@settings.clearresearch", Icon.trash, style, () -> {
                ui.showConfirm("@confirm", "@settings.clearresearch.confirm", () -> {
                    universe.clearLoadoutInfo();
                    for(TechNode node : TechTree.all){
                        node.reset();
                    }
                    content.each(c -> {
                        if(c instanceof UnlockableContent u){
                            u.clearUnlock();
                        }
                    });
                    settings.remove("unlocks");
                });
            }).marginLeft(4);

            t.row();

            t.button("@settings.clearcampaignsaves", Icon.trash, style, () -> {
                ui.showConfirm("@confirm", "@settings.clearcampaignsaves.confirm", () -> {
                    for(var planet : content.planets()){
                        planet.clearStats();
                        boolean any = false;
                        for(var sec : planet.sectors){
                            sec.clearInfo();
                            if(sec.save != null){
                                any = true;
                                sec.save.delete();
                                sec.save = null;
                            }
                        }
                        if(any){
                            planet.reloadMeshAsync();
                        }
                    }

                    for(var slot : control.saves.getSaveSlots().copy()){
                        if(slot.isSector()){
                            slot.delete();
                        }
                    }
                });
            }).marginLeft(4);

            t.row();

            t.button("@data.export", Icon.upload, style, () -> {
                FileChooser.export("orbital-data-export", "zip", this::exportData);
            }).marginLeft(4);

            t.row();

            t.button("@data.import", Icon.download, style, () -> ui.showConfirm("@confirm", "@data.import.confirm", () -> FileChooser.open("zip").submit(file -> {
                try{
                    importData(file);
                    mapPreviewDirectory.deleteDirectory();
                    control.saves.resetSave();
                    state = new GameState();
                    Core.app.exit();
                }catch(IllegalArgumentException e){
                    ui.showErrorMessage("@data.invalid");
                }catch(Exception e){
                    Log.err(e);
                    if(e.getMessage() == null || !e.getMessage().contains("too short")){
                        ui.showException(e);
                    }else{
                        ui.showErrorMessage("@data.invalid");
                    }
                }
            }))).marginLeft(4);

            if(!mobile){
                t.row();
                t.button("@data.openfolder", Icon.folder, style, () -> Core.app.openFolder(Core.settings.getDataDirectory().absolutePath())).marginLeft(4);
            }

            t.row();

            t.button("@crash.export", Icon.upload, style, () -> {
                if(settings.getDataDirectory().child("crashes").list().length == 0 && !settings.getDataDirectory().child("last_log.txt").exists()){
                    ui.showInfo("@crash.none");
                }else{
                    FileChooser.export("logs", "txt", file -> file.writeString(getLogs()));
                }
            }).marginLeft(4);
            DesktopLayout.scaleLabels(t, DesktopLayout.scale());
        });

        row();
        pane(prefs).grow().top();
        row();
        add(buttons).fillX();

        addSettings();
    }

    String getLogs(){
        Fi log = settings.getDataDirectory().child("last_log.txt");

        StringBuilder out = new StringBuilder();
        for(Fi fi : settings.getDataDirectory().child("crashes").list()){
            out.append(fi.name()).append("\n\n").append(fi.readString()).append("\n");
        }

        if(log.exists()){
            out.append("\nlast log:\n").append(log.readString());
        }

        return out.toString();
    }

    /** Adds a custom settings category, with the icon being the specified region. */
    public void addCategory(String name, @Nullable String region, Cons<SettingsTable> builder){
        categories.add(new SettingsCategory(name, region == null ? null : new TextureRegionDrawable(atlas.find(region)), builder));
    }

    /** Adds a custom settings category, for use in mods. The specified consumer should add all relevant mod settings to the table. */
    public void addCategory(String name, @Nullable Drawable icon, Cons<SettingsTable> builder){
        categories.add(new SettingsCategory(name, icon, builder));
    }

    /** Adds a custom settings category, for use in mods. The specified consumer should add all relevant mod settings to the table. */
    public void addCategory(String name, Cons<SettingsTable> builder){
        addCategory(name, (Drawable)null, builder);
    }

    public Seq<SettingsCategory> getCategories(){
        return categories;
    }

    void rebuildMenu(){
        menu.clearChildren();

        boolean desktop = DesktopLayout.active();
        float u = DesktopLayout.scale();
        float marg = mobile ? 14f : 8f;
        float isize = iconMed;
        float menuWidth, menuHeight, fontScale = 1f;
        if(desktop){
            menuWidth = Mathf.clamp((DesktopLayout.width() - DesktopLayout.s(160f)) / 2f, 420f, 680f);
            menuHeight = DesktopLayout.s(74f);
            isize *= Mathf.clamp(u * 1.05f, 1f, 1.6f);
            fontScale = Mathf.clamp(u * 0.95f, 1f, 1.45f);
            marg = DesktopLayout.s(marg);
            menu.defaults().size(menuWidth, menuHeight).pad(DesktopLayout.s(4f));
        }else{
            menuWidth = mobile ? 340f : 440f;
            menuHeight = mobile ? 76f : 60f;
            //Mobile rows are taller so the label and icon are not squeezed into a strip;
            //the panel and its content keep the DPI-detected global scale.
            //desktop rows are wider: at 300f the long "Developer options" label spilled out of its button
            menu.defaults().size(menuWidth, menuHeight);
        }

        int[] col = {0};
        addMenuButton("@settings.game", Icon.settings, () -> visible(0), desktop, false, marg, isize, col);
        addMenuButton("@settings.constructions", Icon.hammer, () -> visible(1), desktop, false, marg, isize, col);
        addMenuButton("@settings.graphics", Icon.image, () -> visible(2), desktop, false, marg, isize, col);
        //the layout switch lives here, so the area has to be reachable from the touch UI too
        addMenuButton("@settings.advancedgraphics", Icon.terminal, () -> visible(3), desktop, false, marg, isize, col);
        addMenuButton("@settings.sound", Icon.volumeUp, () -> visible(4), desktop, false, marg, isize, col);
        addMenuButton("@settings.language", Icon.chat, ui.language::show, desktop, false, marg, isize, col);
        //the controls menu is now relevant on the phone too: the module number keys and the
        //gamepad switches live there, and a Bluetooth keyboard or a controller is the only
        //thing missing to rebind
        addMenuButton("@settings.controls", Icon.move, ui.controls::show, desktop, false, marg, isize, col);

        addMenuButton("@settings.data", Icon.save, () -> dataDialog.show(), desktop, false, marg, isize, col);
        addMenuButton("@settings.dev", Icon.fileCode, () -> visible(5), desktop, false, marg, isize, col);
        //ui.about is created after this dialog, so the reference must be resolved lazily.
        addMenuButton("@about.button", Icon.info, () -> ui.about.show(), desktop, false, marg, isize, col);

        int i = 6;
        for(var cat : categories){
            int index = i;
            addMenuButton(cat.name, cat.icon, () -> visible(index), desktop, cat.icon != null, marg, isize, col);
            i++;
        }
        if(desktop && col[0] % 2 != 0) menu.row();
        if(desktop) DesktopLayout.scaleTextButtons(menu, fontScale, isize);
    }

    private void addMenuButton(String text, @Nullable Drawable icon, Runnable action, boolean desktop, boolean fitIcon,
                               float marg, float isize, int[] col){
        Cell<?> cell;
        if(icon == null){
            cell = menu.button(text, Styles.flatt, action).marginLeft(marg);
        }else{
            cell = menu.button(text, icon, Styles.flatt, isize, action).marginLeft(marg);
            if(fitIcon) ((Image)((TextButton)cell.get()).getChildren().get(1)).setScaling(Scaling.fit);
        }
        if(desktop){
            if(col[0]++ % 2 == 1) menu.row();
        }else{
            menu.row();
        }
    }

    void addSettings(){
        addConstructionSettings();

        addSoundSettings();

        addGameSettings();

        addGraphicsSettings();

        addAdvancedGraphicsSettings();

        addDevSettings();
    }

    /** Graphics category rows (UI padding/scale read-out, bloom, fps cap, opacities, toggles). */
    private void addGraphicsSettings(){
        graphics.sliderPref("uiEdgePadding", 0, 0, 100, s -> s + "px", s -> {
            if(ui != null){
                ui.updateMargins();
                Core.scene.resize(Core.graphics.getWidth(), Core.graphics.getHeight());
            }
        });

        //UI scale is now always derived from the display DPI in Vars.loadSettings(); there is no
        //manual slider or toggle left to desynchronise it. Show the detected value read-only so
        //the reason the overlays look the way they do is still visible in settings.
        graphics.pref(new SettingsTable.Setting("uiscaleautomatic"){
            @Override
            public void add(SettingsTable table){
                table.add("[lightgray]" + bundle.get("setting.autodpi.name") + ": [accent]" + settings.getInt("uiscale") + "%")
                    .left().padLeft(33f).padTop(7f).padBottom(9f).row();
            }
        });

        graphics.sliderPref("screenshake", 4, 0, 8, i -> (i / 4f) + "x");

        graphics.sliderPref("bloomintensity", 6, 0, 16, i -> (int)(i / 4f * 100f) + "%");
        graphics.sliderPref("bloomblur", 2, 1, 16, i -> i + "x");
        //bloom is computed at this share of the screen size; lower is cheaper on mobile GPUs
        graphics.sliderPref("bloomscale", 100, 25, 100, 25, i -> i + "%");

        graphics.sliderPref("fpscap", 120, 10, 245, 5, s -> {
            if(ios){
                Core.graphics.setPreferredFPS(s > 240 ? 0 : s);
            }
            return (s > 240 ? Core.bundle.get("setting.fpscap.none") : Core.bundle.format("setting.fpscap.text", s));
        });

        if(ios){
            int value = Core.settings.getInt("fpscap", 120);
            Core.graphics.setPreferredFPS(value > 240 ? 0 : value);
        }

        graphics.sliderPref("chatopacity", 100, 0, 100, 5, s -> s + "%");
        graphics.sliderPref("lasersopacity", 100, 0, 100, 5, s -> {
            if(ui.settings != null){
                Core.settings.put("preferredlaseropacity", s);
            }
            return s + "%";
        });

        graphics.sliderPref("unitlaseropacity", 100, 0, 100, 5, s -> s + "%");
        graphics.sliderPref("bridgeopacity", 100, 0, 100, 5, s -> s + "%");

        graphics.sliderPref("maxmagnificationmultiplierpercent", 100, 100, 200, 25, s -> {
            if(ui.settings != null){
                Core.settings.put("maxzoomingamemultiplier", (float)s / 100.0f);
            }
            return s + "%";
        });

        graphics.sliderPref("minmagnificationmultiplierpercent", 100, 100, 300, 25, s -> {
            if(ui.settings != null){
                Core.settings.put("minzoomingamemultiplier", (float)s / 100.0f);
            }
            return s + "%";
        });

        if(!mobile){
            graphics.checkPref("vsync", true, b -> Core.graphics.setVSync(b));
            graphics.checkPref("fullscreen", false, b -> Core.graphics.setFullscreen(b));

            Core.graphics.setVSync(Core.settings.getBool("vsync"));

            if(Core.settings.getBool("fullscreen")){
                Core.app.post(() -> Core.graphics.setFullscreen(true));
            }
        }

        graphics.checkPref("effects", true);
        graphics.checkPref("atmosphere", true);
        graphics.checkPref("drawlight", true);
        graphics.checkPref("destroyedblocks", true);
        graphics.checkPref("blockstatus", false);
        graphics.checkPref("playerchat", true);
        if(!mobile){
            graphics.checkPref("coreitems", true);
        }
        graphics.checkPref("minimap", !mobile);
        graphics.checkPref("smoothcamera", true);
        if(!mobile){
            graphics.checkPref("detach-camera", false);
        }
        graphics.checkPref("position", false);
        if(!mobile){
            graphics.checkPref("mouseposition", false);
        }
        //FPS and ping are shown out of the box: they are the first thing a player needs when the
        //frame rate drops, and the option stays available to turn them off
        graphics.checkPref("fps", true);
        graphics.checkPref("playerindicators", true);
        graphics.checkPref("showpings", true);
        graphics.checkPref("showotherbuildplans", true);
        graphics.checkPref("indicators", true);
        graphics.checkPref("showweather", true);
        graphics.checkPref("animatedwater", true);

        graphics.checkPref("bloom", true, val -> renderer.toggleBloom(val));

        graphics.checkPref("pixelate", false, val -> {
            if(val){
                Events.fire(Trigger.enablePixelation);
            }
        });

        //iOS (and possibly Android) devices do not support linear filtering well, so disable it
        graphics.checkPref("linear", !mobile, b -> {
            for(Texture tex : Core.atlas.getTextures()){
                TextureFilter filter = b ? TextureFilter.linear : TextureFilter.nearest;
                tex.setFilter(filter, filter);
            }
        });

        if(Core.settings.getBool("linear")){
            for(Texture tex : Core.atlas.getTextures()){
                TextureFilter filter = TextureFilter.linear;
                tex.setFilter(filter, filter);
            }
        }

        graphics.checkPref(orbital.ui.fragments.WelcomeFragment.settingKey, true);
        graphics.checkPref("skipcoreanimation", false);
        graphics.checkPref("hidedisplays", false);
        graphics.checkPref("showorenames", false);
        graphics.checkPref("logiclocalization", true);

        if(OS.isMac){
            graphics.checkPref("macnotch", false);
        }
    }

    /** Advanced graphics rows: UI layout switch, desktop window/renderer options and Orbital engine workers/parallel toggles. */
    private void addAdvancedGraphicsSettings(){
        //layout switch is available on every platform, with auto keeping the launcher's ABI
        //detection. Vertical and horizontal switch at once; only touch <-> desktop needs a restart.
        advancedgraphics.pref(new SettingsTable.OptionsSetting(UiLayoutPreference.key, UiLayoutPreference.auto,
            new String[]{UiLayoutPreference.auto, UiLayoutPreference.arm, UiLayoutPreference.landscape, UiLayoutPreference.x86}, value -> {
                if(UiLayoutPreference.requiresRestart(value)) ui.showInfo(bundle.get("settings.uilayout.restart"));
            }));

        if(!mobile){
            Core.settings.put("swapdiagonal", false);
        }

        //Desktop-only display options. The resolution provider enumerates only modes supported by
        //the user's computer, while the DPI option keeps the interface at a consistent physical
        //size on high-resolution Windows displays.
        if(!mobile && WindowPreference.provider != null){
            Seq<WindowResolution> resolutions = WindowPreference.available();
            WindowResolution selected = WindowPreference.selected();
            if(selected != null && !resolutions.contains(selected)){
                //The selected mode is no longer supported (for example, the user changed monitors).
                //Fall back to automatic sizing instead of keeping a stale value.
                Core.settings.put(WindowPreference.key, WindowPreference.automatic);
            }

            Seq<String> resolutionValues = Seq.with(WindowPreference.automatic);
            Seq<String> resolutionLabels = Seq.with(bundle.get("setting.windowresolution.auto"));
            // Window resolutions are logical coordinates, so compare against the logical size
            // rather than the (possibly larger) physical drawable of a high-DPI display.
            int currentWidth = Core.graphics.getWidth();
            int currentHeight = Core.graphics.getHeight();
            for(WindowResolution resolution : resolutions){
                resolutionValues.add(resolution.id());
                String label = resolution.refreshRate > 0
                    ? bundle.format("setting.windowresolution.refresh", resolution.width, resolution.height, resolution.refreshRate)
                    : bundle.format("setting.windowresolution.option", resolution.width, resolution.height);
                if(resolution.width == currentWidth && resolution.height == currentHeight){
                    label += " " + bundle.get("setting.windowresolution.current");
                }
                resolutionLabels.add(label);
            }

            advancedgraphics.pref(new SettingsTable.DropdownSetting(WindowPreference.key,
                WindowPreference.automatic, resolutionValues.toArray(String.class),
                resolutionLabels.toArray(String.class), value -> {
                    if(!WindowPreference.apply(WindowResolution.parse(value))){
                        ui.showInfo(bundle.get("settings.windowresolution.failed"));
                    }
                }));
        }

        // Window renderer selection is separate from Android's optional particle compute device.
        if(!mobile){
            advancedgraphics.pref(new SettingsTable.OptionsSetting(RendererPreference.key, RendererPreference.opengl,
            Seq.with(RendererPreference.opengl, RendererPreference.vulkan).toArray(String.class), value -> {
                if(RendererPreference.vulkan.equals(value)){
                    // The row label stays short, so the long warnings live here instead: a wide
                    // row stretches the table and paints its text over the controls.
                    String note = bundle.get(RendererPreference.vulkanUsable()
                        ? "setting.renderer.available" : "setting.renderer.unavailable");
                    ui.showInfo(bundle.get("settings.renderer.restart") + "\n\n" + note);
                }
            }));

        }

        if(!mobile || arc.util.OS.isAndroid){
            // Worker count for the Orbital engine. 0 means automatic and keeps one logical
            // processor for the game thread. The slider is built by SettingsTable, which fires
            // its callback once while constructing the row; only an actual change drains and
            // rebuilds an already running pool, and a pool that has not started yet simply reads
            // the stored value when it does.
            advancedgraphics.sliderPref(OrbitalThreadConfig.key, OrbitalThreadConfig.automatic,
                0, OrbitalThreadConfig.maxSelectable(), 1,
                value -> value <= 0
                    ? bundle.format("setting.orbitalworkers.auto", OrbitalThreadConfig.automaticWorkers())
                    : bundle.format("setting.orbitalworkers.workers", value),
                value -> {
                    int active = OrbitalEngine.activeWorkerCount();
                    if(active > 0 && active != OrbitalThreadConfig.resolve(value)){
                        OrbitalEngine.reconfigure(value);
                    }
                });

            //Android keeps the engine sequential unless this is on; the per-subsystem toggles below
            //only take effect while it is enabled, so the log can compare each one on its own
            if(arc.util.OS.isAndroid){
                advancedgraphics.checkPref(orbital.engine.particles.ParticleAcceleration.gpuKey, false);
                advancedgraphics.checkPref(orbital.engine.particles.ParticleAcceleration.vulkanKey, false);
                advancedgraphics.checkPref(orbital.engine.particles.ParticleAcceleration.thermalKey, false);
                advancedgraphics.checkPref(OrbitalEngine.androidParallelKey, false, value -> {
                    if(value && !OrbitalEngine.parallelCapable()){
                        ui.showInfo(bundle.get("settings.orbitalparallelai.unavailable"));
                    }
                });
            }

            //parallel unit movement is opt-in: when on, the Orbital engine integrates unit
            //velocity for the tick and VelComp skips its own integration for flagged units
            advancedgraphics.checkPref(UnitMovementTick.key, false, value -> {
                if(value && !OrbitalEngine.parallelCapable()){
                    ui.showInfo(bundle.get("settings.orbitalparallelmovement.unavailable"));
                }
            });

            //parallel bullet movement is opt-in too: collisions, lifetime and bullet behaviour stay
            //on the game thread, only the velocity integration moves to the engine workers
            advancedgraphics.checkPref(orbital.engine.combat.ProjectileTick.key, false, value -> {
                if(value && !OrbitalEngine.parallelCapable()){
                    ui.showInfo(bundle.get("settings.orbitalparallelbullets.unavailable"));
                }
            });

            //AI steering decisions run on the workers, but are not applied to entities yet: the
            //vanilla controllers stay authoritative, so this is a measurement tool for now
            advancedgraphics.checkPref(orbital.engine.ai.AITick.key, false, value -> {
                if(value && !OrbitalEngine.parallelCapable()){
                    ui.showInfo(bundle.get("settings.orbitalparallelai.unavailable"));
                }
            });

            //thresholds are measured per machine; turning this off restores the documented fixed
            //values, and changing it drops the cached measurements
            advancedgraphics.checkPref(EngineCalibration.key, true, value -> EngineCalibration.reset());
        }
    }

    /** Developer category rows (console, hitboxes, performance overlay, mod crash disable). */
    private void addDevSettings(){
        dev.checkPref("console", false, val -> {
            if(val == false && ui.consolefrag != null){
                ui.consolefrag.close();
            }
        });
        dev.checkPref("drawhitboxes", false);
        dev.checkPref("showperformance", false);

        if(!ios){
            dev.checkPref("modcrashdisable", true);
        }
    }

    /** Gameplay category rows (autosave interval, mobile keyboard, servers, pause/multiplayer toggles). */
    private void addGameSettings(){
        game.sliderPref("saveinterval", 60, 10, 5 * 120, 10, i -> Core.bundle.format("setting.seconds", i));

        if(mobile){
            game.checkPref("autotarget", true);
            game.checkPref("keyboard", false, val -> {
                control.setInput(val ? new DesktopInput() : new MobileInput());
                input.setUseKeyboard(val);
            });
            if(Core.settings.getBool("keyboard")){
                control.setInput(new DesktopInput());
                input.setUseKeyboard(true);
            }

        }
        //the issue with touchscreen support on desktop is that:
        //1) I can't test it
        //2) the SDL backend doesn't support multitouch
        /*else{
            game.checkPref("touchscreen", false, val -> control.setInput(!val ? new DesktopInput() : new MobileInput()));
            if(Core.settings.getBool("touchscreen")){
                control.setInput(new MobileInput());
            }
        }*/

        game.checkPref("communityservers", true, val -> {
            defaultServers.clear();
            if(val){
                JoinDialog.fetchServers();
            }
        });

        game.checkPref("savecreate", true);
        game.checkPref("blockreplace", true);
        game.checkPref("conveyorpathfinding", true);
        game.checkPref("hints", true);
        game.checkPref("localfunnel", false, enabled -> orbital.game.metrics.FunnelTracker.open());
        game.pref(new SettingsTable.Setting("tutorialreplay"){
            @Override
            public void add(SettingsTable table){
                table.button(this.title, Icon.refresh, () -> {
                    orbital.ui.MenuTutorial.replayAll();
                    ui.hints.replayCampaignGuidance();
                    ui.showInfoFade("@setting.tutorialreplay.done");
                }).size(280f, 54f).left().padTop(6f);
                table.row();
            }
        });

        if(!mobile){
            game.checkPref("backgroundpause", true);
            game.checkPref("buildautopause", false);
            game.checkPref("distinctcontrolgroups", true);
        }

        game.checkPref("doubletapmine", false);


        if(steam){
            game.sliderPref("playerlimit", 16, 2, 32, i -> {
                platform.updateLobby();
                return i + "";
            });
        }
    }

    /** Sound category rows (music toggle and volumes). */
    private void addSoundSettings(){
        sound.checkPref("alwaysmusic", false);
        sound.sliderPref("musicvol", 100, 0, 100, 1, i -> i + "%");
        sound.sliderPref("sfxvol", 100, 0, 100, 1, i -> i + "%");
        sound.sliderPref("ambientvol", 100, 0, 100, 1, i -> i + "%");
        //microphone of the push-to-talk voice chat: the system default or one pinned device (see VoiceChat)
        sound.pref(new SettingsTable.Setting("voicemic"){
            @Override
            public void add(SettingsTable table){
                String label = this.title;
                TextButton button = table.button(label, SettingsMenuDialog.this::showMicrophoneDialog).size(340f, 64f).left().padTop(6f).get();
                button.getLabel().setWrap(true);
                button.update(() -> button.setText(label + ":\n[lightgray]" + microphoneLabel()));
                table.row();
            }
        });
    }

    /** Name of the microphone voice chat captures from: the pinned device (even while unplugged) or the system default. */
    private static String microphoneLabel(){
        String id = orbital.net.VoiceChat.micId();
        if(id.isEmpty()) return bundle.get("voice.mic.default");
        String name = orbital.net.VoiceChat.micName();
        return name.isEmpty() ? id : name;
    }

    /** Microphone picker; the device list is read again every time it opens. */
    private void showMicrophoneDialog(){
        BaseDialog dialog = new BaseDialog("@setting.voicemic.name");
        dialog.addCloseButton();
        Seq<String[]> mics = platform.microphones();
        String current = orbital.net.VoiceChat.micId();
        float width = Math.min(Core.graphics.getWidth() / Scl.scl() - 60f, 440f);
        float rowHeight = DesktopLayout.s(54f);
        dialog.cont.pane(p -> {
            p.defaults().size(DesktopLayout.active() ? DesktopLayout.s(width) : width, rowHeight).padBottom(DesktopLayout.s(4f));
            p.button("@voice.mic.default", Styles.flatTogglet, () -> {
                orbital.net.VoiceChat.setMic("", "");
                dialog.hide();
            }).checked(b -> current.isEmpty());
            p.row();
            for(String[] mic : mics){
                p.button(mic[1], Styles.flatTogglet, () -> {
                    orbital.net.VoiceChat.setMic(mic[0], mic[1]);
                    dialog.hide();
                }).checked(b -> mic[0].equals(current));
                p.row();
            }
            //the pinned device is unplugged: keep showing it, capture uses the default until it is back
            if(!current.isEmpty() && !mics.contains(mic -> mic[0].equals(current))){
                p.button(bundle.format("voice.mic.disconnected", microphoneLabel()), Styles.flatTogglet, () -> {})
                    .checked(b -> true).disabled(true);
                p.row();
            }
            if(mics.isEmpty()){
                p.add("@voice.mic.none").color(Color.lightGray).wrap().labelAlign(Align.center);
                p.row();
            }
        }).growY();
        dialog.show();
    }

    /** Construction category rows (classic build menu opt-in, Novidades enemy-building tools). */
    private void addConstructionSettings(){
        //the classic fixed build menu is opt-in; the command tablet is the default interface
        constructions.checkPref(BuildMenuPreference.oldMenuKey, false);
        //the enemy-building tools of the Novidades mode are off unless explicitly enabled
        constructions.checkPref(orbital.game.EnemyBuildTool.enemyBuildMenuKey, false, val -> {
            if(!val) orbital.game.EnemyBuildTool.disarmStructureTools();
        });
    }

    public void exportData(Fi file) throws IOException{
        Seq<Fi> files = new Seq<>();
        files.add(Core.settings.getSettingsFile());
        files.addAll(customMapDirectory.list());
        files.addAll(saveDirectory.list());
        files.addAll(modDirectory.list());
        files.addAll(assetCacheDirectory.list()); //important for saves
        String base = Core.settings.getDataDirectory().path();

        //add directories
        for(Fi other : files.copy()){
            Fi parent = other.parent();
            while(!files.contains(parent) && !parent.equals(settings.getDataDirectory())){
                files.add(parent);
            }
        }

        try(OutputStream fos = file.write(false, 2048); ZipOutputStream zos = new ZipOutputStream(fos)){
            for(Fi add : files){
                String path = add.path().substring(base.length());
                if(add.isDirectory()) path += "/";
                //fix trailing / in path
                path = path.startsWith("/") ? path.substring(1) : path;
                zos.putNextEntry(new ZipEntry(path));
                if(!add.isDirectory()){
                    try(var stream = add.read()){
                        Streams.copy(stream, zos);
                    }
                }
                zos.closeEntry();
            }
        }
    }

    public void importData(Fi file){
        Fi dest = Core.files.local("zipdata.zip");
        file.copyTo(dest);
        Fi zipped = new ZipFi(dest);

        Fi base = Core.settings.getDataDirectory();
        if(!zipped.child("settings.bin").exists()){
            throw new IllegalArgumentException("Not valid save data.");
        }

        //delete old saves so they don't interfere
        saveDirectory.deleteDirectory();

        //clear old assets cache
        assetCacheDirectory.deleteDirectory();

        //purge existing tmp data, keep everything else
        tmpDirectory.deleteDirectory();

        zipped.walk(f -> f.copyTo(base.child(f.path())));
        dest.delete();

        //clear old data
        settings.clear();
        //load data so it's saved on exit
        settings.load();
    }

    private void back(){
        rebuildMenu();
        prefs.clearChildren();
        prefs.add(menu);
        title.setText(bundle.get("settings", "Settings"));
    }

    private void visible(int index){
        prefs.clearChildren();

        Seq<Table> tables = new Seq<>();
        tables.addAll(game, constructions, graphics, advancedgraphics, sound, dev);
        for(var custom : categories){
            tables.add(custom.table);
        }

        prefs.add(tables.get(index));

        //the in-dialog submenus used to keep the "Settings" title, while the submenus that
        //open their own dialog had a title of their own; show the category consistently
        String[] keys = {"settings.game", "settings.constructions", "settings.graphics",
            "settings.advancedgraphics", "settings.sound", "settings.dev"};
        title.setText(index < keys.length ? bundle.get(keys[index]) : bundle.get("settings", "Settings"));
    }

    @Override
    public void addCloseButton(){
        TextButton backButton = buttons.button("@back", Icon.left, () -> {
            if(prefs.getChildren().first() != menu){
                back();
            }else{
                hide();
            }
        }).size(DesktopLayout.s(210f), DesktopLayout.s(64f)).get();
        if(DesktopLayout.active()){
            DesktopLayout.scaleButton(backButton, DesktopLayout.scale(), DesktopLayout.s(34f));
        }

        keyDown(key -> {
            if(key == KeyCode.escape || key == KeyCode.back){
                if(prefs.getChildren().first() != menu){
                    back();
                }else{
                    //next frame, like Dialog.closeOnBack(): hiding during this key event left the
                    //menu with no dialog in the same frame, so Control saw the same Back press as
                    //"Back on the main menu" and sent the Android app to the background
                    Core.app.post(this::hide);
                }
            }
        });
    }

    public interface StringProcessor{
        String get(int i);
    }

    public static class SettingsCategory{
        public String name;
        public @Nullable Drawable icon;
        public Cons<SettingsTable> builder;
        public SettingsTable table;

        public SettingsCategory(String name, Drawable icon, Cons<SettingsTable> builder){
            this.name = name;
            this.icon = icon;
            this.builder = builder;

            table = new SettingsTable();
            builder.get(table);
        }
    }

    public static class SettingsTable extends Table{
        protected Seq<Setting> list = new Seq<>();

        public SettingsTable(){
            left();
        }

        public Seq<Setting> getSettings(){
            return list;
        }

        /** The one column width every setting row uses, so labels and controls line up on every page. */
        float rowWidth(){
            if(DesktopLayout.active()) return Mathf.clamp(DesktopLayout.width() - 220f, 620f, 1120f);
            return Math.min(Core.graphics.getWidth() / 1.2f / Scl.scl(1f), 500f);
        }

        public void pref(Setting setting){
            list.add(setting);
            rebuild();
        }

        public SliderSetting sliderPref(String name, int def, int min, int max, StringProcessor s){
            return sliderPref(name, def, min, max, 1, s);
        }

        public SliderSetting sliderPref(String name, int def, int min, int max, int step, StringProcessor s){
            return sliderPref(name, def, min, max, step, s, null);
        }

        public SliderSetting sliderPref(String name, int def, int min, int max, StringProcessor s, Intc changed){
            return sliderPref(name, def, min, max, 1, s, changed);
        }

        public SliderSetting sliderPref(String name, int def, int min, int max, int step, StringProcessor s, Intc changed){
            SliderSetting res;
            list.add(res = new SliderSetting(name, def, min, max, step, s, changed));
            settings.defaults(name, def);
            rebuild();
            return res;
        }

        public void checkPref(String name, boolean def){
            list.add(new CheckSetting(name, def, null));
            settings.defaults(name, def);
            rebuild();
        }

        public void checkPref(String name, boolean def, Boolc changed){
            list.add(new CheckSetting(name, def, changed));
            settings.defaults(name, def);
            rebuild();
        }

        public void textPref(String name, String def){
            list.add(new TextSetting(name, def, null));
            settings.defaults(name, def);
            rebuild();
        }

        public void textPref(String name, String def, Cons<String> changed){
            list.add(new TextSetting(name, def, changed));
            settings.defaults(name, def);
            rebuild();
        }

        public void areaTextPref(String name, String def){
            list.add(new AreaTextSetting(name, def, null));
            settings.defaults(name, def);
            rebuild();
        }

        public void areaTextPref(String name, String def, Cons<String> changed){
            list.add(new AreaTextSetting(name, def, changed));
            settings.defaults(name, def);
            rebuild();
        }

        /**
         * Preference that stores one value out of a fixed set of strings, shown as a row of
         * mutually exclusive buttons. The label of each option is read from
         * {@code setting.<name>.<value>}, and {@code status}, when given, is rendered below the
         * row and re-evaluated every frame.
         */
        public static class OptionsSetting extends Setting{
            String def;
            Seq<String> values;
            @Nullable Cons<String> changed;
            @Nullable Prov<String> status;

            public OptionsSetting(String name, String def, String[] values, @Nullable Cons<String> changed){
                this(name, def, values, changed, null);
            }

            public OptionsSetting(String name, String def, String[] values, @Nullable Cons<String> changed, @Nullable Prov<String> status){
                super(name);
                this.def = def;
                this.values = Seq.with(values);
                this.changed = changed;
                this.status = status;
                settings.defaults(name, def);
            }

            @Override
            public void add(SettingsTable table){
                //same title row as the sliders: a growX label anchored left at the column edge
                Table content = new Table();
                content.add(title, Styles.outlineLabel).left().growX().wrap();
                addDesc(table.add(content).left().width(table.rowWidth()).get());
                table.row();

                //one nested table per row, added to the grid exactly once: adding it a second
                //time (table.add after table.table) left a phantom cell that shifted the buttons
                //right, and a fixed 180f per option overflowed the pane in portrait anyway.
                //Buttons now share the row width equally.
                Table options = table.table().left().width(table.rowWidth()).padTop(DesktopLayout.s(3f)).get();
                ButtonGroup<TextButton> group = new ButtonGroup<>();
                //equal fixed shares, not growX: growX distributed only the leftover space, so
                //each button kept its own text width and the row looked uneven
                float gap = values.size > 1 ? DesktopLayout.s(6f) : 0f;
                float buttonWidth = (table.rowWidth() - gap * (values.size - 1)) / values.size;
                for(int i = 0; i < values.size; i++){
                    String value = values.get(i);
                    boolean last = i == values.size - 1;
                    TextButton button = new TextButton(bundle.get("setting." + name + "." + value), Styles.flatTogglet);
                    button.clicked(() -> {
                        boolean modified = !value.equals(settings.getString(name, def));
                        settings.put(name, value);
                        if(changed != null && modified){
                            changed.get(value);
                        }
                    });
                    float share = buttonWidth + (last ? 0f : gap);
                    options.add(button).group(group).update(b -> b.setChecked(value.equals(settings.getString(name, def)))).width(share).minWidth(share).maxWidth(share).height(DesktopLayout.s(45f)).padRight(last ? 0f : gap);
                }
                addDesc(options);
                table.row();

                if(status != null){
                    //the stored value is a request: Vulkan only renders when a complete backend for
                    //it exists, so the row also says what the current selection will actually do.
                    Label current = new Label(status.get(), Styles.outlineLabel);
                    current.setWrap(true);
                    table.add(current).left().growX().padTop(6f).update(label -> label.setText(status.get()));
                    table.row();
                }
            }
        }

        /**
         * Preference backed by a dropdown-style button. The stored value and its visible label
         * are separate, so dynamic values such as display resolutions do not need one bundle key
         * per option.
         */
        public static class DropdownSetting extends Setting{
            String def;
            Seq<String> values;
            Seq<String> labels;
            @Nullable Cons<String> changed;

            public DropdownSetting(String name, String def, String[] values, String[] labels, @Nullable Cons<String> changed){
                super(name);
                this.def = def;
                this.values = Seq.with(values);
                this.labels = Seq.with(labels);
                this.changed = changed;
                settings.defaults(name, def);
            }

            @Override
            public void add(SettingsTable table){
                Table content = new Table();
                content.add(title, Styles.outlineLabel).left().growX().wrap();
                addDesc(table.add(content).left().width(table.rowWidth()).get());
                table.row();

                TextButton button = new TextButton(label(currentValue()), Styles.flatt);
                button.clicked(() -> showOptions(button));
                addDesc(table.add(button).left().width(table.rowWidth()).height(DesktopLayout.s(45f)).padTop(DesktopLayout.s(3f)).get());
                table.row();
            }

            private void showOptions(TextButton button){
                BaseDialog dialog = new BaseDialog(title);
                dialog.cont.pane(p -> {
                    p.defaults().size(DesktopLayout.s(300f), DesktopLayout.s(45f)).left();
                    for(int i = 0; i < values.size; i++){
                        String value = values.get(i);
                        p.button(labels.get(i), Styles.flatTogglet, () -> {
                            select(value);
                            button.setText(label(value));
                            dialog.hide();
                        }).checked(value.equals(currentValue())).row();
                    }
                });
                dialog.addCloseButton();
                dialog.show();
            }

            private void select(String value){
                boolean modified = !value.equals(currentValue());
                settings.put(name, value);
                if(changed != null && modified) changed.get(value);
            }

            private String currentValue(){
                return settings.getString(name, def);
            }

            private String label(String value){
                int index = values.indexOf(value);
                return index < 0 ? values.isEmpty() ? value : labels.first() : labels.get(index);
            }
        }

        public void rebuild(){
            clearChildren();

            for(Setting setting : list){
                setting.add(this);
            }

            button(bundle.get("settings.reset", "Reset to Defaults"), () -> {
                for(Setting setting : list){
                    if(setting.name == null || setting.title == null) continue;
                    settings.remove(setting.name);
                }
                rebuild();
            }).margin(DesktopLayout.s(14f)).width(DesktopLayout.s(240f)).height(DesktopLayout.s(52f))
                .pad(DesktopLayout.s(6f)).left();
            if(DesktopLayout.active()){
                DesktopLayout.scaleLabels(this, DesktopLayout.scale());
            }
        }

        public abstract static class Setting{
            public String name;
            public String title;
            public @Nullable String description;

            public Setting(String name){
                this.name = name;
                String winkey = "setting." + name + ".name.windows";
                title = OS.isWindows && bundle.has(winkey) ? bundle.get(winkey) : bundle.get("setting." + name + ".name", name);
                description = bundle.getOrNull("setting." + name + ".description");
            }

            public abstract void add(SettingsTable table);

            public void addDesc(Element elem){
                ui.addDescTooltip(elem, description);
            }
        }

        public static class CheckSetting extends Setting{
            boolean def;
            Boolc changed;

            public CheckSetting(String name, boolean def, Boolc changed){
                super(name);
                this.def = def;
                this.changed = changed;
            }

            @Override
            public void add(SettingsTable table){
                //Use the shared row width, like every other setting row. The old cell only had a
                //minWidth, so a long label grew the cell (and the whole table) past the
                //pane and was cut off by the screen edge.
                float rowWidth = table.rowWidth();
                //Button overhead: 10f margin on each side, 32f icon, 8f padRight, -4f padLeft.
                float labelWidth = rowWidth - 56f;
                Table box = Elems.check(title, () -> settings.getBool(name), value -> {
                    settings.put(name, value);
                    if(changed != null){
                        changed.get(value);
                    }
                }, labelWidth);

                addDesc(table.add(box).width(rowWidth).fillX().minHeight(DesktopLayout.s(mobile ? 58f : 45f)).left().padTop(DesktopLayout.s(mobile ? 10f : 7f)).get());
                table.row();
            }
        }

        public static class SliderSetting extends Setting{
            int def, min, max, step;
            StringProcessor sp;
            Intc changed;

            public SliderSetting(String name, int def, int min, int max, int step, StringProcessor s, Intc changed){
                super(name);
                this.def = def;
                this.min = min;
                this.max = max;
                this.step = step;
                this.sp = s;
                this.changed = changed;
            }

            @Override
            public void add(SettingsTable table){
                Slider slider = new Slider(min, max, step, false);

                slider.setValue(settings.getInt(name));

                Label value = new Label("", Styles.outlineLabel);
                Table content = new Table();
                //Title and value used to share one row: a long translated title wrapped onto two
                //lines and the value was painted on top of the second line. Give the title its own
                //row and the value its own right-aligned row below it.
                content.add(title, Styles.outlineLabel).left().growX().wrap().row();
                content.add(value).right().padLeft(10f);
                content.margin(DesktopLayout.s(3f), DesktopLayout.s(33f), DesktopLayout.s(3f), DesktopLayout.s(33f));
                content.touchable = Touchable.disabled;

                slider.changed(() -> {
                    settings.put(name, (int)slider.getValue());
                    value.setText(sp.get((int)slider.getValue()));
                    if(changed != null) changed.get((int)slider.getValue());
                });

                slider.change();

                //A stack draws both children over the same rect, so the value label and the slider
                //knob fought for the same pixels. Give each its own row: title/value above, the
                //slider track below. The label table stays non-touchable so dragging the slider
                //still works through it.
                Table row = new Table();
                float rowWidth = table.rowWidth();
                row.add(content).growX().row();
                row.add(slider).growX().padTop(DesktopLayout.s(2f));
                addDesc(table.add(row).width(rowWidth).left().padTop(DesktopLayout.s(4f)).get());
                table.row();
            }
        }

        public static class TextSetting extends Setting{
            String def;
            Cons<String> changed;

            public TextSetting(String name, String def, Cons<String> changed){
                super(name);
                this.def = def;
                this.changed = changed;
            }

            @Override
            public void add(SettingsTable table){
                TextField field = new TextField();

                field.update(() -> field.setText(settings.getString(name)));

                field.changed(() -> {
                    settings.put(name, field.getText());
                    if(changed != null){
                        changed.get(field.getText());
                    }
                });

                Table prefTable = table.table().left().width(table.rowWidth()).padTop(DesktopLayout.s(3f)).get();
                prefTable.add(field).growX().minHeight(DesktopLayout.s(34f));
                prefTable.label(() -> title);
                addDesc(prefTable);
                table.row();
            }
        }

        public static class AreaTextSetting extends TextSetting{
            public AreaTextSetting(String name, String def, Cons<String> changed){
                super(name, def, changed);
            }

            @Override
            public void add(SettingsTable table){
                TextArea area = new TextArea("");
                area.setPrefRows(5);

                area.update(() -> {
                    area.setText(settings.getString(name));
                    area.setWidth(table.getWidth());
                });

                area.changed(() -> {
                    settings.put(name, area.getText());
                    if(changed != null){
                        changed.get(area.getText());
                    }
                });

                addDesc(table.label(() -> title).left().padTop(3f).get());
                table.row().add(area).left().width(table.rowWidth());
                table.row();
            }
        }
    }
}

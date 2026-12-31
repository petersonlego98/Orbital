package orbital.ui.fragments;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.actions.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.core.*;
import orbital.game.EventType.*;
import orbital.game.TestNewFeaturesMode;
import orbital.game.BattleRoyaleMode;
import orbital.gen.*;
import orbital.ui.*;
import orbital.ui.dialogs.BattleRoyalePreSetupDialog;
import orbital.ui.dialogs.MobaDialog;
import orbital.ui.dialogs.VilaDialog;
import orbital.ui.dialogs.FounderDialog;

import static orbital.Vars.*;

public class MenuFragment{
    private Table container, submenu;
    private Button currentMenu;
    private Seq<MenuButton> customButtons = new Seq<>();
    public Seq<MenuButton> desktopButtons = null;
    private boolean serviceButtonsAdded;
    /** Icon size shared by every desktop menu button. */
    private static final float menuIconSize = 26f;

    public void build(Group parent){
        Group group = new WidgetGroup();
        group.setFillParent(true);
        group.visible(() -> !ui.editor.isShown());
        parent.addChild(group);

        parent = group;

        //first visits: "tap here" on Batalha Real, later on Mapa Estelar (see MenuTutorial)
        MenuTutorial.install();

        //platform overlays are shared by both the desktop and touch menu layouts
        if(!serviceButtonsAdded){
            serviceButtonsAdded = true;
            if(service.hasAchievementsUI()){
                addButton("@pgs.achievements", Icon.info, service::showAchievements);
            }
            if(service.hasLeaderboardsUI()){
                addButton("@pgs.leaderboards", Icon.book, service::showLeaderboards);
            }
        }

        parent.fill((x, y, w, h) -> OrbitalTheme.renderBackdrop());

        parent.fill(c -> {
            c.pane(Styles.noBarPane, cont -> {
                container = cont;
                cont.name = "menu container";

                if(!mobile){
                    c.left();
                    buildDesktop();
                    Events.on(ResizeEvent.class, event -> buildDesktop());
                }else{
                    buildMobile();
                    Events.on(ResizeEvent.class, event -> buildMobile());
                }
            }).with(pane -> {
                pane.setOverscroll(false, false);
            }).grow();
        });

        parent.fill(c -> c.bottom().right().marginBottom(16f).marginRight(16f)
            .button(Icon.discord, Styles.emptyi, 30f, ui.discord::show)
            .visible(() -> !ui.consolefrag.shown()).tooltip("@discord").size(56f).name("discord"));

        //info icon
        if(mobile){
            parent.fill(c -> {
                c.bottom().left().marginBottom(16f).marginLeft(16f);
                if(orbital.Vars.debugBuild){
                    c.button(Icon.units, Styles.emptyi, 30f, () -> checkPlay(() -> new MobaDialog().open()))
                        .size(56f).left().name("moba-debug").row();
                    c.button(Icon.terrain, Styles.emptyi, 30f, () -> checkPlay(() -> new VilaDialog().open()))
                        .size(56f).left().name("vila-debug").tooltip("Vila Orbital").row();
                }
                c.button(Icon.terminal, Styles.emptyi, 30f, ui.consolefrag::toggleMobile)
                    .visible(() -> !ui.consolefrag.shown() && Core.settings.getBool("console")).size(56f).left().row();

                c.table(row -> {
                    row.button(Icon.info, Styles.emptyi, 30f, ui.about::show).size(56f).name("info");
                    row.button(Icon.star, Styles.emptyi, 30f, () -> new FounderDialog().show())
                        .size(56f).name("founder-preview").tooltip("@founder.preview");
                }).visible(() -> !ui.consolefrag.shown());
            });
        }else if(becontrol.active()){
            parent.fill(c -> c.bottom().right().button("@be.check", Icon.refresh, () -> {
                ui.loadfrag.show();
                becontrol.checkUpdate(result -> {
                    ui.loadfrag.hide();
                    if(!result){
                        ui.showInfo("@be.noupdates");
                    }
                });
            }).size(200, 60).name("becheck").update(t -> {
                t.getLabel().setColor(becontrol.isUpdateAvailable() ? Tmp.c1.set(OrbitalTheme.silver).lerp(OrbitalTheme.cyan, Mathf.absin(5f, 1f)) : OrbitalTheme.silver);
            }));
        }

        parent.fill((x, y, w, h) -> {
            float center = (Core.graphics.getWidth() + Core.scene.marginLeft - Core.scene.marginRight) / 2f;
            float top = Core.graphics.getHeight() - Core.scene.marginTop - Scl.scl(12f);
            if(Core.settings.getBool("macnotch")){
                top -= Scl.scl(macNotchHeight);
            }

            float logoHeight = logoHeight(), logoWidth = logoWidth();
            if(OrbitalTheme.wordmark() != null){
                //feathered + additive: the key-art rectangle behind the letters melts into the
                //backdrop instead of showing as a hard-edged box
                OrbitalTheme.drawMenuWordmark(center - logoWidth / 2f, top - logoHeight, logoWidth, logoHeight);
            }else{
                Draw.color();
                Draw.rect(menuLogo(), center, top - logoHeight / 2f, logoWidth, logoHeight);
            }
            float badge = Math.min(Scl.scl(19f), logoHeight * .2f);
            if(center + logoWidth * .5f + badge * 6f < Core.graphics.getWidth() - Core.scene.marginRight){
                orbital.graphics.FounderLivery.insignia(center + logoWidth * .5f + badge * 3.6f,
                    top - logoHeight / 2f, badge);
            }else if(top - logoHeight - badge * 2.5f > Core.graphics.getHeight() * .65f){
                orbital.graphics.FounderLivery.insignia(center + badge * .65f,
                    top - logoHeight - badge * 1.25f, badge);
            }
        }).touchable = Touchable.disabled;
        if(orbital.ui.dialogs.LumenPreview.enabled){
            parent.fill(c -> c.top().right().margin(14f)
                .button("Prévia do universo", Icon.planet, () -> new orbital.ui.dialogs.LumenPreview().show())
                .height(48f).pad(4f).name("lumen-preview"));
        }
    }

    /** The wordmark cut from the key art, falling back to the atlas logo when the texture is missing. */
    private TextureRegion menuLogo(){
        TextureRegion themed = OrbitalTheme.wordmark();
        return themed != null ? themed : Core.atlas.find("logo");
    }

    /** Logo width in screen units, capped so the menu fits on short windows. */
    private float logoWidth(){
        TextureRegion logo = menuLogo();
        float availableWidth = Core.graphics.getWidth() - Core.scene.marginLeft - Core.scene.marginRight - Scl.scl(20f);
        float width = Math.min(logo.width * Scl.scl(1f) * logo.scale, Math.max(0f, availableWidth));
        //the wordmark is a wide banner, so it needs a taller cap than the old compact logo
        float maxHeight = (Core.graphics.getHeight() - Core.scene.marginTop) * (OrbitalTheme.wordmark() != null ? 0.17f : 0.13f);
        if(maxHeight > 0f){
            width = Math.min(width, maxHeight * logo.width / logo.height);
        }
        return width;
    }

    private float logoHeight(){
        TextureRegion logo = menuLogo();
        return logoWidth() * logo.height / logo.width;
    }

    private void buildMobile(){
        container.clear();
        container.name = "buttons";
        //The pane's viewport is measured in scene units, and Scl.scl(1) is how many pixels one
        //unit takes. Sizing the content with the raw pixel size made it grow relative to the
        //viewport as UI scaling increases, which pushed the second row of buttons off-screen.
        container.setSize(Core.graphics.getWidth() / Scl.scl(1f), Core.graphics.getHeight() / Scl.scl(1f));

        //Petrônio and Minerais are database entries, not game modes: they are reached from
        //the info corner, so the main menu keeps only what can actually be played or opened.
        MobileButton
            starmap = new MobileButton(Icon.planet, "@starmap", () -> {
                MenuTutorial.pressed(MenuTutorial.starmapName);
                checkPlay(ui.planet::show);
            }),
            expedition = new MobileButton(Icon.terrain, "Expedição", () -> checkPlay(ui.expedition::show)),
            testFeatures = new MobileButton(Icon.terrain, "Novidades", () -> checkPlay(TestNewFeaturesMode::start)),
            tools = new MobileButton(Icon.settings, "@settings", ui.settings::show),
            battle = new MobileButton(Icon.units, "@mode.battleRoyale.name", () -> {
                MenuTutorial.pressed(MenuTutorial.battleName);
                checkPlay(() -> new BattleRoyalePreSetupDialog().show());
            }),
            exit = new MobileButton(Icon.exit, "@quit", () -> Core.app.exit()),
            about = new MobileButton(Icon.info, "@about.button", ui.about::show);
        starmap.name = MenuTutorial.starmapName;
        battle.name = MenuTutorial.battleName;

        //Four corners of an X, centred in the space left below the wordmark. The logo keeps
        //the top of the screen, and the expanding rows above/below keep this block centred.
        float logoArea = logoHeight() / Scl.scl(1f);
        float size = 120f;
        float gap = 14f;

        //A horizontal screen is short and wide: the same buttons in a single row, so they stay
        //large and centred instead of two rows squeezed under the wordmark.
        boolean wide = !Core.graphics.isPortrait();

        Table grid = new Table();
        grid.defaults().size(size).pad(gap / 2f);
        grid.add(testFeatures).left();
        grid.add(battle).center();
        grid.add(starmap).right();
        if(!wide) grid.row();
        grid.add(tools).left();
        grid.add(expedition).center();
        grid.add(ios ? about : exit).right();

        //Saved custom buttons keep their old slot, centred under the mode buttons: one per row on a
        //vertical screen, side by side on a horizontal one, where stacking them runs out of height.
        Table extras = new Table();
        extras.defaults().size(size).pad(gap / 2f);
        for(MobileButton button : customButtons.map(b -> new MobileButton(b.icon, b.text, b.runnable == null ? () -> {} : b.runnable))){
            if(wide){
                extras.add(button);
            }else{
                grid.row();
                grid.add(button).center().colspan(3);
            }
        }
        if(wide && extras.hasChildren()){
            grid.row();
            grid.add(extras).center().colspan(6).size(extras.getChildren().size * (size + gap), size + gap).pad(0f);
        }

        container.top();
        container.add().height(logoArea + 8f).growX().row();
        container.add().expandY().row();
        container.add(grid).center().row();
        container.add().expandY();
    }

    private void buildDesktop(){
        container.clear();
        currentMenu = null;
        //same as buildMobile: keep the content in units so it tracks the pane's viewport
        container.setSize(Core.graphics.getWidth() / Scl.scl(1f), Core.graphics.getHeight() / Scl.scl(1f));

        //"Configurações" used to wrap into "Configu-rações" at 230f. A little extra width keeps
        //every translated menu label on a single line without changing the button layout.
        float width = 252f;

        container.left();
        container.add().width(Core.graphics.getWidth() / (10f * Scl.scl(1f)));
        float[] btnH = {70f};
        container.table(t -> {
            t.defaults().width(width);
            t.name = "buttons";

            if(desktopButtons == null){
                desktopButtons = Seq.with(
                    new MenuButton("@play", Icon.play,
                        new MenuButton("@starmap", Icon.planet, () -> checkPlay(ui.planet::show)).name(MenuTutorial.starmapName),
                        new MenuButton("Expedição asteroidária", Icon.terrain, () -> checkPlay(ui.expedition::show)),
                        new MenuButton("@mode.testfeatures.name", Icon.terrain, () -> checkPlay(TestNewFeaturesMode::start)),
                        new MenuButton("@mode.battleRoyale.name", Icon.units,
                            () -> checkPlay(() -> new BattleRoyalePreSetupDialog().show())).name(MenuTutorial.battleName),
                        //MOBA is still in development: debug builds only, hidden from release
                        orbital.Vars.debugBuild ? new MenuButton("@mode.moba.name", Icon.units,
                            () -> checkPlay(() -> new MobaDialog().open())) : null,
                        orbital.Vars.debugBuild ? new MenuButton("Vila Orbital", Icon.terrain,
                            () -> checkPlay(() -> new VilaDialog().open())) : null,
                        new MenuButton("@joingame", Icon.add, () -> checkPlay(ui.join::show)),
                        new MenuButton("@customgame", Icon.terrain, () -> checkPlay(ui.custom::show)),
                        new MenuButton("@loadgame", Icon.download, () -> checkPlay(ui.load::show))
                    ).name(MenuTutorial.playName),
                    new MenuButton("@database.button", Icon.menu,
                        new MenuButton("@database", Icon.book, ui.database::show),
                        new MenuButton("@petronio.button", Icon.terrain, ui.petronio::show),
                        new MenuButton("@minerals.button", Icon.terrain, ui.minerals::show),
                        new MenuButton("@founder.preview", Icon.star, () -> new FounderDialog().show()),
                        new MenuButton("@about.button", Icon.info, ui.about::show)
                    ),
                    steam ? new MenuButton("@workshop", Icon.steam, platform::openWorkshop) : null,
                    new MenuButton("@settings", Icon.settings, ui.settings::show)
                );
            }

            //short landscape screens: shrink the rows so the whole column fits under the
            //wordmark instead of running behind it (the spacer row reserves the logo's height)
            int rows = desktopButtons.count(b -> b != null) + customButtons.size + 1;
            float logoH = logoHeight() / Scl.scl(1f);
            float availH = Core.graphics.getHeight() / Scl.scl(1f) - logoH - 24f;
            btnH[0] = Math.min(70f, Math.max(44f, availH / Math.max(1, rows)));
            t.defaults().height(btnH[0]);
            t.add().height(logoH + 12f).row();

            buttons(t, desktopButtons.toArray(MenuButton.class));
            buttons(t, customButtons.toArray(MenuButton.class));
            buttons(t, new MenuButton("@quit", Icon.exit, Core.app::exit));
        }).width(width).growY();

        container.table(t -> {
            submenu = t;
            t.name = "submenu";
            t.color.a = 0f;
            t.top();
            t.defaults().width(width).height(btnH[0]);
            t.visible(() -> !t.getChildren().isEmpty());

        }).width(width).growY();
    }

    private void checkPlay(Runnable run){
        if(!mods.hasContentErrors()){
            run.run();
        }else{
            ui.showInfo("@mod.noerrorplay");
        }
    }

    private void fadeInMenu(){
        submenu.clearActions();
        submenu.actions(Actions.alpha(1f, 0.15f, Interp.fade));
    }

    private void fadeOutMenu(){
        //nothing to fade out
        if(submenu.getChildren().isEmpty()){
            return;
        }

        submenu.clearActions();
        submenu.actions(Actions.alpha(1f), Actions.alpha(0f, 0.2f, Interp.fade), Actions.run(() -> submenu.clearChildren()));
    }

    private void buttons(Table t, MenuButton... buttons){
        for(MenuButton b : buttons){
            if(b == null) continue;
            Button[] out = {null};
            //fixed icon size: each icon used its own imageSize, so "Jogar" looked smaller than the rest
            out[0] = t.button(b.text, b.icon, OrbitalTheme.menuButton(), menuIconSize, () -> {
                if(currentMenu == out[0]){
                    currentMenu = null;
                    fadeOutMenu();
                }else{
                    if(b.submenu != null && b.submenu.any()){
                        currentMenu = out[0];
                        submenu.clearChildren();
                        fadeInMenu();
                        //correctly offset the button
                        submenu.add().height((Core.graphics.getHeight() - Core.scene.marginTop - Core.scene.marginBottom - out[0].getY(Align.topLeft)) / Scl.scl(1f));
                        submenu.row();
                        buttons(submenu, b.submenu.toArray());
                    }else{
                        currentMenu = null;
                        fadeOutMenu();
                        //ends the menu highlight before the flow it points at starts its own
                        MenuTutorial.pressed(b.name);
                        b.runnable.run();
                    }
                }
            }).marginLeft(11f).get();
            if(b.name != null) out[0].name = b.name;
            //long submenu labels (e.g. "@mode.testfeatures.name") must wrap inside the
            //fixed-width column instead of drawing past its edge
            TextButton tb = (TextButton)out[0];
            tb.getLabel().setWrap(true);
            //labels start at the same x after the icon instead of each one centred on its own
            tb.getLabel().setAlignment(Align.left);
            tb.getLabelCell().growX().padLeft(14f);
            out[0].update(() -> out[0].setChecked(currentMenu == out[0]));
            t.row();
        }
    }

    /** Adds a custom button to the menu. */
    public void addButton(String text, Drawable icon, Runnable callback){
        addButton(new MenuButton(text, icon, callback));
    }

    /** Adds a custom button to the menu. */
    public void addButton(String text, Runnable callback){
        addButton(text, Styles.none, callback);
    }

    /**
     * Adds a custom button to the menu.
     * If {@link MenuButton#submenu} is null or the player is on mobile, {@link MenuButton#runnable} is invoked on click.
     * Otherwise, {@link MenuButton#submenu} is shown.
     */
    public void addButton(MenuButton button){
        customButtons.add(button);
    }

    /** Represents a menu button definition. */
    public static class MenuButton{
        public final Drawable icon;
        public final String text;
        /** Runnable ran when the button is clicked. Ignored on desktop if {@link #submenu} is not null. */
        public final Runnable runnable;
        /** Submenu shown when this button is clicked. Used instead of {@link #runnable} on desktop. */
        public final @Nullable Seq<MenuButton> submenu;
        /** {@link Element#name} given to the desktop button (tutorial targets), or null. */
        public @Nullable String name;

        /** Sets {@link #name}; returns this button. */
        public MenuButton name(String name){
            this.name = name;
            return this;
        }

        /** Constructs a simple menu button, which behaves the same way on desktop and mobile. */
        public MenuButton(String text, Drawable icon, Runnable runnable){
            this.icon = icon;
            this.text = text;
            this.runnable = runnable;
            this.submenu = null;
        }

        /** Constructs a button that runs the runnable when clicked on mobile or shows the submenu on desktop. */
        public MenuButton(String text, Drawable icon, Runnable runnable, MenuButton... submenu){
            this.icon = icon;
            this.text = text;
            this.runnable = runnable;
            this.submenu = submenu != null ? Seq.with(submenu) : null;
        }

        /** Comstructs a desktop-only button; used internally. */
        MenuButton(String text, Drawable icon, MenuButton... submenu){
            this.icon = icon;
            this.text = text;
            this.runnable = () -> {};
            this.submenu = submenu != null ? Seq.with(submenu) : null;
        }
    }
}

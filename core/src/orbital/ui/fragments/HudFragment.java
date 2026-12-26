package orbital.ui.fragments;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.Position;
import arc.scene.*;
import arc.scene.actions.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.ImageButton.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.*;
import orbital.annotations.Annotations.*;
import orbital.ai.UnitCommand;
import orbital.ai.types.CommandAI;
import orbital.content.*;
import orbital.core.GameState.*;
import orbital.core.*;
import orbital.ctype.*;
import orbital.entities.Units;
import orbital.entities.abilities.*;
import orbital.entities.units.*;
import orbital.game.EventType.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.input.*;
import orbital.net.FriendsChat;
import orbital.net.Packets.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.ui.dialogs.*;
import orbital.world.*;
import orbital.world.blocks.environment.*;
import orbital.world.blocks.logic.LogicDisplay;
import orbital.world.meta.*;

import static orbital.Vars.*;
import static orbital.gen.Tex.*;

public class HudFragment{
    private static final float dsize = 65f, pauseHeight = 36f;

    public PlacementFragment blockfrag = new PlacementFragment();
    /** Status panel of the player's tapped building; shown by the input handler's tap resolution. */
    public BuildingStatusFragment buildingStatus = new BuildingStatusFragment();
    public CoreItemsDisplay coreItems = new CoreItemsDisplay();
    public boolean shown = true;

    private ImageButton flip;

    private String hudText = "";
    private boolean showHudText;
    //keeps the compact test-tools panel expanded across frames; collapsed when the player taps its header
    private boolean testFeaturesPanelExpanded = true;
    //signature of the test-features panel content: the content is rebuilt when it changes, because
    //the panel's table is built once and keeps its children afterwards
    private long testFeaturesContentSignature = Long.MIN_VALUE;

    private Table lastUnlockTable;
    private Table lastUnlockLayout;
    private long lastToast;
    private float pauseDisableDur;

    /** top-center upgrade notice and the signature of the list it currently shows. */
    private @Nullable Table upgradeNotice;
    private @Nullable String upgradeSignature;
    private float upgradeClock;
    private float upgradeVisibleTimer;
    private static final float upgradeNoticeDurationSeconds = 5f;

    private Seq<Block> blocksOut = new Seq<>();
    private Table hudLabel;
    private float coreAttackTime;

    /** last unit shown in the loadout bar, used to avoid rebuilding it every frame. */
    private Unit turretBarUnit;
    /** identity signature of the turret mounts currently drawn in the loadout bar. */
    private long turretBarSignature = Long.MIN_VALUE;
    /** the framed body of the bottom module bar, kept to measure its height every frame. */
    private @Nullable Table turretBarBody;
    /** turret add/remove menu for the selected unit. */
    private @Nullable TurretLoadoutDialog turretDialog;
    /** shared units/structures catalogue of the test mode. */
    private @Nullable TestFeaturesCatalogDialog catalogDialog;
    /** construction catalogue opened by the top-left hammer on the compact HUD. */
    private @Nullable BuildCatalogDialog buildDialog;
    /** test-tools panel below the command tablet, kept to reserve its vertical space. */
    private @Nullable Table testFeaturesPanel;
    /** whether the friends list panel under the HUD friends button is open (see docs/AMIGOS_HUD.md). */
    private boolean friendsOpen;
    /** x86/desktop partial-screen Chat/Friends overlay state. */
    private boolean x86ChatOpen;
    private boolean x86ChatFriends;
    /** Chat/Friends menu transition state for both HUD layouts. */
    private static final float menuOpenTime = 0.22f, menuCloseTime = 0.16f;
    private boolean x86ChatClosing, compactChatClosing;
    private float x86ChatAnim, compactChatAnim;
    /** compact tall (ARM vertical) full-screen menu state: separate Chat-only and Friends menus. */
    private boolean compactChatOpen;
    /** true = Friends menu opened from the Amigos button; false = Chat-only menu opened from the Chat button. */
    private boolean compactDrawerFriends;
    /** friend whose chat thread is shown in the friends panel, if any (see docs/EOS_CONTACT_CHAT.md). */
    private @Nullable Friends.Friend selectedFriend;
    /** message being replied to in the friends chat (0 = none); its action row shows while hovered/tapped. */
    private long replyTargetId;
    private long hoveredMessageId = -1;
    private int lastNotifyUnread;
    private long lastNotifyAt;
    /** live pieces of the open friends chat: only the message area is refreshed while a text field has focus. */
    private @Nullable Table friendsMessages;
    private @Nullable ScrollPane friendsMessagesPane;
    private @Nullable TextField friendsChatField;
    private @Nullable Friends.Friend friendsMessagesFriend;
    private long friendsMessagesSig = Long.MIN_VALUE;
    private long friendsLastMessageId;
    private float friendsMessagesWidth;
    /** frames left in which the conversation pane is pinned to its end (layout settles a frame after a rebuild). */
    private int friendsScrollEnd;
    private boolean emojiPickerOpen;
    /** PUID the push-to-talk capture was started for from the friends panel, so a rebuild or a close can end it. */
    private @Nullable String voiceCapturePuid;
    private final FriendCapacity friendCapacity = new FriendCapacity();
    /** bottom module bar opened by tapping the unit in Novidades on the Android compact HUD. */
    private @Nullable Table compactModuleBarTable;
    private @Nullable Unit compactBarUnit;
    private long compactBarSignature = Long.MIN_VALUE;
    /** largest classic build-menu height seen this session, in ui units. */
    private float buildMenuReservation;
    /** last armed block/team/mode of the enemy-structure tool, used to rebuild its panel only on change. */
    private long enemySignature = Long.MIN_VALUE;

    //Android's compact HUD: fixed four-corner layout, no classic HUD widgets.
    private static boolean compactBuildOpen, compactEditorOpen;

    /** @return whether the Android compact HUD replaces the classic HUD right now. */
    public static boolean compactHudActive(){
        //x86 Android runs the desktop layout (see UiLayoutPreference): the compact widgets are
        //portrait-tuned and overflow in landscape, while the classic HUD is the desktop one.
        return android && !desktopUI && !BattleRoyaleMode.active();
    }

    /**
     * @return whether the touch layout is on a horizontal screen, where it has its own arrangement.
     * The shape of the real screen decides, so every widget changes in the same frame it rotates.
     */
    public static boolean compactWide(){
        return compactHudActive() && !Core.graphics.isPortrait();
    }

    /**
     * @return an update that keeps a top-centre notice under the corner widgets of the layout on
     * screen; those widgets end at a different height on a vertical and on a horizontal screen.
     */
    private static Runnable followPad(Table table, Cell<?> cell, float tall, float wide){
        float[] last = {Float.NaN};
        return () -> {
            float pad = !compactHudActive() ? 44f : compactWide() ? wide : tall;
            if(pad == last[0]) return;
            last[0] = pad;
            cell.padTop(pad);
            table.invalidateHierarchy();
        };
    }

    /**
     * @return whether the classic HUD should be visible right now. The compact layout owns
     * Android outside Battle Royale; desktop and 8x8 keep the classic widgets.
     */
    public static boolean classicHudActive(){
        return !compactHudActive();
    }

    /**
     * @return whether the movement stick is on screen: touch controls in the 8x8 battle royale,
     * with a ship being flown. It is the left half of that mode's twin-stick layout, where dragging
     * only moves the camera, so it has no switch. Every other mode moves the ship by taps (the
     * tapped-unit bar's Move) or by dragging the map, with no stick.
     */
    public static boolean analogStickShown(){
        return mobile && BattleRoyaleMode.active() && ui.hudfrag != null && ui.hudfrag.shown() && state.isGame()
            && !state.isEditor() && !player.dead();
    }

    /**
     * @return the height of the open compact module strip at the bottom edge, in ui units; 0 when
     * closed, and on a horizontal screen, where it sits beside the corner buttons instead.
     */
    private float compactStripHeight(){
        if(compactWide()) return 0f;
        if(!compactHudActive() || !orbital.input.TestFeaturesMoveControl.moduleBarOpen() || compactModuleBarTable == null
            || !compactModuleBarTable.visible || !compactModuleBarTable.hasChildren()) return 0f;
        return compactModuleBarTable.getChildren().first().getHeight() / Math.max(0.01f, Scl.scl(1f)) + 8f;
    }

    /** @return whether the tap-opened module bar is currently shown. */
    public boolean compactModuleBarOpen(){
        return orbital.input.TestFeaturesMoveControl.moduleBarOpen();
    }

    /** @return whether the compact tall Chat/Friends menu or the x86 overlay is open. */
    public boolean chatMenuOpen(){
        return compactChatOpen || x86ChatOpen;
    }

    /** Toggles the Novidades module bar; the fixed bottom corner buttons yield while it is open. */
    public void toggleCompactModuleBar(){
        orbital.input.TestFeaturesMoveControl.toggleModuleBar();
        if(compactModuleBarTable != null) compactModuleBarTable.invalidateHierarchy();
    }

    /** @return whether the compact build button has opened the classic block palette. */
    public static boolean compactBuildOpen(){
        return compactBuildOpen;
    }

    /** @return whether the compact build button has opened the editor palette. */
    public static boolean compactEditorOpen(){
        return compactEditorOpen;
    }

    /** reused plan for the ghost preview of the armed enemy structure. */
    private final BuildPlan enemyPlan = new BuildPlan();
    /** the ghost preview never searches for neighboring plans, so an empty list is enough. */
    private final Seq<BuildPlan> emptyPlans = new Seq<>();

    private static ObjectSet<String> favoriteBlocks = new ObjectSet<>();
    private static String lastFavorited = null;

    /**
     * HUD icon button with a very short synonym under it, so each button reads without a tooltip.
     * The icon stays on top and keeps its original style and size.
     * @return the button cell, so callers keep their name/tooltip/visible chains.
     */
    private Cell<ImageButton> addNamedButton(Table cont, Drawable icon, String synonym, ImageButtonStyle style, float size, Runnable listener){
        Table box = new Table();
        PressableImageButton pressable = new PressableImageButton(icon, style);
        pressable.addListener(new ClickListener(){
            @Override
            public void clicked(InputEvent event, float x, float y){
                listener.run();
            }
        });
        @SuppressWarnings("unchecked")
        Cell<ImageButton> cell = (Cell<ImageButton>)(Cell<?>)box.add(pressable).size(size).center();
        box.row();
        Label label = new Label(synonym, Styles.outlineLabel);
        label.setFontScale(0.65f);
        box.add(label).center();
        //the clickable area keeps the button size plus the label row, with a little air on the sides
        cont.add(box).size(size + 12f, size + 20f).center();
        return cell;
    }

    private void addBlockSelection(Table cont){
        Table blockSelection = new Table();
        var pane = new ScrollPane(blockSelection, Styles.smallPane);
        pane.setFadeScrollBars(false);
        Planet[] last = {state.rules.planet};
        pane.update(() -> {
            if(pane.hasScroll()){
                Element result = Core.scene.getHoverElement();
                if(result == null || !result.isDescendantOf(pane)){
                    Core.scene.setScrollFocus(null);
                }
            }

            if(state.rules.planet != last[0]){
                last[0] = state.rules.planet;
                rebuildBlockSelection(blockSelection, "");
            }
        });

        Table[] configTable = {null};
        Block[] lastBlock = {null};

        cont.table(search -> {
            search.image(Icon.zoom).padRight(8);
            search.field("", text -> rebuildBlockSelection(blockSelection, text)).growX()
            .name("editor/search").maxTextLength(maxNameLength).get().setMessageText("@players.search");
        }).growX().pad(-2).padLeft(6f);
        cont.row();
        cont.collapser(t -> {
            configTable[0] = t;
        }, () -> control.input.block != null && control.input.block.editorConfigurable).with(c -> c.setEnforceMinSize(true)).update(col -> {

            if(lastBlock[0] != control.input.block){
                configTable[0].clear();
                if(control.input.block != null){
                    control.input.block.buildEditorConfig(configTable[0]);
                    col.invalidateHierarchy();
                }
                lastBlock[0] = control.input.block;
            }
        }).growX().row();
        cont.add(pane).expandY().top().left();

        rebuildBlockSelection(blockSelection, "");
    }

    private static void loadFavorites(){
        favoriteBlocks = Core.settings.getJson("editor-block-favorites", ObjectSet.class, String.class, ObjectSet::new);
    }

    private static void saveFavorites(){
        Core.settings.putJson("editor-block-favorites", String.class, favoriteBlocks);
    }

    private static boolean isFavorite(Block block){
        return favoriteBlocks.contains(block.name);
    }

    private static void toggleFavorite(Block block){
        boolean isFav = favoriteBlocks.contains(block.name);
        if(isFav){
            favoriteBlocks.remove(block.name);
            Sounds.uiFavorite.play(0.35f, 0.67f, 0f);
        }else{
            favoriteBlocks.add(block.name);
            lastFavorited = block.name;
            Sounds.uiFavorite.play(0.6f, 2.0f, 0f);
        }
        saveFavorites();
    }

    private void rebuildBlockSelection(Table blockSelection, String searchText){
        blockSelection.clear();

        blocksOut.clear();
        // Favorites first
        for(Block block : Vars.content.blocks()){
            if(isFavorite(block)){
                blocksOut.add(block);
            }
        }

        for(Block block : Vars.content.blocks()){
            if(!isFavorite(block)){
                blocksOut.add(block);
            }
        }
        blocksOut.sort((b1, b2) -> {
            // These two block should stay at the top
            if(b1 == Blocks.removeOre || b1 == Blocks.removeWall) return -1;
            if(b2 == Blocks.removeOre || b2 == Blocks.removeWall) return 1;
            int fav = Boolean.compare(isFavorite(b2), isFavorite(b1));
            if(fav != 0) return fav;
            int synth = Boolean.compare(b1.synthetic(), b2.synthetic());
            if(synth != 0) return synth;
            int ore = Boolean.compare(b1 instanceof OverlayFloor && b1 != Blocks.removeOre, b2 instanceof OverlayFloor && b2 != Blocks.removeOre);
            if(ore != 0) return ore;
            return Integer.compare(b1.id, b2.id);
        });

        int i = 0;

        for(Block block : blocksOut){
            TextureRegion region = block.uiIcon;

            if(!Core.atlas.isFound(region)
            || (!block.inEditor && !(block instanceof RemoveWall) && !(block instanceof RemoveOre))
            || !block.isOnPlanet(state.rules.planet)
            || block.buildVisibility == BuildVisibility.debugOnly
            || (!searchText.isEmpty() && !(block == Blocks.removeOre || block == Blocks.removeWall) && !block.localizedName.toLowerCase().contains(searchText.trim().replaceAll(" +", " ").toLowerCase()))
            ) continue;

            ImageButton button = new ImageButton(Tex.whiteui, Styles.clearNoneTogglei);
            button.getStyle().imageUp = new TextureRegionDrawable(region);
            button.clicked(() -> control.input.block = block);
            // Pc input for favorites
            button.clicked(KeyCode.mouseRight, () -> {
                if(block == Blocks.removeOre || block == Blocks.removeWall) return;
                toggleFavorite(block);
                rebuildBlockSelection(blockSelection, searchText);
                control.input.block = block;
            });
            // Mobile double-click for favorites
            button.addListener(new ClickListener(){
                @Override
                public void clicked(InputEvent event, float x, float y){
                    if(mobile && getTapCount() == 2){
                        if(block == Blocks.removeOre || block == Blocks.removeWall) return;
                        toggleFavorite(block);
                        rebuildBlockSelection(blockSelection, searchText);
                        control.input.block = block;
                    }
                }
            });
            button.resizeImage(8 * 4f);
            button.update(() -> button.setChecked(control.input.block == block));

            Stack stack = new Stack();
            stack.add(button);
            if(isFavorite(block)){
                Image favIcon = new Image(Icon.star);
                favIcon.setColor(Color.gold);
                favIcon.setOrigin(Align.center);

                if(block.name.equals(lastFavorited)){
                    favIcon.color.a = 0f;
                    favIcon.setScale(0f);
                    favIcon.addAction(Actions.parallel(
                        Actions.scaleTo(0.7f, 0.7f, 0.2f),
                        Actions.alpha(1f, 0.2f),
                        Actions.run(() -> lastFavorited = null)
                    ));
                }else{
                    favIcon.setScale(0.7f);
                }

                Table overlay = new Table().align(Align.topRight);
                overlay.touchable = Touchable.disabled;
                overlay.add(favIcon).size(2f).pad(12f);

                stack.add(overlay);
            }
            blockSelection.add(stack).size(48f).tooltip(block.localizedName);

            if(++i % 6 == 0){
                blockSelection.row();
            }
        }

        if(i == 0){
            blockSelection.add("@none.found").padLeft(54f).padTop(10f);
        }
    }

    /** Event wiring of the HUD: wave/sector toasts and per-reset state cleanup. */
    private void registerEvents(){
        Events.run(Trigger.drawOver, HudFragment::drawAttackFocus);
        //warn about guardian/boss waves
        Events.on(WaveEvent.class, e -> {
            int max = 10;
            int winWave = state.rules.winWave > 0 ? state.rules.winWave : Integer.MAX_VALUE;
            outer:
            for(int i = state.wave - 1; i <= Math.min(state.wave + max, winWave - 2); i++){
                for(SpawnGroup group : state.rules.spawns){
                    if(group.effect == StatusEffects.boss && group.getSpawned(i) > 0){
                        int diff = (i + 2) - state.wave;

                        //increments at which to warn about incoming guardian
                        if(diff == 1 || diff == 2 || diff == 5 || diff == 10){
                            showToast(Icon.warning, group.type.emoji() + " " + Core.bundle.format("wave.guardianwarn" + (diff == 1 ? ".one" : ""), diff));
                        }

                        break outer;
                    }
                }
            }
        });

        Events.on(SectorCaptureEvent.class, e -> {
            if(compactHudActive()) return;
            if(e.sector.isBeingPlayed()){
                ui.announce("@sector.capture.current", 5f);
            }else{
                showToast(Core.bundle.format("sector.capture", e.sector.name()));
            }
        });

        Events.on(SectorLoseEvent.class, e -> {
            if(compactHudActive()) return;
            showToast(Icon.warning, Core.bundle.format("sector.lost", e.sector.name()));
        });

        Events.on(SectorInvasionEvent.class, e -> {
            if(compactHudActive()) return;
            showToast(Icon.warning, Core.bundle.format("sector.attacked", e.sector.name()));
        });

        Events.on(ResetEvent.class, e -> {
            coreItems.resetUsed();
            coreItems.clear();
            if(hudLabel != null){
                hudLabel.color.a = 0f;
            }
            turretBarUnit = null;
            turretBarSignature = Long.MIN_VALUE;
            upgradeSignature = null;
            upgradeVisibleTimer = 0f;
            showHudText = false;
            compactBuildOpen = false;
            compactEditorOpen = false;
            compactChatOpen = false;
            x86ChatOpen = false;
            compactChatClosing = x86ChatClosing = false;
            compactChatAnim = x86ChatAnim = 0f;
            friendsOpen = false;
            orbital.input.TestFeaturesMoveControl.clear();
        });
    }

    /** Paused / pause-disabled / waiting overlays and the left/right gutter panes of the classic HUD layer. */
    private void buildClassicOverlays(Group classicLayer){
        //paused table
        classicLayer.fill(t -> {
            float sidePad = dsize * 5 + 4f;
            t.name = "paused";
            t.top().visible(() -> state.isPaused() && shown() && !netServer.isWaitingForPlayers() && !(mobile && Core.graphics.isPortrait())).touchable = Touchable.disabled;
            t.table(Styles.black6, top -> {
                top.label(() -> state.gameOver && state.isCampaign() ? "@sector.curlost" : "@paused")
                .style(Styles.outlineLabel).pad(8f);
                top.spacerX(() -> sidePad + Core.scene.marginLeft - Core.scene.marginRight);
            }).height(pauseHeight).growX()
            .padLeft(sidePad);
        });

        //pause disabled table
        classicLayer.fill(t -> {
            t.name = "pause-disabled";
            t.top().visible(() -> pauseDisableDur > 0f && shown() && !mobile && !netServer.isWaitingForPlayers() && !state.isPaused() && !(state.gameOver && state.isCampaign())).touchable = Touchable.disabled;
            t.update(() -> {
                t.color.a = t.color.a > 0f && pauseDisableDur > 0f ? t.color.a - Time.delta / pauseDisableDur : 1f;
                if(t.color.a <= 0f){
                    pauseDisableDur = 0f;
                }
            });
            t.table(Styles.black6, top -> top.label(() -> "@pause.disabled").style(Styles.outlineLabel).pad(8f)).height(pauseHeight).growX();
        });

        //left/right gutter areas
        classicLayer.fill((x, y, w, h) -> {
            x = 0f;
            y = 0f;
            w = Core.graphics.getWidth();
            h = Core.graphics.getHeight();
            Draw.color();
            if(Core.scene.marginLeft > 0){
                paneRight.draw(x, y, Core.scene.marginLeft, h);
            }

            if(Core.scene.marginRight > 0){
                paneLeft.draw(x + w - Core.scene.marginRight, y, Core.scene.marginRight, h);
            }
        });

        //"waiting for players"
        classicLayer.fill(t -> {
            t.name = "waiting";
            //netServer only knows the wait on the host: a Battle Royale guest reads the state the host sent
            t.visible(() -> (orbital.game.BattleRoyaleMode.startLocked() || netServer.isWaitingForPlayers() && state.isPaused()) && shown()).touchable = Touchable.disabled;
            t.table(Styles.black6, top -> top.label(() -> {
                if(!orbital.game.BattleRoyaleMode.startLocked()) return Core.bundle.get("waiting.players");
                int left = orbital.game.BattleRoyaleMode.countdownSeconds();
                return left > 0 ? Core.bundle.format("mode.battleRoyale.start.countdown", left)
                    : Core.bundle.format("mode.battleRoyale.start.waiting", orbital.game.BattleRoyaleMode.missingPlayers());
            }).style(Styles.outlineLabel).pad(18f));
        });
    }

    /** Minimap, coordinates and the research/fixed-camera tools beside it, in the classic HUD layer. */
    private void buildMinimapSection(Group classicLayer){
        //minimap + position
        classicLayer.fill(t -> {
            t.name = "minimap/position";
            t.visible(() -> (Core.settings.getBool("minimap") || state.isCampaign()) && shown());

            //research and fixed-camera controls live beside the minimap, on its left
            t.table(tools -> {
                tools.top().right();
                //Battle royale keeps only the menu button; the other top tools stay hidden.
                tools.visible(() -> !BattleRoyaleMode.active());
                tools.button("@research", Icon.tree, () -> ui.research.show())
                    .name("research-pinned")
                    .tooltip("@research")
                    .minWidth(mobile ? 80f : 116f)
                    .height(mobile ? 36f : 44f);

                //the fixed-camera toggle and its MOVER now live in the command tablet's ship row
                //(UnitCommandTablet.updateShipBar), the one place for ship controls

                //"menu" button: returns to the main menu (saves first, like the pause menu's quit).
                //Desktop only: mobile already has one in its top-left button strip.
                tools.button("@menu", Icon.menu, () -> ui.paused.runExitSave())
                    .name("main-menu")
                    .tooltip("@menu")
                    .size(mobile ? 60f : 116f, mobile ? 36f : 44f)
                    .visible(() -> !mobile && shown() && !TestNewFeaturesMode.active());
            }).top().right().padRight(6f);

            //minimap + coordinates
            t.table(m -> {
                m.top().right();
                m.add(new Minimap()).name("minimap");
                m.row();
                m.label(() ->
                    (Core.settings.getBool("position") ? player.tileX() + "," + player.tileY() + "\n" : "") +
                    (Core.settings.getBool("mouseposition") ? "[lightgray]" + World.toTile(Core.input.mouseWorldX()) + "," + World.toTile(Core.input.mouseWorldY()) : ""))
                .visible(() -> Core.settings.getBool("position") || Core.settings.getBool("mouseposition"))
                .touchable(Touchable.disabled)
                .style(Styles.outlineLabel)
                .name("position");
            }).visible(() -> Core.settings.getBool("minimap"));

            t.top().right();
        });
    }

    /** Top-left menu of the classic HUD layer: mobile button strip, keyboard shortcuts, waves/editor stack and test-features panel. */
    private void buildTopLeftMenu(Group classicLayer){
        //menu at top left
        classicLayer.fill(cont -> {
            cont.name = "overlaymarker";
            cont.top().left();

            if(mobile){
                //for better inset visuals
                cont.rect((x, y, w, h) -> {
                    if(Core.scene.marginTop > 0){
                        Draw.color();
                        Tex.paneRight.draw(x, y, w, Core.scene.marginTop);
                    }
                }).fillX().row();

                //paused in portrait mode
                cont.label(() -> state.gameOver && state.isCampaign() ? "@sector.curlost" : "@paused")
                .style(Styles.outlineLabel)
                .labelAlign(Align.center)
                .visible(() -> state.isPaused() && shown && !netServer.isWaitingForPlayers() && Core.graphics.isPortrait())
                .touchable(Touchable.disabled).height(20f).padTop(-40f).fillX();

                cont.row();

                cont.collapser(select -> {
                    select.name = "mobile buttons";
                    select.left();
                    select.defaults().size(dsize).left();
                    select.background(Styles.black6);

                    ImageButtonStyle style = Styles.clearNonei;

                    addNamedButton(select, Icon.menu, "MENU", style, dsize, ui.paused::show).name("menu")
                        .visible(() -> !TestNewFeaturesMode.active());
                    flip = addNamedButton(select, Icon.upOpen, "MENUS", style, dsize, () -> {
                        if(Core.settings.getBool("console")){
                            ui.consolefrag.toggleMobile();
                        }else{
                            toggleMenus();
                        }
                    }).update(i -> {
                        if(Core.settings.getBool("console")){
                            i.getStyle().imageUp = Icon.terminal;
                            shown = true; //force shown when console is enabled, because there is no other way to show/hide
                        }else{
                            i.getStyle().imageUp = shown ? Icon.downOpen : Icon.upOpen;
                        }
                    }).get();
                    flip.name = "flip";
                    flip.visible(() -> !BattleRoyaleMode.active());

                    addNamedButton(select, Icon.pause, "PAUSA", style, dsize, () -> {
                        if(net.active()){
                            ui.listfrag.toggle();
                        }else if(!state.rules.pauseDisabled){
                            state.set(state.isPaused() ? State.playing : State.paused);
                        }
                    }).name("pause").visible(() -> !BattleRoyaleMode.active()).update(i -> {
                        if(net.active()){
                            i.setDisabled(false);
                            i.getStyle().imageUp = Icon.players;
                        }else{
                            i.setDisabled(state.rules.pauseDisabled || (state.isCampaign() && state.afterGameOver));
                            i.getStyle().imageUp = state.isPaused() ? Icon.play : Icon.pause;
                        }
                    });

                    addNamedButton(select, Icon.chat, "CHAT", style, dsize, () -> {
                        if(net.active() && mobile){
                            if(ui.chatfrag.shown()){
                                ui.chatfrag.hide();
                            }else{
                                ui.chatfrag.toggle();
                            }
                        }else if(state.isCampaign()){
                            ui.research.show();
                        }else{
                            ui.database.show();
                        }
                    }).name("chat").visible(() -> !BattleRoyaleMode.active()).update(i -> {
                        if(net.active() && mobile){
                            i.getStyle().imageUp = Icon.chat;
                        }else if(state.isCampaign()){
                            i.getStyle().imageUp = Icon.tree;
                        }else{
                            i.getStyle().imageUp = Icon.book;
                        }
                    });

                    select.image().color(Pal.gray).width(4f).fillY()
                        .visible(() -> !BattleRoyaleMode.active());
                    //there is no back button on iOS, so the menu has to be shown at all times.
                //8x8: the strip's only live button is the menu, and it moves into the status
                //box below. A collapser removes the empty strip from the layout altogether
                //(visible=false would still reserve its row), so the box reaches the corner.
                }, () -> !BattleRoyaleMode.active() && (OS.isIos || !control.input.logicHideHud));

                cont.row();
                cont.collapser(sep -> sep.image().height(4f).color(Pal.gray).fillX(),
                    () -> !BattleRoyaleMode.active());
                cont.row();
            }

            //research and fixed-camera controls were moved next to the minimap (see above)

            cont.update(() -> {
                //right click / escape cancels a pending fixed-camera move destination
                if(orbital.input.FixedCameraControl.awaitingDestination() &&
                    (Core.input.keyTap(KeyCode.escape) || Core.input.keyTap(KeyCode.mouseRight))){
                    orbital.input.FixedCameraControl.cancelMove();
                }

                if(Core.input.keyTap(Binding.toggleMenus) && !ui.chatfrag.shown() && !Core.scene.hasDialog() && !Core.scene.hasField()){
                    Core.settings.getBoolOnce("ui-hidden", () -> {
                        ui.announce(Core.bundle.format("showui",  Binding.toggleMenus.value.key.toString(), 11));
                    });
                    toggleMenus();
                }

                if(Core.input.keyTap(Binding.skipWave) && canSkipWave() && !Core.scene.hasDialog() && !Core.scene.hasField()){
                    if(net.client() && player.admin){
                        Call.adminRequest(player, AdminAction.wave, null);
                    }else{
                        logic.skipWave();
                    }
                }
            });

            Table wavesMain, editorMain;

            cont.stack(wavesMain = new Table(), editorMain = new Table(), new Element(){
                //this may seem insane, but adding an empty element of a specific height to this stack fixes layout issues on mobile.

                {
                    visible = false;
                    touchable = Touchable.disabled;
                }

                @Override
                public float getPrefHeight(){
                    return Scl.scl(123f);
                }
            }).name("waves/editor");

            wavesMain.visible(() -> shown() && !state.isEditor());
            wavesMain.top().left().name = "waves";

            wavesMain.table(s -> {
                //wave info button with text
                s.add(makeStatusTable()).grow().name("status");

                //8x8 mobile: the menu button is inside the status box itself, right after
                //the unit icon and its health bar (see makeStatusTable). A separate cell here
                //always left a gap, so no menu button is added to this outer table.
            }).width(dsize * 5 + 4f).name("statustable");

            wavesMain.row();

            addCargoTable(wavesMain.table().width(dsize * 5f + 4f).left().get());

            wavesMain.row();

            addInfoTable(wavesMain.table().width(dsize * 5f + 4f).left().get());

            wavesMain.row();
            addExpeditionTable(wavesMain.table().width(dsize * 5f + 4f).left().get());

            wavesMain.row();

            wavesMain.collapser(row -> row.button("@tablet.order.build", Icon.hammer, Styles.defaultt, this::openBuildCatalog)
                .height(42f).left().name("classic-build"), () -> !BuildMenuPreference.oldMenuEnabled()
                && !BattleRoyaleMode.active() && !state.isEditor()).left().row();
            if(mobile) buildFriendsWidget(wavesMain.table().width(dsize * 5f + 4f).left().get());

            editorMain.name = "editor";
            buildEditorPalette(editorMain);
            editorMain.visible(() -> shown() && state.isEditor());

            //fps display
            cont.table(info -> {
                info.name = "fps/ping";
                info.touchable = Touchable.disabled;
                info.top().left().margin(4).visible(() -> Core.settings.getBool("fps") && shown());
                IntFormat fps = new IntFormat("fps");
                IntFormat ping = new IntFormat("ping");
                IntFormat tps = new IntFormat("tps");
                IntFormat mem = new IntFormat("memory");
                IntFormat memnative = new IntFormat("memory2");

                //all readouts share one row: no row() calls, so FPS, memory and (when
                //connected) ping/TPS stay side by side instead of stacking down the screen.
                info.label(() -> fps.get(Core.graphics.getFramesPerSecond())).left().style(Styles.outlineLabel).name("fps").padRight(10f);

                if(android){
                    info.label(() -> memnative.get((int)(Core.app.getJavaHeap() / 1024 / 1024), (int)(Core.app.getNativeHeap() / 1024 / 1024))).left().style(Styles.outlineLabel).name("memory2").padRight(10f);
                }else{
                    info.label(() -> mem.get((int)(Core.app.getJavaHeap() / 1024 / 1024))).left().style(Styles.outlineLabel).name("memory").padRight(10f);
                }

                info.label(() -> ping.get(netClient.getPing())).visible(net::client).left().style(Styles.outlineLabel).name("ping").padRight(10f);
                info.label(() -> tps.get(state.serverTps == -1 ? 60 : state.serverTps)).visible(net::client).left().style(Styles.outlineLabel).name("tps");

            }).top().left();
        });
    }

    /** Core info of the classic HUD layer: stored items, core-attack warning, boss bar and the center HUD text. */
    private void buildCoreInfoSection(Group classicLayer){
        //core info
        classicLayer.fill(t -> {
            t.top();

            if(Core.settings.getBool("macnotch") ){
                t.margin(macNotchHeight);
            }

            t.visible(this::shown);

            t.name = "coreinfo";

            t.collapser(v -> v.add().height(pauseHeight), () -> !netServer.isWaitingForPlayers() && (state.isPaused() || pauseDisableDur > 0f)).row();

            t.table(c -> {
                //core resources: same two readouts as the ARM HUD (Petronio and the main liquid)
                c.top().collapser(core -> {
                    core.table(Styles.black6, this::fillCoreItem).padRight(6f);
                    core.table(Styles.black6, this::fillCoreLiquid);
                }, () -> Core.settings.getBool("coreitems") && !mobile && shown()).row();

                float notifDuration = 240f;

                Events.run(Trigger.teamCoreDamage, () -> coreAttackTime = notifDuration);
                Events.on(ResetEvent.class, e -> {
                    coreAttackTime = 0f;
                });

                //'core is under attack' table
                c.collapser(top -> top.background(Styles.black6).add("@coreattack").pad(8)
                .with(co -> {
                    co.tapped(() -> {
                        if(control.lastDamagedCore != null){
                            control.input.panCamera(Tmp.v1.set(control.lastDamagedCore));
                        }
                    });
                    co.addListener(new HandCursorListener());
                })
                .update(label -> label.color.set(Color.orange).lerp(Color.scarlet, Mathf.absin(Time.time, 2f, 1f))), true,
                () -> {
                    if(state.isMenu() || !player.team().data().hasCore()){
                        coreAttackTime = 0f;
                        return false;
                    }
                    if(!shown() || state.isPaused()) return false;

                    return (coreAttackTime -= Time.delta) > 0;
                })
                .touchable(Touchable.disabled)
                .fillX().row();
            }).row();

            var bossb = new StringBuilder();
            var bossText = Core.bundle.get("guardian");
            int maxBosses = 6;

            t.table(v -> v.margin(10f)
            .add(new Bar(() -> {
                bossb.setLength(0);
                for(int i = 0; i < Math.min(state.teams.bosses.size, maxBosses); i++){
                    bossb.append(state.teams.bosses.get(i).type.emoji());
                }
                if(state.teams.bosses.size > maxBosses){
                    bossb.append("[accent]+[]");
                }
                bossb.append(" ");
                bossb.append(bossText);
                return bossb;
            }, () -> Pal.health, () -> {
                if(state.boss() == null) return 0f;
                float max = 0f, val = 0f;
                for(var boss : state.teams.bosses){
                    max += boss.maxHealth;
                    val += boss.health;
                }
                return max == 0f ? 0f : val / max;
            }).blink(Color.white).outline(new Color(0, 0, 0, 0.6f), 7f)).grow())
            .fillX().width(320f).height(60f).name("boss").visible(() -> !TestNewFeaturesMode.active() && state.rules.waves && state.boss() != null && !(mobile && Core.graphics.isPortrait())).padTop(7).row();

            t.table(Styles.black3, p -> p.margin(4).label(() -> hudText).style(Styles.outlineLabel)).touchable(Touchable.disabled).with(p -> hudLabel = p)
                .with(p -> p.visible(() -> (p.color.a = Mathf.lerpDelta(p.color.a, Mathf.num(showHudText), 0.2f)) >= 0.001f));
        });
    }

    /** Remaining classic-layer indicators: spawner warning, saving, the (disabled) debug rate table, dorsal loadout bar and the touch sticks. */
    private void buildClassicIndicators(Group classicLayer){
        //spawner warning
        classicLayer.fill(t -> {
            t.name = "nearpoint";
            t.touchable = Touchable.disabled;
            t.visible(() -> !TestNewFeaturesMode.active());
            t.table(Styles.black6, c -> c.add("@nearpoint")
            .update(l -> l.setColor(Tmp.c1.set(Color.white).lerp(Color.scarlet, Mathf.absin(Time.time, 10f, 1f))))
            .labelAlign(Align.center, Align.center))
            .margin(6).update(u -> u.color.a = Mathf.lerpDelta(u.color.a, Mathf.num(spawner.playerNear() && !TestNewFeaturesMode.active()), 0.1f)).get().color.a = 0f;
        });

        //'saving' indicator
        classicLayer.fill(t -> {
            t.name = "saving";
            t.bottom().visible(() -> !TestNewFeaturesMode.active() && control.saves.isSaving());
            t.add("@saving").style(Styles.outlineLabel);
        });

        //TODO DEBUG: rate table
        if(false)
            classicLayer.fill(t -> {
                t.bottom().left();
                t.table(Styles.black6, c -> {
                    Bits used = new Bits(content.items().size);

                    Runnable rebuild = () -> {
                        c.clearChildren();

                        for(Item item : content.items()){
                            if(state.rules.sector != null && state.rules.sector.info.getExport(item) >= 1){
                                c.image(item.uiIcon);
                                c.label(() -> (int)state.rules.sector.info.getExport(item) + " /s").color(Color.lightGray);
                                c.row();
                            }
                        }
                    };

                    c.update(() -> {
                        boolean wrong = false;
                        for(Item item : content.items()){
                            boolean has = state.rules.sector != null && state.rules.sector.info.getExport(item) >= 1;
                            if(used.get(item.id) != has){
                                used.set(item.id, has);
                                wrong = true;
                            }
                        }
                        if(wrong){
                            rebuild.run();
                        }
                    });
                }).visible(() -> state.isCampaign() && content.items().contains(i -> state.rules.sector != null && state.rules.sector.info.getExport(i) > 0));
            });

        //dorsal loadout of the selected unit
        classicLayer.fill(t -> {
            t.name = "turret-loadout";
            t.bottom().left();
            //The hud is built while still in the menu, so the corner must follow the mode live:
            //battle royale puts the readout in the top-right corner, clear of both touch sticks.
            float[] lastMargin = {Float.NaN};
            t.update(() -> {
                boolean br = BattleRoyaleMode.active();
                alignCorner(t, br ? Align.topRight : Align.bottomLeft);
                //the top-right corner may hold the minimap; leave room for it before the modules
                float margin = br ? (Core.settings.getBool("minimap") ? 160f : 8f) : 0f;
                if(lastMargin[0] != margin){
                    lastMargin[0] = margin;
                    t.marginTop(margin);
                    t.marginBottom(0f);
                    t.invalidateHierarchy();
                }
            });
            t.touchable = Touchable.childrenOnly;
            t.visible(() -> shown() && !state.isMenu() && !state.isEditor() && selectedUnit() != null);
            t.table(Styles.black6, bar -> {
                bar.margin(3f);
                Table content = new Table();
                bar.add(content);
                content.update(() -> {
                    Unit unit = selectedUnit();
                    long signature = turretSignature(unit);
                    if(unit != turretBarUnit || signature != turretBarSignature){
                        turretBarUnit = unit;
                        turretBarSignature = signature;
                        rebuildTurretBar(content, unit);
                    }
                });
                //kept to measure the bar: the touch command buttons sit above it
                turretBarBody = bar;
            //the corner belongs to the modules: the command buttons are a column above this
            //bar, so nothing is squeezed beside the module cells
            }).padBottom(mobile ? 12f : 8f);
        });

        //8x8 twin-stick, left half: the movement stick (touch controls only). The hull answers it
        //directly, and it is the only way to fly there, because dragging moves the camera alone.
        //No other mode has it: see analogStickShown.
        Group stickParent = classicLayer.parent != null ? classicLayer.parent : classicLayer;
        stickParent.fill(t -> {
            t.name = "analogstick";
            //left thumb; the aim stick takes the right one
            t.bottom().left();
            t.visible(HudFragment::analogStickShown);
            t.touchable = Touchable.childrenOnly;
            //Cell sizes are scaled by Arc once. Passing Scl.scl(...) here scaled the stick a
            //second time on Android, making it reach into the test-tools panel above it.
            t.add(buildAnalogStick()).size(120f).pad(18f);
        });

        //8x8 twin-stick: the right stick aims and fires the damage weapons while held.
        classicLayer.fill(t -> {
            t.name = "aimstick";
            t.bottom().right();
            t.visible(() -> mobile && shown() && BattleRoyaleMode.active() && !state.isMenu()
                && !state.isEditor() && !player.dead());
            t.touchable = Touchable.childrenOnly;
            t.add(buildAimStick()).size(120f).pad(18f);
        });
    }

    public void build(Group parent){
        loadFavorites();
        registerEvents();
        UnitOrders.init();

        //shared destination prompt: stays visible while the player zooms/pans to pick a target
        buildMoveHint(parent);
        //top-center notice of what the core's items can pay for right now
        buildUpgradeNotice(parent);

        //The HUD is built once while still in the menu, before a match activates its mode.
        //Both layouts must exist: Android outside Battle Royale uses the compact widgets, while
        //desktop and 8x8 use the classic ones. They switch at runtime through their own layers.
        if(compactHudActive()){
            buildCompactHud(parent);
        }

        Group classicLayer = new WidgetGroup();
        classicLayer.setFillParent(true);
        classicLayer.name = "classic-hud";
        classicLayer.touchable = Touchable.childrenOnly;
        classicLayer.visible(() -> classicHudActive() && shown());
        parent.addChild(classicLayer);

        buildClassicOverlays(classicLayer);

        buildMinimapSection(classicLayer);

        ui.hints.build(parent);

        buildTopLeftMenu(classicLayer);

        buildCoreInfoSection(classicLayer);

        buildClassicIndicators(classicLayer);

        buildClassicChatBar(classicLayer);

        buildTestFeaturesPanel(parent);
        blockfrag.build(parent);
        buildingStatus.build(parent);
    }

    /** Fills the in-game editor palette (teams + block picker), shared by both HUD layouts. */
    private void buildEditorPalette(Table editorMain){
        editorMain.table(Tex.buttonEdge4, t -> {
            t.name = "teams";

            t.top().table(teams -> {
                teams.left();
                for(Team team : Team.baseTeams){
                    ImageButton button = teams.button(Tex.whiteui, Styles.clearNoneTogglei, 33f, () -> Call.setPlayerTeamEditor(player, team))
                    .size(45f).margin(6f).get();
                    button.getImageCell().grow();
                    button.getStyle().imageUpColor = team.color;
                    button.update(() -> button.setChecked(player.team() == team));
                }

                teams.button(Icon.downOpen, Styles.emptyi, () -> Core.settings.put("editor-blocks-shown", !Core.settings.getBool("editor-blocks-shown")))
                .size(45f).update(m -> m.getStyle().imageUp = (Core.settings.getBool("editor-blocks-shown") ? Icon.upOpen : Icon.downOpen));
            }).top().left().row();

            t.collapser(this::addBlockSelection, () -> Core.settings.getBool("editor-blocks-shown"));

        }).width(dsize * 5 + 4f).top();
        if(mobile){
            editorMain.row().spacerY(() -> {
                if(control.input instanceof MobileInput mob && Core.settings.getBool("editor-blocks-shown")){
                    if(Core.graphics.isPortrait()) return Core.graphics.getHeight() / 2f / Scl.scl(1f);
                    if(mob.showCancel()) return 50f;
                }
                return 0f;
            });
        }

        editorMain.row().add().growY();
    }

    /**
     * Android's fixed four-corner HUD. Only the six widgets of the reference layout are built:
     * status box, build button, two core readouts, research and the corner menu.
     */
    /** A non-blocking prompt shown while the unit's destination is being picked. */
    private void buildMoveHint(Group parent){
        parent.fill(t -> {
            t.name = "move-destination-hint";
            t.top().touchable = Touchable.childrenOnly;
            t.visible(() -> shown() && !state.isMenu() && orbital.input.TestFeaturesMoveControl.awaitingDestination());
            Cell<Table> prompt = t.table(Styles.black6, box -> {
                box.touchable = Touchable.enabled;
                box.label(orbital.input.TestFeaturesMoveControl::hintText)
                    .style(Styles.outlineLabel).color(Pal.accent).pad(6f)
                    .with(l -> l.setFontScale(0.85f)).row();
                box.table(actions -> {
                    actions.defaults().height(40f).pad(4f);
                    actions.button("@confirm", Icon.ok, Styles.defaultt, orbital.input.TestFeaturesMoveControl::confirmMove)
                        .minWidth(120f)
                        .visible(() -> orbital.input.TestFeaturesMoveControl.stopCount() > 0);
                    actions.button("@cancel", Icon.cancel, Styles.defaultt, orbital.input.TestFeaturesMoveControl::cancelMove)
                        .minWidth(120f);
                }).padTop(4f).padBottom(4f);
            //sit below the upgrade notice and the friends button of the compact HUD
            });
            t.update(followPad(t, prompt, 375f, 180f));
        });
    }

    /**
     * Top-center notice of the upgrades the core can pay for right now. Up to two options are
     * listed with their icon and name; above that only the count and the kind are shown, so the
     * line never grows into a wall of text.
     */
    private void buildUpgradeNotice(Group parent){
        parent.fill(t -> {
            t.name = "upgrade-notice";
            t.top().touchable = Touchable.disabled;
            t.visible(() -> shown() && !state.isMenu() && player != null && !netServer.isWaitingForPlayers() && upgradeVisibleTimer > 0f);

            upgradeNotice = new Table();
            //on the compact HUD the top corners hold the status, menu and core readouts;
            //drop the notice below them so it cannot cover those widgets
            Runnable pad = followPad(t, t.add(upgradeNotice), 210f, 92f);
            t.update(() -> {
                pad.run();
                if(upgradeVisibleTimer > 0f){
                    upgradeVisibleTimer = Math.max(0f, upgradeVisibleTimer - Math.min(Core.graphics.getDeltaTime(), 0.1f));
                }
                upgradeClock += Time.delta;
                if(upgradeClock < 0.5f) return;
                upgradeClock = 0f;
                rebuildUpgradeNotice();
            });
        });
    }

    /** Rebuilds the notice only when the affordable upgrade list changed. */
    private void rebuildUpgradeNotice(){
        if(upgradeNotice == null || player == null) return;

        Seq<UpgradeAvailability.Option> options = UpgradeAvailability.collect(player.team());
        StringBuilder signature = new StringBuilder();
        for(UpgradeAvailability.Option option : options){
            signature.append(option.name).append('|');
        }
        if(signature.toString().equals(upgradeSignature)) return;
        upgradeSignature = signature.toString();

        upgradeNotice.clear();
        if(options.isEmpty()){
            upgradeVisibleTimer = 0f;
            return;
        }
        upgradeVisibleTimer = upgradeNoticeDurationSeconds;

        upgradeNotice.background(Styles.black6);
        upgradeNotice.margin(6f);

        if(options.size <= 2){
            for(UpgradeAvailability.Option option : options){
                if(option.icon != null) upgradeNotice.image(option.icon).size(32f).padRight(6f);
                upgradeNotice.add(new Label(option.name, Styles.outlineLabel)).padRight(12f);
            }
        }else{
            boolean allModules = options.allMatch(o -> o.module);
            boolean allBuildings = options.allMatch(o -> !o.module);
            String key = allModules ? "upgrade.available.modules" : allBuildings ? "upgrade.available.buildings" : "upgrade.available.total";
            upgradeNotice.add(new Label(Core.bundle.format(key, options.size), Styles.outlineLabel));
        }
    }

    private void buildCompactHud(Group parent){
        //input layers expect this anchor to exist when they are added to the hud group
        parent.fill(t -> {
            t.name = "overlaymarker";
            t.top().left();
            t.touchable = Touchable.disabled;
        });

        //the vertical and the horizontal screen have their own arrangement of the same widgets;
        //the layer is rebuilt when the screen changes shape, so the switch needs no restart
        WidgetGroup compact = new WidgetGroup();
        compact.name = "compact-hud";
        compact.setFillParent(true);
        compact.touchable = Touchable.childrenOnly;
        parent.addChild(compact);

        boolean[] wide = {compactWide()};
        buildCompactLayout(compact, wide[0]);
        compact.update(() -> {
            //8x8 is always horizontal and hides this layer: keep what the player will come back to
            if(!compactHudActive() || wide[0] == compactWide()) return;
            wide[0] = compactWide();
            stopVoiceCapture();
            compactChatOpen = false;
            compactChatClosing = false;
            compactChatAnim = 0f;
            friendsOpen = false;
            compact.clearChildren();
            //the module bar is a new table: without this it would wait for another unit
            compactBarUnit = null;
            compactBarSignature = Long.MIN_VALUE;
            buildCompactLayout(compact, wide[0]);
        });
    }

    /** Fills the compact layer with the vertical or the horizontal arrangement. */
    private void buildCompactLayout(Group parent, boolean wide){
        if(wide){
            buildCompactWide(parent);
        }else{
            buildCompactTall(parent);
        }

        //editor palette is opened by the build button instead of being drawn permanently
        parent.fill(t -> {
            t.name = "compact-editor";
            t.top().left().marginTop(120f).marginLeft(4f);
            t.touchable = Touchable.childrenOnly;
            t.visible(() -> compactHudActive() && compactEditorOpen && state.isEditor() && !compactChatOpen);
            buildEditorPalette(t);
        });

        //Novidades on Android: the classic module bar is not built by the compact HUD, so a tap
        //on the unit opens it here as a bottom overlay. The bottom-left research button is
        //hidden while it is open (see its visible predicate above).
        parent.fill(t -> {
            t.name = "compact-module-bar";
            t.bottom().left();
            t.touchable = Touchable.childrenOnly;
            t.visible(() -> compactHudActive() && (TestNewFeaturesMode.active() || state.rules.sector != null) && shown()
                && !state.isMenu() && orbital.input.TestFeaturesMoveControl.moduleBarOpen() && !compactChatOpen);
            compactModuleBarTable = t;

            //vertical: across the whole bottom edge. Horizontal: only as wide as its content
            UnitCommandPanel panel = new UnitCommandPanel(wide, this::rebuildCompactModules, this::mineCompact);
            t.marginLeft(6f).marginRight(6f).marginBottom(8f);
            t.add(panel).left();
            float[] last = {Float.NaN};
            t.update(() -> {
                //the Novidades tools panel keeps the bottom-right corner: stop short of it
                float tools = !wide || testFeaturesPanel == null ? 0f : testFeaturesPanel.getWidth();
                float room = (Core.scene.getWidth() - tools) / Math.max(0.01f, Scl.scl(1f)) - 12f;
                if(Math.abs(room - last[0]) < 0.5f) return;
                last[0] = room;
                panel.setRoom(Math.max(240f, room));
            });
        });
    }

    /** The module strip of the touch panel: filled on its own signature, since a mount may change while it is open. */
    private void rebuildCompactModules(Table strip, Unit unit){
        compactBarUnit = null;
        strip.left();
        strip.update(() -> {
            long signature = turretSignature(unit);
            if(unit == compactBarUnit && signature == compactBarSignature) return;
            compactBarUnit = unit;
            compactBarSignature = signature;
            rebuildTurretBar(strip, unit);
        });
    }

    /** Vertical screen: one widget group per corner, actions stacked under the status box. */
    private void buildCompactTall(Group parent){
        //top-left: the status table (unit box) with the menu button aligned on its right side
        parent.fill(t -> {
            t.name = "compact-status";
            t.top().left().marginTop(12f).marginLeft(10f);
            t.touchable = Touchable.childrenOnly;
            t.visible(() -> compactHudActive() && shown() && !state.isMenu() && !compactChatOpen);
            addCompactStatus(t, true);
            //build icon with the placement actions attached right under it; the ship corner
            //buttons (CENTRA, take) sit in the same row, aligned under the unit box
            t.table(actions -> {
                actions.top().left();
                actions.table(row -> {
                    row.top().left();
                    addBuildButton(row);
                    row.table(this::addShipCorner).top().left().padLeft(6f)
                        .visible(() -> !orbital.input.TestFeaturesMoveControl.moduleBarOpen());
                }).left();
                actions.row();

                actions.table(place -> {
                    place.visible(() -> control.input.showCancel());
                    addPlacementButtons(place);
                }).left();
                //red line while the armed block costs more than the core holds (plans still wait for items)
                actions.row();
                addMissingLabel(actions, 170f, Align.left);
            }).top().left().padTop(6f);
        });

        //top-right: storage-core readouts, hidden in the editor where there is no core
        parent.fill(t -> {
            t.name = "compact-resources";
            t.top().right().marginTop(12f).marginRight(10f);
            t.touchable = Touchable.childrenOnly;
            t.visible(() -> compactHudActive() && shown() && !state.isMenu() && !state.isEditor() && !compactChatOpen);

            t.table(Styles.black6, this::fillCoreItem).left().row();

            t.table(Styles.black6, this::fillCoreLiquid).left().padTop(6f);
        });

        //bottom-center: chat button + friends button beside it, opening the collapsible bottom drawer
        buildCompactChatBar(parent);
    }

    /**
     * Horizontal screen: the status is on the left, the actions are one row in the top-right corner,
     * the ship corner buttons sit at the bottom-left and the module bar takes their place while it
     * is open, only as wide as its content instead of across the whole edge.
     */
    private void buildCompactWide(Group parent){
        parent.fill(t -> {
            t.name = "compact-status";
            t.top().left().marginTop(8f).marginLeft(10f);
            t.touchable = Touchable.childrenOnly;
            t.visible(() -> compactHudActive() && shown() && !state.isMenu());
            t.table(status -> {
                status.top().left();
                addCompactStatus(status, false);
            }).top().left();
            //beside the status, not under it: the conversation opens downwards and the screen is short
            t.table(this::buildFriendsWidget).top().left().padLeft(6f);
        });

        parent.fill(t -> {
            t.name = "compact-actions";
            t.top().right().marginTop(8f).marginRight(10f);
            t.touchable = Touchable.childrenOnly;
            t.visible(() -> compactHudActive() && shown() && !state.isMenu());

            t.table(row -> {
                row.top().right();
                //in the editor there is no core to read
                row.collapser(core -> {
                    core.table(Styles.black6, this::fillCoreItem).padRight(6f);
                    core.table(Styles.black6, this::fillCoreLiquid).padRight(6f);
                }, () -> !state.isEditor()).top().name("compact-resources");
                row.collapser(this::addPlacementButtons, () -> control.input.showCancel()).top();
                row.table(this::addBuildButton).top();
                row.table(this::addResearchButton).top();
            }).right().row();
            addMissingLabel(t, 300f, Align.right);
        });

        //bottom-left: the ship corner buttons, yielding to the module bar while it is open
        parent.fill(t -> {
            t.name = "compact-ship";
            t.bottom().left().marginBottom(18f).marginLeft(10f);
            t.touchable = Touchable.childrenOnly;
            t.visible(() -> compactHudActive() && shown() && !state.isMenu() && !orbital.input.TestFeaturesMoveControl.moduleBarOpen() && !compactChatOpen);
            addShipCorner(t);
        });
    }

    /**
     * The ship buttons that must stay in reach with no unit bar open (ARM has no command tablet):
     * TAKE while the player has no ship and one is waiting, so they can fly again and tap it for
     * its bar, and CENTRE to bring the camera back to the ship, which is how it is found to be
     * tapped. Same buttons and logic as the x86 tablet; empty while neither applies.
     */
    private void addShipCorner(Table t){
        Table ship = new Table();
        int[] signature = {-1};
        ship.update(() -> signature[0] = UnitCommandTablet.fillShipBar(ship, signature[0], UnitCommandTablet.ShipRow.corner));
        t.add(ship).left();
    }

    /** Status box with the menu button beside it, the unit's load and the expedition deadline. */
    private void addCompactStatus(Table t, boolean researchUnderMenu){
        t.table(row -> {
            row.add(makeStatusTable(false)).left();
            //main menu / settings / exit, right next to the unit box instead of the far corner;
            //on the vertical ARM layout research hangs right below it, aligned in the same column
            row.table(column -> {
                column.defaults().left();
                addNamedButton(column, Icon.menu, "MENU", Styles.cleari, 56f, this::showCompactMenu)
                    .name("compact-menu").tooltip("@menu");
                if(researchUnderMenu){
                    column.row();
                    column.table(this::addResearchButton).left()
                        .visible(() -> !orbital.input.TestFeaturesMoveControl.moduleBarOpen());
                }
            }).top().left();
        }).left().row();
        //the load of the selected unit, right under the status box
        addCargoTable(t.table().left().get());
        t.row();
        //the expedition deadline and the cargo-collection button, also on Android
        addExpeditionTable(t.table().left().get());
        t.row();
    }

    private void addBuildButton(Table t){
        addNamedButton(t, Icon.hammer, "CONSTR", Styles.cleari, 56f, this::openBuildCatalog)
            .name("compact-build").tooltip("@settings.constructions")
            .update(b -> b.setColor((buildDialog != null && buildDialog.isShown())
                || control.input.block != null ? Pal.accent : Color.white));
    }

    private void addResearchButton(Table t){
        addNamedButton(t, Icon.tree, "PESQ", Styles.cleari, 56f, () -> ui.research.show())
            .name("compact-research").tooltip("@research")
            .update(b -> b.setColor(ui.research != null && ui.research.isShown()
                ? Pal.accent : Color.white));
    }

    private void addPlacementButtons(Table t){
        addNamedButton(t, Icon.cancel, "CANC", Styles.cleari, 56f, () -> control.input.cancelPlacement())
            .name("compact-cancel").tooltip("@close");
        //instead of pausing, this deselects the block and sends the unit to build the placed plans
        addNamedButton(t, Icon.ok, "OK", Styles.cleari, 56f, () -> control.input.deselectAndBuild())
            .name("compact-ok");
    }

    /** Red line while the armed block costs more than the core holds (plans still wait for items). */
    private void addMissingLabel(Table t, float width, int align){
        t.label(() -> control.input.block == null ? "" : ConstructionCost.missingText(control.input.block))
            .color(Color.scarlet).fontScale(0.75f).wrap().width(width).align(align).labelAlign(align).name("compact-missing")
            .with(l -> l.visible(() -> control.input.block != null && !ConstructionCost.missing(control.input.block).isEmpty()));
    }

    /** Petronio held by the core, against its capacity. */
    private void fillCoreItem(Table p){
        p.left().margin(6f);
        Image itemIcon = new Image(new TextureRegionDrawable(Items.petronio.uiIcon));
        itemIcon.setScaling(Scaling.fit);
        p.add(itemIcon).size(28f).padRight(6f);
        Label amount = new Label("0", Styles.outlineLabel);
        amount.update(() -> {
            orbital.world.blocks.storage.CoreBlock.CoreBuild core = player.core();
            //amount/capacity; containers and vaults next to the core raise the capacity
            amount.setText(core == null ? "0" : UI.formatAmount(core.items.get(Items.petronio)) + "/" + UI.formatAmount(core.storageCapacity));
            amount.setColor(core != null && core.storageCapacity > 0 && core.items.get(Items.petronio) >= core.storageCapacity ? Pal.remove : Color.white);
        });
        p.add(amount).left();
    }

    /** The most plentiful liquid of the core, against its capacity. */
    private void fillCoreLiquid(Table p){
        p.left().margin(6f);
        Image liquidIcon = new Image(Icon.liquid);
        liquidIcon.setScaling(Scaling.fit);
        p.add(liquidIcon).size(28f).padRight(6f);
        Label amount = new Label("0", Styles.outlineLabel);
        amount.update(() -> {
            orbital.world.blocks.storage.CoreBlock.CoreBuild core = player.core();
            Liquid best = null;
            float value = 0f;
            if(core != null && core.liquids != null){
                for(Liquid liquid : content.liquids()){
                    float current = core.liquids.get(liquid);
                    if(current > value){
                        value = current;
                        best = liquid;
                    }
                }
            }
            if(best == null || best.uiIcon == null){
                liquidIcon.setDrawable(Icon.liquid);
            }else{
                liquidIcon.setDrawable(best.uiIcon);
            }
            //amount/capacity; liquid containers and tanks next to the core raise the capacity
            long capacity = core == null ? 0 : (long)core.liquidStorageCapacity;
            amount.setText((best == null ? "0" : UI.formatAmount((long)value)) + "/" + UI.formatAmount(capacity));
            amount.setColor(best != null && capacity > 0 && value >= capacity - 0.5f ? Pal.remove : Color.white);
        });
        p.add(amount).left();
    }

    /** Points the selected Novidades unit at the chosen ore, without a command tablet. */
    private void mineCompact(Unit unit, @Nullable Item item){
        boolean all = item == null;
        //shared with the command tablet's MINE button: both routes must pick the same ore and
        //cancel any pending walk for the hull the pilot is flying
        Tile ore = orbital.input.InputHandler.commandLocalMine(unit, item);
        if(ore == null){
            ui.showInfoToast("@none.found", 2f);
            return;
        }
        ui.showInfoToast(Core.bundle.format("tablet.sent.mine",
            all ? Core.bundle.get("tablet.mine.all") : item.localizedName), 2f);
    }

    private void toggleCompactBuild(){
        if(state.isEditor()){
            compactEditorOpen = !compactEditorOpen;
        }else{
            compactBuildOpen = !compactBuildOpen;
        }
    }

    /** Opens the new construction catalogue; the classic palette stays hidden. */
    private void openBuildCatalog(){
        if(state.isEditor()){
            toggleCompactBuild();
            return;
        }
        closeCompactBuild();
        if(buildDialog == null) buildDialog = new BuildCatalogDialog();
        buildDialog.show();
    }

    /** Closes the construction palette opened by the top-left hammer, like a dialog's X. */
    public static void closeCompactBuild(){
        compactBuildOpen = false;
        compactEditorOpen = false;
    }

    private void showCompactMenu(){
        BaseDialog dialog = new BaseDialog("@menu");
        dialog.cont.button("@menu", Icon.menu, () -> {
            dialog.hide();
            ui.paused.runExitSave();
        }).width(220f).row();
        dialog.cont.button("@settings", Icon.settings, () -> {
            dialog.hide();
            ui.settings.show();
        }).width(220f).row();
        if(service.hasAchievementsUI()){
            dialog.cont.button("@pgs.achievements", Icon.info, () -> {
                dialog.hide();
                service.showAchievements();
            }).width(220f).row();
        }
        if(service.hasLeaderboardsUI()){
            dialog.cont.button("@pgs.leaderboards", Icon.book, () -> {
                dialog.hide();
                service.showLeaderboards();
            }).width(220f).row();
        }
        dialog.cont.button("@quit", Icon.exit, () -> {
            dialog.hide();
            Core.app.exit();
        }).width(220f).row();
        dialog.addCloseButton();
        dialog.show();
    }

    /**
     * Collapsible tablet-style command deck of the x86 (desktop) interface, always available
     * in-game there. The touch interface never adds it to the HUD (see {@link #rebuildHudStack}):
     * a tap on a unit opens its bar with the same ship controls, so it never acts, reserves room
     * or holds an armed order there.
     */
    private final UnitCommandTablet unitCommandTablet = new UnitCommandTablet();

    /** @return the command tablet, for panels that must not cover it; never on the stage on touch. */
    UnitCommandTablet commandTablet(){
        return unitCommandTablet;
    }

    /**
     * @return the top of the command tablet while it shows somewhere between the two x positions,
     * otherwise 0. Popups of a building low on the screen stay above it, or it hides their buttons.
     */
    float commandTabletTop(float left, float right){
        if(unitCommandTablet == null || !unitCommandTablet.visible || unitCommandTablet.parent == null || !shown()) return 0f;
        var pos = unitCommandTablet.localToStageCoordinates(new arc.math.geom.Vec2());
        float x = pos.x - Core.scene.marginLeft, y = pos.y - Core.scene.marginBottom;
        return right <= x || left >= x + unitCommandTablet.getWidth() ? 0f : y + unitCommandTablet.getHeight();
    }

    /** @return whether the command tablet waits for a tap on the map to place an order. */
    public boolean awaitingMapOrder(){
        return unitCommandTablet.awaitingMapTap();
    }

    /** Esc/Back: drops an armed command tablet order. @return whether one was dropped. */
    public boolean cancelMapOrder(){
        return unitCommandTablet.cancelPendingOrder();
    }

    private void buildTestFeaturesPanel(Group parent){
        parent.fill(t -> {
            t.bottom().right();
            //keep the right-hand stack off the screen edge: the test panel's long localized
            //labels need room, and a flush panel clips its text on Android's scaled UI
            t.marginRight(8f);
            //Battle royale is a pure squad fight: no command tablet or build palette.
            t.visible(() -> shown() && state.isGame() && !BattleRoyaleMode.active() && !compactChatOpen);
            t.touchable = Touchable.childrenOnly;

            boolean[] wasTest = {!TestNewFeaturesMode.active()};
            float[] lastPad = {Float.NaN};

            t.update(() -> {
                boolean test = TestNewFeaturesMode.active();
                boolean firstLayout = Float.isNaN(lastPad[0]);
                boolean modeChanged = test != wasTest[0];

                //the block menu owns the bottom-right corner in every mode: the whole stack
                //(tablet + test panel) sits above it, even with the square expanded. Leaving
                //the stack at the bottom was what made the three panels overlap.
                float currentMenuHeight = blockfrag.menuHeight();
                if(BuildMenuPreference.oldMenuEnabled()){
                    //the information box grows and shrinks while the player scrolls. Reserving
                    //the largest height keeps the stack from repeatedly jumping up and down.
                    buildMenuReservation = Math.max(buildMenuReservation, currentMenuHeight);
                }else{
                    buildMenuReservation = 0f;
                }
                //the open compact module strip spans the bottom edge of a vertical phone: sit above it
                float strip = compactStripHeight();
                float pad = 4f + buildMenuReservation + 8f + strip;

                //only rebuild when the set of panels changes. The classic build menu can grow
                //when its information box appears; clearing the stack at that point made the
                //command tablet disappear and flash again while the player was scrolling.
                if(firstLayout || modeChanged){
                    wasTest[0] = test;
                    t.clearChildren();
                    rebuildHudStack(t);
                }

                //the expanded tablet is sized from the real space occupied by the panels below
                //it. This keeps the menus separate on the desktop and x86 Android ui. The touch
                //interface has no tablet.
                if(!mobile){
                    float scale = Math.max(0.01f, Scl.scl(1f));
                    float toolsHeight = 0f;
                    if(testFeaturesPanel != null){
                        toolsHeight = Math.max(testFeaturesPanel.getHeight(), testFeaturesPanel.getPrefHeight()) / scale;
                        //include the panel's own 8-unit margin on both sides
                        toolsHeight += 16f;
                    }
                    float sceneHeight = Core.scene.getHeight() / scale;
                    //12 units above the build menu, 6 between the panels and 8 at the screen top
                    float availableHeight = sceneHeight - buildMenuReservation - toolsHeight - 26f - strip;
                    unitCommandTablet.setAvailableHeight(availableHeight);
                }

                if(firstLayout || Math.abs(pad - lastPad[0]) > 0.5f){
                    lastPad[0] = pad;
                    t.marginBottom(pad);
                    //the margin changed, so the parent hierarchy needs a new layout. Keeping
                    //the children intact makes the adjustment smooth instead of a rebuild.
                    t.invalidateHierarchy();
                }
            });
        });

        buildEnemyBuildPlacer(parent);
    }

    /** Status dot of a friend row: green while online, blue while offline. */
    private static class FriendDot extends Element{
        final boolean online;

        FriendDot(boolean online){
            this.online = online;
        }

        @Override
        public void draw(){
            Draw.color(online ? LogicDisplay.scanGreen : LogicDisplay.scanOfflineBlue);
            Fill.circle(x + width / 2f, y + height / 2f, Math.min(width, height) / 2f);
            Draw.color();
        }
    }

    /** Solid opaque panel background matching the Orbital HUD (no translucency behind menus). */
    private static Drawable opaqueHudPanel(){
        if(!(Tex.whiteui instanceof TextureRegionDrawable d)) return Styles.black;
        Drawable bg = d.tint(new Color(OrbitalTheme.spaceBlue.r, OrbitalTheme.spaceBlue.g, OrbitalTheme.spaceBlue.b, 1f));
        Color border = OrbitalTheme.cyanDeep;
        return new BaseDrawable(){
            @Override
            public void draw(float x, float y, float width, float height){
                bg.draw(x, y, width, height);
                Draw.color(border.r, border.g, border.b, 1f);
                Fill.rect(x + width / 2f, y + height - 1.5f, width, 3f);
                Draw.color();
            }
        };
    }

    /** Fade + short upward slide shared by the ARM and x86 Chat/Friends menus. @return new progress 0..1 */
    private static float animateMenu(Element panel, boolean closing, float current){
        float next = closing
            ? Math.max(0f, current - Time.delta / menuCloseTime)
            : Math.min(1f, current + Time.delta / menuOpenTime);
        float eased = closing ? Interp.pow2In.apply(next) : Interp.pow3Out.apply(next);
        panel.color.a = eased;
        panel.setTranslation(0f, -(1f - eased) * Scl.scl(28f));
        return next;
    }

    /** Opens the x86 Chat/Friends overlay above the classic HUD; the panel only covers part of the screen. */
    private void openX86Chat(boolean friends){
        if(!x86ChatOpen) x86ChatAnim = 0f;
        x86ChatClosing = false;
        x86ChatFriends = friends;
        x86ChatOpen = true;
        friendsOpen = true;
        buildingStatus.hide();
    }

    /** Bottom Chat/Friends buttons and the partial-screen menu for the x86/desktop classic HUD. */
    private void buildClassicChatBar(Group parent){
        parent.fill(overlay -> {
            overlay.name = "classic-chat-panel";
            overlay.touchable = Touchable.enabled;
            overlay.visible(() -> classicHudActive() && !mobile && shown() && !state.isMenu() && !state.isEditor()
                && !BattleRoyaleMode.active() && x86ChatOpen);
            //swallow touches outside the panel so the menu does not leak clicks to the world
            overlay.addListener(new arc.scene.event.InputListener(){
                @Override
                public boolean touchDown(arc.scene.event.InputEvent event, float x, float y, int pointer, arc.input.KeyCode button){
                    return true;
                }
            });

            //opaque partial-screen panel anchored above the Chat/Friends bar
            Table panel = new Table(opaqueHudPanel());
            panel.margin(8f);
            panel.top().left();
            panel.touchable = Touchable.enabled;

            float width = friendsPanelWidth();
            Table header = new Table();
            header.defaults().height(40f);
            Label title = new Label("", Styles.defaultLabel);
            title.setColor(Pal.accent);
            title.update(() -> title.setText(Core.bundle.get(x86ChatFriends ? "compact.chat.tab.friends" : "compact.chat.button")));
            header.add(title).left().growX().padLeft(4f);
            ImageButton closeBtn = new ImageButton(Icon.cancel, Styles.defaulti);
            closeBtn.clicked(() -> {
                x86ChatClosing = true;
                friendsOpen = false;
                stopVoiceCapture();
            });
            header.add(closeBtn).size(40f).tooltip(Core.bundle.get("close"));
            panel.add(header).width(width).padBottom(8f).row();

            Table content = new Table();
            content.top().left();
            panel.add(content).width(width).top().left();

            overlay.bottom();
            overlay.add(panel).center().padBottom(64f);

            boolean[] lastMode = {false};
            boolean[] hasMode = {false};
            long[] lastSig = {Long.MIN_VALUE};
            overlay.update(() -> {
                if(!x86ChatOpen){
                    x86ChatAnim = 0f;
                    panel.color.a = 0f;
                    stopVoiceCapture();
                    return;
                }

                x86ChatAnim = animateMenu(panel, x86ChatClosing, x86ChatAnim);
                if(x86ChatClosing && x86ChatAnim <= 0.0001f){
                    x86ChatOpen = false;
                    x86ChatClosing = false;
                    return;
                }
                if(x86ChatClosing) return;

                boolean modeChanged = !hasMode[0] || x86ChatFriends != lastMode[0];
                long signature = friendsSignature();
                boolean typing = Core.scene.getKeyboardFocus() instanceof TextField;
                if(modeChanged || (signature != lastSig[0] && !typing)){
                    hasMode[0] = true;
                    lastMode[0] = x86ChatFriends;
                    lastSig[0] = signature;
                    if(x86ChatFriends){
                        rebuildFriendsPanel(content);
                    }else{
                        float scale = Math.max(0.01f, Scl.scl(1f));
                        rebuildCompactChatOnly(content, Core.graphics.getHeight() / scale);
                    }
                    content.color.a = 0f;
                }else{
                    refreshFriendsMessages(false);
                }
                if(content.color.a < 1f){
                    content.color.a = Math.min(1f, content.color.a + Time.delta / 0.14f);
                }
            });
        });

        //added after the overlay so the buttons stay on top and side by side while a menu is open
        parent.fill(bar -> {
            bar.name = "classic-chat-bar";
            bar.bottom().marginBottom(12f);
            bar.touchable = Touchable.childrenOnly;
            bar.visible(() -> classicHudActive() && !mobile && shown() && !state.isMenu() && !state.isEditor()
                && !BattleRoyaleMode.active());

            Table row = new Table();
            row.touchable = Touchable.childrenOnly;

            TextButton friendsBtn = new TextButton("", Styles.defaultt);
            friendsBtn.name = "classic-friends-button";
            friendsBtn.getLabel().setWrap(false);
            friendsBtn.clicked(() -> openX86Chat(true));
            friendsBtn.update(() -> updateFriendsButtonState(friendsBtn));
            row.add(friendsBtn).height(44f).padRight(6f);

            TextButton chatBtn = new TextButton("", Styles.defaultt);
            chatBtn.name = "classic-chat-button";
            chatBtn.getLabel().setWrap(false);
            chatBtn.clicked(() -> openX86Chat(false));
            chatBtn.update(() -> {
                int unread = orbital.net.FriendsChat.totalUnread();
                String base = Core.bundle.get("compact.chat.button");
                chatBtn.setText(unread > 0 ? base + " (" + unread + ")" : base);
                chatBtn.getLabel().setColor(unread > 0 ? LogicDisplay.scanGreen : Color.white);
            });
            row.add(chatBtn).height(44f).padLeft(4f).padRight(4f);

            bar.add(row).center();
        });
    }

    /**
     * Bottom bar and collapsible Chat / Friends drawers for the ARM vertical layout ({@link #buildCompactTall}).
     * Replaces the top-left friends button on portrait touch screens without altering landscape or x86.
     */
    private void buildCompactChatBar(Group parent){
        parent.fill(bar -> {
            bar.name = "compact-bottom-bar";
            bar.bottom().marginBottom(18f).marginLeft(8f).marginRight(8f);
            bar.touchable = Touchable.childrenOnly;
            bar.visible(() -> compactHudActive() && !compactWide() && shown() && !state.isMenu()
                && !orbital.input.TestFeaturesMoveControl.moduleBarOpen() && !compactChatOpen);

            Table row = new Table();
            row.touchable = Touchable.childrenOnly;

            //left column holds the Friends button right beside the centered Chat button (clear of the Novidades panel on the right)
            Table leftCol = new Table();
            leftCol.right();
            TextButton friendsBtn = new TextButton("", Styles.defaultt);
            friendsBtn.name = "compact-friends-button";
            friendsBtn.getLabel().setWrap(false);
            friendsBtn.clicked(() -> {
                if(!compactChatOpen) compactChatAnim = 0f;
                compactChatClosing = false;
                compactDrawerFriends = true;
                compactChatOpen = true;
                friendsOpen = true;
                buildingStatus.hide();
            });
            friendsBtn.update(() -> updateFriendsButtonState(friendsBtn));
            leftCol.add(friendsBtn).height(44f).padRight(6f).right();
            row.add(leftCol).growX().uniformX().right();

            TextButton chatBtn = new TextButton("", Styles.defaultt);
            chatBtn.name = "compact-chat-button";
            chatBtn.getLabel().setWrap(false);
            chatBtn.clicked(() -> {
                if(!compactChatOpen) compactChatAnim = 0f;
                compactChatClosing = false;
                compactDrawerFriends = false;
                compactChatOpen = true;
                friendsOpen = true;
                buildingStatus.hide();
            });
            chatBtn.update(() -> {
                int unread = orbital.net.FriendsChat.totalUnread();
                String base = Core.bundle.get("compact.chat.button");
                chatBtn.setText(unread > 0 ? base + " (" + unread + ")" : base);
                chatBtn.getLabel().setColor(unread > 0 ? LogicDisplay.scanGreen : Color.white);
            });
            row.add(chatBtn).height(44f).padLeft(4f).padRight(4f).center();

            //right spacer balances the left column so the Chat button stays centered on screen
            row.add().growX().uniformX();

            bar.add(row).growX();
        });

        parent.fill(drawer -> {
            drawer.name = "compact-chat-panel";
            drawer.touchable = Touchable.childrenOnly;
            drawer.visible(() -> compactHudActive() && !compactWide() && shown() && !state.isMenu() && compactChatOpen);

            //full-screen opaque panel: hides every HUD button behind it instead of letting them show
            //through or overlap the menu (Chat and Friends share the same solid background)
            Table panel = new Table(opaqueHudPanel());
            panel.margin(8f);
            panel.top().left();
            //swallow touches so taps on the drawer do not leak to world orders behind it
            panel.touchable = Touchable.enabled;
            panel.addListener(new arc.scene.event.InputListener(){
                @Override
                public boolean touchDown(arc.scene.event.InputEvent event, float x, float y, int pointer, arc.input.KeyCode button){
                    return true;
                }
            });

            Table header = new Table();
            header.defaults().height(40f);

            Label title = new Label("", Styles.defaultLabel);
            title.setColor(Pal.accent);
            title.update(() -> title.setText(Core.bundle.get(compactDrawerFriends ? "compact.chat.tab.friends" : "compact.chat.button")));
            header.add(title).left().growX().padLeft(4f);

            ImageButton closeBtn = new ImageButton(Icon.cancel, Styles.defaulti);
            closeBtn.clicked(() -> {
                compactChatClosing = true;
                friendsOpen = false;
                stopVoiceCapture();
            });
            header.add(closeBtn).size(40f).tooltip(Core.bundle.get("close"));

            panel.add(header).growX().padBottom(8f).row();

            Table content = new Table();
            content.top().left();
            panel.add(content).grow().top().left();

            drawer.add(panel).grow();
            boolean[] lastMode = {false};
            boolean[] hasMode = {false};
            long[] lastSig = {Long.MIN_VALUE};

            drawer.update(() -> {
                if(!compactChatOpen){
                    compactChatAnim = 0f;
                    panel.color.a = 0f;
                    stopVoiceCapture();
                    return;
                }

                compactChatAnim = animateMenu(panel, compactChatClosing, compactChatAnim);
                if(compactChatClosing && compactChatAnim <= 0.0001f){
                    compactChatOpen = false;
                    compactChatClosing = false;
                    return;
                }
                if(compactChatClosing) return;

                boolean modeChanged = !hasMode[0] || compactDrawerFriends != lastMode[0];
                long signature = friendsSignature();
                boolean typing = Core.scene.getKeyboardFocus() instanceof TextField;

                if(modeChanged || (signature != lastSig[0] && !typing)){
                    hasMode[0] = true;
                    lastMode[0] = compactDrawerFriends;
                    lastSig[0] = signature;
                    if(compactDrawerFriends){
                        rebuildFriendsPanel(content);
                    }else{
                        float scale = Math.max(0.01f, Scl.scl(1f));
                        rebuildCompactChatOnly(content, Core.graphics.getHeight() / scale);
                    }
                    content.color.a = 0f;
                }else{
                    refreshFriendsMessages(false);
                }
                if(content.color.a < 1f){
                    content.color.a = Math.min(1f, content.color.a + Time.delta / 0.14f);
                }
            });
        });
    }

    /** Chat-only view opened from the centered bottom Chat button (no friend list or add form). */
    private void rebuildCompactChatOnly(Table content, float screenHeight){
        stopVoiceCapture();
        String draftOwner = friendsMessagesFriend == null ? null : friendsMessagesFriend.name;
        String draft = friendsChatField == null ? "" : friendsChatField.getText();

        content.clearChildren();
        friendsMessages = null;
        friendsMessagesPane = null;
        friendsChatField = null;
        friendsMessagesFriend = null;
        friendsMessagesSig = Long.MIN_VALUE;

        var friends = Friends.load();
        if(selectedFriend != null && !friends.contains(selectedFriend, true)){
            String wanted = selectedFriend.name;
            selectedFriend = friends.find(other -> other.name.equalsIgnoreCase(wanted));
        }
        if(selectedFriend == null && !friends.isEmpty()){
            selectedFriend = friends.first();
        }

        if(selectedFriend == null){
            content.add().expandY().row();
            content.table(box -> {
                box.center();
                box.image(Icon.chat).size(32f).color(Pal.accent).padBottom(6f).row();
                box.add(Core.bundle.get("compact.chat.button")).color(Pal.accent).padBottom(4f).row();
                box.add(Core.bundle.get("compact.chat.empty")).color(Color.lightGray).wrap().width(280f).labelAlign(Align.center);
            }).center().growX().row();
            content.add().expandY();
            return;
        }

        Friends.updateLastSeen(friends);
        var connected = Friends.connectedNames();
        String[] lobby = Friends.lobbyPuids();
        int online = Friends.onlineCount(friends, connected, lobby);
        Color theme = online > 0 ? LogicDisplay.scanGreen : LogicDisplay.scanOfflineBlue;
        float width = friendsPanelWidth();
        String keep = draftOwner != null && draftOwner.equalsIgnoreCase(selectedFriend.name) ? draft : "";

        buildFriendsChat(content, selectedFriend, theme, width, screenHeight, keep);
    }

    /** Updates the status text, online/offline color and incoming-message toast for a friends button. */
    private void updateFriendsButtonState(TextButton button){
        //a closed panel never gets the touch-up that ends a push-to-talk capture
        if(!friendsOpen) stopVoiceCapture();
        if(player == null) return;
        orbital.net.FriendsChat.flushOutbox();
        var friends = Friends.load();
        int online = Friends.onlineCount(friends, Friends.connectedNames(), Friends.lobbyPuids());
        boolean anyOnline = online > 0;
        int unread = orbital.net.FriendsChat.totalUnread();
        boolean connected = anyOnline || net.active() ||
            (orbital.net.EosBridge.isAvailable() && orbital.net.EosBridge.nativeConnectLoginStatus() == 2);
        String label = !connected ? Core.bundle.get("friends.button.offline") :
            friends.isEmpty() ? Core.bundle.get("friends.button.none") : Core.bundle.format("friends.button.count", online);
        button.setText(unread > 0 ? label + " (" + unread + ")" : label);
        button.getLabel().setColor(anyOnline ? LogicDisplay.scanGreen : LogicDisplay.scanOfflineBlue);

        //incoming message while this conversation is not on screen: ping + toast (throttled)
        if(unread > lastNotifyUnread){
            boolean reading = friendsOpen && selectedFriend != null && selectedFriend.puid != null && selectedFriend.puid.equals(orbital.net.FriendsChat.lastSenderPuid);
            if(!reading && System.currentTimeMillis() - lastNotifyAt > 1000){
                lastNotifyAt = System.currentTimeMillis();
                Sounds.uiNotify.play();
                String sender = orbital.net.FriendsChat.lastSenderPuid;
                for(Friends.Friend friend : friends){
                    if(friend.puid != null && friend.puid.equals(sender)) sender = friend.name;
                }
                ui.showInfoToast(Core.bundle.format("friends.notify", sender), 4f);
            }
        }
        lastNotifyUnread = unread;
    }

    /**
     * Friends HUD widget (both layouts, see docs/AMIGOS_HUD.md): a status button whose text is the
     * online friend count (green with someone online, blue otherwise; plain "Friends" while the list
     * is empty), opening a collapsible list in the same colours.
     */
    private void buildFriendsWidget(Table parent){
        parent.top().left();

        TextButton button = new TextButton("", Styles.defaultt);
        button.clicked(() -> friendsOpen = !friendsOpen);
        button.update(() -> updateFriendsButtonState(button));
        parent.add(button).left().row();

        Table panel = new Table(Styles.black6);
        panel.margin(6f);
        //the panel background must swallow touches, otherwise clicks leak through to world orders behind it
        panel.touchable = Touchable.enabled;
        panel.addListener(new arc.scene.event.InputListener(){
            @Override
            public boolean touchDown(arc.scene.event.InputEvent event, float x, float y, int pointer, arc.input.KeyCode button){
                return true;
            }
        });
        parent.add(panel).left().visible(() -> friendsOpen).row();

        long[] sig = {Long.MIN_VALUE};
        panel.update(() -> {
            long signature = friendsSignature();
            //never rebuild the whole panel under a focused text field: it would drop the text being typed
            //(and clearing a focused field mid-touch crashes arc's scene focus handling). The message
            //area is a separate table, so the conversation keeps updating while the user types.
            boolean typing = Core.scene.getKeyboardFocus() instanceof TextField;
            if(signature != sig[0] && !typing){
                sig[0] = signature;
                rebuildFriendsPanel(panel);
            }else{
                refreshFriendsMessages(false);
            }
        });
    }

    private int friendSlots(){
        return player == null ? 0 : Friends.slotsFor(friendCapacity.level(player.team()));
    }


    /** Width of the friends panel in ui units: never wider than the screen, roomier on wide desktops. */
    private float friendsPanelWidth(){
        float screen = Core.graphics.getWidth() / Scl.scl(1f);
        if(compactChatOpen && compactHudActive() && !compactWide()){
            return Math.max(220f, screen - 24f);
        }
        return Mathf.clamp(screen - 24f, 220f, friendsWide() ? 460f : 360f);
    }

    /** Wide screens keep every chat control on one row; narrow ones split them in two. */
    private boolean friendsWide(){
        return !mobile && Core.graphics.getWidth() / Scl.scl(1f) >= 900f;
    }

    /** Structure of the panel only: messages, reactions and the reply target refresh on their own. */
    private long friendsSignature(){
        var friends = Friends.load();
        var connected = Friends.connectedNames();
        String[] lobby = Friends.lobbyPuids();
        StringBuilder sb = new StringBuilder();
        for(Friends.Friend friend : friends){
            sb.append(friend.puid).append(':').append(friend.name).append(friend.favorite ? '*' : '.')
                .append(Friends.isOnline(friend, connected, lobby) ? '+' : '-').append(';');
        }
        String selected = selectedFriend == null ? "" : selectedFriend.name + "|" + Friends.candidatePuid(selectedFriend);
        return (sb + "|" + friendSlots() + "|" + (int)friendsPanelWidth() + "|" + friendsWide() + "|" + Core.graphics.getHeight() + "|" + selected).hashCode();
    }

    private void startVoiceCapture(String puid){
        if(Vars.voiceCapture == null || puid == null || puid.isEmpty()) return;
        stopVoiceCapture();
        voiceCapturePuid = puid;
        Vars.voiceCapture.get(puid, true);
    }

    /** Ends a capture started from this panel; safe to call every frame. */
    private void stopVoiceCapture(){
        String puid = voiceCapturePuid;
        if(puid == null) return;
        voiceCapturePuid = null;
        try{
            if(Vars.voiceCapture != null) Vars.voiceCapture.get(puid, false);
        }catch(Throwable ignored){
            //voice is best-effort
        }
    }

    /** True when push-to-talk to this friend cannot work right now. */
    private boolean voiceBlocked(Friends.Friend friend){
        return Vars.voiceCapture == null || friend.puid == null || friend.puid.isEmpty() || !orbital.net.EosBridge.isAvailable();
    }

    /** Short reason shown under the controls while Voice is disabled ("" when it works or the panel already says why). */
    private String voiceHint(Friends.Friend friend){
        //the "online chat unavailable" line at the top of the panel already covers a missing EOS bridge
        if(!orbital.net.EosBridge.isAvailable()) return "";
        if(friend.puid == null || friend.puid.isEmpty()) return Core.bundle.get("friends.voice.nopuid");
        if(Vars.voiceCapture == null) return Core.bundle.get("friends.voice.nomic");
        return "";
    }

    /** "<friend> speaking" while voice frames of a saved friend are arriving, "" otherwise. */
    private String friendsSpeakingText(){
        if(System.currentTimeMillis() - orbital.net.VoiceChat.lastVoiceMillis() > 700L) return "";
        String puid = orbital.net.VoiceChat.lastSpeakerPuid();
        if(puid == null || puid.isEmpty()) return "";
        for(Friends.Friend friend : Friends.load()){
            if(puid.equals(friend.puid)) return Core.bundle.format("friends.voice.speaking", Friends.displayText(friend.name));
        }
        return "";
    }

    /** Adds a row that only exists while its text is non-empty; re-evaluated every frame without rebuilding the panel. */
    private void addFriendsLine(Table parent, Prov<String> text, Color color, float width){
        Table line = new Table();
        String[] shown = {""};
        line.update(() -> {
            String current = text.get();
            if(current == null) current = "";
            if(current.equals(shown[0])) return;
            shown[0] = current;
            line.clearChildren();
            if(!current.isEmpty()) line.add(current).color(color).wrap().width(width).left();
        });
        parent.add(line).left().row();
    }

    /** Scroll wheel focus follows the cursor on desktop, so the wheel never keeps scrolling a pane the mouse left. */
    private void updateFriendsPaneScroll(ScrollPane pane){
        if(mobile) return;
        Element hit = Core.scene.hit(Core.input.mouseX(), Core.input.mouseY(), true);
        if(hit != null && hit.isDescendantOf(pane)){
            pane.requestScroll();
        }else if(pane.hasScroll()){
            Core.scene.setScrollFocus(null);
        }
    }

    /** True when the event came from a button inside the row, so the row's own click must not fire too. */
    private static boolean fromButton(InputEvent event){
        Element target = event.targetActor;
        return target != null && (target instanceof Button || target.isDescendantOf(e -> e instanceof Button));
    }

    private void rebuildFriendsPanel(Table panel){
        //a rebuild drops a pressed Voice button without its touch-up: end the capture first
        stopVoiceCapture();
        //keep what was being typed across a rebuild of the same conversation
        String draftOwner = friendsMessagesFriend == null ? null : friendsMessagesFriend.name;
        String draft = friendsChatField == null ? "" : friendsChatField.getText();

        panel.clearChildren();
        friendsMessages = null;
        friendsMessagesPane = null;
        friendsChatField = null;
        friendsMessagesFriend = null;
        friendsMessagesSig = Long.MIN_VALUE;

        var friends = Friends.load();
        Friends.updateLastSeen(friends);
        var connected = Friends.connectedNames();
        String[] lobby = Friends.lobbyPuids();
        int online = Friends.onlineCount(friends, connected, lobby);
        int slots = friendSlots();
        Color theme = online > 0 ? LogicDisplay.scanGreen : LogicDisplay.scanOfflineBlue;
        float width = friendsPanelWidth();
        float screenHeight = Core.graphics.getHeight() / Scl.scl(1f);

        panel.label(() -> Core.bundle.format("friends.header", friends.size, slots)).color(theme).width(width).left().row();
        //without the EOS bridge nothing typed here can leave the device: say so instead of promising delivery
        addFriendsLine(panel, () -> orbital.net.EosBridge.isAvailable() ? "" : Core.bundle.get("friends.online.unavailable"), Color.lightGray, width);
        addFriendsLine(panel, this::friendsSpeakingText, LogicDisplay.scanGreen, width);
        if(friends.isEmpty()){
            panel.label(() -> Core.bundle.get("friends.empty")).color(Color.gray).left().row();
        }

        //the list reloads as new objects after a cloud merge: keep the selection by name
        if(selectedFriend != null && !friends.contains(selectedFriend, true)){
            String wanted = selectedFriend.name;
            selectedFriend = friends.find(other -> other.name.equalsIgnoreCase(wanted));
        }

        //favorites first, each player demarcated in their own framed square
        Table list = new Table();
        list.top().left();
        var displayFriends = new Seq<Friends.Friend>(friends);
        displayFriends.sort((a, b) -> Boolean.compare(b.favorite, a.favorite));
        for(Friends.Friend friend : displayFriends){
            boolean isOnline = Friends.isOnline(friend, connected, lobby);
            Color rowColor = isOnline ? LogicDisplay.scanGreen : LogicDisplay.scanOfflineBlue;

            Table row = new Table(Tex.pane);
            row.margin(4f);
            //the whole framed square selects the friend, not only the name and the dot
            row.touchable = Touchable.enabled;
            row.add(new FriendDot(isOnline)).size(12f).padRight(6f);
            Table nameCell = new Table();
            addEmojiText(nameCell, friend.name, Color.white);
            row.add(nameCell).left().padRight(6f);
            row.add().growX();
            row.label(() -> Core.bundle.get(isOnline ? "friends.online" : "friends.offline")).color(rowColor).padRight(4f);
            var star = row.button(new TextureRegionDrawable(Icon.star), Styles.cleari, 24f, () -> {
                friend.favorite = !friend.favorite;
                Friends.save(Friends.load());
            }).padRight(14f).get(); //wide gap: the remove button next to it must not be hit by accident
            star.update(() -> {
                if(friend.favorite){
                    float blink = 0.55f + 0.45f * Mathf.absin(Time.globalTime, 6f, 1f);
                    star.setColor(Tmp.c1.set(Color.valueOf("ffd700")).a(blink));
                }else{
                    star.setColor(Color.gray);
                }
            });
            row.button(Icon.cancel, Styles.cleari, () -> ui.showConfirm("@confirm", Core.bundle.format("friends.remove.confirm", friend.name), () -> {
                var updated = new Seq<Friends.Friend>(Friends.load());
                updated.remove(other -> other.name.equalsIgnoreCase(friend.name));
                if(selectedFriend != null && selectedFriend.name.equalsIgnoreCase(friend.name)) selectedFriend = null;
                Friends.save(updated);
            })).size(24f);
            //a click (not a touch-down) selects, so dragging the list to scroll it selects nobody; selection
            //alone changes the signature, so the panel rebuilds next frame, after the touch ended
            row.addListener(new ClickListener(){
                @Override
                public void clicked(InputEvent event, float x, float y){
                    if(fromButton(event) || selectedFriend == friend) return;
                    selectedFriend = friend;
                    replyTargetId = 0;
                    hoveredMessageId = -1;
                    emojiPickerOpen = false;
                }
            });

            list.add(row).growX().row();
        }

        if(!friends.isEmpty()){
            ScrollPane listPane = new ScrollPane(list, Styles.smallPane);
            listPane.setScrollingDisabledX(true);
            listPane.setFadeScrollBars(false);
            listPane.setOverscroll(false, false);
            listPane.update(() -> updateFriendsPaneScroll(listPane));
            float maxListH = (compactChatOpen && compactHudActive() && !compactWide())
                ? Math.max(96f, screenHeight * 0.30f)
                : x86ChatOpen ? Math.max(72f, screenHeight * 0.16f)
                : Math.max(96f, screenHeight * 0.26f);
            panel.add(listPane).width(width).maxHeight(maxListH).left().row();
        }

        if(selectedFriend != null && !friends.contains(selectedFriend, true)) selectedFriend = null;
        if(selectedFriend != null){
            String keep = draftOwner != null && draftOwner.equalsIgnoreCase(selectedFriend.name) ? draft : "";
            buildFriendsChat(panel, selectedFriend, theme, width, screenHeight, keep);
        }

        Table addRow = new Table();
        TextField field = new TextField();
        field.setMessageText(Core.bundle.get("friends.add.placeholder"));
        addRow.add(field).growX().height(36f).padRight(4f);
        var addButton = addRow.button("@friends.add", Styles.defaultt, () -> {
            String name = Strings.stripColors(field.getText().trim());
            if(name.isEmpty() || player == null) return;
            var current = Friends.load();
            if(Friends.containsIgnoreCase(current, name)) return;
            int cap = friendSlots();
            if(!Friends.canAdd(current, cap)){
                ui.showInfoToast(friendCapacity.hint(player.team(), current.size), 3f);
                return;
            }
            current.add(new Friends.Friend(name));
            Friends.save(current);
            field.setText("");
            Core.scene.setKeyboardFocus(null);
        }).height(36f).get();
        //evaluated every frame: completing an evolution unlocks the button without reopening the panel
        addButton.update(() -> addButton.setDisabled(player == null || !Friends.canAdd(Friends.load(), friendSlots())));

        panel.add(addRow).width(width).left().padTop(4f).row();
        //a greyed-out Add button with no explanation looks broken: say what unlocks more slots
        addFriendsLine(panel, () -> {
            if(player == null) return "";
            int cap = friendSlots();
            var current = Friends.load();
            return Friends.canAdd(current, cap) ? "" : friendCapacity.hint(player.team(), current.size);
        }, Color.lightGray, width);
    }

    /** Emoji height in ui units matching one line of label text. */
    private static float emojiSize(){
        return Fonts.def.getLineHeight() / Scl.scl(1f);
    }

    private static void addEmojiImage(Table row, TextureRegion region){
        float size = emojiSize();
        row.add(new Image(region)).size(size * region.width / Math.max(1f, region.height), size).padLeft(1f).padRight(1f);
    }

    /**
     * Adds mixed text/emoji content to a row: atlas pictograms for emoji codepoints, font text for the rest.
     * An emoji the atlas cannot draw falls back to its shortcode instead of vanishing.
     */
    private void addEmojiText(Table row, String text, Color color){
        for(Object seg : EmojiAtlas.segment(text)){
            if(seg instanceof Integer cp){
                var region = EmojiAtlas.region(cp);
                if(region != null){
                    addEmojiImage(row, region);
                }else{
                    row.add(Friends.emojiFallback(cp)).color(color);
                }
            }else{
                String part = (String)seg;
                row.label(() -> Friends.displayText(part)).color(color);
            }
        }
    }

    /**
     * Like {@link #addEmojiText} but wrapped to a width (ui units), one row of {@code target} per line.
     * Text without atlas emoji is a single wrapped label; mixed content is flowed word by word.
     */
    private void addEmojiTextWrapped(Table target, String text, Color color, float width){
        Seq<Object> segments = EmojiAtlas.segment(text);
        if(!segments.contains(seg -> seg instanceof Integer)){
            target.add(Friends.displayText(text)).color(color).wrap().width(width).left().row();
            return;
        }

        //tokens: words (keeping their trailing space) and emoji regions
        Seq<Object> tokens = new Seq<>();
        for(Object seg : segments){
            String words;
            if(seg instanceof Integer cp){
                var region = EmojiAtlas.region(cp);
                if(region != null){
                    tokens.add(region);
                    continue;
                }
                words = Friends.emojiFallback(cp);
            }else{
                words = Friends.displayText((String)seg);
            }
            for(String word : words.split("(?<= )")){
                //a word with no spaces at all still has to break somewhere
                while(word.length() > 24){
                    int cut = Character.isHighSurrogate(word.charAt(23)) ? 25 : 24;
                    cut = Math.min(cut, word.length());
                    tokens.add(word.substring(0, cut));
                    word = word.substring(cut);
                }
                if(!word.isEmpty()) tokens.add(word);
            }
        }

        GlyphLayout layout = new GlyphLayout();
        float budget = Scl.scl(width), used = 0f, size = emojiSize();
        StringBuilder run = new StringBuilder();
        Table line = new Table();
        line.left();
        for(Object token : tokens){
            float tokenWidth;
            if(token instanceof TextureRegion region){
                tokenWidth = Scl.scl(size * region.width / Math.max(1f, region.height) + 2f);
            }else{
                layout.setText(Fonts.def, (String)token);
                tokenWidth = layout.width;
            }
            if(used > 0f && used + tokenWidth > budget){
                if(run.length() > 0) line.add(run.toString()).color(color);
                run.setLength(0);
                target.add(line).left().row();
                line = new Table();
                line.left();
                used = 0f;
            }
            if(token instanceof TextureRegion region){
                if(run.length() > 0) line.add(run.toString()).color(color);
                run.setLength(0);
                addEmojiImage(line, region);
            }else{
                run.append((String)token);
            }
            used += tokenWidth;
        }
        if(run.length() > 0) line.add(run.toString()).color(color);
        target.add(line).left().row();
    }

    /** Drops unpaired surrogates left behind by deleting half of an emoji in a text field. */
    private static String stripLoneSurrogates(String text){
        StringBuilder sb = new StringBuilder(text.length());
        for(int i = 0; i < text.length(); i++){
            char c = text.charAt(i);
            if(Character.isHighSurrogate(c)){
                if(i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))){
                    sb.append(c).append(text.charAt(++i));
                }
            }else if(!Character.isLowSurrogate(c)){
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Actions of the tapped message: reply to it, or toggle one of the four reactions. */
    private Table buildMessageActions(Friends.Friend friend, FriendsChat.Message message){
        Table actions = new Table();
        actions.button("@friends.reply", Styles.defaultt, () -> {
            //the reply preview and the message area pick this up on their own; the text field stays alive
            replyTargetId = message.id;
            hoveredMessageId = -1;
        }).height(28f).padRight(4f);

        for(int i = 0; i < FriendsChat.reactionCodePoints.length; i++){
            int emojiIndex = i;
            Runnable toggle = () -> {
                boolean on = (message.myMask & (1 << emojiIndex)) == 0;
                FriendsChat.react(Friends.convKey(friend), message.id, emojiIndex, on);
            };
            var region = EmojiAtlas.region(FriendsChat.reactionCodePoints[i]);
            if(region != null){
                actions.button(new TextureRegionDrawable(region), Styles.cleari, 28f, toggle).padRight(2f);
            }else{
                //no atlas: the reaction is still usable through its shortcode
                actions.button(Friends.emojiFallback(FriendsChat.reactionCodePoints[i]), Styles.defaultt, toggle).height(28f).padRight(2f);
            }
        }
        return actions;
    }

    private @Nullable FriendsChat.Message findMessage(Seq<FriendsChat.Message> lines, long id){
        for(FriendsChat.Message message : lines){
            if(message.id == id) return message;
        }
        return null;
    }

    private String messageExcerpt(@Nullable FriendsChat.Message message){
        if(message == null) return "";
        String text = Friends.displayText(message.text.replace("[", "("));
        return text.length() > 40 ? text.substring(0, 40) + "..." : text;
    }

    /** Chat thread of the selected friend: log, text input, send button and push-to-talk voice. */
    private void buildFriendsChat(Table panel, Friends.Friend friend, Color theme, float width, float screenHeight, String draft){
        Table chatHeader = new Table();
        chatHeader.label(() -> Core.bundle.get("friends.chat.with").replace("{0}", "")).color(theme);
        addEmojiText(chatHeader, friend.name, theme);
        if(orbital.net.ColonyVisits.canInvite() && friend.puid != null && !friend.puid.isEmpty()){
            chatHeader.button("@colony.invite", () -> orbital.ui.dialogs.ColonyVisitorsDialog.invite(friend))
                .height(36f).padLeft(6f);
        }
        panel.add(chatHeader).left().padTop(6f).row();
        panel.label(() -> {
            if(Friends.isOnline(friend, Friends.connectedNames(), Friends.lobbyPuids())) return Core.bundle.get("friends.chat.onlineNow");
            if(friend.lastSeenMillis <= 0) return Core.bundle.get("friends.offline");
            long diffMin = Math.max(0, (System.currentTimeMillis() - friend.lastSeenMillis) / 60000);
            if(diffMin < 60) return Core.bundle.format("friends.chat.seen.min", diffMin);
            if(diffMin < 1440) return Core.bundle.format("friends.chat.seen.hour", diffMin / 60);
            return Core.bundle.format("friends.chat.seen.day", diffMin / 1440);
        }).color(theme).left().row();

        //a PUID seen under this friend's name is only a candidate: names are not proof of identity, the user confirms
        String candidate = Friends.candidatePuid(friend);
        if(!candidate.isEmpty()){
            Table linkRow = new Table();
            String shortPuid = candidate.length() > 12 ? candidate.substring(0, 12) + "..." : candidate;
            linkRow.label(() -> Core.bundle.get("friends.link.found", "EOS ID seen: {0}").replace("{0}", shortPuid)).color(Color.lightGray).padRight(4f);
            linkRow.button(Core.bundle.get("friends.link", "Link"), Styles.defaultt, () -> ui.showConfirm(Core.bundle.get("friends.link", "Link"),
                Core.bundle.get("friends.link.confirm", "Link {0} to EOS ID {1}? Only confirm if this really is your friend.").replace("{0}", friend.name).replace("{1}", candidate),
                () -> {
                    if(!Friends.confirmPuid(friend, candidate)){
                        ui.showInfoToast(Core.bundle.get("friends.link.refused", "This EOS ID is already linked to another friend, or this friend was removed."), 4f);
                    }
                })
            ).height(28f);
            panel.add(linkRow).left().row();
        }

        //the whole stored history in its own scroll pane; this table is the only part refreshed while typing
        Table messages = new Table();
        messages.top().left();
        ScrollPane messagesPane = new ScrollPane(messages, Styles.smallPane);
        messagesPane.setScrollingDisabledX(true);
        messagesPane.setFadeScrollBars(false);
        messagesPane.setOverscroll(false, false);
        messagesPane.update(() -> {
            updateFriendsPaneScroll(messagesPane);
            if(friendsScrollEnd > 0){
                friendsScrollEnd--;
                messagesPane.setScrollPercentY(1f);
                messagesPane.updateVisualScroll();
            }
        });
        float maxMessagesH = x86ChatOpen ? Math.max(100f, screenHeight * 0.24f) : Math.max(120f, screenHeight * 0.34f);
        panel.add(messagesPane).width(width).maxHeight(maxMessagesH).left().row();
        friendsMessages = messages;
        friendsMessagesPane = messagesPane;
        friendsMessagesFriend = friend;
        friendsMessagesWidth = width - 18f; //room for the scroll bar
        refreshFriendsMessages(true);

        //reply preview: follows replyTargetId by itself, so replying never rebuilds the panel under the text field
        Table replyPreview = new Table();
        long[] shownReply = {0};
        replyPreview.update(() -> {
            if(shownReply[0] == replyTargetId) return;
            shownReply[0] = replyTargetId;
            replyPreview.clearChildren();
            if(replyTargetId == 0) return;
            var quoted = findMessage(FriendsChat.history(Friends.convKey(friend)), replyTargetId);
            replyPreview.add(Core.bundle.format("friends.replying", messageExcerpt(quoted))).color(theme).wrap().width(width - 28f).left();
            replyPreview.button(Icon.cancel, Styles.cleari, () -> replyTargetId = 0).size(20f).padLeft(4f);
        });
        panel.add(replyPreview).left().row();

        Table chatRow = new Table();
        TextField chatField = new TextField();
        chatField.setMessageText(Core.bundle.get("friends.chat.placeholder"));
        chatField.setMaxLength(FriendsChat.maxMessageChars);
        //the bitmap font has no emoji glyphs: with the default filter every typed or inserted emoji was silently erased
        chatField.setOnlyFontChars(false);
        if(draft != null && !draft.isEmpty()) chatField.setText(draft);
        friendsChatField = chatField;

        //the field draws emoji as blanks, so what is being typed is previewed with the atlas pictograms above it
        Table draftPreview = new Table();
        String[] shownDraft = {""};
        draftPreview.update(() -> {
            String text = chatField.getText();
            if(text.equals(shownDraft[0])) return;
            shownDraft[0] = text;
            draftPreview.clearChildren();
            if(!EmojiAtlas.segment(text).contains(seg -> seg instanceof Integer)) return;
            addEmojiTextWrapped(draftPreview, text.replace("[", "("), Color.lightGray, width);
        });
        panel.add(draftPreview).left().row();

        //emoji picker: a small grid that inserts the codepoint at the cursor; toggled by the button beside the field
        Table picker = new Table();
        boolean[] shownPicker = {false};
        picker.update(() -> {
            if(shownPicker[0] == emojiPickerOpen) return;
            shownPicker[0] = emojiPickerOpen;
            picker.clearChildren();
            if(!emojiPickerOpen) return;
            ScrollPane grid = ChatEmojiPicker.create(chatField, width);
            grid.update(() -> updateFriendsPaneScroll(grid));
            picker.add(grid).width(width).maxHeight(Math.max(36f, screenHeight * 0.18f));
        });
        panel.add(picker).left().row();

        chatRow.add(chatField).growX().height(36f).padRight(4f);
        var smiley = EmojiAtlas.region(0x1F600);
        if(smiley != null){
            chatRow.button(new TextureRegionDrawable(smiley), Styles.cleari, 24f, () -> emojiPickerOpen = !emojiPickerOpen).size(36f).padRight(4f);
        }else{
            chatRow.button(":)", Styles.defaultt, () -> emojiPickerOpen = !emojiPickerOpen).size(36f).padRight(4f);
        }
        Runnable send = () -> {
            String text = stripLoneSurrogates(chatField.getText()).trim();
            if(text.isEmpty() || player == null) return;

            //private text only travels P2P to the friend's PUID; it never falls back to the public server chat
            boolean sent = false;
            if(friend.puid != null && !friend.puid.isEmpty()) sent = FriendsChat.send(friend.puid, text, replyTargetId);
            if(sent){
                replyTargetId = 0;
                chatField.setText("");
                Core.scene.setKeyboardFocus(null);
            }else{
                //offline or no confirmed PUID yet: queue it locally (pending) - the outbox flush delivers it over P2P later
                FriendsChat.queueMessage(Friends.convKey(friend), text, replyTargetId);
                replyTargetId = 0;
                chatField.setText("");
                Core.scene.setKeyboardFocus(null);
                //without the EOS bridge there is no delivery to promise: the message only stays on this device
                ui.showInfoToast(Core.bundle.get(orbital.net.EosBridge.isAvailable() ? "friends.chat.queued" : "friends.chat.queued.local"), 3f);
            }
        };
        chatRow.button("@friends.send", Styles.defaultt, send).height(36f);
        chatField.keyDown(KeyCode.enter, send);

        //the panel is capped at 460 units, so Voice/Mute/Export always go to a second row
        boolean wide = width >= 720f;
        Table controls = wide ? chatRow : new Table();
        float controlPad = wide ? 4f : 0f;

        //push-to-talk: hold to stream microphone frames to the friend's PUID over EOS P2P (see docs/EOS_CONTACT_CHAT.md)
        //without the EOS bridge (e.g. desktop builds) frames would be dropped silently, so the button stays disabled.
        //Availability is re-evaluated every frame: the PUID gets linked and EOS logs in while the panel is open
        var voiceCell = controls.button("@friends.voice", Styles.defaultt, () -> {}).height(36f).padLeft(controlPad);
        if(!wide) voiceCell.growX();
        var voice = voiceCell.get();
        voice.addListener(new arc.scene.event.InputListener(){
            @Override
            public boolean touchDown(arc.scene.event.InputEvent event, float x, float y, int pointer, arc.input.KeyCode button){
                if(!voiceBlocked(friend)) startVoiceCapture(friend.puid);
                return true;
            }

            @Override
            public void touchUp(arc.scene.event.InputEvent event, float x, float y, int pointer, arc.input.KeyCode button){
                stopVoiceCapture();
            }
        });
        voice.update(() -> {
            boolean blocked = voiceBlocked(friend);
            voice.setDisabled(blocked);
            if(blocked) stopVoiceCapture();
            //painted while the microphone is actually recording, not merely while the button is held
            boolean recording = orbital.net.VoiceChat.capturing();
            voice.setText(Core.bundle.get(recording ? "friends.voice.recording" : "friends.voice"));
            voice.getLabel().setColor(recording ? Color.scarlet : Color.white);
        });
        var muteCell = controls.button("", Styles.defaultt, () -> orbital.net.VoiceChat.setMuted(!orbital.net.VoiceChat.isMuted())).height(36f).padLeft(4f);
        if(!wide) muteCell.growX();
        var mute = muteCell.get();
        mute.update(() -> mute.setText(orbital.net.VoiceChat.isMuted() ? Core.bundle.get("friends.voice.unmute", "Unmute") : Core.bundle.get("friends.voice.mute", "Mute")));
        controls.button("@friends.export", Styles.defaultt, () -> {
            var file = orbital.net.FriendsChat.export(Friends.convKey(friend), friend.name);
            if(file != null){
                ui.showInfoToast(Core.bundle.format("friends.export.done", file.path()), 4f);
            }else{
                ui.showInfoToast(Core.bundle.get("friends.export.fail"), 4f);
            }
        }).height(36f).padLeft(4f);

        panel.add(chatRow).width(width).left().padTop(4f).row();
        if(!wide) panel.add(controls).width(width).left().padTop(4f).row();
        //why Voice is greyed out (no linked EOS ID / no microphone on this platform)
        addFriendsLine(panel, () -> voiceHint(friend), Color.lightGray, width);
    }

    /**
     * Rebuilds only the message area of the open conversation (all stored history, newest last).
     * Runs every frame from the panel and is a no-op until a message, a reaction or the tapped
     * message changes, so the text field next to it is never torn down while the user types.
     */
    private void refreshFriendsMessages(boolean force){
        Table messages = friendsMessages;
        Friends.Friend friend = friendsMessagesFriend;
        if(messages == null || friend == null) return;

        String key = Friends.convKey(friend);
        long signature = FriendsChat.messageCount * 31L + hoveredMessageId * 131L + key.hashCode() * 17L;
        if(!force && signature == friendsMessagesSig) return;
        friendsMessagesSig = signature;

        //the conversation is on screen: whatever arrived counts as read
        FriendsChat.markRead(key);
        var chatLines = FriendsChat.history(key);
        float width = friendsMessagesWidth;
        boolean atEnd = friendsMessagesPane != null && friendsMessagesPane.isBottomEdge();
        messages.clearChildren();

        if(chatLines.isEmpty()){
            messages.add(Core.bundle.get("friends.chat.empty")).color(Color.lightGray).left().row();
        }
        for(int i = 0; i < chatLines.size; i++){
            var message = chatLines.get(i);
            Table lineRow = new Table();
            lineRow.left();
            lineRow.touchable = Touchable.enabled;

            if(message.replyTo != 0){
                lineRow.add("<- " + messageExcerpt(findMessage(chatLines, message.replyTo))).color(Color.gray).wrap().width(width).left().row();
            }

            Table textRow = new Table();
            textRow.left();
            addEmojiTextWrapped(textRow, message.text.replace("[", "("), message.mine ? Color.white : Color.lightGray, width);
            lineRow.add(textRow).left().row();
            //"sent" = handed to EOS, waiting for the friend's ACK; "pending" = not handed over yet
            if(message.pending) lineRow.add(message.sent ? Core.bundle.get("friends.chat.sent", "(sent)") : Core.bundle.get("friends.chat.pending")).color(Color.gray).left().row();

            Table badgeRow = new Table();
            boolean anyReactions = false;
            for(int r = 0; r < FriendsChat.reactionCodePoints.length; r++){
                if(message.reactionCounts[r] <= 0) continue;
                anyReactions = true;
                var region = EmojiAtlas.region(FriendsChat.reactionCodePoints[r]);
                if(region != null){
                    badgeRow.add(new Image(region)).size(16f).padRight(2f);
                }else{
                    //no atlas picture: the badge still says which reaction it counts
                    badgeRow.add(Friends.emojiFallback(FriendsChat.reactionCodePoints[r])).color(Color.lightGray).padRight(2f);
                }
                boolean mine = (message.myMask & (1 << r)) != 0;
                badgeRow.add("x" + message.reactionCounts[r]).color(mine ? LogicDisplay.scanGreen : Color.lightGray).padRight(6f);
            }
            if(anyReactions) lineRow.add(badgeRow).left().row();

            //reply/reaction buttons exist only under the tapped message, so the other lines stay compact
            if(hoveredMessageId == message.id) lineRow.add(buildMessageActions(friend, message)).left().row();

            lineRow.addListener(new ClickListener(){
                @Override
                public void clicked(InputEvent event, float x, float y){
                    if(fromButton(event)) return;
                    hoveredMessageId = hoveredMessageId == message.id ? -1 : message.id;
                }
            });

            messages.add(lineRow).growX().left().padBottom(2f).row();
        }

        //follow new messages only while reading the bottom of the conversation
        long lastId = chatLines.isEmpty() ? 0 : chatLines.peek().id;
        if(force || (atEnd && lastId != friendsLastMessageId)) friendsScrollEnd = 3;
        friendsLastMessageId = lastId;
    }

    /** Rebuilds the right-hand hud stack: the command tablet (x86 only) on top, the test-tools panel below it. */
    private void rebuildHudStack(Table stack){
        Table list = new Table();
        list.bottom().right();

        //the command tablet is exclusive to the x86 interface: on the touch one a tap on a unit
        //opens its bar, which has the per-unit orders and the ship controls (take, release,
        //route, recentre). Left off the stage there, it never acts, takes taps or room.
        if(!mobile){
            list.add(unitCommandTablet).right().row();
        }

        if(TestNewFeaturesMode.active()){
            testFeaturesContentSignature = Long.MIN_VALUE;
            Table panel = new Table(OrbitalTheme.windowBackdrop());
            panel.margin(8f).top().left();
            testFeaturesPanel = panel;

            //Android's scaled font needs more horizontal room than the old 200 units: at 200 the
            //enemy-section labels ran off the right edge of the screen
            float width = mobile ? 280f : 248f;

            //header: title + collapse/expand toggle (always visible)
            Table header = new Table();
            header.left();
            //the panel is identified by its contents; no title row in either HUD
            header.add().growX();
            header.button(testFeaturesPanelExpanded ? Icon.upOpen : Icon.downOpen, Styles.squareTogglei, () -> {
                testFeaturesPanelExpanded = !testFeaturesPanelExpanded;
                //the content lives in its own table that is rebuilt when this flag changes
                testFeaturesContentSignature = Long.MIN_VALUE;
            }).update(i -> i.getStyle().imageUp = testFeaturesPanelExpanded ? Icon.upOpen : Icon.downOpen)
                .size(mobile ? 48f : 40f).padLeft(6f).padTop(2f);
            //the own-ship Move button moved to the ship row (x86 tablet, touch unit bar)
            panel.add(header).growX().left().padBottom(5f).row();

            //the collapsible content: rebuilt only when the expanded flag flips, so the panel
            //does not flicker every frame
            Table content = new Table();
            content.left();
            panel.add(content).growX().left().row();
            content.update(() -> {
                //drives the optional profiling battle; a no-op unless one was started by a flag
                TestEnginePhase.update();
                long signature = (testFeaturesPanelExpanded ? 1L : 0L)
                    | (EnemyBuildTool.enemyBuildMenuEnabled() ? 2L : 0L)
                    | (TestFeaturePrefs.alwaysActiveEnabled() ? 4L : 0L)
                    | (TestFeaturePrefs.perfOverlayEnabled() ? 8L : 0L)
                    | (long)TestFeaturePrefs.buildMultiplier() * 16L;
                if(testFeaturesContentSignature != signature){
                    testFeaturesContentSignature = signature;
                    rebuildTestFeaturesContent(content, width);
                }
            });

            list.add(panel).right().padTop(6f);
        }else{
            testFeaturesPanel = null;
        }

        stack.add(list).bottom().right();
    }

    /**
     * Fills the collapsible part of the test-tools panel.
     *
     * <p>The large unit and structure grids are not embedded in the HUD any more. Both open the
     * same modal catalogue, so the touch controls never have to compete with a scrolling grid.
     * What remains here are actions: open a catalogue tab, configure modules and control the
     * enemy-structure tool.</p>
     */
    private void rebuildTestFeaturesContent(Table content, float width){
        content.clearChildren();
        content.left();

        if(!testFeaturesPanelExpanded) return;

        content.button("@mode.testfeatures.catalog.units", Icon.units, () -> openCatalog(true))
            .width(width).height(40f).left().row();
        //manual player construction: pick a visible structure, then place it by hand
        content.button("@mode.testfeatures.catalog.player", Icon.hammer, () -> openCatalog(false, true))
            .width(width).height(40f).left()
            .update(b -> b.setChecked(EnemyBuildTool.playerBuildToolArmed())).row();
        //flying the selected unit (boss included) is the ship row's TAKE now (x86 tablet, touch corner/unit bar)
        //hold-fire toggle for the controlled unit, boss included; the inputs read it every frame
        content.button("@mode.testfeatures.shoot", Icon.commandAttack, Styles.cleart,
                () -> TestNewFeaturesMode.testShoot = !TestNewFeaturesMode.testShoot)
            .checked(b -> TestNewFeaturesMode.testShoot)
            .width(width).height(40f).left()
            .disabled(b -> {
                Unit unit = player.unit();
                return unit == null || unit.dead || unit.type.weapons.isEmpty();
            }).row();

        //performance overlay: same readouts as the debug profiler, scoped to this session and
        //disabled from here without touching the global "show performance" setting
        content.button("@mode.testfeatures.overlay", Icon.chartBar, Styles.cleart,
            () -> TestFeaturePrefs.setPerfOverlay(!TestFeaturePrefs.perfOverlayEnabled()))
            .checked(b -> TestFeaturePrefs.perfOverlayEnabled())
            .width(width).left().padTop(4f).row();
        //keep every player building running: power, production and turrets stay active even
        //when the local supply chain would otherwise idle them
        content.button("@mode.testfeatures.alwaysactive", Icon.power, Styles.cleart,
            () -> TestFeaturePrefs.setAlwaysActive(!TestFeaturePrefs.alwaysActiveEnabled()))
            .checked(b -> TestFeaturePrefs.alwaysActiveEnabled())
            .width(width).left().row();

        //build multiplier: one click queues this many structures in the facing direction
        Table mult = new Table();
        mult.left();
        content.add(mult).width(width).left().padTop(4f).row();
        mult.add("@mode.testfeatures.buildmult").padRight(6f).left().color(Color.lightGray);
        for(int n = 1; n <= 9; n++){
            final int value = n;
            mult.button(String.valueOf(n), Styles.flatToggleMenut, () -> TestFeaturePrefs.setBuildMultiplier(value))
                .checked(b -> TestFeaturePrefs.buildMultiplier() == value)
                .size(30f).pad(1f);
            if(n == 5) mult.row();
        }

        Table modules = new Table();
        modules.left();
        content.add(modules).width(width).left().row();
        modules.button("@mode.testfeatures.setup.button", Icon.settings, TestNewFeaturesMode::openSetup)
            .width(width).height(34f).padTop(4f).left()
            .visible(() -> !WaveSetup.wavesStarted).row();
        modules.add("@mode.testfeatures.modules").color(Pal.accent).left().padTop(6f).row();
        modules.label(() -> {
            Unit unit = selectedUnit();
            return unit == null ? Core.bundle.get("mode.testfeatures.modules.none")
                : Core.bundle.format("mode.testfeatures.modules.target", unit.type.localizedName);
        }).color(Color.lightGray).width(width).wrap().left().row();
        modules.button("@mode.testfeatures.modules.open", () -> openTurretDialog(selectedUnit()))
            .width(width).height(34f).padTop(4f).left()
            .disabled(b -> {
                Unit unit = selectedUnit();
                return unit == null || unit.type.turretSlots.isEmpty();
            });
        //enemy-building tools are opt-in in settings; the test panel stays clean by default
        if(EnemyBuildTool.enemyBuildMenuEnabled()) buildEnemyBuildings(content);
    }

    /**
     * Arm / disarm section of the test-mode panel: enemy team, block to drop, remove mode.
     *
     * <p>It is rebuilt only when the armed block, team or mode changes (same trick as the turret
     * bar), so the labels and toggles stay in sync without flickering every frame.</p>
     */
    private void buildEnemyBuildings(Table panel){
        float width = mobile ? 280f : 248f;

        Table section = new Table();
        section.left();
        //own framed box: the enemy section reads as a separate "quadrado" instead of more
        //buttons glued to the module actions above it
        section.background(Tex.pane);
        section.margin(8f);
        //the section is stacked below the module actions; the large catalogues are in the
        //shared modal dialog, so no grid can drift over another panel here
        panel.add(section).width(width).left().top().padTop(8f).row();
        section.update(() -> {
            long signature = enemyToolSignature();
            if(signature != enemySignature){
                enemySignature = signature;
                rebuildEnemyBuildings(section, width);
            }
        });
        //fill right away: the update above only catches later changes, and the stored
        //signature already matches the current tool state - without this, a section rebuilt
        //while the panel reopens stayed empty until the mouse wheel changed the signature
        rebuildEnemyBuildings(section, width);
    }

    private long enemyToolSignature(){
        //block ids, team ids, the remove flag and the rotation are the only things that change the section
        long block = EnemyBuildTool.enemyBlock == null ? -1 : EnemyBuildTool.enemyBlock.id;
        return block * 31L + (EnemyBuildTool.enemyRemoving ? 7 : 0) + (EnemyBuildTool.enemyTeam == null ? 0 : EnemyBuildTool.enemyTeam.id) + control.input.rotation * 3L;
    }

    private void rebuildEnemyBuildings(Table section, float width){
        //the section has its own 8-unit margin on each side, so its children must be a little
        //narrower than the section itself or the last words get clipped on Android
        float inner = width - 16f;
        section.clearChildren();
        section.left();

        section.add("@mode.testfeatures.buildings").color(Pal.accent).left().padTop(6f).padBottom(4f).row();

        //team row: four toggles fit on desktop, but on a scaled Android UI their labels
        //overlap into one unreadable line - give them two rows of two there
        section.table(teams -> {
            teams.left();
            teams.defaults().growX().padRight(2f).padBottom(2f).height(24f);
            Seq<Team> teamsList = EnemyBuildTool.enemyTeams();
            for(int i = 0; i < teamsList.size; i++){
                Team team = teamsList.get(i);
                teams.button(team.localized(), Styles.flatToggleMenut, () -> EnemyBuildTool.enemyTeam = team)
                    .update(b -> b.setChecked(EnemyBuildTool.enemyTeam == team)).get();
                if(mobile && i % 2 == 1) teams.row();
            }
        }).width(inner).left().row();

        section.label(() -> {
            Block block = EnemyBuildTool.enemyBlock;
            StringBuilder text = new StringBuilder(Core.bundle.format("mode.testfeatures.buildings.team", EnemyBuildTool.enemyTeam.localized()));
            text.append('\n').append(EnemyBuildTool.enemyRemoving
                ? Core.bundle.get("mode.testfeatures.buildings.removing")
                : block == null
                ? Core.bundle.get("mode.testfeatures.buildings.hint")
                : Core.bundle.format("mode.testfeatures.buildings.tap", block.localizedName) + "\n[lightgray]" +
                Core.bundle.format("mode.testfeatures.buildings.rotate", control.input.rotation));
            return text.toString();
        }).color(Color.lightGray).width(inner).wrap().left().padBottom(4f).row();

        //the block button always opens the shared structures tab, so an armed block can be
        //changed directly. The small cancel button disarms it without opening the catalogue.
        section.table(row -> {
            row.button(b -> {
                b.left();
                b.image().size(mobile ? 24f : 28f).padRight(6f).update(i -> {
                    Block block = EnemyBuildTool.enemyBlock;
                    if(block == null){
                        i.setDrawable(Icon.add);
                    }else if(block.uiIcon != null && block.uiIcon.found()){
                        i.setDrawable(new TextureRegionDrawable(block.uiIcon));
                    }else{
                        i.setDrawable(Icon.distribution);
                    }
                    i.setScaling(Scaling.fit);
                });
                b.label(() -> EnemyBuildTool.enemyBlock == null
                    ? Core.bundle.get("mode.testfeatures.buildings.select")
                    : EnemyBuildTool.enemyBlock.localizedName).growX().wrap();
            }, Styles.defaultt, () -> openCatalog(false)).growX().height(mobile ? 36f : 40f).left();
            row.button(Icon.cancel, Styles.cleari, EnemyBuildTool::disarmStructureTools)
                .size(mobile ? 36f : 40f).height(mobile ? 36f : 40f).left().padLeft(2f);
        }).width(inner).left().padBottom(2f).row();

        section.button("@mode.testfeatures.buildings.remove", Icon.cancel, Styles.cleart, () -> {
            EnemyBuildTool.enemyRemoving = !EnemyBuildTool.enemyRemoving;
            //the remove mode is its own tool: it cannot share the cursor with a block
            EnemyBuildTool.enemyBlock = null;
        }).checked(b -> EnemyBuildTool.enemyRemoving).growX().left().padBottom(2f).row();

        section.button(b -> b.add(Core.bundle.format("mode.testfeatures.buildings.clear", EnemyBuildTool.enemyTeam.localized())).left(),
            Styles.cleart, this::clearEnemyStructures).growX().left();
    }

    /**
     * Invisible full-screen click target for the enemy-structure tool.
     *
     * <p>It lives at the back of the HUD group, so every real HUD widget still receives its own
     * taps. It is only touchable while the tool is armed: a tap on empty space then drops (or
     * removes) a structure for the enemy team instead of selecting units or aiming.</p>
     */
    private void buildEnemyBuildPlacer(Group parent){
        Table placer = new Table();
        placer.name = "enemybuildplacer";
        placer.touchable = Touchable.disabled;
        placer.update(() -> placer.touchable =
            EnemyBuildTool.playerBuildToolArmed() || EnemyBuildTool.enemyToolArmed()
            ? Touchable.enabled : Touchable.disabled);
        placer.clicked(this::placeToolAtCursor);
        //right click disarms the active tool: it also blocks aiming, which is how the normal
        //build menu is dismissed, so the player can always get back to shooting in one click
        placer.addListener(new ClickListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(button != KeyCode.mouseRight) return false;

                EnemyBuildTool.disarmStructureTools();
                event.stop();
                return true;
            }
        });

        parent.addChild(placer);
        placer.setFillParent(true);
        placer.toBack();

        //the plan preview uses the same layer the regular build plans are drawn on
        Events.run(Trigger.drawOver, () -> Draw.draw(Layer.plans, this::drawEnemyPlan));

        //Fixed-camera moves own the crosshair; the Novidades route picker has its own feedback.
        Events.run(Trigger.drawOver, () -> {
            if(!orbital.input.FixedCameraControl.awaitingDestination()) return;
            Draw.color(Pal.accent);
            Lines.stroke(2f);
            float mx = Core.input.mouseWorldX(), my = Core.input.mouseWorldY();
            Lines.circle(mx, my, 10f);
            Lines.line(mx - 16f, my, mx + 16f, my);
            Lines.line(mx, my - 16f, mx, my + 16f);
            Draw.reset();
        });
    }

    /** Places the armed structure under the cursor, either for the player or the enemy team. */
    private void placeToolAtCursor(){
        if(!state.isGame() || !TestNewFeaturesMode.active()) return;

        int x = World.toTile(Core.input.mouseWorldX()), y = World.toTile(Core.input.mouseWorldY());

        if(EnemyBuildTool.playerBuildToolArmed()){
            Block block = EnemyBuildTool.playerBuildBlock;
            if(block != null && EnemyBuildTool.queuePlayerBuild(block, x, y, control.input.rotation, block.nextConfig())){
                block.placeSound.at(Core.input.mouseWorldX(), Core.input.mouseWorldY());
            }
            return;
        }

        if(!EnemyBuildTool.enemyBuildMenuEnabled()) return;

        if(EnemyBuildTool.enemyRemoving){
            Block previous = world.tile(x, y) == null ? null : world.tile(x, y).block();
            if(EnemyBuildTool.removeEnemyBuilding(x, y) && previous != null){
                previous.breakSound.at(x * tilesize, y * tilesize);
            }
            return;
        }

        Block block = EnemyBuildTool.enemyBlock;
        if(block == null) return;

        if(EnemyBuildTool.placeEnemyBuilding(block, EnemyBuildTool.enemyTeam, x, y, control.input.rotation, block.nextConfig())){
            block.placeSound.at(Core.input.mouseWorldX(), Core.input.mouseWorldY());
        }
    }

    /** Removes every structure of the armed team from the test map. */
    private void clearEnemyStructures(){
        int removed = EnemyBuildTool.clearEnemyBuildings(EnemyBuildTool.enemyTeam);
        ui.showInfoToast(Core.bundle.format(removed > 0 ? "mode.testfeatures.buildings.cleared" : "mode.testfeatures.buildings.none",
            EnemyBuildTool.enemyTeam.localized(), removed), 3f);
    }

    /** Opens the shared units/structures catalogue on the requested tab. */
    private void openCatalog(boolean units){
        openCatalog(units, false);
    }

    /**
     * Opens the shared catalogue. On the structures tab, {@code armPlayer} decides whether a
     * picked block arms the player's manual build tool or the enemy structure tool.
     */
    private void openCatalog(boolean units, boolean armPlayer){
        if(catalogDialog == null){
            catalogDialog = new TestFeaturesCatalogDialog();
        }
        if(units){
            catalogDialog.showUnits();
        }else{
            catalogDialog.showBuildings(armPlayer);
        }
    }

    /** Draws the ghost of the armed structure at the cursor, like a regular build plan. */
    private void drawEnemyPlan(){
        if(!state.isGame()) return;

        boolean forPlayer = EnemyBuildTool.playerBuildToolArmed();
        if(!forPlayer && !EnemyBuildTool.enemyToolArmed()) return;

        Team team = forPlayer ? player.team() : EnemyBuildTool.enemyTeam;
        Block block = forPlayer ? EnemyBuildTool.playerBuildBlock : EnemyBuildTool.enemyBlock;

        Tile tile = world.tileWorld(Core.input.mouseWorldX(), Core.input.mouseWorldY());
        if(tile == null) return;

        int x = tile.x, y = tile.y;
        if(block != null && block.isMultiblock()){
            //preview the tile the structure would really land on: multiblocks clamp to their center
            x = Mathf.clamp(x, (block.size - 1) / 2, world.width() - block.size / 2 - 1);
            y = Mathf.clamp(y, (block.size - 1) / 2, world.height() - block.size / 2 - 1);
        }

        Lines.stroke(2f, team.color);
        Lines.rect(x * tilesize - tilesize / 2f, y * tilesize - tilesize / 2f, block == null ? tilesize : block.size * tilesize, block == null ? tilesize : block.size * tilesize);
        Draw.reset();

        if(block == null || block.uiIcon == null) return;

        enemyPlan.set(x, y, control.input.rotation, block);
        enemyPlan.config = block.nextConfig();
        enemyPlan.animScale = 1f;
        block.drawPlan(enemyPlan, emptyPlans,
            Build.validPlaceIgnoreUnits(block, team, x, y, control.input.rotation, false, false));
        Draw.reset();
    }

    /**
     * @return the unit the test-mode control button should take over: a selected unit other than
     * the player's own hull if one is selected (the player unit sits first in the selection, so
     * plain {@link #selectedUnit()} would always target it), otherwise null.
     */
    /** @return the first selected unit, or the unit currently controlled by the player. */
    private @Nullable Unit selectedUnit(){
        if(!control.input.selectedUnits.isEmpty()) return control.input.selectedUnits.first();
        if(player != null && !player.dead() && player.unit() != null) return player.unit();
        return null;
    }

    /** @return true if the selected unit has a dorsal bar worth showing. */
    private boolean hasTurretBar(Unit unit){
        if(!unit.type.turretSlots.isEmpty()) return true;
        if(unit.supportMounts != null && unit.supportMounts.length > 0) return true;

        for(WeaponMount mount : unit.mounts){
            if(mount.weapon.isTurretMount()) return true;
        }
        return false;
    }

    /** Identity signature used to rebuild the bar only when the turret/support mount list changes. */
    private static long turretSignature(@Nullable Unit unit){
        if(unit == null) return Long.MIN_VALUE;

        long signature = System.identityHashCode(unit);
        for(WeaponMount mount : unit.mounts){
            if(mount.weapon.isTurretMount()){
                signature = signature * 31L + System.identityHashCode(mount.weapon);
            }
        }
        //support cells are rebuilt when a module is installed or removed; toggling active
        //does not need a rebuild because each cell updates its own badge/border every frame.
        if(unit.supportMounts != null){
            for(SupportMount mount : unit.supportMounts){
                if(mount != null) signature = signature * 31L + System.identityHashCode(mount);
            }
        }
        //wall plates sit in turret slots, so installing or removing one reshapes the bar too
        if(unit.wallMounts != null){
            for(WallMount mount : unit.wallMounts){
                if(mount != null) signature = signature * 31L + System.identityHashCode(mount);
            }
        }
        return signature;
    }

    /** Forces a rebuild of the bottom bar on the next frame (a mount was added or removed). */
    private void refreshTurretBar(){
        turretBarSignature = Long.MIN_VALUE;
    }

    /**
     * @return the height of the bottom module bar on screen right now, or 0 when the bar is not
     * shown. The touch command buttons sit <b>above</b> the bar, so they are lifted by this
     * measured height: the corner stays with the modules, and the buttons never cover a cell.
     */
    public float moduleBarHeight(){
        if(BattleRoyaleMode.active()) return 0f;
        if(turretBarBody == null || !shown() || state.isMenu() || state.isEditor()
        || selectedUnit() == null) return 0f;
        return turretBarBody.getHeight();
    }

    private void openTurretDialog(Unit unit){
        if(unit == null) return;
        if(turretDialog == null){
            turretDialog = new TurretLoadoutDialog();
        }
        turretDialog.show(unit, this::refreshTurretBar);
    }

    private static String turretName(Weapon weapon){
        if(weapon instanceof TurretWeapon turretWeapon){
            return turretWeapon.turret.localizedName;
        }
        if(weapon.moduleDisplayName != null && !weapon.moduleDisplayName.isEmpty()){
            return weapon.moduleDisplayName;
        }
        return Core.bundle.get("weapon." + weapon.name + ".name", weapon.name);
    }

    private static float reloadFraction(WeaponMount mount){
        if(mount.weapon.reload <= 0f) return 1f;
        return Mathf.clamp(1f - mount.reload / mount.weapon.reload);
    }

    /**
     * @return the analog stick of the touch controls, wired to the mobile input handler.
     * Created once per HUD build; the handler side only reads the vector it writes.
     */
    private Table buildAnalogStick(){
        if(!(control.input instanceof MobileInput mobile)){
            //no mobile handler (desktop, headless): the stick would have nowhere to write
            return new Table();
        }

        AnalogStick stick = new AnalogStick(mobile.analogVector, mobile::syncAnalog);
        stick.name = "analogstick";
        return stick;
    }

    /** Right-hand stick of the 8x8 twin-stick layout: aims and fires while held. */
    private Table buildAimStick(){
        if(!(control.input instanceof MobileInput mobile)){
            return new Table();
        }

        AnalogStick stick = new AnalogStick(mobile.aimVector, mobile::syncAim);
        stick.name = "aimstick";
        return stick;
    }

    /** Rebuilds the bottom bar: supply bars on top, one cell per module below. */
    private void rebuildTurretBar(Table table, @Nullable Unit unit){
        table.clearChildren();
        table.left();

        if(unit == null) return;

        //Cells are as large on phones as on desktop: the dorsal bar is a touch surface, and the
        //small icons that fit a 44 unit cell are hard to hit when the game is in the player's hands.
        float cellSize = mobile ? 56f : 54f;
        float cellPad = mobile ? 2f : 2f;

        //Two tables, on purpose. A cell in a table's first column sets that column's width for
        //every row of that table, so the wide supply bar sitting in the same table as the
        //modules left the gap seen between the first module and the second: the first column
        //became as wide as the bar. Stacking the bars in their own table keeps the modules
        //evenly spaced and lets the bars be as wide as they need to be.
        Table bars = new Table();
        bars.left();
        Table modules = new Table();
        modules.left();

        //the bars are read, never clicked, so they take the room of five module cells; the width
        //is set on the cell itself, exactly as a label's is, so the bars growX to fill it
        float supplyWidth = 5f * (cellSize + cellPad * 2f);
        if(!compactHudActive() && !hasTurretBar(unit)){
            table.add(bars).left();
            return;
        }
        //the extra bottom padding is the air between the bars and the modules below
        bars.add(supplyCell(unit)).width(supplyWidth).left().padBottom(cellPad + 8f).row();

        //module numbering: the same order the number keys use, so key 1 is the first cell.
        //One cell per group of identical modules: two Duo mounted are one module with two
        //copies, drawn once and addressed once - the selection and the aim of that cell apply
        //to every copy of it (see WeaponsComp.moduleGroups).
        int index = 0;

        for(Weapon group : unit.moduleGroups()){
            int moduleIndex = index++;
            WeaponMount mount = unit.representativeMountOf(group);
            if(mount == null) continue;
            int copies = unit.moduleCopies(group);
            modules.add(turretCell(unit, mount, moduleIndex, copies)).size(cellSize).pad(cellPad)
                .tooltip(turretTooltip(unit, moduleIndex, group, copies));
        }

        //support modules sit immediately beside the turrets. The badge on top of each icon
        //shows whether its effect is running; clicking toggles it without uninstalling.
        if(unit.supportMounts != null){
            for(SupportMount mount : unit.supportMounts){
                if(mount == null || mount.block == null) continue;
                int moduleIndex = index++;
                modules.add(supportCell(unit, mount, moduleIndex)).size(cellSize).pad(cellPad).tooltip(supportTooltip(unit, moduleIndex, mount));
            }
        }

        //wall plates occupy turret slots and always defend while installed - no badge, no
        //click; the icon shows the plate's own colour
        if(unit.wallMounts != null){
            for(WallMount mount : unit.wallMounts){
                if(mount == null || mount.block == null) continue;
                modules.add(wallCell(unit, mount)).size(cellSize).pad(cellPad).tooltip(wallTooltip(mount));
            }
        }

        //8x8: the pilot must see the whole loadout. The dorsal modules above are already
        //listed, but the unit's own guns are not dorsal modules and are left out of
        //moduleGroups(); without these cells eleven of the twenty-one aerial hulls show a
        //bar with nothing but the supply meters. They are a readout, like a wall plate:
        //no number (the number keys only address dorsal modules) and no click.
        if(BattleRoyaleMode.active()){
            //one cell per fixed mount, even when several guns share the same name: the pilot
            //must see every hardpoint, and each cell carries its own live reload bar
            for(WeaponMount mount : fixedGuns(unit)){
                modules.add(fixedGunCell(unit, mount)).size(cellSize).pad(cellPad)
                    .tooltip(turretName(mount.weapon));
            }
        }

        //Battle royale keeps the supply/module readout but hides the buttons that open the
        //module catalogue - the loadout was chosen before the fight and is fixed from now on.
        if(!BattleRoyaleMode.active()){
            //a slot is only free when no turret and no plate sits in it
            if(unit.mountedTurrets() + unit.wallMounts.length < unit.type.turretSlots.size){
                modules.add(actionCell(unit, Icon.add, "ADD", Core.bundle.get("turret.loadout.add")))
                    .size(cellSize).pad(cellPad).tooltip(Core.bundle.get("turret.loadout.add"))
                    .name("turret-add");
            }

            modules.add(actionCell(unit, Icon.hammer, "MODS", Core.bundle.get("turret.loadout.title")))
                .size(cellSize).pad(cellPad).tooltip(Core.bundle.get("turret.loadout.title"))
                .name("turret-menu");

            //automatic defend toggle: the label shows AUTO/OFF so the current mode is visible
            Table defendCell = defendCell();
            //the touch panel has it among the orders
            if(!compactHudActive()) modules.add(defendCell).visible(() -> !net.active())
                .size(cellSize).pad(cellPad).tooltip(Core.bundle.get("command.defend"))
                .name("unit-defend");
        }

        //a vertical phone is wide enough for both side by side, which keeps the panel low
        if(compactHudActive() && !compactWide()){
            table.add(modules).left();
            table.add(bars).left().padLeft(8f);
            return;
        }
        //bars above, modules below, both left-aligned in the same column
        table.add(bars).left().row();
        table.add(modules).left().row();
    }

    /**
     * @return every fixed hardpoint of the hull, in mount order, including identical mounts.
     * These guns are not dorsal modules, so the module model leaves them out; the 8x8 HUD lists
     * them anyway so the pilot sees the whole loadout.
     */
    private static Seq<WeaponMount> fixedGuns(Unit unit){
        Seq<WeaponMount> mounts = new Seq<>(WeaponMount.class);
        for(WeaponMount mount : unit.mounts){
            if(mount == null || mount.weapon == null || mount.weapon.isTurretMount()) continue;
            mounts.add(mount);
        }
        return mounts;
    }

    /**
     * A readout cell for one fixed hardpoint: icon and its own live reload bar, no number badge
     * and no click, because the number keys and the pick-to-fire gesture only address dorsal
     * modules. Used by the 8x8 HUD so a hull without a dorsal turret still shows its weapons.
     */
    private Table fixedGunCell(Unit unit, WeaponMount mount){
        Weapon weapon = mount.weapon;
        TextureRegion region = weapon.region != null && weapon.region.found() ? weapon.region : Core.atlas.find(weapon.name);
        if(region == null || !region.found()) region = unit.type.uiIcon;

        Table cell = new Table();
        cell.background(TechUI.cell);

        Stack stack = new Stack();
        BorderImage icon = new BorderImage(region, 2f);
        icon.setScaling(Scaling.fit);
        icon.border(Pal.gray);
        stack.add(icon);

        cell.add(stack).size(44f).pad(2f).row();

        Bar reload = new Bar(() -> "", () -> Pal.gray, () -> reloadFraction(mount));
        cell.add(reload).height(4f).growX().pad(0f, 2f, 2f, 2f).row();
        return cell;
    }

    /**
     * Acts on one module of the bottom bar, with a toast naming it: this is the touch
     * equivalent of the module number keys. A weapon module becomes the only one to fire; a
     * support module is switched on or off, keeping its effect installed. The loadout dialog
     * keeps the mount itself untouched.
     */
    private void selectModule(Unit unit, int index){
        if(unit == null) return;
        GroupedWeaponMount group = unit.groupAt(index);
        if(group != null){
            openGroupDialog(group);
            return;
        }
        if(control.input != null) control.input.selectModule(unit, index);
    }

    /** Chooses which tiers of a combined weapon module fire together. */
    private void openGroupDialog(GroupedWeaponMount group){
        new Dialog(group.group.name){{
            closeOnBack();
            cont.add("@weapon.module.tiers.hint").wrap().growX().row();
            for(int tier = 1; tier <= 5; tier++){
                if(group.group.tiers[tier - 1] == null) continue;
                int level = tier;
                cont.check(Core.bundle.format("weapon.module.tier", tier), group.active[tier - 1], on -> {
                    if(on || group.activeCount() > 1) group.active[level - 1] = on;
                }).left().row();
            }
            buttons.button("@back", Icon.left, this::hide).size(140f, 48f);
        }}.show();
    }

    private Table actionCell(Unit unit, Drawable icon, String name, String tooltip){
        return actionCell(icon, name, tooltip, () -> openTurretDialog(unit));
    }

    private Table defendCell(){
        Table cell = new Table();
        cell.background(TechUI.cell);
        Table box = new Table();
        box.button(Icon.defense, Styles.clearNonei, HudFragment::defendAllies).size(40f)
            .tooltip("Auto-Defender — " + Core.bundle.get("command.defend"));
        box.row();
        Label label = new Label("", Styles.outlineLabel);
        label.setFontScale(0.6f);
        label.update(() -> {
            boolean on = UnitOrders.autoDefendEnabled();
            label.setText(Core.bundle.get(on ? "support.hud.active" : "support.hud.inactive"));
            label.setColor(on ? Pal.accent : Color.white);
        });
        box.add(label).center();
        cell.add(box);
        return cell;
    }

    private Table actionCell(Drawable icon, String name, String tooltip, Runnable action){
        Table cell = new Table();
        cell.background(TechUI.cell);
        Table box = new Table();
        box.button(icon, Styles.clearNonei, action).size(40f).tooltip(tooltip);
        box.row();
        Label label = new Label(name, Styles.outlineLabel);
        label.setFontScale(0.6f);
        box.add(label).center();
        cell.add(box);
        return cell;
    }

    /**
     * Orders every allied combat hull to defend: hunt enemy units on its own (the DEFENDER button
     * of the unit bar). Allied weapons aim and fire automatically under the defend command, so
     * only AI-run hulls are sent - the hull under the pilot's hand keeps following the pilot.
     */
    public static void defendAllies(){
        UnitOrders.toggleAutoDefend();
    }

    /** Draws the current attack target with its name so the pilot can see which ship is aimed at. */
    private static void drawAttackFocus(){
        if(state == null || !state.isGame() || UnitOrders.attackFocus() == null) return;
        Position pos = UnitOrders.attackFocus();
        if(pos == null) return;
        float x = pos.getX(), y = pos.getY();
        float radius = 12f;
        if(pos instanceof Unit unit) radius = unit.hitSize / 2f + 8f;
        else if(pos instanceof Building build) radius = build.block.size * tilesize / 2f + 6f;
        String name = UnitOrders.attackFocusName();
        final float px = x, py = y, pr = radius;
        Draw.draw(Layer.overlayUI, () -> {
            Drawf.target(px, py, pr, Pal.remove);
            if(name != null) Drawf.text(name, px, py + pr + 10f, Pal.remove, 0.9f);
        });
    }

    /**
     * The hull's supply cell in the dorsal bar: three stacked bars - ammo, liquid and energy -
     * each labelled with the pool it shows, coloured by that pool's chosen resource (the neutral
     * grey when nothing feeds it) and carrying its numbers in a label of its own beside it.
     *
     * <p>The pool name is the bar's own label, so the bars are tall enough for the outline font
     * that Bar draws; the amount cannot go in there as well - "Municao: Explosivo 80 / 40" needs
     * more width than the dorsal bar should take - so it lives in a small label to the right. The
     * full reading stays in the tooltip. Values are read live from the pools, which the loadout
     * dialog rebuilds on every mount, removal and resource change.
     */
    private Table supplyCell(Unit unit){
        ModuleSupply supply = unit.moduleSupply();

        Table cell = new Table();
        cell.background(TechUI.cell);

        //one row per pool, with air between the bars and a larger gap under the last one, so
        //the cell reads as three separate meters and not as a single dark block
        poolRow(cell, poolName("ammo"), supply::ammoColor, supply::ammoFraction,
            () -> hudFraction(supply.ammo, supply.ammoCapacity),
            Core.bundle.format("module.supply.ammo", hudAmmoName(supply.item), (int)supply.ammo, (int)supply.ammoCapacity), 5f);

        poolRow(cell, poolName("liquid"), supply::liquidColor, supply::liquidFraction,
            () -> hudFraction(supply.liquidAmount, supply.liquidCapacity),
            Core.bundle.format("module.supply.liquid", hudAmmoName(supply.liquid), (int)supply.liquidAmount, (int)supply.liquidCapacity), 3f);

        poolRow(cell, poolName("energy"), supply::energyColor, supply::energyFraction,
            () -> hudFraction(supply.energy, supply.energyCapacity),
            Core.bundle.format("module.supply.energy", (int)supply.energy, (int)supply.energyCapacity), 3f);

        return cell;
    }

    /**
     * One row of the supply cell: the labelled bar on the left and its numbers on the right.
     *
     * @param name localized pool name drawn inside the bar
     * @param top padding of the row, which separates it from the one above
     * @param tip tooltip text with the resource and the full reading of the pool
     */
    private void poolRow(Table cell, Prov<CharSequence> name, Prov<Color> color, Floatp fraction,
        Prov<CharSequence> value, String tip, float top){
        //the tooltip carries the resource and the full reading: the bar has room only for the
        //pool name, and the numbers beside it only for the amount
        Label title = cell.label(name).style(Styles.outlineLabel).left().padLeft(8f).padTop(top).get();
        title.setFontScale(0.6f);
        title.setColor(Color.lightGray);
        cell.add(new TechUI.Meter(fraction, color)).growX().height(8f).padTop(top).padLeft(6f).tooltip(tip);
        cell.add(hudValue(value, color)).left().padLeft(4f).padRight(6f).padTop(top).row();
    }

    /** @return the localized short name of a pool, the one written on its bar. */
    private static Prov<CharSequence> poolName(String pool){
        return () -> Core.bundle.get("module.supply." + pool + ".short");
    }

    /**
     * @return the small label that carries one bar's numbers. Its colour is the pool's own, so
     * the reading belongs to the bar beside it.
     */
    private static Label hudValue(Prov<CharSequence> text, Prov<Color> color){
        Label label = new Label(text);
        label.setFontScale(0.75f);
        label.update(() -> label.setColor(color.get()));
        return label;
    }

    /** @return the short label of a HUD pool bar: only the numbers, never the resource name. */
    private static String hudFraction(float value, float capacity){
        return (int)value + "/" + (int)capacity;
    }

    /** @return the localized name of an ammo resource, or the "none" placeholder. */
    private static String hudAmmoName(@Nullable UnlockableContent resource){
        return resource == null ? Core.bundle.get("module.supply.none") : resource.localizedName;
    }

    /** Tooltip of a weapon cell: name, module kind, firing state and the number key. */
    private String turretTooltip(Unit unit, int index, Weapon weapon, int copies){
        boolean removable = weapon.removable;
        String state = removable ? Core.bundle.get("turret.hud.removable") : Core.bundle.get("turret.hud.native");
        //the pilot's pick is the state worth reading: every other module stays silent
        String power = Core.bundle.get(moduleSelected(unit, index) ? "module.hud.selected"
            : (moduleActive(unit, index) ? "support.hud.active" : "module.hud.silent"));
        String name = turretName(weapon);
        //a group is one module with several copies: the pilot needs to see how many are behind
        //this cell, because every action on it (select, aim) applies to all of them
        if(copies > 1) name += "  [lightgray]" + Core.bundle.format("weapon.module.count", copies);
        return name
            + "\n[lightgray]" + state + " · " + power
            + "\n" + Core.bundle.format("module.hint.select", moduleKeyName(index));
    }

    private static boolean moduleActive(Unit unit, int index){
        return unit != null && unit.moduleActive(index);
    }

    private static boolean moduleSelected(Unit unit, int index){
        return unit != null && unit.moduleSelected(index);
    }

    /** @return the label of the number key that switches this module: 1..9, then 0. */
    private static String moduleKeyName(int index){
        return String.valueOf((index + 1) % 10);
    }

    /**
     * @return the small number badge drawn on a module cell: the key (or the fingertip target)
     * that switches the module on and off.
     */
    private static void moduleBadge(Stack stack, int index){
        Table badge = new Table();
        badge.top().left();
        badge.touchable = Touchable.disabled;
        Label label = badge.label(() -> moduleKeyName(index)).style(Styles.outlineLabel)
            .fontScale(mobile ? 0.7f : 0.85f).get();
        label.setColor(Pal.accent);
        badge.pack();
        stack.add(badge);
    }

    /**
     * A weapon cell of the bottom bar: icon with the module number, reload and heat bars, and
     * the pilot's selection. Clicking picks the module: from then on it is the only one that
     * fires, every other module of the hull stays mounted and silent. Clicking the same cell
     * again lets every module fire together.
     *
     * <p>One cell is a whole <b>group</b> of identical modules ({@link WeaponsComp#moduleGroups}),
     * not one mount: the bars shown are the representative's, and {@code copies} says how many
     * sit behind the cell - picking it arms every copy, and the aim mode of one goes to all.</p>
     */
    private Table turretCell(Unit unit, WeaponMount mount, int index, int copies){
        Weapon weapon = mount.weapon;
        boolean removable = weapon.removable;
        float baseThickness = removable ? 3f : 2f;
        float iconSize = 44f;
        TextureRegion region = weapon.region != null && weapon.region.found() ? weapon.region : Core.atlas.find(weapon.name);
        if(region == null || !region.found()){
            region = unit.type.uiIcon;
        }

        Table cell = new Table();
        cell.background(TechUI.cell);

        Stack stack = new Stack();
        BorderImage icon = new BorderImage(region, baseThickness);
        icon.setScaling(Scaling.fit);
        icon.border(removable ? Pal.accent : Pal.gray);
        stack.add(icon);

        moduleBadge(stack, index);

        //the star is what a pilot reads at a glance: this module fires while the rest waits
        Table mark = new Table();
        mark.bottom().right();
        mark.touchable = Touchable.disabled;
        mark.visible(() -> moduleSelected(unit, index));
        mark.image(Icon.star).size(13f).pad(1f).get().setColor(Pal.accent);
        stack.add(mark);

        //the count of identical copies behind this cell: the number key occupies the top-left,
        //so this sits at the bottom-left, small and quiet
        if(copies > 1){
            Table copiesBadge = new Table();
            copiesBadge.bottom().left();
            copiesBadge.touchable = Touchable.disabled;
            Label label = copiesBadge.label(() -> Core.bundle.format("weapon.module.count", copies))
                .style(Styles.outlineLabel).fontScale(mobile ? 0.6f : 0.7f).get();
            label.setColor(Pal.lightTrailer);
            copiesBadge.pack();
            stack.add(copiesBadge);
        }

        if(!removable){
            Table lock = new Table();
            lock.top().right();
            lock.image(Icon.lockSmall).size(13f).pad(1f).get().setColor(Pal.gray);
            stack.add(lock);
        }

        cell.add(stack).size(iconSize).pad(2f).row();

        Bar reload = new Bar(() -> "", () -> removable ? Pal.accent : Pal.gray, () -> reloadFraction(mount));
        reload.blink(Color.white);
        cell.add(reload).height(4f).growX().pad(0f, 2f, 1f, 2f).row();

        Bar heat = new Bar(() -> "", () -> Pal.health, () -> Mathf.clamp(mount.heat));
        cell.add(heat).height(2f).growX().pad(0f, 2f, 2f, 2f).row();

        cell.clicked(() -> selectModule(unit, index));
        cell.update(() -> {
            boolean selected = unit.moduleSelected(index);
            boolean on = unit.moduleActive(index);
            //the picked module wears the accent border at full thickness, and the rest of the
            //loadout fades: armed but unpicked keeps its own border, a silenced module greys out
            icon.border(selected || (on && removable) ? Pal.accent : Pal.gray);
            icon.thickness = selected ? 4f : baseThickness;
            icon.setColor(on ? Color.white : Color.gray);
            cell.background(TechUI.cell);
        });
        return cell;
    }

    /** @return the bundle key for a support module's current state. Public so headless tests can verify it. */
    public static String supportStateKey(boolean active){
        return active ? "support.hud.active" : "support.hud.inactive";
    }

    /** @return the tooltip of a support module cell: name, category, current state and hint. */
    private String supportTooltip(Unit unit, int index, SupportMount mount){
        String aim = Core.bundle.get(mount.autoTarget ? "module.aim.auto" : "module.aim.manual");
        return mount.block.localizedName
            + "\n[lightgray]" + Core.bundle.get("support.category." + mount.category.name())
            + " · " + Core.bundle.get(supportStateKey(mount.active))
            + " · " + aim
            + (mount.toggleable() ? "\n" + Core.bundle.format("module.hint.key", moduleKeyName(index)) : "");
    }

    /**
     * A support module cell in the bottom dorsal bar. It mirrors {@link #turretCell} but shows
     * an ATIVO/INATIVO badge on top of the icon and toggles the effect on click. The module is
     * never removed here, so its anchor, category and footprint stay reserved.
     */
    private Table supportCell(Unit unit, SupportMount mount, int index){
        return moduleCell(unit, mount.block, mount, () -> mount.active, () -> selectModule(unit, index),
            () -> supportTooltip(unit, index, mount), index);
    }

    /** @return the tooltip of a wall plate cell: name, category and the always-on rule. */
    private static String wallTooltip(WallMount mount){
        return mount.block.localizedName
            + "\n[lightgray]" + Core.bundle.get("support.category.armor")
            + "\n" + Core.bundle.get("wall.hud.tip");
    }

    /**
     * A wall plate cell in the bottom dorsal bar. Plates have no on/off toggle: a plate defends
     * while it is mounted, so there is no badge and no click. The icon stays untinted - the
     * plate's colour shows on the hull itself, not on the HUD.
     */
    private Table wallCell(Unit unit, WallMount mount){
        float iconSize = 44f;
        TextureRegion region = mount.block.uiIcon;
        if(region == null || !region.found()) region = unit.type.uiIcon;

        Table cell = new Table();
        cell.background(TechUI.cell);

        Stack stack = new Stack();
        BorderImage icon = new BorderImage(region, 3f);
        icon.setScaling(Scaling.fit);
        stack.add(icon);
        cell.add(stack).size(iconSize).pad(2f).row();

        cell.update(() -> {
            icon.setColor(Color.white);
            icon.border(Pal.accent);
            icon.thickness = 3f;
        });
        return cell;
    }

    /** Shared body of every module cell: icon, live state badge, click toggle. */
    /**
     * Shared body of every module cell that reports a running effect: icon, live state badge,
     * the number of the key that acts on it, and the click action. This shape belongs to the
     * <b>support</b> modules - the ones that have nothing to fire - so the click switches their
     * effect on and off, exactly as the number key does.
     *
     * @param index position in the bar, used for the number badge; negative leaves it out.
     */
    private Table moduleCell(Unit unit, Block block, SupportMount mount, Boolp active, Runnable toggle, Prov<String> tooltip, int index){
        float iconSize = 44f;
        TextureRegion region = block.uiIcon;
        if(region == null || !region.found()) region = unit.type.uiIcon;

        Table cell = new Table();
        cell.background(TechUI.cell);

        Stack stack = new Stack();
        BorderImage icon = new BorderImage(region, 3f);
        icon.setScaling(Scaling.fit);
        stack.add(icon);

        boolean toggleable = mount.toggleable();
        //the number of the key (or the fingertip target) that switches the module off
        if(index >= 0 && toggleable){
            Table number = new Table();
            number.top().left();
            number.touchable = Touchable.disabled;
            Label label = number.label(() -> moduleKeyName(index)).style(Styles.outlineLabel)
                .fontScale(mobile ? 0.7f : 0.85f).get();
            label.setColor(Pal.accent);
            stack.add(number);
        }

        Label state = null;
        if(toggleable){
            //the badge sits on top of the icon; a text supplier keeps it live after every click
            Table overlay = new Table();
            overlay.top();
            //overlay.top() centers horizontally and pins vertically to the top; do not call
            //center() on the cell, as it would override the vertical alignment.
            state = overlay.label(() -> Core.bundle.get(supportStateKey(active.get())))
                .style(Styles.outlineLabel).fontScale(mobile ? 0.55f : 0.65f).get();
            stack.add(overlay);
        }

        cell.add(stack).size(iconSize).pad(2f).row();

        //the green bar is strictly a cooldown timer: passive modules have no bar at all
        if(mount.hasCooldown()){
            Bar cooldown = new Bar(() -> "", () -> Pal.heal, mount::cooldownFraction);
            cell.add(cooldown).height(4f).growX().pad(0f, 2f, 2f, 2f).row();
        }

        if(toggleable) cell.clicked(toggle);
        final Label stateLabel = state;
        cell.update(() -> {
            boolean on = active.get();
            if(stateLabel != null) stateLabel.setColor(on ? Pal.heal : Pal.remove);
            icon.border(toggleable && on ? Pal.accent : Pal.gray);
            icon.thickness = toggleable && on ? 3f : 2f;
            icon.setColor(toggleable && !on ? Color.gray : Color.white);
            cell.background(TechUI.cell);
        });
        return cell;
    }

    @Remote(targets = Loc.both, forward = true, called = Loc.both)
    public static void setPlayerTeamEditor(Player player, Team team){
        if(state.isEditor() && player != null){
            player.team(team);
        }
    }

    public void setHudText(String text){
        showHudText = true;
        hudText = text;
    }

    public void toggleHudText(boolean shown){
        showHudText = shown;
    }

    private void scheduleToast(Runnable run){
        long duration = (int)(3.5 * 1000);
        long since = Time.timeSinceMillis(lastToast);
        if(since > duration){
            lastToast = Time.millis();
            run.run();
        }else{
            Time.runTask((duration - since) / 1000f * 60f, run);
            lastToast += duration;
        }
    }

    public boolean hasToast(){
        return Time.timeSinceMillis(lastToast) < 3.5f * 1000f;
    }

    public void showToast(String text){
        showToast(Icon.ok, text);
    }

    public void showToast(Drawable icon, String text){
        showToast(icon, -1, text);
    }

    public void showToast(Drawable icon, float size, String text){
        if(state.isMenu() || compactHudActive()) return;

        scheduleToast(() -> {
            Sounds.uiNotify.play();

            Table table = new Table(Tex.button);
            table.update(() -> {
                if(state.isMenu() || !ui.hudfrag.shown()){
                    table.remove();
                }
            });
            table.margin(12);
            var cell = table.image(icon).pad(3);
            if(size > 0) cell.size(size);
            table.add(text).wrap().width(280f).get().setAlignment(Align.center, Align.center);
            table.pack();

            //create container table which will align and move
            Table container = Core.scene.table();
            container.top().add(table);
            container.setTranslation(0, table.getPrefHeight());
            container.actions(Actions.translateBy(0, -table.getPrefHeight(), 1f, Interp.fade), Actions.delay(2.5f),
            //nesting actions() calls is necessary so the right prefHeight() is used
            Actions.run(() -> container.actions(Actions.translateBy(0, table.getPrefHeight(), 1f, Interp.fade), Actions.remove())));
        });
    }

    public void showPauseDisabled(){
        pauseDisableDur = 60f;
    }

    /** Show unlock notification for a new recipe. */
    public void showUnlock(UnlockableContent content){
        //some content may not have icons... yet
        //also don't play in the tutorial to prevent confusion
        if(state.isMenu() || compactHudActive()) return;

        Sounds.uiNotify.play();

        //if there's currently no unlock notification...
        if(lastUnlockTable == null){
            scheduleToast(() -> {
                Table table = new Table(Tex.button);
                table.update(() -> {
                    if(state.isMenu()){
                        table.remove();
                        lastUnlockLayout = null;
                        lastUnlockTable = null;
                    }
                });
                table.margin(12);

                Table in = new Table();

                //create texture stack for displaying
                Image image = new Image(content.uiIcon);
                image.setScaling(Scaling.fit);

                in.add(image).size(8 * 6).pad(2);

                //add to table
                table.add(in).padRight(8);
                table.add("@unlocked");
                table.pack();

                //create container table which will align and move
                Table container = Core.scene.table();
                container.top().add(table);
                container.setTranslation(0, table.getPrefHeight());
                container.actions(Actions.translateBy(0, -table.getPrefHeight(), 1f, Interp.fade), Actions.delay(2.5f),
                //nesting actions() calls is necessary so the right prefHeight() is used
                Actions.run(() -> container.actions(Actions.translateBy(0, table.getPrefHeight(), 1f, Interp.fade), Actions.run(() -> {
                    lastUnlockTable = null;
                    lastUnlockLayout = null;
                }), Actions.remove())));

                lastUnlockTable = container;
                lastUnlockLayout = in;
            });
        }else{
            //max column size
            int col = 3;
            //max amount of elements minus extra 'plus'
            int cap = col * col - 1;

            //get old elements
            Seq<Element> elements = new Seq<>(lastUnlockLayout.getChildren());
            int esize = elements.size;

            //...if it's already reached the cap, ignore everything
            if(esize > cap) return;

            //get size of each element
            float size = 48f / Math.min(elements.size + 1, col);

            lastUnlockLayout.clearChildren();
            lastUnlockLayout.defaults().size(size).pad(2);

            for(int i = 0; i < esize; i++){
                lastUnlockLayout.add(elements.get(i));

                if(i % col == col - 1){
                    lastUnlockLayout.row();
                }
            }

            //if there's space, add it
            if(esize < cap){

                Image image = new Image(content.uiIcon);
                image.setScaling(Scaling.fit);

                lastUnlockLayout.add(image);
            }else{ //else, add a specific icon to denote no more space
                lastUnlockLayout.image(Icon.add);
            }

            lastUnlockLayout.pack();
        }
    }

    private void toggleMenus(){
        shown = !shown;
    }

    /** Keeps a full-screen fill table's corner in sync with the active game mode. */
    private static void alignCorner(Table table, int align){
        if(table.getAlign() != align){
            table.align(align);
            table.invalidateHierarchy();
        }
    }

    private Table makeStatusTable(){
        return makeStatusTable(true);
    }

    /** @param withText whether the wave/status label is drawn beside the unit icon. */
    private Table makeStatusTable(boolean withText){
        Table table = new Table(Tex.wavepane);

        StringBuilder ibuild = new StringBuilder();

        IntFormat
        wavef = new IntFormat("wave"),
        wavefc = new IntFormat("wave.cap"),
        enemyf = new IntFormat("wave.enemy"),
        enemiesf = new IntFormat("wave.enemies"),
        enemycf = new IntFormat("wave.enemycore"),
        enemycsf = new IntFormat("wave.enemycores"),
        enemyuf = new IntFormat("wave.enemyunit"),
        enemyusf = new IntFormat("wave.enemyunits"),

        waitingf = new IntFormat("wave.waiting", i -> {
            ibuild.setLength(0);
            int m = i/60;
            int s = i % 60;
            if(m > 0){
                ibuild.append(m);
                ibuild.append(":");
                if(s < 10){
                    ibuild.append("0");
                }
            }
            ibuild.append(s);
            return ibuild.toString();
        });

        table.touchable = Touchable.enabled;

        StringBuilder builder = new StringBuilder();

        table.name = "waves";

        table.marginTop(0).marginBottom(4).marginLeft(4);

        class SideBar extends Element{
            public Floatp amount;
            public boolean flip, drawBack;
            public Boolp flash;

            float last, blink, value;

            public SideBar(Floatp amount, Boolp flash, boolean flip, boolean drawBack, Color color){
                this.amount = amount;
                this.flip = flip;
                this.flash = flash;
                this.drawBack = drawBack;

                setColor(color);
            }

            public SideBar(Floatp amount, Boolp flash, boolean flip){
                this(amount, flash, flip, true, Pal.health);
            }

            @Override
            public void draw(){
                float next = amount.get();

                if(Float.isNaN(next) || Float.isInfinite(next)) next = 1f;

                if(next < last && flash.get()){
                    blink = 1f;
                }

                blink = Mathf.lerpDelta(blink, 0f, 0.2f);
                value = Mathf.lerpDelta(value, next, 0.15f);
                last = next;

                if(Float.isNaN(value) || Float.isInfinite(value)) value = 1f;

                if(drawBack) drawInner(Pal.darkishGray, 1f);
                drawInner(Tmp.c1.set(color).lerp(Color.white, blink), value);
            }

            void drawInner(Color color, float fract){
                if(fract < 0) return;

                fract = Mathf.clamp(fract);
                if(flip){
                    x += width;
                    width = -width;
                }

                float stroke = width * 0.35f;
                float bh = height/2f;
                Draw.color(color, parentAlpha);

                float f1 = Math.min(fract * 2f, 1f), f2 = (fract - 0.5f) * 2f;

                float bo = -(1f - f1) * (width - stroke);

                Fill.quad(
                x, y,
                x + stroke, y,
                x + width + bo, y + bh * f1,
                x + width - stroke + bo, y + bh * f1
                );

                if(f2 > 0){
                    float bx = x + (width - stroke) * (1f - f2);
                    Fill.quad(
                    x + width, y + bh,
                    x + width - stroke, y + bh,
                    bx, y + height * fract,
                    bx + stroke, y + height * fract
                    );
                }

                Draw.reset();

                if(flip){
                    width = -width;
                    x -= width;
                }
            }
        }

        table.stack(
        new Element(){
            @Override
            public void draw(){
                Draw.color(Pal.darkerGray, parentAlpha);
                Fill.poly(x + width/2f, y + height/2f, 6, height / Mathf.sqrt3);
                Draw.reset();
                Drawf.shadow(x + width/2f, y + height/2f, height * 1.13f, parentAlpha);
            }
        },
        new Table(t -> {
            float bw = 40f;
            float pad = -20;
            t.margin(0);
            //tapping the status box never detaches the pilot: there is no accidental respawn
            //from the unit icon in the top-left corner

            float[] shieldFrac = {0};
            Boolp playerHasPayloads = () -> player.unit() instanceof Payloadc pay && !pay.payloads().isEmpty();
            Floatp playerPayloadCapacityUsed = () -> player.unit() instanceof Payloadc pay ? pay.payloadUsed() / player.unit().type().payloadCapacity : 0f;

            t.stack(
            //health
            new SideBar(() -> player.dead() ? 0f : player.unit().healthf(), () -> true, true),
            //shields
            new SideBar(() -> player.dead() ? 0 : shieldFrac[0], () -> true, true, false, Pal.accent){{
                visible(() -> {
                    if(player.dead()) return false;
                    drawBack = !playerHasPayloads.get();

                    var ab = Structs.find(player.unit().abilities, a -> a instanceof ForceFieldAbility || a instanceof ShieldArcAbility);
                    if(ab instanceof ForceFieldAbility ff){
                        shieldFrac[0] = player.unit().shield / ff.max;
                        return ff.max > 0;
                    }else if(ab instanceof ShieldArcAbility sa){
                        shieldFrac[0] = sa.data / sa.max;
                        return sa.max > 0;
                    }else{
                        return false;
                    }
                });
            }}).width(bw).growY().padRight(pad);

            t.image(() -> player.icon()).scaling(Scaling.bounded).grow().maxWidth(54f);

            t.add(new SideBar(
            () ->
                player.dead() ? 0f :
                player.displayAmmo() ? player.unit().ammof() :
                playerHasPayloads.get() ? playerPayloadCapacityUsed.get() :
                player.unit().healthf(),
            () -> !(player.displayAmmo() || playerHasPayloads.get()), false)).width(bw).growY().padLeft(pad).update(b -> {

                b.color.set(player.displayAmmo() ? Pal.ammo : playerHasPayloads.get() ? Pal.items : Pal.health);
            });

            //8x8 mobile: the menu lives inside the status box, immediately after the unit
            //icon and its health bar, so there is no gap between them. The HUD is built once
            //at startup, before battle royale is active, so the button must always be created
            //and a collapser - not a build-time check - decides when it takes space.
            t.collapser(menu -> {
                menu.button(Icon.menu, Styles.clearNonei, 30f, ui.paused::show)
                .size(40f).padLeft(0f).name("main-menu");
            }, () -> mobile && BattleRoyaleMode.active());

            t.getChildren().get(1).toFront();
        })).size(120f, 80).padRight(4);

        if(withText){
        table.labelWrap(() -> {

            builder.setLength(0);

            //mission overrides everything
            if(state.rules.mission != null && state.rules.mission.length() > 0){
                builder.append(state.rules.mission);
                return builder;
            }

            //objectives override mission?
            if(state.rules.objectives.any()){
                boolean first = true;
                for(var obj : state.rules.objectives){
                    if(!obj.qualified() || obj.hidden) continue;

                    String text = obj.text();
                    if(text != null && !text.isEmpty()){
                        if(!first) builder.append("\n\n[white]");
                        builder.append(UI.formatIcons(text));

                        first = false;
                    }
                }

                //TODO: display standard status when empty objective?
                if(builder.length() > 0){
                    return builder;
                }
            }

            if(!player.team().activateUnitFactories()){
                builder.append("[lightgray]").append(Core.bundle.format("rules.unitfactoryactivation.objective", "[accent]" + UI.formatTime((float)Math.max(state.rules.unitActivationDelay(player.team()) - state.tick, 0f)))).append("[white]\n");
            }

            if(!state.rules.waves && state.rules.attackMode){
                //Battle royale has no cores: show how many enemy units are still fighting.
                if(BattleRoyaleMode.active()){
                    int sum = 0;
                    for(Team team : BattleRoyaleMode.teams()){
                        if(team == player.team()) continue;
                        Teams.TeamData data = team.data();
                        sum += data == null || data.units == null ? 0 : data.units.size;
                    }
                    sum = Math.max(sum, 1);
                    builder.append(sum > 1 ? enemyusf.get(sum) : enemyuf.get(sum));
                    return builder;
                }

                int sum = Math.max(state.teams.present.sum(t -> t.team != player.team() ? t.cores.size : 0), 1);
                builder.append(sum > 1 ? enemycsf.get(sum) : enemycf.get(sum));
                return builder;
            }

            //do not show status after game over
            if(state.afterGameOver && state.isCampaign()){
                return builder;
            }

            if(!state.rules.waves && state.isCampaign()){
                builder.append("[lightgray]").append(Core.bundle.get("sector.curcapture"));
            }

            if(!state.rules.waves){
                return builder;
            }

            if(state.rules.winWave > 1 && state.rules.winWave >= state.wave){
                builder.append(wavefc.get(state.wave, state.rules.winWave));
            }else{
                builder.append(wavef.get(state.wave));
            }
            builder.append("\n");

            if(state.enemies > 0){
                if(state.enemies == 1){
                    builder.append(enemyf.get(state.enemies));
                }else{
                    builder.append(enemiesf.get(state.enemies));
                }
                builder.append("\n");
            }

            if(state.rules.waveTimer){
                builder.append((logic.isWaitingWave() ? Core.bundle.get("wave.waveInProgress") : (waitingf.get((int)(state.wavetime/60)))));
            }else if(state.enemies == 0){
                builder.append(Core.bundle.get("waiting"));
            }

            return builder;
        }).growX().pad(8f);

        table.row();
        }

        //TODO nobody reads details anyway.
        /*
        table.clicked(() -> {
            if(state.rules.objectives.any()){
                StringBuilder text = new StringBuilder();

                boolean first = true;
                for(var obj : state.rules.objectives){
                    if(!obj.qualified()) continue;

                    String details = obj.details();
                    if(details != null){
                        if(!first) text.append('\n');
                        text.append(details);

                        first = false;
                    }
                }

                //TODO this, as said before, could be much better.
                ui.showInfo(text.toString());
            }
        });*/

        return table;
    }

    /** Orbital: the load of the selected unit - ore name, grade (T) and amount. */
    private void addCargoTable(Table table){
        table.name = "cargotable";
        table.left();

        table.table(Styles.black6, t -> {
            t.image(() -> {
                Unit unit = selectedUnit();
                return unit == null || unit.item() == null ? Core.atlas.find("clear") : unit.item().uiIcon;
            }).scaling(Scaling.fit).size(20f).padLeft(6f).padRight(4f);

            t.label(() -> {
                Unit unit = selectedUnit();
                if(unit == null || unit.item() == null || unit.stack().amount <= 0) return "";
                return OreTier.label(unit.item(), unit.stack().amount) + " [lightgray]" + UI.formatAmount(unit.stack().amount);
            }).style(Styles.outlineLabel).padRight(6f).tooltip("@hud.cargo.tip");
        }).left().growX().visible(() -> {
            Unit unit = selectedUnit();
            return unit != null && unit.item() != null && unit.stack().amount > 0;
        });
    }

    private void addInfoTable(Table table){
        table.name = "infotable";
        table.left();

        var count = new float[]{-1};
        table.table().update(t -> {
            if(player.unit() instanceof Payloadc payload){
                if(count[0] != payload.payloadUsed()){
                    t.clear();
                    payload.contentInfo(t, 8 * 2, 275f);
                    count[0] = payload.payloadUsed();
                }
            }else{
                count[0] = -1;
                t.clear();
            }
        }).growX().visible(() -> {
            boolean result = player.unit() instanceof Payloadc p && p.payloadUsed() > 0;
            if(!result) count[0] = -1f;
            return result;
        }).colspan(2);
        table.row();

        Bits statuses = new Bits();

        table.table().update(t -> {
            t.left();
            Bits applied = player.dead() ? null : player.unit().statusBits();
            if(!statuses.equals(applied)){
                t.clear();

                if(applied != null){
                    for(StatusEffect effect : content.statusEffects()){
                        if(applied.get(effect.id) && effect.uiIcon.found()){
                            t.image(effect.uiIcon).scaling(Scaling.fit).size(iconMed).get()
                            .addListener(new Tooltip(l -> l.label(() ->
                                player.dead() ? "" : effect.localizedName + " [lightgray]" + (player.unit().getDuration(effect) >= Float.MAX_VALUE ? "∞" : UI.formatTime(player.unit().getDuration(effect)))).style(Styles.outlineLabel)));
                        }
                    }

                    statuses.set(applied);
                }else{
                    statuses.clear();
                }
            }
        }).left();
    }

    /** Orbital: remaining time of the asteroid expedition, shown only while inside Gier. */
    private void addExpeditionTable(Table table){
        table.name = "expedition";
        table.left();

        table.table(Styles.black6, t -> {
            t.image(Icon.terrain).padLeft(8f).size(18f);

            //one update for text and color: a second update() replaces the one label() installs, and
            //the clock stayed frozen at 00:00
            Label time = t.add("Expedição " + ExpeditionClock.formattedRemaining()).style(Styles.outlineLabel).pad(8f).get();
            time.update(() -> {
                time.setText("Expedição " + ExpeditionClock.formattedRemaining());
                time.setColor(ExpeditionClock.lowTime() ? Color.scarlet : Color.white);
            });

            t.button(Icon.download, Styles.clearNonei, () -> {
                ItemSeq collected = ExpeditionClock.collectCargo();
                if(collected.total > 0){
                    ui.showInfoToast("Carga recolhida: " + GlobalInventory.format(collected), 5f);
                }else{
                    ui.showInfoToast("Nenhuma carga no núcleo.", 3f);
                }
            }).size(30f).padRight(6f).tooltip("Recolher carga do núcleo para o inventário global")
                .disabled(b -> !ExpeditionClock.hasCargo());

            t.row();
            t.add(new Bar(() -> "", () -> Pal.accent, ExpeditionClock::progress))
                .colspan(3).height(4f).growX().padLeft(8f).padRight(8f).padBottom(4f);
        }).padTop(4f);

        table.visible(ExpeditionClock::inExpedition);
    }

    private boolean canSkipWave(){
        return state.rules.waves && state.rules.waveSending && ((net.server() || player.admin) || !net.active()) && state.enemies == 0 && !spawner.isSpawning();
    }

    public boolean shown() {
        return shown && !control.input.logicHideHud;
    }

}

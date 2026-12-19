package orbital.ui.fragments;

import arc.*;
import arc.func.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.Vec2;
import arc.scene.*;
import arc.scene.actions.*;
import arc.scene.event.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.*;
import orbital.ai.UnitCommand;
import orbital.ai.types.*;
import orbital.content.*;
import orbital.core.*;
import orbital.game.EventType.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.input.*;
import orbital.type.UnitType;
import orbital.ui.*;
import orbital.world.*;
import orbital.world.blocks.ConstructBlock.*;
import orbital.world.blocks.payloads.PayloadBlock.*;
import orbital.world.meta.*;

import static orbital.Vars.*;

public class HintsFragment{
    //the campaign starts on Quatia's start sector (id 0), not on the legacy groundZero preset
    //sector (id 15), which the player never lands on anymore
    private static final Boolp isTutorial = () -> Vars.state.rules.sector != null && Vars.state.rules.sector.planet == Planets.qatia && Vars.state.rules.sector.id == Planets.qatia.startSector;
    private static final float foutTime = 0.6f;

    /** All hints to be displayed in the game. */
    public Seq<Hint> hints = new Seq<>().add(DefaultHint.values()).add(CampaignHint.values()).as();

    static final String campaignDoneKey = "orbital.campaign-tutorial-done";
    private static final String showcaseKey = "orbital.quatia0-showcase";
    private static final String enemiesKey = "orbital.quatia0-enemies";
    private static Vec2 campaignStartPos;

    @Nullable Hint current;
    Group group = new WidgetGroup();
    ObjectSet<String> events = new ObjectSet<>();
    ObjectSet<Block> placedBlocks = new ObjectSet<>();
    Table last;

    public void build(Group parent){
        group.setFillParent(true);
        group.touchable = Touchable.childrenOnly;
        //an open building panel comes first: the hint box sits on the same side and took its taps
        group.visibility = () -> Core.settings.getBool("hints", true) && ui.hudfrag.shown()
            && !ui.hudfrag.chatMenuOpen()
            && !(control.input != null && control.input.config.isShown());
        group.update(() -> {
            if(current != null){
                //current got completed
                if(current.complete()){
                    complete();
                }else if(!current.show()){ //current became hidden
                    hide();
                }
            }else if(hints.size > 0){
                //check one hint each frame to see if it should be shown.
                Hint hint = findHint();
                if(hint != null && hint.complete()){
                    if(hint instanceof CampaignHint) hint.finish();
                    hints.remove(hint);
                }else if(hint != null && !renderer.isCutscene() && state.isGame()
                    && (hint.immediate() || control.saves.getTotalPlaytime() > 8000)){
                    display(hint);
                }else{
                    //moused over a derelict structure
                    var build = world.buildWorld(Core.input.mouseWorldX(), Core.input.mouseWorldY());
                    if(build != null && build.team == Team.derelict){
                        events.add("derelictmouse");
                    }
                }
            }
        });
        parent.addChild(group);

        checkNext();

        Events.on(BlockBuildEndEvent.class, event -> {
            if(!event.breaking && event.unit == player.unit()){
                placedBlocks.add(event.tile.block());
            }

            if(event.breaking){
                events.add("break");
            }
        });

        Events.run(Trigger.cannotUpgrade, () -> events.add("cannotupgrade"));
        Events.run(Trigger.fireCreate, () -> events.add("fire"));

        Events.on(ResetEvent.class, e -> {
            placedBlocks.clear();
            events.clear();
        });

        Events.on(BuildingCommandEvent.class, e -> {
            if(e.building instanceof PayloadBlockBuild<?>){
                events.add("factorycontrol");
            }
        });

        Events.on(BlockBuildBeginEvent.class, e -> {
            if(e.unit == player.unit() && e.tile.build instanceof ConstructBuild c && c.prevBuild != null && c.prevBuild.contains(b -> b.team == Team.derelict)){
                events.add("derelictbreak");
            }
        });

        Events.run(Trigger.newGame, () -> Core.app.post(HintsFragment::setupCampaignSector));
        Events.run(Trigger.update, HintsFragment::checkCampaignEnemies);
    }

    /** @return true while playing Quatia's start sector outside any squad assignment. */
    public static boolean inFirstQuatiaSector(){
        return state != null && state.rules != null && state.rules.sector != null
            && state.rules.sector.planet == Planets.qatia
            && state.rules.sector.id == Planets.qatia.startSector
            && state.rules.sector.squadSeed < 0;
    }

    /** @return the allied T1 hulls parked by the starting core on a fresh campaign */
    public static Seq<UnitType> showcaseTypes(){
        return Seq.with(UnitTypes.mono, UnitTypes.flare, UnitTypes.elude);
    }

    /** @return the red T1 hulls (Crux team) that assault the core once the pilot mounts a weapon */
    public static Seq<UnitType> enemyTypes(){
        return Seq.with(UnitTypes.flare, UnitTypes.flare, UnitTypes.elude);
    }

    /** @return whether any living enemy unit (not derelict wreckage) is in the sector */
    public static boolean hasHostileUnits(){
        if(player == null) return false;
        Team team = player.team();
        for(Unit unit : Groups.unit){
            if(!unit.dead && unit.isValid() && unit.team != team && unit.team != Team.derelict) return true;
        }
        return false;
    }

    /** Remembers where the pilot started and parks the allied T1 showcase on a fresh campaign. */
    public static void setupCampaignSector(){
        if(!inFirstQuatiaSector()) return;

        Unit unit = player.unit();
        campaignStartPos = unit == null ? null : new Vec2(unit.x, unit.y);

        if(!Core.settings.getBool(showcaseKey, false)){
            //shortcut: one global flag, so abandoning the sector does not re-gift the showcase;
            //upgrade to a per-sector flag if abandoned saves ever need the tutorial again
            Core.settings.put(showcaseKey, true);
            spawnShowcase();
        }
    }

    public static void spawnShowcase(){
        Building core = player.team().core();
        float cx = core != null ? core.x : world.width() * tilesize / 2f;
        float cy = core != null ? core.y : world.height() * tilesize / 2f;
        Seq<UnitType> types = showcaseTypes();

        for(int i = 0; i < types.size; i++){
            float ang = (90f + i * 120f) * Mathf.degRad;
            float x = cx + Mathf.cos(ang) * 7f * tilesize;
            float y = cy + Mathf.sin(ang) * 7f * tilesize;
            Unit unit = types.get(i).spawn(player.team(), x, y);
            if(unit != null && unit.controller() instanceof CommandAI ai){
                ai.command(UnitCommand.moveCommand);
                ai.commandPosition(new Vec2(x, y));
            }
        }
    }

    /** Spawns the red assault group once, as soon as any allied hull carries a mounted weapon. */
    static void checkCampaignEnemies(){
        if(Core.settings.getBool(enemiesKey, false) || !inFirstQuatiaSector()) return;

        for(Unit unit : Groups.unit){
            if(unit.team == player.team() && unit.mountedTurrets() > 0){
                Core.settings.put(enemiesKey, true);
                spawnEnemies();
                return;
            }
        }
    }

    public static void spawnEnemies(){
        Building core = player.team().core();
        float cx = core != null ? core.x : world.width() * tilesize / 2f;
        float cy = core != null ? core.y : world.height() * tilesize / 2f;
        float ang = 45f * Mathf.degRad;
        Seq<UnitType> types = enemyTypes();

        for(int i = 0; i < types.size; i++){
            float perp = (i - (types.size - 1) / 2f) * 4f * tilesize;
            float x = cx + Mathf.cos(ang) * 38f * tilesize - Mathf.sin(ang) * perp;
            float y = cy + Mathf.sin(ang) * 38f * tilesize + Mathf.cos(ang) * perp;
            Unit unit = types.get(i).spawn(Team.crux, x, y);
            if(unit != null){
                unit.controller(new CommandAI());
                if(core != null && unit.controller() instanceof CommandAI ai) ai.commandTarget(core);
            }
        }
    }

    /** Finishes every campaign hint at once: the skip button must not make the player click seven times. */
    public void skipCampaignTutorial(){
        Core.settings.put(campaignDoneKey, true);
        for(CampaignHint hint : CampaignHint.values()) hint.finish();
        if(current instanceof CampaignHint) complete();
    }

    /**
     * Forgets every campaign-tutorial flag (done, per-hint, showcase, assault) so a reset sector
     * runs the whole tutorial again. Called by the one-time Quatia reset in {@code Saves.load()}.
     */
    public static void resetCampaignTutorialFlags(){
        Core.settings.remove(showcaseKey);
        Core.settings.remove(enemiesKey);
        resetGuidance();
    }

    public void replayCampaignGuidance(){
        resetGuidance();
        hints.removeAll(h -> h instanceof CampaignHint);
        hints.add(CampaignHint.values());
        hints.sort(Hint::order);
        if(current instanceof CampaignHint) hide();
    }

    private static void resetGuidance(){
        Core.settings.remove(campaignDoneKey);
        QuatiaMilestones.reset();
        campaignStartPos = null;
        for(CampaignHint hint : CampaignHint.values()){
            Core.settings.remove(hint.name() + "-hint-done");
            //the enum caches its finished state after the first read; clear the cache too, or the
            //hint stays finished for the rest of this session even though the setting is gone
            hint.finished = false;
            hint.cached = false;
        }
    }

    void checkNext(){
        if(current != null) return;

        hints.removeAll(h -> {
            if(!h.valid() || h.finished()) return true;
            if(!h.show() || !h.complete()) return false;
            if(h instanceof CampaignHint) h.finish();
            return true;
        });
        hints.sort(Hint::order);

        Hint first = findHint();
        if(first != null && !renderer.isCutscene() && state.isGame()){
            hints.remove(first);
            display(first);
        }
    }

    /**
     * @return the hint to consider next. Inside the part-test mode only its own tutorial is
     * eligible: the generic hints (move, zoom, respawn...) would otherwise take the single hint
     * slot and a player could finish a whole practice round without seeing the new parts
     * explained. The tutorial hints are also exempt from the playtime threshold elsewhere.
     */
    private Hint findHint(){
        if(TestNewFeaturesMode.active()) return hints.find(h -> h.immediate() && h.show());
        return hints.find(Hint::show);
    }

    /** Re-registers the part-test tutorial for a fresh round from the menu. */
    public void resetModuleHints(){
        hints.removeAll(h -> h instanceof ModuleHint);
        ModuleHint.reset();
        for(ModuleHint hint : ModuleHint.values()) hints.add(hint);
        if(current instanceof ModuleHint) hide();
    }

    void display(Hint hint){
        if(current != null) return;

        group.fill(t -> {
            last = t;
            t.left();
            t.table(Styles.black5, cont -> {
                //only text: a tap on it belongs to the ship or building underneath
                cont.touchable = Touchable.disabled;
                cont.actions(Actions.alpha(0f), Actions.alpha(1f, 1f, Interp.smooth));
                //Phone hints are read at arm's length; give the overlay real padding and a
                //wider text column instead of shrinking the global UI scale.
                cont.margin(Vars.mobile ? 10f : 6f);
                var label = cont.add(hint.text())
                    .width(Vars.mobile ? 320f : 400f).left().labelAlign(Align.left).wrap();
                if(hint == CampaignHint.campaignNext){
                    label.get().update(new Runnable(){
                        long next;
                        public void run(){
                            if(Time.millis() < next) return;
                            next = Time.millis() + 1000L;
                            label.get().setText(hint.text());
                        }
                    });
                }
            });
            if(hint == CampaignHint.campaignNext){
                t.row();
                t.button("@ok", Styles.cleart, () -> {
                    if(current == hint) complete();
                }).size(180f, 56f).left();
            }
            t.row();
            t.button(hint instanceof CampaignHint ? "@hint.skipAll" : "@hint.skip", Styles.nonet, () -> {
                if(current != null){
                    if(current instanceof CampaignHint) skipCampaignTutorial(); else complete();
                }
            }).size(Vars.mobile ? 140f : 112f, Vars.mobile ? 56f : 40f).left();
        });

        this.current = hint;
    }

    /** Completes and hides the current hint. */
    void complete(){
        if(current == null) return;

        current.finish();
        hints.remove(current);

        hide();
    }

    /** Hides the current hint, but does not complete it. */
    void hide(){
        //hide previous child if found
        if(last != null){
            last.actions(Actions.parallel(Actions.alpha(0f, foutTime, Interp.smooth), Actions.translateBy(0f, Scl.scl(-200f), foutTime, Interp.smooth)), Actions.remove());
        }
        //check for next hint to display immediately
        current = null;
        last = null;
        checkNext();
    }

    public boolean shown(){
        return current != null;
    }

    static boolean isSerpulo(){
        return !state.rules.hasEnv(Env.scorching);
    }

    public enum DefaultHint implements Hint{
        desktopMove(visibleDesktop, () -> Core.input.axis(Binding.moveX) != 0 || Core.input.axis(Binding.moveY) != 0),

        zoom(visibleDesktop, () -> Core.input.axis(KeyCode.scroll) != 0),

        breaking(
            () -> isTutorial.get() && state.rules.defaultTeam.data().getCount(Blocks.conveyor) > 5,
            () -> ui.hints.events.contains("break")
        ),

        desktopShoot(visibleDesktop,
            () -> isSerpulo() && Vars.state.enemies > 0,
            () -> player.shooting
        ),

        depositItems(
            () -> !player.dead() && player.unit().hasItem(),
            () -> !player.dead() && !player.unit().hasItem()
        ),

        desktopPause(visibleDesktop,
            () -> isTutorial.get() && !Vars.net.active() && state.wave >= 2,
            () -> Core.input.keyTap(Binding.pause)
        ),

        unitControl(
            () -> isSerpulo() && state.rules.defaultTeam.data().units.size > 2 && !net.active() && !player.dead(),
            () -> !player.dead() && !player.unit().spawnedByCore
        ),

        unitSelectControl(
            //if the player is on fungal pass or has *ever* played fungal pass, don't show this hint, it's redundant.
            //in general, this should only be necessary if the player is doing a custom game or sequence-broke somehow
            () -> isSerpulo() && state.rules.defaultTeam.data().units.size > 3 && !net.active() && !player.dead() && state.getSector() != SectorPresets.fungalPass.sector && SectorPresets.fungalPass.sector.save == null,
            //touch has no command mode: there the hint teaches the tapped unit's MOVE, so any unit under way completes it
            () -> mobile ? state.rules.defaultTeam.data().units.contains(u -> u.controller() instanceof CommandAI ai && ai.targetPos != null) :
                control.input.commandMode && control.input.selectedUnits.size > 0 && control.input.selectedUnits.first().controller() instanceof CommandAI ai && ai.targetPos != null
        ),

        launch(
            () -> (isTutorial.get() || Vars.state.rules.sector == SectorPresets.onset.sector) && state.rules.sector.isCaptured(),
            () -> ui.planet.isShown()
        ),

        conveyorPathfind(
            () -> control.input.block == Blocks.titaniumConveyor,
            () -> Core.input.keyRelease(Binding.diagonalPlacement) || (mobile && Core.settings.getBool("swapdiagonal"))
        ),

        boost(visibleDesktop,
            () -> !player.dead() && player.unit().type.canBoost,
            () -> Core.input.keyDown(Binding.boost)
        ),

        derelict(
            () -> ui.hints.events.contains("derelictmouse") && !isTutorial.get(),
            () -> ui.hints.events.contains("derelictbreak")
        ),

        payloadPickup(
            () -> isSerpulo() && !player.dead() && player.unit() instanceof Payloadc p && p.payloads().isEmpty(),
            () -> player.unit() instanceof Payloadc p && p.payloads().any()
        ),

        payloadDrop(
            () -> !player.dead() && player.unit() instanceof Payloadc p && p.payloads().any(),
            () -> player.unit() instanceof Payloadc p && p.payloads().isEmpty()
        ),

        waveFire(
            () -> ui.hints.events.contains("fire") && Blocks.wave.unlockedNow(),
            () -> indexer.getFlagged(state.rules.defaultTeam, BlockFlag.extinguisher).size > 0
        ),

        rebuildSelect(
            () -> state.rules.defaultTeam.data().plans.size >= 10,
            () -> control.input.isRebuildSelecting()
        ),

        guardian(
            () -> state.boss() != null && isSerpulo() && state.boss().armor >= 4 && Blocks.salvo.unlocked() && !state.boss().isFlying(),
            () -> state.boss() == null
        ),

        cannotUpgrade(
            () -> ui.hints.events.contains("cannotupgrade"),
            () -> false
        ),

        factoryControl(() -> !(state.isCampaign() && state.rules.sector.preset == SectorPresets.onset) &&
            state.rules.defaultTeam.data().getBuildings(Blocks.tankFabricator).size + state.rules.defaultTeam.data().getBuildings(Blocks.groundFactory).size > 0,
            () -> ui.hints.events.contains("factorycontrol")
        ),

        coreUpgrade(() -> state.isCampaign() && state.rules.sector.planet == Planets.qatia && Blocks.coreFoundation.unlocked()
            && state.rules.defaultTeam.core() != null
            && state.rules.defaultTeam.core().block == Blocks.coreShard
            && state.rules.defaultTeam.core().items.has(Blocks.coreFoundation.requirements),
            () -> ui.hints.placedBlocks.contains(Blocks.coreFoundation)
        ),

        serpuloCoreZone(
            () -> state.isCampaign() && state.getPlanet() == Planets.qatia && Vars.indexer.isBlockPresent(Blocks.coreZone) &&
                (!state.rules.attackMode || state.stats.getDestroyed(Blocks.coreShard) + state.stats.getDestroyed(Blocks.coreFoundation) + state.stats.getDestroyed(Blocks.coreNucleus) > 0),
            () -> state.rules.defaultTeam.cores().size > 1
        ),

        presetLaunch(
            () -> state.isCampaign() && state.getSector().preset == null,
            () -> state.isCampaign() && state.getSector().preset == SectorPresets.frozenForest
        ),

        presetDifficulty(() -> state.isCampaign()
            && state.getSector().preset == null
            && state.getSector().threat >= 0.5f
            && !SectorPresets.tarFields.sector.isCaptured(), //appear only when the player hasn't progressed much in the game yet
            () -> state.isCampaign() && state.getSector().preset != null
        ),

        coreIncinerate(
            () -> state.isCampaign() && state.rules.defaultTeam.core() != null && state.rules.defaultTeam.core().items.get(Items.copper) >= state.rules.defaultTeam.core().storageCapacity - 10,
            () -> false
        )
        ;

        @Nullable
        String text;
        int visibility = visibleAll;
        Hint[] dependencies = {};
        boolean finished, cached;
        Boolp complete, shown = () -> true;

        DefaultHint(Boolp complete){
            this.complete = complete;
        }

        DefaultHint(int visiblity, Boolp complete){
            this(complete);
            this.visibility = visiblity;
        }

        DefaultHint(Boolp shown, Boolp complete){
            this(complete);
            this.shown = shown;
        }

        DefaultHint(int visiblity, Boolp shown, Boolp complete){
            this(complete);
            this.shown = shown;
            this.visibility = visiblity;
        }

        @Override
        public boolean finished(){
            if(!cached){
                cached = true;
                finished = Core.settings.getBool(name() + "-hint-done", false);
            }
            return finished;
        }

        @Override
        public void finish(){
            Core.settings.put(name() + "-hint-done", finished = true);
        }

        @Override
        public String text(){
            if(text == null){
                text = Vars.mobile && Core.bundle.has("hint." + name() + ".mobile") ? Core.bundle.get("hint." + name() + ".mobile") : Core.bundle.get("hint." + name());
                if(!Vars.mobile) text = text.replace("tap", "click").replace("Tap", "Click");
            }
            return UI.formatIcons(text);
        }

        @Override
        public boolean complete(){
            return complete.get();
        }

        @Override
        public boolean show(){
            return shown.get() && (dependencies.length == 0 || !Structs.contains(dependencies, d -> !d.finished()));
        }

        @Override
        public int order(){
            return ordinal();
        }

        @Override
        public boolean valid(){
            //the desktop-only hints teach keys and the mouse wheel (WASD, scroll, Space, Shift); a
            //touchscreen running the desktop layout (x86 Android) may have none of them
            if(!Vars.mobile && visibility == visibleDesktop && Core.app.isMobile()) return false;
            return (Vars.mobile && (visibility & visibleMobile) != 0) || (!Vars.mobile && (visibility & visibleDesktop) != 0);
        }
    }

    /**
     * The part-test mode's own tutorial: one short, plain-language hint at the moment it is
     * useful. Unlike the generic hints, these are session-scoped - a fresh round from the menu
     * shows them again, because the mode exists precisely for trying things out. The hints are
     * never persisted, never shown outside the mode, and wait until no dialog covers the screen.
     */
    public enum ModuleHint implements Hint{
        //names must match the shipped bundle keys: text() looks up "hint." + name()
        moduleParts(
            () -> active() && !wavesStarted() && !dialogOpen() && chosenShip() && mountedCount() == 0,
            () -> mountedCount() > 0
        ),
        moduleSupplies(
            () -> active() && !wavesStarted() && !dialogOpen() && mountedCount() > 0,
            () -> wavesStarted()
        ),
        moduleControls(
            () -> active() && wavesStarted() && !dialogOpen() && wave() < 2,
            () -> wave() >= 2
        ),
        moduleWaves(
            () -> active() && wavesStarted() && !dialogOpen() && wave() >= 2 && wave() < 4,
            () -> wave() >= 4
        );

        private static final boolean[] done = new boolean[values().length];

        static void reset(){
            for(int i = 0; i < done.length; i++) done[i] = false;
        }

        private static boolean active(){ return TestNewFeaturesMode.active(); }
        private static boolean wavesStarted(){ return WaveSetup.wavesStarted; }
        private static boolean dialogOpen(){ return Core.scene != null && Core.scene.hasDialog(); }
        private static int mountedCount(){ return TestNewFeaturesMode.mountedCount(); }
        private static int wave(){ return state == null ? 0 : state.wave; }
        private static boolean chosenShip(){
            Unit unit = TestNewFeaturesMode.playerUnit();
            return unit != null && unit.type.flying;
        }

        private final Boolp shown, complete;
        private @Nullable String text;

        ModuleHint(Boolp shown, Boolp complete){
            this.shown = shown;
            this.complete = complete;
        }

        /** hints stay in the pool across rounds; {@link #show()} hides them once finished */
        @Override public boolean finished(){ return false; }
        @Override public void finish(){ done[ordinal()] = true; }
        @Override public boolean complete(){ return complete.get(); }
        @Override public boolean show(){ return !done[ordinal()] && shown.get(); }
        /** runs before the generic hints while the part-test mode is active */
        @Override public int order(){ return -1000 + ordinal(); }
        @Override public boolean valid(){ return true; }
        @Override public boolean immediate(){ return true; }

        @Override public String text(){
            if(text == null){
                text = Vars.mobile && Core.bundle.has("hint." + name() + ".mobile")
                    ? Core.bundle.get("hint." + name() + ".mobile")
                    : Core.bundle.get("hint." + name());
            }
            return UI.formatIcons(text);
        }
    }

    /**
     * Campaign tutorial for Quatia's first sector: a short sequence where each hint completes on
     * the real action it teaches (carry ore, place a drill, mount a weapon...), shown once to new
     * players. The red assault group appears right after the weapon step; the defend hint teaches
     * the DEFENDER button while that fight is actually happening.
     */
    public enum CampaignHint implements Hint{
        campaignMove(
            () -> active() && !dialogOpen(),
            () -> {
                Unit unit = player.unit();
                if(unit == null || player.dead()) return false;
                if(campaignStartPos == null) campaignStartPos = new Vec2(unit.x, unit.y);
                return QuatiaMilestones.extracted() || !unit.within(campaignStartPos, 64f);
            }
        ),
        campaignMine(
            () -> active() && !dialogOpen(),
            QuatiaMilestones::extracted
        ),
        campaignDeposit(
            () -> active(),
            () -> QuatiaMilestones.delivered() || (!player.dead() && player.unit() != null && !player.unit().hasItem())
        ),
        campaignBuild(
            () -> active() && !dialogOpen(),
            QuatiaMilestones::delivered
        ),
        campaignNext(
            () -> active() && !dialogOpen(),
            () -> false
        ),
        campaignWeapon(
            () -> active() && !dialogOpen(),
            () -> player.unit() != null && !player.dead() && player.unit().mountedTurrets() > 0
        ),
        campaignDefend(
            () -> active() && hasHostileUnits(),
            () -> !hasHostileUnits()
        ),
        campaignMap(
            () -> active(),
            () -> ui.planet.isShown()
        );

        private static boolean active(){
            //eligibility is flag-based, not playtime-based: the Quatia reset migration clears the
            //flags for existing saves, and a playtime gate would expire seconds into the session
            return inFirstQuatiaSector() && !TestNewFeaturesMode.active()
                && !Core.settings.getBool(campaignDoneKey, false);
        }

        private static boolean dialogOpen(){
            return Core.scene != null && Core.scene.hasDialog();
        }

        private final Boolp shown, complete;
        private @Nullable String text;
        private boolean finished, cached;

        CampaignHint(Boolp shown, Boolp complete){
            this.shown = shown;
            this.complete = complete;
        }

        @Override public boolean finished(){
            if(this == campaignNext && (campaignWeapon.finished() || (campaignBuild.finished() && !QuatiaMilestones.delivered()))) return true;
            if(!cached){
                cached = true;
                finished = Core.settings.getBool(name() + "-hint-done", false);
            }
            return finished;
        }

        @Override public void finish(){
            Core.settings.put(name() + "-hint-done", finished = true);
        }

        @Override public boolean complete(){
            return complete.get();
        }

        @Override public boolean show(){
            //sequential here, not in the constructor lambdas: enum constants cannot call
            //instance methods while they are being built
            return !finished() && shown.get() && (ordinal() == 0 || values()[ordinal() - 1].finished());
        }

        /** runs before the generic hints, like the part-test tutorial */
        @Override public int order(){
            return -1000 + ordinal();
        }

        @Override public boolean valid(){
            return true;
        }

        @Override public boolean immediate(){
            return true;
        }

        @Override public String text(){
            if(this == campaignNext) return Core.bundle.get("hint.campaignNext") + "\n" + QuatiaMilestones.nextGoal();
            if(text == null){
                text = Vars.mobile && Core.bundle.has("hint." + name() + ".mobile")
                    ? Core.bundle.get("hint." + name() + ".mobile")
                    : Core.bundle.get("hint." + name());
            }
            return UI.formatIcons(text);
        }
    }

    /** Hint interface for defining any sort of message appearing at the left. */
    public interface Hint{
        int visibleDesktop = 1, visibleMobile = 2, visibleAll = visibleDesktop | visibleMobile;

        /** Hint name for preference storage. */
        String name();
        /** Displayed text. */
        String text();
        /** @return true if hint objective is complete */
        boolean complete();
        /** @return whether the hint is ready to be shown */
        boolean show();
        /** @return order integer, determines priority */
        int order();
        /** @return whether this hint should be processed, used for platform splits */
        boolean valid();

        /**
         * @return whether this hint may appear before the normal playtime threshold. Generic
         * hints wait until the player has some hours of play; a tutorial for a practice mode
         * must be there from the very first visit.
         */
        default boolean immediate(){
            return false;
        }

        /** finishes the hint - it should not be shown again */
        default void finish(){
            Core.settings.put(name() + "-hint-done", true);
        }

        /** @return whether the hint is finished - if true, it should not be shown again */
        default boolean finished(){
            return Core.settings.getBool(name() + "-hint-done", false);
        }
    }
}

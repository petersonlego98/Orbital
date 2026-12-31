package orbital.game;

import arc.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.Blocks;
import orbital.content.Items;
import orbital.content.Planets;
import orbital.content.WeaponModules;
import orbital.type.*;
import orbital.ui.dialogs.ExpeditionUnitsDialog;
import orbital.ui.dialogs.VoyageFilm;
import orbital.world.Block;
import orbital.world.blocks.defense.turrets.Turret;

import static orbital.Vars.*;

/**
 * Real-time clock for the asteroid expedition on Gier.
 * The deadline is stored in the global settings, so it keeps counting while the game is closed.
 * When it expires during a run, the player is forced back to the planet map.
 */
public final class ExpeditionClock{
    /** Expedition length: 10 minutes, shared by the clock, HUD and expiry trigger. */
    public static final int defaultDurationMinutes = 10;
    public static final long defaultDurationMillis = defaultDurationMinutes * 60_000L;
    /** Real time the player sees the expiry warning before being withdrawn. */
    public static final long withdrawDelayMillis = 2_500L;

    /** Remaining time (in milliseconds) thresholds at which the player is warned. */
    private static final long[] warnThresholds = {10L * 60_000L, 5L * 60_000L, 60_000L};
    private static final long warnColorMillis = 5L * 60_000L;

    private static final String startedAtKey = "expedition-started-at";
    private static final String padFreeKey = "expedition-pad-free-used";
    private static final String artifactsKey = "expedition-artifacts";
    private static final String artifactQueueKey = "expedition-artifact-queue";
    private static final String artifactFinishKey = "expedition-artifact-finish";

    /**
     * Ore units equivalent to one artifact per level, indexed by level - 1: a T1 artifact costs
     * 15 units, a T6 costs 160. Packaging spends a collected stack down from the highest level.
     */
    public static final int[] artifactCosts = {15, 25, 40, 65, 100, 160};
    /** Real time one queued artifact takes to research. */
    public static final long artifactResearchMillis = 60_000L;
    /** Artifact types, in display order: logistics, mining, combat, weapon, shield. */
    public static final String[] artifactTypes = {"cargueiro", "mineracao", "combate", "arma", "escudo"};

    private static @Nullable ObjectIntMap<String> artifactCounts;
    private static @Nullable Seq<String> artifactQueueData;

    /** True if the last expedition ended because its deadline expired. */
    public static boolean lastWithdrawn;
    /** Wall-clock time at which the current withdrawal started, or 0 if no withdrawal is in progress. */
    private static long withdrawStartedAt;
    /** Last warning threshold already shown in this run. */
    private static long lastWarning = Long.MAX_VALUE;
    /** Whether the clock is being observed inside the expedition sector. */
    private static boolean tracked;
    /** Whether the withdrawal is already scheduled; prevents posting the leave sequence twice. */
    private static boolean leaving;
    /** Whether the current run was entered via expedition mode (and not normally from the star map). */
    private static boolean expeditionSession;
    /** Sector whose Expedition pad launched the current run; the withdrawal returns there. */
    private static @Nullable Sector origin;
    /** Camera scale from before Gier's zoomed-out start, put back when the unit flies home; 0 if none. */
    private static float homeScale;

    private ExpeditionClock(){
    }

    /** @return the expedition sector, or null if content is not loaded yet. */
    public static @Nullable Sector sector(){
        return Planets.gier == null || Planets.gier.sectors.isEmpty() ? null : Planets.gier.sectors.first();
    }

    public static boolean isExpedition(@Nullable Sector sector){
        Sector expedition = sector();
        return sector != null && expedition != null && sector == expedition;
    }

    /** @return whether the first legacy launch pad was already built for free. */
    public static boolean padFreeUsed(){
        return Core.settings.getBool(padFreeKey, false);
    }

    /**
     * @return whether {@code block} built by {@code team} is the still-free first Expedition pad.
     * Construction takes nothing from the core for it, so a new player without titanium can still
     * build it (it used to be charged in full and refunded only when finished, so it stalled).
     */
    public static boolean freePad(@Nullable Block block, @Nullable Team team){
        return block == Blocks.launchPad && team != null && team == state.rules.defaultTeam && !padFreeUsed();
    }

    /** Marks the free first legacy launch pad as spent. */
    public static void usePadFree(){
        Core.settings.put(padFreeKey, true);
        Core.settings.forceSave();
    }

    /**
     * Launches the expedition from a launch pad: starts the clock when needed and enters Gier
     * from {@code origin}, so the pad sends the player's unit and core to the expedition.
     */
    public static void launchExpedition(@Nullable Sector origin){
        //only a standing Expedition pad calls this, and building one is all Gier needs
        if(state.isCampaign() && !net.client()) Planets.gier.unlock();
        if(!checkAccess()) return;
        Sector gier = sector();
        if(gier == null) return;

        if(isExpedition(state.getSector())){
            ui.showInfo("Você já está na expedição.");
            return;
        }

        if(headless || ui == null || net.client()){
            ExpeditionRoster.prepareEntry(new Seq<>());
            performLaunch(origin);
            return;
        }
        new ExpeditionUnitsDialog(selected -> {
            ExpeditionRoster.prepareEntry(selected);
            performLaunch(origin);
        }).show();
    }

    /** Travels with the player's unit to the chosen sector; the pad ships the chosen cargo there. */
    public static void launchTo(@Nullable Sector origin, Sector destination){
        if(destination == null || destination == origin) return;
        universe.clearLoadoutInfo();
        VoyageFilm.play(origin, destination, () -> control.playSector(origin, destination));
    }

    private static void performLaunch(@Nullable Sector origin){
        Sector gier = sector();
        if(gier == null) return;
        if(!active()) start();
        enterSession();
        ExpeditionClock.origin = origin != null && !isExpedition(origin) ? origin : null;
        //same as the free launch from the map: no loadout or launch resources left over from an
        //earlier sector launch may ride along (they would be collected as cargo for free)
        universe.clearLoadoutInfo();
        if(renderer != null) homeScale = renderer.getScale();
        VoyageFilm.play(origin, gier, () -> control.playSector(origin, gier));
    }

    /** @return the sector the current expedition was launched from by an Expedition pad, if it still has a base. */
    public static @Nullable Sector origin(){
        return origin != null && origin.hasBase() ? origin : null;
    }

    /** Marks the upcoming/current run as an active expedition session. */
    public static void enterSession(){
        expeditionSession = true;
    }

    /** Clears the expedition session flag (e.g. when launching a sector normally from the star map). */
    public static void exitSession(){
        expeditionSession = false;
        origin = null;
        withdrawStartedAt = 0L;
        tracked = false;
        leaving = false;
    }

    /** @return whether the player is currently inside the expedition sector. */
    public static boolean inExpedition(){
        Sector sector = sector();
        return sector != null && state.isGame() && state.getSector() == sector;
    }

    public static boolean active(){
        return remainingMillis() > 0L;
    }

    /** @return expedition length in milliseconds; the settings key exists so the withdrawal can be tested quickly. */
    public static long durationMillis(){
        int minutes = Core.settings.getInt("expedition-duration-minutes", defaultDurationMinutes);
        return Math.max(1, minutes) * 60_000L;
    }

    /** @return remaining time in milliseconds; 0 if no expedition is active. */
    public static long remainingMillis(){
        long startedAt = Core.settings.getLong(startedAtKey, 0L);
        if(startedAt <= 0L) return 0L;
        return Math.max(0L, startedAt + durationMillis() - System.currentTimeMillis());
    }

    /** @return elapsed fraction of the current expedition, in 0..1, for the HUD progress bar. */
    public static float progress(){
        long startedAt = Core.settings.getLong(startedAtKey, 0L);
        long duration = durationMillis();
        if(startedAt <= 0L || duration <= 0L) return 0f;
        return Mathf.clamp(1f - remainingMillis() / (float)duration);
    }

    /** @return whether the remaining time should be displayed as a warning. */
    public static boolean lowTime(){
        return active() && remainingMillis() <= warnColorMillis;
    }

    /** @return the remaining time formatted as MM:SS. */
    public static String formattedRemaining(){
        long remaining = remainingMillis();
        long minutes = remaining / 60_000L;
        long seconds = (remaining % 60_000L) / 1_000L;
        return (minutes < 10L ? "0" : "") + minutes + ":" + (seconds < 10L ? "0" : "") + seconds;
    }

    /** @return whether Gier is open; building the Expedition pad (legacy launch pad) is enough. */
    public static boolean checkAccess(){
        if(Planets.gier.unlocked()) return true;
        //the first Expedition pad finished in an older version (before it opened Gier by itself)
        //already spent the free pad: that pad earned the expedition too
        if(padFreeUsed() && !net.client()){
            Planets.gier.unlock();
            return true;
        }
        if(ui != null) ui.showInfo("@expedition.gier.locked");
        return false;
    }

    /** Starts (or restarts) the expedition clock. */
    public static void start(){
        if(!Planets.gier.unlocked()) return;
        Core.settings.put(startedAtKey, System.currentTimeMillis());
        Events.fire(EventType.FunnelEvent.expedition);
        lastWarning = Long.MAX_VALUE;
        tracked = false;
        lastWithdrawn = false;
        withdrawStartedAt = 0L;
        leaving = false;
    }

    /** Ends the expedition; if the player is inside, the run is closed and they are withdrawn. */
    public static void finish(){
        Core.settings.remove(startedAtKey);
        lastWarning = Long.MAX_VALUE;
        tracked = false;

        if(inExpedition()){
            beginWithdrawal(false);
        }else{
            expeditionSession = false;
            lastWithdrawn = false;
            withdrawStartedAt = 0L;
        }
    }

    /** @return whether the expedition core currently holds items that can be collected. */
    public static boolean hasCargo(){
        if(!inExpedition()) return false;

        var core = state.rules.defaultTeam.core();
        return core != null && core.items.any();
    }

    /**
     * Moves the expedition core contents into the global inventory.
     * The expedition field is never saved: the sector is regenerated on the next entry, so there is
     * no base to keep in sync and no item to duplicate.
     * @return the items that were collected.
     */
    public static ItemSeq collectCargo(){
        if(!inExpedition()) return new ItemSeq();

        var core = state.rules.defaultTeam.core();
        if(core == null) return new ItemSeq();

        ItemSeq collected = new ItemSeq();
        collected.add(core.items);
        if(collected.total <= 0) return collected;
        core.items.clear();

        //petronio variants refine straight into their category's ores; anything else still packages
        ItemSeq refined = refinePetronio(collected);
        ItemSeq others = new ItemSeq();
        collected.each((item, amount) -> {
            if(item != Items.petronioRed && item != Items.petronioGreen && item != Items.petronioYellow) others.add(item, amount);
        });

        ObjectIntMap<String> packaged = new ObjectIntMap<>();
        ItemSeq raw = packageOres(others, packaged);
        raw.add(refined);
        for(String type : artifactTypes){
            for(int level = OreTier.min; level <= OreTier.max; level++){
                int amount = packaged.get(type + ":" + level, 0);
                if(amount > 0) artifactCounts().increment(type + ":" + level, amount);
            }
        }
        if(packaged.size > 0) saveArtifacts();
        GlobalInventory.add(raw);
        Events.fire(EventType.FunnelEvent.cargo);

        return raw;
    }

    /**
     * @return the artifact type an ore packages into, or null when it always stays raw.
     * Ore assignments follow the measured module demand (ModuleOreSurveyTest): silicon is the
     * drill category's top cost, graphite/metaglass feed weapons, and ores no module category
     * consumes (coal, pyratite, blast compound, fissile matter, dormant cyst) stay raw.
     */
    public static @Nullable String artifactTypeOf(Item item){
        if(item == null) return null;
        switch(item.name){
            case "copper": case "lead": case "petronio":
                return "cargueiro";
            case "silicon":
                return "mineracao";
            case "titanium": case "tungsten": case "oxide": case "carbide":
                return "combate";
            case "thorium": case "surge-alloy": case "graphite": case "metaglass":
                return "arma";
            case "beryllium": case "plastanium": case "phase-fabric":
                return "escudo";
            default:
                return null;
        }
    }

    /**
     * Refines collected petronio into the ores its module category consumes, by measured demand:
     * red feeds weapons (copper/silicon/graphite), green supports (silicon/lead/titanium),
     * yellow drills (silicon/tungsten/thorium).
     */
    public static ItemSeq refinePetronio(ItemSeq collected){
        ItemSeq refined = new ItemSeq();
        collected.each((item, amount) -> {
            if(item == Items.petronioRed){
                refined.add(Items.copper, amount * 2);
                refined.add(Items.silicon, amount);
                refined.add(Items.graphite, amount);
            }else if(item == Items.petronioGreen){
                refined.add(Items.silicon, amount);
                refined.add(Items.lead, amount);
                refined.add(Items.titanium, amount);
            }else if(item == Items.petronioYellow){
                refined.add(Items.silicon, amount * 2);
                refined.add(Items.tungsten, amount);
                refined.add(Items.thorium, amount);
            }
        });
        return refined;
    }

    /**
     * Packages collected ore into artifacts. Each artifact level costs its equivalent amount of
     * ore ({@link #artifactCosts}); a stack is spent from the highest level down, so the artifact
     * levels follow the ore's T grades in cost.
     * @param into artifact counts to add to, keyed by "type:level"
     * @return the raw remainder that stays as plain items in the global inventory
     */
    public static ItemSeq packageOres(ItemSeq collected, ObjectIntMap<String> into){
        ItemSeq raw = new ItemSeq();
        collected.each((item, amount) -> {
            String type = artifactTypeOf(item);
            int remaining = amount;
            if(type != null){
                for(int level = OreTier.max; level >= OreTier.min; level--){
                    int cost = artifactCosts[level - 1];
                    int made = remaining / cost;
                    if(made > 0){
                        into.increment(type + ":" + level, made);
                        remaining -= made * cost;
                    }
                }
            }
            if(remaining > 0) raw.add(item, remaining);
        });
        return raw;
    }

    private static ObjectIntMap<String> artifactCounts(){
        if(artifactCounts == null) artifactCounts = Core.settings.getJson(artifactsKey, ObjectIntMap.class, ObjectIntMap::new);
        return artifactCounts;
    }

    private static Seq<String> queueData(){
        if(artifactQueueData == null) artifactQueueData = Core.settings.getJson(artifactQueueKey, Seq.class, Seq::new);
        return artifactQueueData;
    }

    private static void saveArtifacts(){
        Core.settings.putJson(artifactsKey, ObjectIntMap.class, artifactCounts());
        Core.settings.putJson(artifactQueueKey, Seq.class, queueData());
        Core.settings.forceSave();
    }

    /** @return how many unresearched artifacts of {@code type} the player holds, across all levels. */
    public static int artifactCount(String type){
        int total = 0;
        for(int level = OreTier.min; level <= OreTier.max; level++) total += artifactCount(type, level);
        return total;
    }

    /** @return how many unresearched artifacts of {@code type} at {@code level} the player holds. */
    public static int artifactCount(String type, int level){
        return artifactCounts().get(type + ":" + level, 0);
    }

    /** @return the artifacts waiting for research, oldest first. */
    public static Seq<String> artifactQueue(){
        return queueData();
    }

    /** @return milliseconds until the head of the research queue completes, or 0 when idle. */
    public static long artifactRemainingMillis(){
        if(queueData().isEmpty()) return 0L;
        return Math.max(0L, Core.settings.getLong(artifactFinishKey, 0L) - System.currentTimeMillis());
    }

    /** Queues the highest-level held artifact of {@code type} for research (up to four at once, in order). */
    public static boolean enqueueArtifact(String type){
        if(artifactCount(type) <= 0 || queueData().size >= 4) return false;

        int level = OreTier.min;
        for(int candidate = OreTier.max; candidate >= OreTier.min; candidate--){
            if(artifactCount(type, candidate) > 0){ level = candidate; break; }
        }
        artifactCounts().put(type + ":" + level, artifactCount(type, level) - 1);
        boolean wasEmpty = queueData().isEmpty();
        queueData().add(type + ":" + level);
        if(wasEmpty) Core.settings.put(artifactFinishKey, System.currentTimeMillis() + artifactResearchMillis);
        saveArtifacts();
        return true;
    }

    /**
     * Completes due artifact research in queue order, granting each bonus.
     * Used every frame by {@link #update()} and once at launch by {@link OfflineProgression},
     * since the finish timestamps kept counting while the game was closed.
     * @return how many queued artifacts were completed.
     */
    public static int processDueArtifacts(){
        Seq<String> queue = queueData();
        if(queue.isEmpty()) return 0;

        long now = System.currentTimeMillis();
        long finish = Core.settings.getLong(artifactFinishKey, 0L);
        int completed = 0;
        while(!queue.isEmpty() && now >= finish){
            String entry = queue.remove(0);
            String[] parts = entry.split(":");
            String type = parts[0];
            int level = parts.length > 1 ? Integer.parseInt(parts[1]) : OreTier.min;
            completeArtifact(type, level);
            finish += artifactResearchMillis;
            completed++;
            if(ui != null && state.isGame()) ui.showInfoToast("Artefato pesquisado: " + type + " T" + level, 4f);
        }
        if(completed > 0){
            Core.settings.put(artifactFinishKey, finish);
            saveArtifacts();
        }
        return completed;
    }

    /** Grants one researched artifact's bonus, scaled by its level: module levels by category, or trade goods for logistics. */
    private static void completeArtifact(String type, int level){
        if("cargueiro".equals(type)){
            //trade goods, deliberately lossy in copper so packaging never loops for profit
            ItemSeq reward = new ItemSeq();
            reward.add(Items.copper, 12 * level);
            reward.add(Items.titanium, 10 * level);
            GlobalInventory.add(reward);
            return;
        }

        if(grantCategoryModules(type, level) == 0){
            //everything in the category is already maxed out: recycle the artifact into goods
            ItemSeq reward = new ItemSeq();
            switch(type){
                case "arma":
                    reward.add(Items.thorium, 25 * level);
                    break;
                case "escudo":
                    reward.add(Items.beryllium, 25 * level);
                    break;
                case "mineracao":
                    reward.add(Items.coal, 20 * level);
                    break;
                default:
                    reward.add(Items.titanium, 20 * level);
                    break;
            }
            GlobalInventory.add(reward);
        }
    }

    /** Raises every module of the artifact's category by {@code level} levels. @return how many were raised. */
    private static int grantCategoryModules(String type, int level){
        int granted = 0;
        for(Block block : content.blocks()){
            if(block == null || !block.moduleOnly) continue;

            SupportModuleCategory support = SupportModuleCategory.of(block);
            boolean match;
            switch(type){
                case "mineracao":
                    match = support == SupportModuleCategory.mining;
                    break;
                case "escudo":
                    match = support == SupportModuleCategory.armor;
                    break;
                case "arma":
                    match = block instanceof Turret || support == null;
                    break;
                default: //combate covers the remaining support modules
                    match = support != null && support != SupportModuleCategory.mining && support != SupportModuleCategory.armor && !(block instanceof Turret);
                    break;
            }
            if(!match) continue;
            boolean raised = false;
            for(int i = 0; i < level; i++){
                if(ModuleLevels.grantLevel(block.name)) raised = true;
            }
            if(raised) granted++;
        }

        if("arma".equals(type)){
            for(WeaponModules.Group group : WeaponModules.groups()){
                boolean raised = false;
                for(int i = 0; i < level; i++){
                    if(ModuleLevels.grantLevel("weapon-" + group.key)) raised = true;
                }
                if(raised) granted++;
            }
        }
        return granted;
    }

    /** Called every frame by the UI; handles the warnings and the forced withdrawal. */
    public static void update(){
        if(ui == null || headless) return;
        processDueArtifacts();
        //the leave sequence is already queued for the end of this frame
        if(leaving) return;

        if(!state.isGame()){
            if(tracked){
                expeditionSession = false;
                withdrawStartedAt = 0L;
                tracked = false;
            }
            return;
        }

        //uses wall-clock time, so the withdrawal also works while the game is paused or loading
        if(withdrawStartedAt > 0L){
            if(System.currentTimeMillis() - withdrawStartedAt >= withdrawDelayMillis){
                leaveSector();
            }
            return;
        }

        if(!inExpedition() || state.gameOver){
            tracked = false;
            return;
        }

        long remaining = remainingMillis();

        if(remaining <= 0L){
            beginWithdrawal(true);
            return;
        }

        if(!tracked){
            tracked = true;
            lastWarning = remaining;
            //open already zoomed out enough to see the whole field
            if(renderer != null) renderer.setScale(renderer.minScale());
        }

        for(long threshold : warnThresholds){
            if(remaining <= threshold && lastWarning > threshold){
                lastWarning = threshold;
                ui.showInfoToast("Expedição: " + formattedRemaining() + " restantes", 6f);
                break;
            }
        }
    }

    private static void beginWithdrawal(boolean expired){
        if(withdrawStartedAt > 0L) return;

        withdrawStartedAt = System.currentTimeMillis();
        if(expired) lastWithdrawn = true;

        ui.announce(expired ? "Prazo da expedição encerrado.\nRetirada forçada de Gier." : "Expedição encerrada.", 3f);
    }

    private static void leaveSector(){
        if(leaving) return;

        withdrawStartedAt = 0L;
        tracked = false;

        Sector sector = sector();
        if(sector == null || !inExpedition()) return;

        leaving = true;
        Sector home = origin();
        origin = null;

        Core.app.post(() -> {
            ItemSeq collected = new ItemSeq();
            if(inExpedition()){
                //the field is discarded, not saved: drain the core into the global inventory and drop the run
                collected = collectCargo();
            }

            //these dialogs belong to the run that is being closed
            ui.paused.hide();
            ui.restart.hide();

            logic.reset();
            expeditionSession = false;

            //the expedition always returns to Quatia with the existing 3D body-change film
            Sector destination = home != null && home.planet == Planets.qatia && home.hasBase() ? home : quatiaDestination();
            if(destination != null && destination != sector){
                ItemSeq cargo = collected;
                Runnable arrive = () -> {
                    leaving = false;
                    if(renderer != null && homeScale > 0f) renderer.setScale(homeScale);
                    homeScale = 0f;
                    ui.showInfoToast(cargo.total > 0
                        ? "De volta ao setor " + destination.name() + ". Carga recolhida: " + GlobalInventory.format(cargo)
                        : "De volta ao setor " + destination.name() + ".", 6f);
                    control.playSector(sector, destination);
                };
                if(!headless && ui != null){
                    VoyageFilm.play(sector, destination, arrive);
                }else{
                    arrive.run();
                }
                return;
            }

            //fallback: point the planet map at Gier before showing it, so no stale planet is used
            ui.planet.viewPlanet(Planets.gier, false);
            ui.planet.show();
            ui.planet.selectSector(sector);
            ui.expedition.show();

            leaving = false;
        });
    }

    /** @return the Quatia sector the expedition returns to when it was not launched from one. */
    private static @Nullable Sector quatiaDestination(){
        if(Planets.qatia == null) return null;
        Sector last = Planets.qatia.getLastSector();
        if(last != null && last.hasBase()) return last;
        return Planets.qatia.getStartSector();
    }
}

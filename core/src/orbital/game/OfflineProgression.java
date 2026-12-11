package orbital.game;

import arc.*;
import arc.util.Nullable;
import orbital.type.*;

import static orbital.Vars.*;

/**
 * Offline progression: finishes time-based work that expired while the game was closed.
 *
 * <p>Generalizes the wall-clock pattern already used by {@link ExpeditionClock}: work stores a
 * finish timestamp instead of a running timer. On the first UI frame after launch, everything due
 * is completed in queue order (artifact research, module upgrades, production of captured
 * sectors) and a cursor ({@code offline-last-processed-at}) is advanced, so the same absence is
 * never credited twice. Elapsed time beyond the offline cap is lost, which also bounds what a
 * changed device clock can gain. Clock rollback ({@code now < last}) credits nothing.</p>
 *
 * <p>Sector production reuses the {@link Universe} turn formula: a sector's recorded
 * {@code production.mean} (items/second) times the credited seconds, capped by the sector's
 * remaining storage capacity. Attacked sectors stay frozen, exactly as in a live turn.</p>
 *
 * <p>See {@code docs/PROGRESSAO_OFFLINE.md}.</p>
 */
public final class OfflineProgression{
    private static final String lastProcessedKey = "offline-last-processed-at";
    private static final String capLevelKey = "offline-cap-level";

    /** Offline cap in hours, indexed by cap level - 1. */
    public static final int[] capHours = {4, 8, 12, 18, 24, 48};
    /** Highest module level needed to earn each cap level, indexed by cap level - 1. */
    public static final int[] capModuleLevelThresholds = {1, 2, 4, 6, 8, 10};

    private static boolean processed;
    private static @Nullable Report pendingReport;

    private OfflineProgression(){
    }

    /** Work completed by one offline processing pass. */
    public static final class Report{
        /** Real time between the last processing and this launch, or 0 on the first run. */
        public final long absentMillis;
        /** Absent time actually credited, limited by the offline cap. */
        public final long creditedMillis;
        public final int artifactsCompleted;
        public final int moduleUpgradesCompleted;
        /** Items produced by captured sectors while away (already stored in those sectors). */
        public final ItemSeq itemsProduced;

        Report(long absentMillis, long creditedMillis, int artifactsCompleted, int moduleUpgradesCompleted, ItemSeq itemsProduced){
            this.absentMillis = absentMillis;
            this.creditedMillis = creditedMillis;
            this.artifactsCompleted = artifactsCompleted;
            this.moduleUpgradesCompleted = moduleUpgradesCompleted;
            this.itemsProduced = itemsProduced;
        }

        /** @return whether there is anything worth reporting to the player. */
        public boolean shouldShow(){
            return OfflineProgression.shouldShow(creditedMillis, artifactsCompleted, moduleUpgradesCompleted, itemsProduced.total);
        }
    }

    /** Minimum credited absence for a production-only report; completions always show. */
    public static final long minReportMillis = 5 * 60_000L;

    /** @return whether an offline pass with these results is worth a return dialog. */
    public static boolean shouldShow(long creditedMillis, int artifactsCompleted, int moduleUpgradesCompleted, long itemsProducedTotal){
        return artifactsCompleted > 0 || moduleUpgradesCompleted > 0
            || (itemsProducedTotal > 0 && creditedMillis >= minReportMillis);
    }

    /** @return the offline cap level: the settings value (future tech) or the one earned from module levels, whichever is higher. */
    public static int capLevel(){
        int fromSettings = Core.settings.getInt(capLevelKey, 1);
        return Math.max(fromSettings, capLevelForHighestModuleLevel(ModuleLevels.highestLevel()));
    }

    /** @return the offline cap in milliseconds for a cap level (clamped to the table). */
    public static long capMillisForLevel(int level){
        int clamped = Math.max(1, Math.min(capHours.length, level));
        return capHours[clamped - 1] * 3_600_000L;
    }

    /** @return the cap level earned by having reached {@code highestModuleLevel} (clamped to the table). */
    public static int capLevelForHighestModuleLevel(int highestModuleLevel){
        int level = 1;
        for(int i = 0; i < capModuleLevelThresholds.length; i++){
            if(highestModuleLevel >= capModuleLevelThresholds[i]) level = i + 1;
        }
        return level;
    }

    /**
     * @return how much of the absence {@code (last, now]} is credited, limited by {@code capMillis};
     * 0 for a first run ({@code last <= 0}), a backwards clock, or a non-positive cap.
     */
    public static long creditedMillis(long last, long now, long capMillis){
        if(last <= 0L || capMillis <= 0L || now <= last) return 0L;
        return Math.min(now - last, capMillis);
    }

    /** @return the report of the last processing pass, clearing it; null when none is pending. */
    public static @Nullable Report takePendingReport(){
        Report report = pendingReport;
        pendingReport = null;
        return report;
    }

    /** @return credited production stored into captured sectors for {@code creditedMillis} away. */
    public static ItemSeq produceOffline(long creditedMillis){
        ItemSeq produced = new ItemSeq();
        if(creditedMillis <= 0L || content == null) return produced;

        int seconds = (int)(creditedMillis / 1000L);
        for(var planet : content.planets()){
            for(var sector : planet.sectors){
                if(!sector.hasBase() || sector.isBeingPlayed() || sector.isAttacked()) continue;

                long before = produced.total;
                sector.info.production.each((item, stat) -> {
                    if(stat.mean <= 0f) return;
                    int amount = Math.min((int)(stat.mean * seconds), sector.info.storageCapacity - sector.info.items.get(item));
                    if(amount > 0){
                        sector.info.items.add(item, amount);
                        produced.add(item, amount);
                    }
                });
                sector.info.minutesCaptured += seconds / 60f;
                if(produced.total > before) sector.saveInfo();
            }
        }
        return produced;
    }

    /**
     * Processes elapsed offline time once per launch. Called from the first UI frame, when content
     * is loaded; advancing the cursor happens only after the due work has been granted and saved,
     * so an interrupted pass simply re-runs next launch.
     */
    public static Report processOnce(){
        if(processed || Core.settings == null) return new Report(0L, 0L, 0, 0, new ItemSeq());
        processed = true;

        long now = System.currentTimeMillis();
        long last = Core.settings.getLong(lastProcessedKey, 0L);
        if(last <= 0L){
            //first run (or pre-feature save): start the cursor now, no retroactive credit
            Core.settings.put(lastProcessedKey, now);
            Core.settings.forceSave();
            return new Report(0L, 0L, 0, 0, new ItemSeq());
        }

        long credited = creditedMillis(last, now, capMillisForLevel(capLevel()));
        int artifacts = ExpeditionClock.processDueArtifacts();
        int modules = ModuleLevels.processDueUpgrades();
        ItemSeq produced = produceOffline(credited);

        Core.settings.put(lastProcessedKey, now);
        Core.settings.forceSave();

        Report report = new Report(Math.max(0L, now - last), credited, artifacts, modules, produced);
        if(report.shouldShow()) pendingReport = report;
        return report;
    }
}

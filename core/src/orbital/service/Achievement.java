package orbital.service;

import arc.util.*;

import static orbital.Vars.*;

public enum Achievement{
    kill1kEnemies(SStat.unitsDestroyed, 1000),
    kill100kEnemies(SStat.unitsDestroyed, 100_000),
    launch100kItems(SStat.itemsLaunched, 100_000),

    produce5kMin(SStat.maxProduction, 5000),
    produce50kMin(SStat.maxProduction, 50_000),
    win10Attack(SStat.attacksWon, 10),
    win10PvP(SStat.pvpsWon, 10),
    /** First win in a real online match. */
    winOnline(SStat.onlineWins, 1),
    defeatAttack5Waves,
    launch30Times(SStat.timesLaunched, 30),
    captureBackground,
    survive100Waves(SStat.maxWavesSurvived, 100),
    researchAll,
    shockWetEnemy,
    killEnemyPhaseWall,
    researchRouter,
    place10kBlocks(SStat.blocksBuilt, 10_000),
    destroy1kBlocks(SStat.blocksDestroyed, 1000),
    overheatReactor(SStat.reactorsOverheated, 1),
    make10maps(SStat.mapsMade, 10),
    downloadMapWorkshop,
    publishMap(SStat.mapsPublished, 1),
    defeatBoss(SStat.bossesDefeated, 1),
    captureAllSectors,
    control10Sectors(SStat.sectorsControlled, 10),
    drop10kitems,
    powerupImpactReactor,
    obtainThorium,
    obtainTitanium,
    suicideBomb,
    buildGroundFactory,
    issueAttackCommand,
    active100Units(SStat.maxUnitActive, 100),
    build1000Units(SStat.unitsBuilt, 1000),
    buildAllUnits(SStat.unitTypesBuilt, 50),
    buildT5,
    pickupT5,
    active10Polys,
    dieExclusion,
    drown,
    fillCoreAllCampaign,
    hostServer10(SStat.maxPlayersServer, 10),
    buildMeltdownSpectre, //technically inaccurate
    launchItemPad,
    chainRouters,
    circleConveyor,
    becomeRouter,
    survive10WavesNoBlocks,
    captureNoBlocksBroken,
    useFlameAmmo,
    coolTurret,
    enablePixelation,
    openWiki,
    allTransportOneMap,
    buildOverdriveProjector,
    buildMendProjector,
    buildWexWater,

    have10mItems(SStat.totalCampaignItems, 10_000_000),
    killEclipseDuo,
    killMassDriver,

    completeErekir,
    completeSerpulo,

    launchCoreSchematic,
    nucleusGroundZero,

    neoplasmWater,
    blastFrozenUnit,

    allBlocksSerpulo,
    allBlocksErekir,

    breakForceProjector,
    researchLogic,

    negative10kPower,
    positive100kPower,
    store1milPower,

    blastGenerator,
    neoplasiaExplosion,

    installMod,
    routerLanguage,
    joinCommunityServer,
    openConsole,

    controlTurret,
    dropUnitsCoreZone,
    destroyScatterFlare,
    boostUnit,
    boostBuildingFloor,

    hoverUnitLiquid,

    break100Boulders(SStat.bouldersDeconstructed, 100),
    break10000Boulders(SStat.bouldersDeconstructed, 10_000),

    shockwaveTowerUse,

    useAnimdustryEmoji,

    //one per atlas world: first sector explored (see ExpeditionAtlas levels 1-100)
    exploreAtlas1,
    exploreAtlas2,
    exploreAtlas3,
    exploreAtlas4,
    exploreAtlas5,
    exploreAtlas6,
    exploreAtlas7,
    exploreAtlas8,
    exploreAtlas9,
    exploreAtlas10,
    exploreAtlas11,
    exploreAtlas12,
    exploreAtlas13,
    exploreAtlas14,
    exploreAtlas15,
    exploreAtlas16,
    exploreAtlas17,
    exploreAtlas18,
    exploreAtlas19,
    exploreAtlas20,
    exploreAtlas21,
    exploreAtlas22,
    exploreAtlas23,
    exploreAtlas24,
    exploreAtlas25,
    exploreAtlas26,
    exploreAtlas27,
    exploreAtlas28,
    exploreAtlas29,
    exploreAtlas30,
    exploreAtlas31,
    exploreAtlas32,
    exploreAtlas33,
    exploreAtlas34,
    exploreAtlas35,
    exploreAtlas36,
    exploreAtlas37,
    exploreAtlas38,
    exploreAtlas39,
    exploreAtlas40,
    exploreAtlas41,
    exploreAtlas42,
    exploreAtlas43,
    exploreAtlas44,
    exploreAtlas45,
    exploreAtlas46,
    exploreAtlas47,
    exploreAtlas48,
    exploreAtlas49,
    exploreAtlas50,
    exploreAtlas51,
    exploreAtlas52,
    exploreAtlas53,
    exploreAtlas54,
    exploreAtlas55,
    exploreAtlas56,
    exploreAtlas57,
    exploreAtlas58,
    exploreAtlas59,
    exploreAtlas60,
    exploreAtlas61,
    exploreAtlas62,
    exploreAtlas63,
    exploreAtlas64,
    exploreAtlas65,
    exploreAtlas66,
    exploreAtlas67,
    exploreAtlas68,
    exploreAtlas69,
    exploreAtlas70,
    exploreAtlas71,
    exploreAtlas72,
    exploreAtlas73,
    exploreAtlas74,
    exploreAtlas75,
    exploreAtlas76,
    exploreAtlas77,
    exploreAtlas78,
    exploreAtlas79,
    exploreAtlas80,
    exploreAtlas81,
    exploreAtlas82,
    exploreAtlas83,
    exploreAtlas84,
    exploreAtlas85,
    exploreAtlas86,
    exploreAtlas87,
    exploreAtlas88,
    exploreAtlas89,
    exploreAtlas90,
    exploreAtlas91,
    exploreAtlas92,
    exploreAtlas93,
    exploreAtlas94,
    exploreAtlas95,
    exploreAtlas96,
    exploreAtlas97,
    exploreAtlas98,
    exploreAtlas99,
    exploreAtlas100,

    ;

    private final SStat stat;
    private final int statGoal;
    private boolean completed = false;

    public static final Achievement[] all = values();

    /** @return the first-sector achievement of an atlas world level (1-100), or null outside it. */
    public static Achievement forAtlasLevel(int level){
        return level >= 1 && level <= 100 ? values()[exploreAtlas1.ordinal() + level - 1] : null;
    }

    /** Creates an achievement that is triggered when this stat reaches a number.*/
    Achievement(SStat stat, int goal){
        this.stat = stat;
        this.statGoal = goal;
    }

    Achievement(){
        this(null, 0);
    }

    public void complete(){
        if(!isAchieved()){
            //can't complete achievements with the dev console shown.
            if(ui != null && ui.consolefrag != null && ui.consolefrag.shown() && !OS.username.equals("anuke") && this != openConsole) return;

            service.completeAchievement(name());
            service.storeStats();
        }
    }

    public void uncomplete(){
        if(isAchieved()){
            service.clearAchievement(name());
            completed = false;
        }
    }

    public void checkCompletion(){
        if(!isAchieved() && stat != null && stat.get() >= statGoal){
            complete();
        }
    }

    public boolean isAchieved(){
        if(completed){
            return true;
        }
        return (completed = service.isAchieved(name()));
    }
}

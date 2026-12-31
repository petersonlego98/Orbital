package orbital.service;

import static orbital.Vars.*;

public enum SStat{
    unitsDestroyed,
    attacksWon,
    pvpsWon,
    /** Wins in real online matches (PvP or 8-human Battle Royale), not local showcase games. */
    onlineWins,
    /** Enemy units the player destroyed in Battle Royale matches; shown on its Play Games ranking. */
    battleRoyaleUnitsDestroyed,
    timesLaunched,
    blocksDestroyed,
    itemsLaunched,
    reactorsOverheated,
    maxUnitActive,
    unitTypesBuilt,
    unitsBuilt,
    bossesDefeated,
    maxPlayersServer,
    mapsMade,
    mapsPublished,
    maxWavesSurvived,
    blocksBuilt,
    maxProduction,
    sectorsControlled,
    bouldersDeconstructed,
    totalCampaignItems,
    ;

    public int get(){
        return service.getStat(name(), 0);
    }

    public void max(int amount){
        if(amount > get()){
            set(amount);
        }
    }

    public void set(int amount){
        service.setStat(name(), amount);
        service.storeStats();

        for(Achievement a : Achievement.all){
            a.checkCompletion();
        }
    }

    public void add(int amount){
        set(get() + amount);
    }

    public void add(){
        add(1);
    }
}

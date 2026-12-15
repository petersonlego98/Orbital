package orbital.game;

import orbital.content.*;
import orbital.gen.Building;
import orbital.type.Planet;
import orbital.world.meta.BlockFlag;

import static orbital.Vars.*;

/** Planet discoveries persist separately from the platform that earned them. */
public final class LaunchPadProgression{
    private LaunchPadProgression(){}

    public static boolean visible(Planet planet){
        if(planet == Planets.gier || planet == Planets.gargantua) return planet.unlocked();
        return Planets.krios == null || planet.solarSystem != Planets.krios || Planets.krios0.unlocked();
    }

    public static void completed(Building pad){
        if(pad == null || pad.block != Blocks.advancedLaunchPad || !state.isCampaign() ||
            state.isEditor() || net.client() || pad.team != state.rules.defaultTeam) return;

        Planets.krios0.unlock();
        if(pad.level >= 2) Planets.gier.unlock();
        if(pad.level >= 3) Planets.gargantua.unlock();
    }

    /** Older saves can already contain evolved platforms. Never use a pending evolution target. */
    public static void onSectorLoad(){
        if(Planets.krios0.unlocked() && Planets.gier.unlocked() && Planets.gargantua.unlocked()) return;
        for(Building build : indexer.getFlagged(state.rules.defaultTeam, BlockFlag.launchPad)){
            completed(build);
        }
    }
}

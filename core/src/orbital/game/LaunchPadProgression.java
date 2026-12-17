package orbital.game;

import orbital.content.*;
import orbital.gen.Building;
import orbital.type.Planet;
import orbital.world.meta.BlockFlag;

import static orbital.Vars.*;

/**
 * Planet discoveries persist separately from the platform that earned them.
 * Any finished Expedition pad (the legacy launch pad, or the advanced one, which shares the name)
 * opens Gier by itself; the advanced launch pad keeps its own progression for the other worlds:
 * Krios when built, Lumen at level 2, Gargantua at level 3 and the atlas through level 100.
 */
public final class LaunchPadProgression{
    private LaunchPadProgression(){}

    public static boolean visible(Planet planet){
        if(planet instanceof ExpeditionWorld) return planet.unlocked();
        if(planet == Planets.lumen && planet != null) return planet.unlocked();
        if(planet == Planets.gier || planet == Planets.gargantua) return planet.unlocked();
        return Planets.krios == null || planet.solarSystem != Planets.krios || Planets.krios0.unlocked();
    }

    public static void completed(Building pad){
        if(pad == null || (pad.block != Blocks.advancedLaunchPad && pad.block != Blocks.launchPad) || !state.isCampaign() ||
            state.isEditor() || net.client() || pad.team != state.rules.defaultTeam) return;

        //building an Expedition pad is all the expedition needs (both pads carry that name)
        Planets.gier.unlock();
        if(pad.block == Blocks.launchPad) return;

        Planets.krios0.unlock();
        if(pad.level >= 2) Planets.lumen.unlock();
        if(pad.level >= 3) Planets.gargantua.unlock();
        for(int level = 4; level <= Math.min(100, pad.level); level++){
            Planet destination = ExpeditionAtlas.at(level);
            if(!destination.unlocked()) destination.unlock();
        }
    }

    /** Older saves can already contain evolved platforms. Never use a pending evolution target. */
    public static void onSectorLoad(){
        for(Building build : indexer.getFlagged(state.rules.defaultTeam, BlockFlag.launchPad)){
            completed(build);
        }
    }
}

package orbital.game;

import orbital.gen.Building;
import orbital.type.Item;
import orbital.world.Block;

import static orbital.Vars.*;

/** Star Map construction access. Only the host records permanent unlocks. */
public final class CampaignConstruction{
    private CampaignConstruction(){}

    public static boolean listed(Block block){
        if(block == null || !block.isVisible()) return false;
        if(TestNewFeaturesMode.active()) return TestNewFeaturesMode.blockAvailable(block);
        return block.placeablePlayer && block.environmentBuildable() && block.supportsEnv(state.rules.env)
            && (!state.isCampaign() || !block.isBanned());
    }

    public static boolean locked(Block block){
        return state.isCampaign() && !TestNewFeaturesMode.active() && !block.unlockedNowHost();
    }

    public static boolean selectable(Block block){
        return listed(block) && !locked(block);
    }

    public static int available(Item item){
        Building core = player.core();
        return (core == null ? 0 : core.items.get(item)) + GlobalInventory.available(item, player.team());
    }

    public static void refresh(){
        if(!state.isCampaign() || net.client() || state.isEditor() || TestNewFeaturesMode.active()) return;
        Team team = state.rules.defaultTeam;
        Building core = team.core();
        if(core == null) return;
        //Unlock events can traverse content again, so keep this iteration independent.
        var blocks = content.blocks();
        for(int i = 0; i < blocks.size; i++){
            Block block = blocks.get(i);
            if(block.unlockedNowHost() || !listed(block)) continue;
            if(GlobalInventory.canPay(core.items, block.requirements, state.rules.buildCostMultiplier, team)){
                block.unlock();
            }
        }
    }
}

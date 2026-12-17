package orbital.game;

import orbital.gen.Building;
import orbital.type.Item;
import orbital.type.UnitType;
import orbital.world.Block;
import orbital.world.blocks.units.UnitFactory;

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
        refreshUnits(team, core);
    }

    /**
     * Units follow the same rule as blocks: there is no tech tree left to research them in, so a
     * standing factory opens its basic hulls at once, and the stronger ones when its level reaches
     * their tier and the core can pay for them.
     */
    private static void refreshUnits(Team team, Building core){
        for(Block block : content.blocks()){
            if(!(block instanceof UnitFactory factory)) continue;
            var builds = team.data().buildingTypes.get(block);
            if(builds == null || builds.isEmpty()) continue;
            int level = 1;
            for(Building build : builds){
                if(build instanceof UnitFactory.UnitFactoryBuild made) level = Math.max(level, made.effectiveLevel());
            }
            for(var plan : factory.plans){
                if(plan.unit.unlockedHost() || plan.unit.isBanned() || plan.unit.tier > level) continue;
                if(basic(factory, plan.unit) || GlobalInventory.canPay(core.items, plan.requirements, state.rules.unitCost(team), team)){
                    plan.unit.unlock();
                }
            }
        }
    }

    /** @return whether the unit starts one of the factory's lines, so any standing factory can make it. */
    private static boolean basic(UnitFactory factory, UnitType unit){
        if(factory.evolutionChains.isEmpty()) return unit.tier <= 1;
        return factory.evolutionChains.contains(chain -> chain[0] == unit);
    }
}

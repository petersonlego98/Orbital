package orbital.game;

import arc.struct.Seq;
import orbital.gen.Building;
import orbital.type.ItemStack;
import static orbital.Vars.*;

/** A quote covers only the idle copies at the group's lowest eligible level. */
public final class EvolutionBatch{
    public final int from, target, count;
    public final float seconds;
    public final ItemStack[] cost;
    public final boolean overflow;
    private final BuildingGroup group;
    private final Seq<Building> members = new Seq<>();

    public static int next(int level){
        if(level < 5) return 5;
        if(level < 10) return 10;
        if(level < 25) return 25;
        if(level < 50) return 50;
        if(level < 75) return 75;
        return BuildingLevels.maxLevel;
    }

    public EvolutionBatch(BuildingGroup group){
        this.group = group;
        group.refresh();
        from = group.targetLevel;
        target = next(from);
        for(Building b : group.buildings){
            if(BuildingLevels.isComplete(b) && !b.evolving && b.level == from) members.add(b);
        }
        count = members.size;
        cost = BuildingLevels.upgradeCost(group.block, from + 1);
        for(ItemStack stack : cost) stack.amount = 0;
        float duration = 0;
        boolean tooLarge = false;
        for(int level = from + 1; level <= target && from > 0; level++){
            duration += BuildingLevels.evolutionDuration(level);
            ItemStack[] step = BuildingLevels.upgradeCost(group.block, level);
            for(int i = 0; i < step.length; i++){
                long sum = cost[i].amount + (long)step[i].amount;
                if(sum > Integer.MAX_VALUE || step[i].amount < 0) tooLarge = true;
                cost[i].amount = (int)Math.min(Integer.MAX_VALUE, sum);
            }
        }
        seconds = duration;
        overflow = tooLarge;
    }

    public boolean affordable(){
        Building core = group.team().core();
        return count > 0 && !overflow && core != null && core.items.has(cost);
    }

    public boolean start(){
        if(net.active() || !affordable()) return false;
        EvolutionBatch current = new EvolutionBatch(group);
        if(current.from != from || current.count != count || !current.affordable() || current.cost.length != cost.length) return false;
        for(Building b : members){
            if(!BuildingLevels.isComplete(b) || b.team != group.team() || b.block != group.block || b.evolving || b.level != from) return false;
        }
        for(int i = 0; i < cost.length; i++){
            if(cost[i].item != current.cost[i].item || cost[i].amount != current.cost[i].amount) return false;
        }
        Building core = group.team().core();
        for(ItemStack stack : cost) core.items.remove(stack.item, stack.amount);
        for(Building b : members){
            b.startEvolution(from + 1, BuildingLevels.evolutionDuration(from + 1) * 60f);
            b.evolveUntil = target;
        }
        group.refresh();
        return true;
    }
}

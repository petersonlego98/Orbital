package orbital.game;

import arc.struct.*;
import arc.util.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.units.UnitFactory.UnitFactoryBuild;

/**
 * Every placed building of one block type owned by a team, evolved together from the
 * construction evolution menu.
 *
 * <p>Mixed levels converge: the group's evolution raises only the idle buildings at the lowest
 * level still below the maximum, so repeated evolutions bring every copy to the same level.
 * Buildings that are already evolving are left out without blocking the others. The whole group
 * is paid at once: the total cost is checked first, charged once, then every timer starts.</p>
 */
public final class BuildingGroup{
    public final Block block;
    /** Members, pruned by {@link #refresh()} when they are destroyed or change team. */
    public final Seq<Building> buildings = new Seq<>(false, 8, Building.class);
    private final Team team;

    public Team team(){
        return team;
    }

    /** Lowest and highest level among all members. */
    public int lowestLevel, highestLevel;
    /** Members with an evolution timer still running. */
    public int evolvingCount;
    /** Level the next group evolution starts from; 0 when every member is at (or heading to) the maximum. */
    public int targetLevel;
    /** Idle members at {@link #targetLevel}: the ones the next evolution raises; 0 while they are all still evolving. */
    public int targetCount;
    /** One evolving member, used for the shared progress bar (members start together). */
    public @Nullable Building evolvingSample;

    public BuildingGroup(Block block, Team team){
        this.block = block;
        this.team = team;
    }

    /** @return one group per block type the team owns, in content order, with fresh stats. */
    public static Seq<BuildingGroup> collect(Team team){
        Seq<BuildingGroup> out = new Seq<>();
        if(team == null) return out;
        IntMap<BuildingGroup> byBlock = new IntMap<>();
        for(Building build : Groups.build){
            if(build == null || build.block == null || build.team != team || !BuildingLevels.isComplete(build)) continue;
            BuildingGroup group = byBlock.get(build.block.id);
            if(group == null){
                group = new BuildingGroup(build.block, team);
                byBlock.put(build.block.id, group);
                out.add(group);
            }
            group.buildings.add(build);
        }
        out.sort(Structs.comparingInt(g -> g.block.id));
        for(BuildingGroup group : out) group.refresh();
        return out;
    }

    /** @return the team's group for {@code block}, or null when the team has none. */
    public static @Nullable BuildingGroup of(Block block, Team team){
        BuildingGroup group = new BuildingGroup(block, team);
        for(Building build : Groups.build){
            if(build != null && build.block == block && build.team == team && BuildingLevels.isComplete(build)) group.buildings.add(build);
        }
        group.refresh();
        return group.buildings.isEmpty() ? null : group;
    }

    /**
     * Drops destroyed or captured members and recomputes the stats. Costs O(members), so callers
     * may run it on a timer even for hundreds of conveyors.
     * @return whether a member was removed.
     */
    public boolean refresh(){
        int before = buildings.size;
        buildings.removeAll(b -> !BuildingLevels.isComplete(b) || b.team != team || b.block != block);

        lowestLevel = BuildingLevels.maxLevel;
        highestLevel = 1;
        evolvingCount = 0;
        targetLevel = 0;
        targetCount = 0;
        evolvingSample = null;
        for(Building build : buildings){
            int level = build.level;
            lowestLevel = Math.min(lowestLevel, level);
            highestLevel = Math.max(highestLevel, level);
            //an evolving copy counts at the level it is heading to: the idle copies at the lowest
            //level evolve, and copies above it wait, so the group converges instead of spreading
            int effective = build.evolving ? build.evolveTarget : level;
            if(build.evolving){
                evolvingCount++;
                if(evolvingSample == null) evolvingSample = build;
            }
            if(effective < BuildingLevels.maxLevel && (targetLevel == 0 || effective < targetLevel)){
                targetLevel = effective;
            }
        }
        if(buildings.isEmpty()) lowestLevel = 1;
        if(targetLevel > 0){
            for(Building build : buildings){
                if(!build.evolving && build.level == targetLevel) targetCount++;
            }
        }
        return buildings.size != before;
    }

    public int count(){
        return buildings.size;
    }

    /** @return whether every member already reached the maximum level. */
    public boolean maxed(){
        return buildings.isEmpty() || lowestLevel >= BuildingLevels.maxLevel;
    }

    /** @return the level shown for the group, or its next one: the lowest member decides. */
    public int displayLevel(){
        return targetLevel > 0 ? targetLevel : lowestLevel;
    }

    /** @return what raising one member from {@link #targetLevel} costs. */
    public ItemStack[] unitCost(){
        return targetLevel <= 0 ? new ItemStack[0] : BuildingLevels.upgradeCost(block, targetLevel + 1);
    }

    /** @return the single shared cost for the block type (all copies evolve together). */
    public ItemStack[] totalCost(){
        ItemStack[] unit = unitCost();
        ItemStack[] total = new ItemStack[unit.length];
        for(int i = 0; i < unit.length; i++){
            total[i] = new ItemStack(unit[i].item, unit[i].amount);
        }
        return total;
    }

    /** @return whether the team core can pay the whole group evolution right now. */
    public boolean canEvolve(){
        if(targetCount <= 0) return false;
        for(Building build : buildings){
            if(!BuildingLevels.isComplete(build)) return false;
        }
        Building core = team.core();
        return core != null && core.items.has(totalCost());
    }

    /** @return whether the card deserves the NEW badge: the group or one leveled factory can evolve. */
    public boolean badge(){
        if(canEvolve()) return true;
        for(Building build : buildings){
            if(BuildingLevels.isComplete(build) && build instanceof UnitFactoryBuild factory && factory.canLevelUp()) return true;
        }
        return false;
    }

    /** @return the amount of each total-cost item the core still lacks; empty when affordable. */
    public Seq<ItemStack> missing(){
        Seq<ItemStack> out = new Seq<>();
        Building core = team.core();
        for(ItemStack stack : totalCost()){
            int have = core == null ? 0 : core.items.get(stack.item);
            if(have < stack.amount) out.add(new ItemStack(stack.item, stack.amount - have));
        }
        return out;
    }

    /**
     * Pays the whole group at once and starts every member's evolution timer. Nothing is charged
     * when the core cannot cover the total.
     * @return how many buildings started evolving.
     */
    public int evolve(){
        refresh();
        if(!canEvolve()) return 0;

        Building core = team.core();
        for(ItemStack stack : totalCost()){
            core.items.remove(stack.item, stack.amount);
        }
        int from = targetLevel, target = from + 1, started = 0;
        float duration = BuildingLevels.evolutionDuration(target) * 60f;
        for(Building build : buildings){
            if(!BuildingLevels.isComplete(build) || build.evolving || build.level != from) continue;
            build.startEvolution(target, duration);
            started++;
        }
        refresh();
        return started;
    }

    /** @return a compact value that changes whenever the card or detail must be redrawn. */
    public String signature(){
        return block.id + ":" + buildings.size + ":" + lowestLevel + ":" + highestLevel + ":"
            + evolvingCount + ":" + targetLevel + ":" + targetCount + ":" + badge();
    }
}

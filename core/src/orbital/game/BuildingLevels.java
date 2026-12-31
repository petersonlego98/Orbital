package orbital.game;

import arc.*;
import arc.func.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.Blocks;
import orbital.gen.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.ConstructBlock;
import orbital.world.blocks.campaign.LaunchPad;
import orbital.world.blocks.defense.*;
import orbital.world.blocks.defense.turrets.*;
import orbital.world.blocks.distribution.*;
import orbital.world.blocks.payloads.*;
import orbital.world.blocks.production.*;
import orbital.world.meta.*;

import static orbital.Vars.*;

/** Shared rules for per-building levels: bounds, stat curves and resource upgrades. */
public final class BuildingLevels{
    public static final int maxLevel = 100;

    /** Baseline seconds for a level evolution; higher levels take a little longer. */
    public static final float baseUpgradeSeconds = 3f;
    public static final float perLevelSeconds = 0.5f;

    private BuildingLevels(){
    }

    /** @return how long evolving to {@code nextLevel} takes, in seconds. */
    public static float evolutionDuration(int nextLevel){
        return baseUpgradeSeconds + Math.max(0, nextLevel - 1) * perLevelSeconds;
    }

    public static int clamp(int level){
        return Mathf.clamp(level, 1, maxLevel);
    }

    /** @return whether this is a finished building (not a construction/deconstruction site). */
    public static boolean isComplete(@Nullable Building build){
        return build != null && build.isValid() && !(build instanceof ConstructBlock.ConstructBuild);
    }

    /** @return whether this is a construction site still waiting to be finished. */
    public static boolean isIncomplete(@Nullable Building build){
        if(!(build instanceof ConstructBlock.ConstructBuild site)) return false;
        return site.current != null && site.current != Blocks.air && site.wasConstructing
            && !site.activeDeconstruct && site.progress < 1f;
    }

    private static boolean propagating;

    /** @return the shared level of {@code block} for {@code team}, or 1 when no copy exists yet. */
    public static int sharedLevel(Block block, Team team, @Nullable Building ignore){
        if(block == null || team == null) return 1;
        int best = 1;
        for(Building b : Groups.build){
            if(b == null || b == ignore || b.block != block || b.team != team || !isComplete(b)) continue;
            if(b.level > best) best = b.level;
        }
        return best;
    }

    /** Keeps every placed copy of the same block/team at the same level. */
    public static void propagate(Building source, int newLevel){
        if(propagating || source == null || source.block == null || source.team == null) return;
        propagating = true;
        try{
            int target = clamp(newLevel);
            for(Building b : Groups.build){
                if(b == null || b == source || !isComplete(b) || b.block != source.block || b.team != source.team) continue;
                if(b.evolving && b.evolveTarget <= target){
                    b.evolving = false;
                    b.evolveTimer = 0f;
                    b.evolveTarget = b.evolveUntil = target;
                }
                if(b.level != target) b.setLevel(target);
            }
        }finally{
            propagating = false;
        }
    }

    /** A freshly placed copy joins a running evolution of the same block so it finishes with the group. */
    public static void inheritEvolution(Building build){
        if(build == null || build.block == null || build.team == null) return;
        for(Building b : Groups.build){
            if(b == null || b == build || !isComplete(b) || b.block != build.block || b.team != build.team || !b.evolving) continue;
            float remaining = Math.max(0.01f, b.evolveDuration - b.evolveTimer);
            build.startEvolution(b.evolveTarget, remaining);
            build.evolveUntil = b.evolveUntil;
            return;
        }
    }

    /** Brings saves with mixed copy levels onto the highest completed level of each block/team group. */
    public static void shareAll(){
        if(Groups.build.isEmpty()) return;
        LongMap<Integer> highest = new LongMap<>();
        for(Building b : Groups.build){
            if(b == null || b.block == null || b.team == null || !isComplete(b)) continue;
            long key = ((long)b.team.id << 32) | (b.block.id & 0xffffffffL);
            highest.put(key, Math.max(highest.get(key, 1), b.level));
        }
        for(Building b : Groups.build){
            if(b == null || b.block == null || b.team == null || !isComplete(b)) continue;
            long key = ((long)b.team.id << 32) | (b.block.id & 0xffffffffL);
            int target = highest.get(key, 1);
            if(b.evolving && b.evolveTarget <= target){
                b.evolving = false;
                b.evolveTimer = 0f;
                b.evolveTarget = b.evolveUntil = target;
            }
            if(b.level < target) b.setLevel(target);
        }
    }

    /** Health grows faster than combat output so leveled buildings survive longer fights. */
    public static float healthMultiplier(int level){
        return 1f + (clamp(level) - 1) * 0.05f;
    }

    /** Production, crafting and turret reload speed. */
    public static float speedMultiplier(int level){
        return 1f + (clamp(level) - 1) * 0.02f;
    }

    /** Damage dealt by bullets fired from the building. */
    public static float damageMultiplier(int level){
        return 1f + (clamp(level) - 1) * 0.03f;
    }

    /** Turret targeting range. */
    public static float rangeMultiplier(int level){
        return 1f + (clamp(level) - 1) * 0.01f;
    }

    /** Item and liquid capacity. */
    public static float capacityMultiplier(int level){
        return 1f + (clamp(level) - 1) * 0.01f;
    }

    /** @return whether bullets and direct damage from this block are scaled by its level. */
    private static boolean scalesDamage(Block block){
        return block instanceof Turret || block instanceof ShockwaveTower || block instanceof PointDefenseTurret
            || block instanceof TractorBeamTurret || block instanceof ShockMine;
    }

    /** @return whether this block's reload time is scaled by its level. */
    private static boolean scalesReload(Block block){
        return block instanceof Turret || block instanceof PointDefenseTurret || block instanceof ShockwaveTower
            || block instanceof MassDriver || block instanceof PayloadMassDriver;
    }

    /** @return whether this block's mining speed is scaled by its level. */
    private static boolean scalesDrillSpeed(Block block){
        return block instanceof Drill || block instanceof BeamDrill || block instanceof WallCrafter;
    }

    /** @return whether this block's crafting speed is scaled by its level. */
    private static boolean scalesCrafting(Block block){
        return block instanceof GenericCrafter || block instanceof Separator;
    }

    /**
     * @return the multiplier applied to a stat value displayed for {@code block} at {@code level},
     * or 1 when that stat does not scale for this block. Shared by the evolution screen and the
     * information menus so both show the same numbers.
     */
    public static Floatf<Stat> statScales(@Nullable Block block, int level){
        return stat -> {
            if(block == null) return 1f;
            return switch(stat.name){
                case "health" -> healthMultiplier(level);
                case "shieldHealth" -> block instanceof ForceProjector || block instanceof ShieldWall ? healthMultiplier(level) : 1f;
                case "itemCapacity" -> block instanceof LaunchPad pad && pad.hasSendBonus() ? LaunchPad.sendMultiplier(level) : capacityMultiplier(level);
                case "liquidCapacity" -> capacityMultiplier(level);
                case "ammoCapacity" -> block instanceof ItemTurret || block instanceof PayloadAmmoTurret ? capacityMultiplier(level) : 1f;
                case "damage", "bulletDamage" -> scalesDamage(block) ? damageMultiplier(level) : 1f;
                case "reload" -> scalesReload(block) ? speedMultiplier(level) : 1f;
                case "range", "shootRange" -> block instanceof BaseTurret ? rangeMultiplier(level) : 1f;
                case "drillSpeed" -> scalesDrillSpeed(block) ? speedMultiplier(level) : 1f;
                case "productionTime" -> scalesCrafting(block) ? 1f / speedMultiplier(level) : 1f;
                case "itemsMoved", "speed" -> block.category == Category.distribution ? speedMultiplier(level) : 1f;
                default -> 1f;
            };
        };
    }

    /** @return the resources needed to reach {@code nextLevel}, honoring the rules' build cost. */
    public static ItemStack[] upgradeCost(Block block, int nextLevel){
        if(block == null || nextLevel <= 1 || nextLevel > maxLevel) return new ItemStack[0];

        float scale = 1f + (nextLevel - 1) * 0.35f;
        ItemStack[] cost = new ItemStack[block.requirements.length];
        for(int i = 0; i < cost.length; i++){
            ItemStack requirement = block.requirements[i];
            cost[i] = new ItemStack(requirement.item,
                Mathf.round(requirement.amount * scale * state.rules.buildCostMultiplier));
        }
        return cost;
    }

    /** @return whether the team's core can pay for the building's next level. */
    public static boolean canUpgrade(Building build, Team team){
        if(build == null || !isComplete(build) || build.level >= maxLevel || team == null) return false;
        if(build.evolving) return false; //one evolution at a time
        Building core = team.core();
        return core != null && core.items.has(upgradeCost(build.block, build.level + 1), 1f);
    }

    /**
     * Pays the upgrade from the team core and starts a timed evolution. The level itself is applied
     * when the building's evolution timer completes.
     */
    public static boolean upgrade(Building build, Team team){
        if(!canUpgrade(build, team)) return false;

        ItemStack[] cost = upgradeCost(build.block, build.level + 1);
        Building core = team.core();
        for(ItemStack stack : cost){
            core.items.remove(stack.item, stack.amount);
        }
        int target = build.level + 1;
        build.startEvolution(target, evolutionDuration(target) * 60f);
        return true;
    }

    /** @return a short localized list of the next upgrade's cost, for the configuration panel. */
    public static String costString(Building build){
        if(build == null || build.level >= maxLevel) return Core.bundle.get("building.level.max");

        ItemStack[] cost = upgradeCost(build.block, build.level + 1);
        if(cost.length == 0) return Core.bundle.get("building.level.free");

        StringBuilder result = new StringBuilder();
        for(int i = 0; i < cost.length; i++){
            if(i > 0) result.append(", ");
            result.append(cost[i].amount).append(' ').append(cost[i].item.localizedName);
        }
        return result.toString();
    }
}

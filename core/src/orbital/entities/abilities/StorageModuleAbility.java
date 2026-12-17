package orbital.entities.abilities;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.util.*;
import orbital.entities.*;
import orbital.game.ModuleLevels;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.storage.*;

import static orbital.Vars.*;

/**
 * Storage module: a copy of the {@code container}/{@code vault} (cargo bay) or of the
 * {@code liquid-container}/{@code liquid-tank} (liquid bay) carried inside the hull.
 *
 * <p><b>Cargo bay.</b> Adds {@link #itemBonus} to the carrier's item capacity
 * ({@code WeaponsComp.storageItemBonus()} feeds {@code UnitComp.itemCapacity()}), which is the
 * number mining, picking items up, depositing and every HUD reading already use. The bonus is
 * {@link #itemShare} of the block's own {@code itemCapacity}, scaled by the module level.</p>
 *
 * <p><b>Liquid bay.</b> Holds up to {@link #liquidCapacity} of one liquid ({@link #liquidShare}
 * of the block's own {@code liquidCapacity}, scaled by the module level). Every
 * {@link #interval} ticks, while the module is switched on and inside {@link #range}:
 * <ol>
 *   <li>it tops up the hull's liquid pool ({@link ModuleSupply}) when the pool is fed with the
 *   same liquid - so a tank keeps a {@code wave} jet or a coolant module running;</li>
 *   <li>it unloads into the closest allied building that <i>consumes</i> that liquid (a
 *   factory, a turret, a reconstructor...), so the hull works as a liquid tanker;</li>
 *   <li>it fills from the closest allied building that <i>outputs</i> liquid and does not
 *   consume it (tanks, containers, routers, conduits, pumps, liquid sources).</li>
 * </ol>
 * Building liquids are server state, so transfers run only where the world is simulated
 * ({@code !net.client()}). Like every support effect, the module and its contents are
 * runtime-only and live in the mount.</p>
 */
public class StorageModuleAbility extends Ability{
    /** Fraction of the block's item capacity a cargo bay adds to the carrier, at level 1. */
    public static final float itemShare = 0.2f;
    /** Fraction of the block's liquid capacity a liquid bay holds, at level 1. */
    public static final float liquidShare = 0.25f;

    public final Block block;
    /** Items added to the carrier's capacity. 0 for a liquid bay. */
    public int itemBonus;
    /** Liquid the bay holds. 0 for a cargo bay. */
    public float liquidCapacity;
    /** Reach of the liquid hose, in world units. */
    public float range;
    /** Ticks between two transfers. */
    public float interval = 10f;

    /** Liquid in the bay, or null while it is empty. */
    public @Nullable Liquid liquid;
    public float liquidAmount;

    protected float timer;
    protected float hoseTimer;
    protected float hoseX, hoseY;

    public StorageModuleAbility(Block block){
        this.block = block;
        applyLevel(1);
        //a bigger block has a longer hose: container/liquid-container 92, vault/liquid-tank 108
        range = 60f + block.size * tilesize * 2f;
    }

    /** @return items a cargo bay of this block adds at this module level; 0 for other blocks. */
    public static int itemBonus(Block block, int level){
        if(!(block instanceof StorageBlock) || block.itemCapacity <= 0) return 0;
        return Math.max(1, Math.round(block.itemCapacity * itemShare * ModuleLevels.capacity(level)));
    }

    /** @return liquid a liquid bay of this block holds at this module level; 0 for other blocks. */
    public static float liquidCapacity(Block block, int level){
        if(block instanceof StorageBlock || !block.hasLiquids || block.liquidCapacity <= 0f) return 0f;
        return block.liquidCapacity * liquidShare * ModuleLevels.capacity(level);
    }

    /** @return the module's main stat at the player's current level, localized: "+60 items". */
    public static String statText(Block block){
        int level = ModuleLevels.level(block.name);
        int items = itemBonus(block, level);
        if(items > 0) return Core.bundle.format("support.storage.items", items);
        return Core.bundle.format("support.storage.liquid", Strings.autoFixed(liquidCapacity(block, level), 0));
    }

    /** Sets the capacities for a module level, keeping (and clamping) what the bay holds. */
    public void applyLevel(int level){
        itemBonus = itemBonus(block, level);
        liquidCapacity = liquidCapacity(block, level);
        liquidAmount = Math.min(liquidAmount, liquidCapacity);
        if(liquidAmount <= 0.0001f){
            liquidAmount = 0f;
            liquid = null;
        }
    }

    /** Carries the contents of a previous instance over, for a level-up that rebuilds the ability. */
    public void takeContents(StorageModuleAbility previous){
        if(previous == null) return;
        liquid = previous.liquid;
        liquidAmount = Math.min(previous.liquidAmount, liquidCapacity);
        if(liquidAmount <= 0.0001f){
            liquidAmount = 0f;
            liquid = null;
        }
    }

    @Override
    public float feedback(){
        return liquidCapacity <= 0f ? 0f : liquidAmount / liquidCapacity;
    }

    @Override
    public void update(Unit unit){
        hoseTimer -= Time.delta;
        if(liquidCapacity <= 0f || unit == null) return;
        timer += Time.delta;
        if(timer < interval) return;
        float elapsed = timer;
        timer = 0f;
        //building liquids are server state: a client only watches them change
        if(net.client()) return;

        //a tenth of the bay per interval-equivalent: a full fill or unload takes ~100 ticks
        float flow = liquidCapacity / 10f * (elapsed / interval);

        //1) the hull's own liquid modules come first
        ModuleSupply supply = unit.moduleSupply();
        if(supply != null && supply.usesLiquid() && liquid != null && supply.liquid == liquid && liquidAmount > 0f){
            float give = Math.min(Math.min(flow, liquidAmount), supply.liquidCapacity - supply.liquidAmount);
            if(give > 0.0001f){
                supply.liquidAmount += give;
                drain(give);
            }
        }

        //2) unload into an allied consumer of this liquid
        if(liquid != null && liquidAmount > 0f){
            Liquid carried = liquid;
            Building target = Units.closestBuilding(unit.team, unit.x, unit.y, range, b -> consumer(b, carried));
            if(target != null){
                float give = Math.min(Math.min(flow, liquidAmount), target.block.liquidCapacity - target.liquids.get(carried));
                if(give > 0.0001f){
                    target.handleLiquid(target, carried, give);
                    drain(give);
                    hose(target, carried);
                    return;
                }
            }
        }

        //3) fill from an allied liquid store or producer; an empty bay prefers the hull pool's liquid
        if(liquidAmount < liquidCapacity){
            Liquid wanted = liquid != null ? liquid
                : supply != null && supply.usesLiquid() ? supply.liquid : null;
            Building source = wanted == null ? null
                : Units.closestBuilding(unit.team, unit.x, unit.y, range, b -> source(b, wanted));
            if(source == null && liquid == null){
                source = Units.closestBuilding(unit.team, unit.x, unit.y, range, b -> source(b, null));
            }
            if(source != null){
                Liquid from = source.liquids.current();
                float take = Math.min(Math.min(flow, liquidCapacity - liquidAmount), source.liquids.get(from));
                if(take > 0.0001f){
                    source.liquids.remove(from, take);
                    liquid = from;
                    liquidAmount += take;
                    hose(source, from);
                }
            }
        }
    }

    /** @return true when this allied building stores or produces liquid the bay may take. */
    protected boolean source(Building build, @Nullable Liquid wanted){
        if(build.liquids == null || !build.block.hasLiquids || !build.block.outputsLiquid) return false;
        Liquid current = build.liquids.current();
        if(current == null || build.liquids.get(current) <= 0.01f) return false;
        if(wanted != null && current != wanted) return false;
        //a building that uses this liquid is a destination, never a source
        return !build.block.consumesLiquid(current);
    }

    /** @return true when this allied building consumes the liquid and still has room for it. */
    protected boolean consumer(Building build, Liquid carried){
        if(build.liquids == null || !build.block.hasLiquids || !build.block.consumesLiquid(carried)) return false;
        if(!build.acceptLiquid(build, carried)) return false;
        //never pour a second liquid into a tank that still holds another one
        Liquid current = build.liquids.current();
        if(current != carried && build.liquids.get(current) > 0.2f) return false;
        return build.liquids.get(carried) < build.block.liquidCapacity - 0.01f;
    }

    protected void drain(float amount){
        liquidAmount = Math.max(0f, liquidAmount - amount);
        if(liquidAmount <= 0.0001f){
            liquidAmount = 0f;
            liquid = null;
        }
    }

    protected void hose(Building build, Liquid with){
        hoseTimer = 12f;
        hoseX = build.x;
        hoseY = build.y;
    }

    @Override
    public void draw(Unit unit){
        if(hoseTimer <= 0f || liquidCapacity <= 0f) return;

        Color color = liquid != null ? liquid.color : Pal.accent;
        float z = Draw.z();
        Draw.z(unit.type != null && unit.type.lowAltitude ? Layer.flyingUnitLow - 0.1f : Layer.flyingUnit - 0.1f);
        Draw.color(color, Math.min(1f, hoseTimer / 12f) * 0.8f);
        Lines.stroke(1.2f);
        Lines.line(unit.x, unit.y, hoseX, hoseY, false);
        Draw.reset();
        Draw.z(z);
    }
}

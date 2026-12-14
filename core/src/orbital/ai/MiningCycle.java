package orbital.ai;

import arc.func.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.world.*;

import static orbital.Vars.*;

/** Persistent deposit selection and delivery loop used by the HUD and by miner AI. */
public final class MiningCycle{
    private final MiningNavigation navigation = new MiningNavigation();
    private final IntSet unreachable = new IntSet();
    private final IntSet unreachableCores = new IntSet();
    private final Boolf<Tile> reachable = tile -> !unreachable.contains(tile.pos());
    private @Nullable Tile ore;
    private @Nullable Item item;
    private @Nullable Building delivery;
    private int pathVersion = -1;
    private float retryAt;

    public MiningCycle(){
    }

    public MiningCycle(Tile ore, Item item){
        this.ore = ore;
        this.item = item;
    }

    public void retarget(){
        ore = null;
        item = null;
        retryAt = 0f;
    }

    public static @Nullable Tile findOre(Unit unit, @Nullable Item item){
        if(item != null) return indexer.findMiningOre(unit, item, tile -> true);
        Tile best = null;
        for(Item candidate : indexer.getAllPresentOres()){
            Tile found = indexer.findMiningOre(unit, candidate, tile -> true);
            if(found != null && (best == null || found.dst2(unit) < best.dst2(unit))) best = found;
        }
        return best;
    }

    /** @return true once all eligible deposits are gone and the last load has been delivered. */
    public boolean update(Unit unit, Boolf<Item> allowed, Vec2 movement){
        movement.setZero();
        if(pathVersion != world.tileChanges){
            pathVersion = world.tileChanges;
            unreachable.clear();
            unreachableCores.clear();
            retryAt = 0f;
        }

        if(ore != null && (item == null || !allowed.get(item) || unit.getMineResult(ore) != item)){
            ore = null;
            retryAt = 0f;
        }
        if(ore == null && Time.time >= retryAt){
            retryAt = Time.time + 30f;
            findNext(unit, allowed);
        }

        if(unit.hasItem() && (delivery != null || ore == null || !unit.acceptsItem(item))){
            unit.mineTile = null;
            deliver(unit, movement);
            return false;
        }

        if(ore == null){
            unit.mineTile = null;
            //An obstructed route can reopen when the map changes.
            return unreachable.isEmpty() && Time.time < retryAt;
        }

        float range = unit.type.mineRange + unit.miningRangeBonus();
        if(unit.validMine(ore)){
            unit.mineTile = ore;
        }else{
            unit.mineTile = null;
            if(!navigation.steer(unit, ore, range, movement)){
                unreachable.add(ore.pos());
                ore = null;
                retryAt = 0f;
            }
        }
        return false;
    }

    private void findNext(Unit unit, Boolf<Item> allowed){
        if(item != null && allowed.get(item)){
            ore = indexer.findMiningOre(unit, item, reachable);
            if(ore != null) return;
        }

        Building core = unit.closestCore();
        int bestStock = Integer.MAX_VALUE;
        for(Item candidate : indexer.getAllPresentOres()){
            if(!allowed.get(candidate)) continue;
            int stock = core == null ? 0 : core.items.get(candidate);
            if(stock > bestStock) continue;
            Tile found = indexer.findMiningOre(unit, candidate, reachable);
            if(found != null && (ore == null || stock < bestStock || found.dst2(unit) < ore.dst2(unit))){
                ore = found;
                item = candidate;
                bestStock = stock;
            }
        }
    }

    private void deliver(Unit unit, Vec2 movement){
        if(delivery == null || !delivery.isValid() || delivery.acceptStack(unit.item(), 1, unit) <= 0){
            delivery = null;
            for(Building core : unit.team.cores()){
                if(unreachableCores.contains(core.pos()) || core.acceptStack(unit.item(), 1, unit) <= 0) continue;
                if(delivery == null || core.dst2(unit) < delivery.dst2(unit)) delivery = core;
            }
        }
        if(delivery == null) return;

        if(!unit.within(delivery, itemTransferRange)){
            //Leave margin for movement rounding at the transfer boundary.
            if(!navigation.steer(unit, delivery, itemTransferRange - tilesize, movement)){
                unreachableCores.add(delivery.pos());
                delivery = null;
            }
            return;
        }

        if(net.client()){
            Player pilot = unit.getPlayer();
            if(pilot != null && pilot.isLocal() && depositTimer.get(0, 60f)){
                Call.transferInventory(pilot, delivery);
            }
        }else{
            int accepted = delivery.acceptStack(unit.item(), unit.stack.amount, unit);
            if(accepted > 0) Call.transferItemTo(unit, unit.item(), accepted, unit.x, unit.y, delivery);
        }
        if(!unit.hasItem()) delivery = null;
    }

    private final Interval depositTimer = new Interval();
}

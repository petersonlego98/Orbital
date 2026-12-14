package orbital.input;

import arc.math.geom.*;
import arc.util.*;
import orbital.ai.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.world.*;

import static orbital.Vars.*;

/** The local pilot keeps control of the hull while a HUD mining order is running. */
final class LocalMiningOrder{
    private static @Nullable LocalMiningOrder current;

    private final Unit unit;
    private final int unitId;
    private final Tiles tiles;
    private final @Nullable Item requested;
    private final MiningCycle cycle;

    private LocalMiningOrder(Unit unit, @Nullable Item requested, Tile ore){
        this.unit = unit;
        unitId = unit.id;
        tiles = world.tiles;
        this.requested = requested;
        cycle = new MiningCycle(ore, unit.getMineResult(ore));
    }

    static void start(Unit unit, @Nullable Item item, Tile ore){
        TestFeaturesMoveControl.cancelMove();
        unit.mineTile = null;
        current = new LocalMiningOrder(unit, item, ore);
    }

    static boolean active(Unit unit){
        return current != null && current.unit == unit && current.unitId == unit.id && current.tiles == world.tiles;
    }

    static void cancel(Unit unit){
        if(active(unit)) current = null;
        unit.mineTile = null;
    }

    static boolean steer(Unit unit, Vec2 movement){
        if(current == null) return false;
        if(!active(unit)){
            if(current.unit.id == current.unitId && current.tiles == world.tiles) current.unit.mineTile = null;
            current = null;
            return false;
        }
        if(!unit.isValid() || !unit.canMine()){
            cancel(unit);
            return false;
        }
        if(!movement.isZero() || unit.activelyBuilding()) return true;

        boolean done = current.cycle.update(unit, current::accepts, movement);
        if(unit.type.canBoost && !movement.isZero()) player.boosting = true;
        if(done) current = null;
        return true;
    }

    private boolean accepts(Item item){
        return requested == null || requested == item;
    }
}

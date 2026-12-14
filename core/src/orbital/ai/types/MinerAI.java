package orbital.ai.types;

import arc.func.*;
import arc.math.geom.*;
import orbital.ai.*;
import orbital.entities.units.*;
import orbital.type.*;

public class MinerAI extends AIController{
    private final MiningCycle cycle = new MiningCycle();
    private final Vec2 movement = new Vec2();
    private final Boolf<Item> allowed = this::accepts;

    @Override
    public void stanceChanged(){
        cycle.retarget();
        if(unit != null) unit.mineTile = null;
    }

    @Override
    public void updateMovement(){
        if(!unit.canMine()){
            unit.mineTile = null;
            return;
        }

        cycle.update(unit, allowed, movement);
        unit.movePref(movement);
        if(unit.type.canBoost){
            unit.updateBoosting(unit.type.boostWhenMining || !movement.isZero()
                || unit.floorOn().isDuct || unit.floorOn().damageTaken > 0f || unit.floorOn().isDeep());
        }
    }

    private boolean accepts(Item item){
        if(unit.controller() instanceof CommandAI ai && !ai.hasStance(UnitStance.mineAuto)){
            return ai.hasStance(ItemUnitStance.getByItem(item));
        }
        return unit.type.mineItems.contains(item);
    }
}

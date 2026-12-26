package orbital.world.blocks.distribution;

import orbital.gen.*;
import orbital.type.*;

/** Duct variant cooled by cryofluid that accepts items from any side; throughput matches the surge conveyor (60/speed = 50 items/s at speed 1.2). */
public class SurgeDuct extends Duct{

    public SurgeDuct(String name){
        super(name);
        hasLiquids = true;
        liquidCapacity = 10f;
        //built right over slag pools (and other deep liquids), like the petronio refinery
        placeableLiquid = true;
    }

    public class SurgeDuctBuild extends DuctBuild{

        @Override
        public boolean acceptItem(Building source, Item item){
            return current == null && items.total() == 0;
        }
    }
}

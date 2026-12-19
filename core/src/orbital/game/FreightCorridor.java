package orbital.game;

import arc.Core;
import arc.struct.Seq;
import orbital.content.Items;
import orbital.type.Sector;
import static orbital.Vars.*;

public final class FreightCorridor{
    public static final int price = 100;

    private static String key(Sector to){
        return to.planet.name + "/" + to.id;
    }

    public static boolean built(Sector from, Sector to){
        return from.info.freightCorridors != null && from.info.freightCorridors.contains(key(to));
    }

    public static boolean build(Sector from, Sector to, int reserve){
        if(!FreightNetwork.canSend(from, to) || built(from, to) || reserve < 0
            || from.items().get(Items.copper) - price < reserve) return false;
        if(from.info.freightCorridors == null) from.info.freightCorridors = new Seq<>();
        from.info.freightCorridors.add(key(to));
        from.removeItem(Items.copper, price);
        if(from.isBeingPlayed()) from.info.items.set(Items.copper, state.rules.defaultTeam.items().get(Items.copper));
        from.saveInfo();
        Core.settings.forceSave();
        return true;
    }
}

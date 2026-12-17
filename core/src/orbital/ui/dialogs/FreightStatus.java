package orbital.ui.dialogs;

import arc.*;
import orbital.game.*;
import orbital.type.*;
import static orbital.Vars.*;

final class FreightStatus{
    static String describe(FreightTrip trip){
        Sector to = FreightNetwork.target(trip);
        Item item = content.item(trip.item);
        long seconds = (trip.arrival - System.currentTimeMillis() + 999) / 1000;
        return trip.amount + " × " + (item == null ? trip.item : item.localizedName) + " → " +
            (to == null ? trip.planet : to.planet.localizedName) + " #" + trip.sector + "\n" +
            (seconds > 0 ? seconds + " s" : Core.bundle.get("colony.waiting"));
    }
}

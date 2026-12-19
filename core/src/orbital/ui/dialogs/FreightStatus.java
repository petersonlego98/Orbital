package orbital.ui.dialogs;

import arc.*;
import orbital.game.*;
import orbital.type.*;
import static orbital.Vars.*;

final class FreightStatus{
    static String cargo(FreightTrip trip){
        Item item = trip.item == null ? null : content.item(trip.item);
        return trip.amount + " × " + (item == null ? "?" : item.localizedName);
    }

    static String describe(Sector from, FreightTrip trip){
        Sector to = FreightNetwork.target(trip);
        String route = cargo(trip) + " → " + (to == null ? "?" : to.planet.localizedName) + " #" + trip.sector;
        if(trip.route != null) route += "\n" + Core.bundle.get("route." + trip.route, "?") + " · " +
            Core.bundle.format("route.spent", trip.distance, trip.fuel);
        long now = System.currentTimeMillis();
        if(!trip.due(now)) return route + "\n" + ((trip.arrival - now + 999) / 1000) + " s";
        Item item = trip.item == null ? null : content.item(trip.item);
        FreightBlock block = FreightBlock.check(from, to, trip, item);
        if(block == FreightBlock.none) return route + "\n" + Core.bundle.get("colony.waiting");
        if(block == FreightBlock.invalid) return route + "\n" + Core.bundle.get("colony.invalid");
        String reason = block == FreightBlock.lost ? Core.bundle.get("colony.lost")
            : Core.bundle.format("colony.full", FreightRecovery.missingSpace(to, item, trip.amount));
        String action;
        if(net.active()) action = Core.bundle.get("colony.localonly");
        else if(!from.hasBase()) action = Core.bundle.get("colony.originlost");
        else{
            int missing = FreightRecovery.missingSpace(from, item, trip.amount);
            action = missing > 0 ? Core.bundle.format("colony.originfull", missing)
                : FreightRecovery.canReturn(from, trip, now) ? Core.bundle.get("colony.returnable") : "";
        }
        return route + "\n[accent]" + reason + "[]\n" + action;
    }
}

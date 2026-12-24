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

    static arc.func.Prov<CharSequence> label(Sector from, FreightTrip trip, String finished){
        var countdown = new FreightCountdown(trip, now -> describe(from, trip, now));
        return () -> from.info.freight == trip ? countdown.text(System.currentTimeMillis()) : finished;
    }

    private static String describe(Sector from, FreightTrip trip, long now){
        var probe = orbital.diagnostics.StabilityProbe.active;
        if(probe != null){
            probe.statusFormats++;
            if(!trip.due(now)) probe.countdownFormats++;
        }
        Sector to = FreightNetwork.target(trip);
        String route = cargo(trip) + " → " + (to == null ? "?" : to.planet.localizedName) + " #" + trip.sector;
        if(trip.route != null) route += "\n" + Core.bundle.get("route." + trip.route, "?") + " · " +
            Core.bundle.format("route.spent", trip.distance, trip.fuel);
        if(!trip.due(now)) return route + "\n" + FreightCountdown.seconds(trip.arrival, now) + " s";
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

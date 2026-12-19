package orbital.game;

import arc.Core;
import arc.struct.Seq;
import orbital.type.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import static orbital.Vars.*;

/** Recovery on the game thread. Pending cargo belongs to the debited sector;
 * an existing receipt always takes precedence over a replayed pending trip. */
public final class FreightRecovery{
    private FreightRecovery(){}

    static String identity(Sector from, FreightTrip trip){
        if(trip.id == null){
            String legacy = from.planet.name + "/" + from.id + "/" + trip.planet + "/" + trip.sector
                + "/" + trip.item + "/" + trip.amount + "/" + trip.departure + "/" + trip.arrival;
            trip.id = UUID.nameUUIDFromBytes(legacy.getBytes(StandardCharsets.UTF_8)).toString();
        }
        return trip.id;
    }

    private static boolean recorded(Sector sector, String id){
        return sector != null && sector.info.freightReceipts != null && sector.info.freightReceipts.contains(id);
    }

    static boolean settled(Sector from, FreightTrip trip){
        String id = identity(from, trip);
        return recorded(FreightNetwork.target(trip), id) || recorded(from, id);
    }

    public static int missingSpace(Sector sector, Item item, int amount){
        if(sector == null || !sector.hasBase() || item == null) return amount;
        return Math.max(0, amount - Math.max(0, FreightNetwork.space(sector, item)));
    }

    /** Credit and receipt are serialized together by Sector.addItems for inactive sectors. */
    static void credit(Sector destination, FreightTrip trip, Item item){
        if(recorded(destination, trip.id)) return;
        if(destination.info.freightReceipts == null) destination.info.freightReceipts = new Seq<>();
        destination.info.freightReceipts.add(trip.id);
        ItemSeq cargo = new ItemSeq();
        cargo.add(item, trip.amount);
        destination.addItems(cargo);
        if(destination.isBeingPlayed()){
            destination.info.items.set(item, state.rules.defaultTeam.items().get(item));
            destination.saveInfo();
        }
    }

    static void close(Sector from){
        from.info.freight = null;
        from.saveInfo();
        Core.settings.forceSave();
    }

    public static boolean canReturn(Sector from, FreightTrip trip, long now){
        if(net.active() || !state.isCampaign() || trip == null || from.info.freight != trip
            || !trip.due(now) || trip.amount <= 0 || trip.amount > 1000 || trip.item == null || settled(from, trip)) return false;
        Item item = content.item(trip.item);
        return missingSpace(FreightNetwork.target(trip), item, trip.amount) > 0
            && missingSpace(from, item, trip.amount) == 0;
    }

    public static boolean returnCargo(Sector from, FreightTrip trip, long now){
        if(!canReturn(from, trip, now)) return false;
        credit(from, trip, content.item(trip.item));
        close(from);
        return true;
    }
}

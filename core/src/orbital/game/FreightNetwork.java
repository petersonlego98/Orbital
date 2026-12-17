package orbital.game;

import arc.*;
import orbital.content.*;
import orbital.type.*;
import static orbital.Vars.*;

public final class FreightNetwork{
    private static long nextCheck;

    public static boolean colonizable(Sector s){
        return s.planet instanceof ExpeditionWorld || s.planet == Planets.qatia || s.planet == Planets.krios0 || s.planet == Planets.lumen;
    }

    public static boolean connected(Sector s){
        if(!colonizable(s) || !s.hasBase() || !LaunchPadProgression.visible(s.planet)) return false;
        Sector capital = s.planet.getStartSector();
        return capital.isBeingPlayed() ? state.rules.defaultTeam.data().buildings.contains(b -> b.block == Blocks.colonyCommand)
            : capital.hasBase() && capital.info.colonyHub;
    }

    public static Sector target(FreightTrip trip){
        Planet p = content.planet(trip.planet);
        return p == null || trip.sector < 0 || trip.sector >= p.sectors.size ? null : p.sectors.get(trip.sector);
    }

    private static int space(Sector s, Item item){
        int capacity = s.isBeingPlayed() ? state.rules.defaultTeam.core().storageCapacity : s.info.storageCapacity;
        return capacity - s.items().get(item);
    }

    public static boolean send(Sector from, Sector to, Item item, int requested, int reserve){
        if(net.active() || !state.isCampaign() || from == to ||
            !connected(from) || !connected(to) || from.info.freight != null ||
            ((from.planet != state.getSector().planet || to.planet != state.getSector().planet) &&
                !state.rules.defaultTeam.data().buildings.contains(b -> b.block == Blocks.orbitalCommand))) return false;
        int load = FreightTrip.load(from.items().get(item), reserve, requested, space(to, item));
        if(load == 0) return false;
        FreightTrip trip = new FreightTrip();
        trip.planet = to.planet.name;
        trip.sector = to.id;
        trip.amount = load;
        trip.item = item.name;
        trip.departure = System.currentTimeMillis();
        trip.arrival = trip.departure + (from.planet == to.planet ? 15000L : 45000L);
        from.info.freight = trip;
        from.removeItem(item, load);
        if(from.isBeingPlayed()) from.info.items.set(item, state.rules.defaultTeam.items().get(item));
        from.saveInfo();
        Core.settings.forceSave();
        return true;
    }

    public static void update(){
        if(net.active() || !state.isCampaign() || !state.isPlaying()) return;
        long now = System.currentTimeMillis();
        if(now < nextCheck && nextCheck - now <= 1000) return;
        nextCheck = now + 1000;
        for(Planet p : content.planets()){
            for(Sector from : p.sectors){
                FreightTrip trip = from.info.freight;
                if(trip == null || now < trip.arrival) continue;
                deliver(from, now);
            }
        }
    }

    public static void deliver(Sector from, long now){
        FreightTrip trip = from.info.freight;
        if(trip == null || now < trip.arrival) return;
        Sector to = target(trip);
        Item item = content.item(trip.item);
        if(to == null || item == null || trip.amount <= 0 || !to.hasBase() || space(to, item) < trip.amount) return;
        ItemSeq cargo = new ItemSeq();
        cargo.add(item, trip.amount);
        to.addItems(cargo);
        if(to.isBeingPlayed()){
            to.info.items.set(item, state.rules.defaultTeam.items().get(item));
            to.saveInfo();
            FreightEffects.play(state.rules.defaultTeam.core(), true);
        }
        from.info.freight = null;
        from.saveInfo();
        Core.settings.forceSave();
    }
}

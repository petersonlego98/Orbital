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
        if(trip.planet == null) return null;
        Planet p = content.planet(trip.planet);
        return p == null || trip.sector < 0 || trip.sector >= p.sectors.size ? null : p.sectors.get(trip.sector);
    }

    static int space(Sector s, Item item){
        if(s.isBeingPlayed() && state.rules.defaultTeam.core() == null) return 0;
        int capacity = s.isBeingPlayed() ? state.rules.defaultTeam.core().storageCapacity : s.info.storageCapacity;
        return capacity - s.items().get(item);
    }

    public static boolean send(Sector from, Sector to, Item item, int requested, int reserve){
        return send(from, to, item, requested, reserve, FreightRoute.direct);
    }

    static boolean canSend(Sector from, Sector to){
        return !(net.active() || !state.isCampaign() || from == to ||
            !connected(from) || !connected(to) || from.info.freight != null ||
            ((from.planet != state.getSector().planet || to.planet != state.getSector().planet) &&
                !state.rules.defaultTeam.data().buildings.contains(b -> b.block == Blocks.orbitalCommand)));
    }

    public static int capacity(Sector to, Item item){
        return Math.max(0, Math.min(1000, space(to, item)));
    }

    public static boolean send(Sector from, Sector to, Item item, int requested, int reserve, FreightRoute route){
        if(!canSend(from, to) || route == null || item == null ||
            (route == FreightRoute.corridor && !FreightCorridor.built(from, to))) return false;
        int load = FreightTrip.load(from.items().get(item), reserve, requested, capacity(to, item));
        if(load == 0) return false;
        int distance = route.distance(from, to);
        int cost = route.fuel(distance, load);
        long now = System.currentTimeMillis();
        if(!FreightFuel.spend(from.info, cost, now)) return false;
        FreightTrip trip = new FreightTrip();
        trip.id = java.util.UUID.randomUUID().toString();
        trip.planet = to.planet.name;
        trip.sector = to.id;
        trip.amount = load;
        trip.item = item.name;
        trip.route = route.name();
        trip.distance = distance;
        trip.fuel = cost;
        trip.departure = now;
        trip.arrival = now + FreightRoute.seconds(distance) * 1000L;
        from.info.freight = trip;
        from.removeItem(item, load);
        if(from.isBeingPlayed()) from.info.items.set(item, state.rules.defaultTeam.items().get(item));
        from.saveInfo();
        Core.settings.forceSave();
        Events.fire(EventType.FunnelEvent.sent);
        return true;
    }

    public static void update(){
        if(net.active() || !state.isCampaign() || !state.isPlaying()) return;
        long now = System.currentTimeMillis();
        if(now < nextCheck && nextCheck - now <= 1000) return;
        nextCheck = now + 1000;
        var probe = orbital.diagnostics.StabilityProbe.active;
        long start = probe == null ? 0 : System.nanoTime();
        int sectors = 0, pending = 0;
        for(Planet p : content.planets()){
            sectors += p.sectors.size;
            for(Sector from : p.sectors){
                FreightTrip trip = from.info.freight;
                if(trip == null) continue;
                pending++;
                deliver(from, now);
            }
        }
        if(probe != null){
            long elapsed = System.nanoTime() - start;
            probe.frameScan += elapsed;
            probe.scan.record(elapsed);
            probe.sectors = sectors;
            probe.pending += pending;
        }
    }

    public static void deliver(Sector from, long now){
        FreightTrip trip = from.info.freight;
        if(trip == null || net.active() || !state.isCampaign()) return;
        if(FreightRecovery.settled(from, trip)){
            FreightRecovery.close(from);
            return;
        }
        if(now < trip.departure && now < trip.arrival){
            long duration = Math.max(1L, Math.min(trip.route == null ? 45000L : 72000L, trip.arrival - trip.departure));
            trip.departure = now;
            trip.arrival = now + duration;
            from.saveInfo();
            Core.settings.forceSave();
            return;
        }
        if(!trip.due(now)) return;
        Sector to = target(trip);
        Item item = trip.item == null ? null : content.item(trip.item);
        if(FreightBlock.check(from, to, trip, item) != FreightBlock.none){
            Events.fire(EventType.FunnelEvent.blocked);
            return;
        }
        FreightRecovery.credit(to, trip, item);
        FreightRecovery.close(from);
        if(to.isBeingPlayed()) FreightEffects.play(state.rules.defaultTeam.core(), true);
        Events.fire(EventType.FunnelEvent.delivered);
        orbital.game.metrics.FunnelTracker.delivery(from, to, trip.route);
    }
}

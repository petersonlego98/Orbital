package orbital.game;

import arc.struct.Seq;
import orbital.type.*;
import static orbital.Vars.*;

/** Storage limits for one offline pass. A core's capacity is per item. */
public final class OfflineStorage{
    public record FullStock(Sector sector, Item item, int capacity, int blocked){}

    public final Seq<FullStock> full = new Seq<>();
    public final ItemSeq produced = new ItemSeq();

    public static OfflineStorage collect(long millis){
        OfflineStorage result = new OfflineStorage();
        if(millis < 1000L || content == null) return result;
        int seconds = (int)Math.min(Integer.MAX_VALUE, millis / 1000L);
        for(var planet : content.planets()){
            for(var sector : planet.sectors){
                if(!sector.hasBase() || sector.isBeingPlayed() || sector.isAttacked()) continue;
                result.apply(sector, seconds);
            }
        }
        result.full.sort((a, b) -> {
            int order = Integer.compare(b.blocked(), a.blocked());
            if(order == 0) order = a.sector().planet.name.compareTo(b.sector().planet.name);
            if(order == 0) order = Integer.compare(a.sector().id, b.sector().id);
            return order == 0 ? a.item().name.compareTo(b.item().name) : order;
        });
        return result;
    }

    private void apply(Sector sector, int seconds){
        var info = sector.info;
        long before = produced.total;
        info.production.each((item, stat) -> {
            int potential = (int)(stat.mean * seconds);
            if(potential <= 0 || info.storageCapacity <= 0) return;
            int room = Math.max(0, info.storageCapacity - info.items.get(item));
            int amount = Math.min(potential, room);
            if(amount > 0){
                info.items.add(item, amount);
                produced.add(item, amount);
            }
            if(potential >= room) full.add(new FullStock(sector, item, info.storageCapacity, potential - amount));
        });
        info.minutesCaptured += seconds / 60f;
        if(produced.total > before) sector.saveInfo();
    }
}

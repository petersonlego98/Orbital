package orbital.game.metrics;

import orbital.game.EventType.FunnelEvent;
import java.io.*;
import java.util.Properties;

/** One local observation window. No campaign state is needed to classify events. */
public final class CampaignFunnel{
    private final FunnelStore store;
    private final DeliverySequence deliveries = new DeliverySequence();
    private final Properties data;
    private final java.util.EnumSet<FunnelEvent> observed = java.util.EnumSet.noneOf(FunnelEvent.class);
    private static final long dayMillis = 86_400_000L;

    public CampaignFunnel(FunnelStore store) throws IOException{
        this.store = store;
        data = store.read();
    }

    public void open(long now, boolean existing) throws IOException{
        long today = Math.floorDiv(now, dayMillis);
        if(!data.containsKey("startUtcDay")){
            data.setProperty("startUtcDay", Long.toString(today));
            data.setProperty("cohort", existing ? "existing" : "new");
        }
        if(!data.containsKey("D0")) data.setProperty("reviewStart", Long.toString(now));
        else once("reviewStart", now);
        long day = today - Long.parseLong(data.getProperty("startUtcDay"));
        if(day >= 0 && day <= 30) once("D" + day, now);
    }

    public void record(FunnelEvent event, long now) throws IOException{
        // Drills and conveyors emit frequently. Avoid allocating a key for every item.
        if(!observed.add(event)) return;
        if(event == FunnelEvent.restored){
            if("restored".equals(data.getProperty("cohort"))) return;
            deliveries.clear();
            observed.clear();
            observed.add(event);
            data.setProperty("cohort", "restored");
        }
        once(data.getProperty("cohort") + "." + event.name(), now);
    }

    private void once(String key, long now) throws IOException{
        if(data.containsKey(key)) return;
        data.setProperty(key, Long.toString(now));
        store.write(data);
    }

    public void delivery(orbital.type.Sector from, orbital.type.Sector to, String route, long now) throws IOException{
        if(deliveries.repeat(from, to, route)) record(FunnelEvent.routeRepeated, now);
    }

    public boolean recorded(FunnelEvent event){
        return data.containsKey(data.getProperty("cohort") + "." + event.name());
    }

    public String report(){
        StringBuilder result = new StringBuilder();
        for(String key : new java.util.TreeSet<>(data.stringPropertyNames())){
            result.append(key).append(" = ").append(data.getProperty(key)).append('\n');
        }
        return result.toString();
    }
}

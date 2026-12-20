package orbital.game.metrics;

import arc.*;
import arc.util.Log;
import orbital.Vars;
import orbital.content.Planets;
import orbital.game.EventType.*;
import orbital.type.Sector;

/** Client-only adapter. Storage failures must never interrupt simulation or cloud restore. */
public final class FunnelTracker{
    public static final String preference = "localfunnel";
    private static CampaignFunnel funnel;
    private static boolean initialized;

    private FunnelTracker(){}

    public static void init(){
        if(initialized) return;
        initialized = true;
        for(FunnelEvent event : FunnelEvent.values()){
            Events.run(event, () -> record(event));
        }
        Events.on(SectorLaunchEvent.class, e -> record(FunnelEvent.launch));
        open();
    }

    public static void open(){
        if(!Core.settings.getBool(preference, false)){
            funnel = null;
            return;
        }
        try{
            if(funnel == null) funnel = new CampaignFunnel(new FunnelStore(Vars.dataDirectory.child("local-funnel.properties")));
            funnel.open(System.currentTimeMillis(), Planets.qatia != null && Planets.qatia.sectors.contains(Sector::hasBase));
        }catch(Exception e){
            disable(e);
        }
    }

    private static void record(FunnelEvent event){
        if(funnel == null || !Core.settings.getBool(preference, false)) return;
        try{
            funnel.record(event, System.currentTimeMillis());
        }catch(Exception e){
            disable(e);
        }
    }

    private static void disable(Exception e){
        funnel = null;
        Log.warn("Local funnel unavailable: @", e);
    }

    public static void delivery(Sector from, Sector to, String route){
        if(funnel == null || !Core.settings.getBool(preference, false)) return;
        try{
            funnel.delivery(from, to, route, System.currentTimeMillis());
        }catch(Exception e){
            disable(e);
        }
    }

    public static boolean recorded(FunnelEvent event){
        return funnel != null && Core.settings.getBool(preference, false) && funnel.recorded(event);
    }

    public static String report(){
        return funnel == null ? "—" : funnel.report();
    }
}

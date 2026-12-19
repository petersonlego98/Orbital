package orbital.game;

import android.app.Activity;
import android.util.Log;
import arc.*;
import orbital.content.*;
import orbital.io.SaveIO;
import orbital.type.Sector;
import static orbital.Vars.*;

/** Isolated APK only. Prepare real sector saves and a known absence before the first UI frame. */
public final class OfflineCheckpoint{
    public static void run(Activity app){
        if(!"com.orbital.peterson.offlinetest".equals(app.getPackageName())) return;
        String mode = app.getIntent().getStringExtra("checkpoint");
        if(mode == null) return;
        Rules old = state.rules;
        try{
            Sector primary = Planets.lumen.sectors.get(1);
            if(!mode.equals("inspect")){
                Planets.lumen.unlock();
                state.rules = new Rules();
                boolean full = mode.equals("full");
                seed(Planets.qatia.getStartSector(), 1000, 0.25f);
                seed(primary, full ? 1000 : 900, 1f);
                Core.settings.put("offline-last-processed-at", System.currentTimeMillis() - 12L * 3600000);
                Core.settings.forceSave();
            }
            Events.run(EventType.FunnelEvent.offlineReport, () -> Log.i("OfflineCheck", "report shown"));
            Events.run(EventType.FunnelEvent.offlineSectorOpened, () -> Log.i("OfflineCheck", "map opened"));
            Core.app.post(() -> Core.app.post(() -> Core.app.post(() ->
                Log.i("OfflineCheck", mode + " copper=" + primary.info.items.get(Items.copper)
                + " lead=" + primary.info.items.get(Items.lead) + " global=" + GlobalInventory.items().total))));
        }catch(Throwable error){
            Log.e("OfflineCheck", "setup failed", error);
        }finally{
            state.rules = old;
        }
    }

    private static void seed(Sector sector, int copper, float rate){
        state.rules.sector = sector;
        world.resize(32, 32);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
        world.tile(6, 6).setBlock(Blocks.coreShard, Team.sharded);
        Team.sharded.core().items.clear();
        Team.sharded.core().items.add(Items.copper, copper);
        var file = control.saves.getSectorFile(sector);
        SaveIO.save(file);
        control.saves.attachRestoredSector(sector, SaveIO.getMeta(file));
        sector.info.waves = sector.info.attack = false;
        sector.info.storageCapacity = 1000;
        sector.info.production.clear();
        sector.info.production.get(Items.copper, SectorInfo.ExportStat::new).mean = rate;
        if(copper < 1000) sector.info.production.get(Items.lead, SectorInfo.ExportStat::new).mean = 0.05f;
        sector.saveInfo();
    }
}

package orbital.game;

import android.util.Log;
import arc.*;
import orbital.content.*;
import orbital.core.GameState;
import orbital.io.SaveIO;
import orbital.ui.fragments.WelcomeFragment;
import orbital.world.blocks.environment.Floor;
import static orbital.Vars.*;

/** Isolated APK only. Recreate the test scene and restore the sector ledger on cold start. */
public final class ContractsCheckpoint{
    public static void run(android.app.Activity app){
        if(!"com.orbital.peterson.contracttest".equals(app.getPackageName())) return;
        String step = app.getIntent().getStringExtra("checkpoint");
        state.rules = new Rules();
        var sector = state.rules.sector = Planets.qatia.getStartSector();
        world.resize(32, 32);
        world.beginMapLoad();
        world.tiles.fill();
        for(var tile : world.tiles) tile.setFloor((Floor)Blocks.stone);
        world.endMapLoad();
        world.tile(6, 6).setBlock(Blocks.coreShard, Team.sharded);
        world.tile(20, 20).setBlock(Blocks.colonyCommand, Team.sharded);
        var command = world.tile(20, 20).build;
        var core = Team.sharded.core();
        core.items.clear();
        if("init".equals(step)){
            core.items.set(Items.copper, 500);
            core.items.set(Items.lead, 200);
            core.items.set(Items.graphite, 100);
            var file = control.saves.getSectorFile(sector);
            SaveIO.save(file);
            control.saves.attachRestoredSector(sector, SaveIO.getMeta(file));
            sector.info.items.clear();
            sector.info.items.add(core.items);
            sector.saveInfo();
            Core.settings.forceSave();
        }else{
            sector.loadInfo();
            core.items.add(sector.info.items);
            if("expire".equals(step)){
                var p = sector.info.contracts.urgent;
                if(p.started > 0 && !p.claimed){
                    p.started = System.currentTimeMillis() - LocalContract.urgent.duration();
                    sector.saveInfo();
                    Core.settings.forceSave();
                }
            }
        }
        Events.run(EventType.Trigger.update, new Runnable(){
            boolean opened;
            String previous = "";
            public void run(){
                if(WelcomeFragment.showing()) return;
                if(!opened){
                    opened = true;
                    state.set(GameState.State.paused);
                    player.team(Team.sharded);
                    core.storageCapacity = 1000;
                    command.tapped();
                }
                if(!state.isGame()) return;
                String line = "Cu/Pb/C=" + core.items.get(Items.copper) + "/" + core.items.get(Items.lead) + "/" + core.items.get(Items.graphite);
                if(sector.info.contracts != null){
                    for(LocalContract offer : LocalContract.values()){
                        var p = sector.info.contracts.get(offer);
                        line += " " + offer + "=" + p.status(offer, System.currentTimeMillis()) + "/" + p.delivered;
                    }
                }
                if(!line.equals(previous)){
                    Log.i("OrbitalContractTest", line + " global=" + GlobalInventory.items().total);
                    previous = line;
                }
            }
        });
    }
}

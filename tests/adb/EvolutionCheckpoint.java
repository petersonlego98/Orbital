package orbital.game;

import android.util.Log;
import arc.Events;
import orbital.content.*;
import orbital.core.GameState;
import orbital.ui.dialogs.BuildingEvolutionDialog;
import orbital.ui.fragments.WelcomeFragment;
import orbital.world.blocks.environment.Floor;
import static orbital.Vars.*;

/** Isolated test APK only. The group, cost preview and start are selected through the UI. */
public final class EvolutionCheckpoint{
    public static void run(android.app.Activity app){
        if(!"com.orbital.peterson.batchtest".equals(app.getPackageName())) return;
        String step = app.getIntent().getStringExtra("checkpoint");
        state.rules = new Rules();
        state.rules.sector = Planets.qatia.getStartSector();
        world.resize(40, 40);
        world.beginMapLoad();
        world.tiles.fill();
        for(var tile : world.tiles) tile.setFloor((Floor)Blocks.stone);
        world.endMapLoad();
        world.tile(6, 6).setBlock(Blocks.coreShard, Team.sharded);
        world.tile(16, 16).setBlock(Blocks.duo, Team.sharded);
        world.tile(22, 16).setBlock(Blocks.duo, Team.sharded);
        world.tile(28, 16).setBlock(Blocks.interplanetaryAccelerator, Team.sharded);
        world.tile(28, 16).build.setLevel(9);
        boolean visual = "visual".equals(step);
        if(visual){
            int x = 7;
            for(int level : new int[]{5, 10, 50, 100}){
                world.tile(x, 10).setBlock(Blocks.interplanetaryAccelerator, Team.sharded);
                var drill = world.tile(x, 10).build;
                drill.setLevel(level);
                Log.i("OrbitalBatchTest", "drill " + drill.getClass().getName() + " level=" + drill.level);
                x += 8;
            }
        }
        var core = Team.sharded.core();
        core.items.clear();
        core.items.set(Items.copper, "poor".equals(step) ? 1 : 1000);
        var a = world.tile(16, 16).build;
        var b = world.tile(22, 16).build;
        Events.run(EventType.Trigger.update, new Runnable(){
            boolean opened;
            String last = "";
            public void run(){
                if(WelcomeFragment.showing()) return;
                if(!opened){
                    opened = true;
                    state.set(GameState.State.paused);
                    player.team(Team.sharded);
                    if(!visual) new BuildingEvolutionDialog().show();
                }
                if(!state.isGame()) return;
                if(a.evolving && state.is(GameState.State.paused)) state.set(GameState.State.playing);
                String line = "levels=" + a.level + "/" + b.level + " queued=" + a.evolveUntil + " running=" + a.evolving
                    + " copper=" + core.items.get(Items.copper);
                if(!line.equals(last)){
                    Log.i("OrbitalBatchTest", line);
                    last = line;
                }
            }
        });
    }
}

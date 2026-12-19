package orbital.ui.dialogs;

import orbital.content.*;
import orbital.game.*;
import orbital.io.SaveIO;
import orbital.type.Sector;
import orbital.world.blocks.environment.Floor;
import orbital.world.blocks.sandbox.ItemSource.ItemSourceBuild;
import static orbital.Vars.*;

/** Isolated fixture. Each lane feeds copper to a sink, separate from the freight stock. */
final class StabilityWorld{
    final Sector from = Planets.lumen.sectors.get(0), to = Planets.lumen.sectors.get(1);

    void setup(){
        Planets.lumen.unlock();
        state.rules = new Rules();
        state.rules.waves = false;
        create(to, false);
        create(from, true);
        player.team(Team.sharded);
    }

    private void create(Sector sector, boolean factory){
        state.rules.sector = sector;
        world.resize(100, 100);
        world.beginMapLoad();
        world.tiles.fill();
        for(var tile : world.tiles) tile.setFloor((Floor)Blocks.stone);
        world.endMapLoad();
        world.tile(48, 10).setBlock(Blocks.coreShard, Team.sharded);
        world.tile(56, 10).setBlock(Blocks.colonyCommand, Team.sharded);
        if(factory){
            for(int y = 18; y < 82; y++){
                world.tile(17, y).setBlock(Blocks.itemSource, Team.sharded);
                ((ItemSourceBuild)world.tile(17, y).build).outputItem = Items.copper;
                for(int x = 18; x < 82; x++) world.tile(x, y).setBlock(Blocks.conveyor, Team.sharded, 0);
                world.tile(82, y).setBlock(Blocks.itemVoid, Team.sharded);
            }
        }
        var core = Team.sharded.core();
        core.items.clear();
        core.items.set(Items.copper, factory ? 1000 : 100);
        var file = control.saves.getSectorFile(sector);
        SaveIO.save(file);
        control.saves.attachRestoredSector(sector, SaveIO.getMeta(file));
        sector.info.storageCapacity = Blocks.coreShard.itemCapacity;
        sector.info.colonyHub = true;
        sector.info.items.set(Items.copper, factory ? 1000 : 100);
        sector.saveInfo();
    }

    int loadedBelts(){
        int count = 0;
        for(int y = 18; y < 82; y++){
            for(int x = 18; x < 82; x++){
                if(world.tile(x, y).build.items.total() > 0) count++;
            }
        }
        return count;
    }
}

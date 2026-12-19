package orbital.io;

import java.util.LinkedHashMap;
import orbital.world.Block;
import static orbital.Vars.state;

/** Old commands stored only a square of static tiles, without an owner or center. */
final class LegacyCommandTiles{
    private final LinkedHashMap<Integer, Block> tiles = new LinkedHashMap<>();

    void add(int start, int count, Block block){
        for(int i = 0; i < count; i++) tiles.put(start + i, block);
    }

    void restore(SaveReadState save, int width, int height){
        var context = save.context;
        for(var entry : tiles.entrySet()){
            int first = entry.getKey();
            Block block = entry.getValue();
            if(block == null || first % width + block.size > width || first / width + block.size > height) continue;
            if(!complete(first, width, block)) continue;
            for(int y = 0; y < block.size; y++){
                for(int x = 0; x < block.size; x++) tiles.put(first + y * width + x, null);
            }
            var center = context.tile(first + (block.size / 2) * (width + 1));
            if(save.preview){
                center.setBlock(block);
                if(center.build != null) center.build.team = state.rules.defaultTeam;
            }else{
                center.setBlock(block, state.rules.defaultTeam);
            }
            if(center.build != null && !save.preview) save.allBuildings.add(center.build);
            context.onReadBuilding();
        }
    }

    private boolean complete(int first, int width, Block block){
        for(int y = 0; y < block.size; y++){
            for(int x = 0; x < block.size; x++){
                if(tiles.get(first + y * width + x) != block) return false;
            }
        }
        return true;
    }
}

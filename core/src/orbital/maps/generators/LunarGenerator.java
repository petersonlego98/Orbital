package orbital.maps.generators;

import arc.math.*;
import orbital.content.*;
import orbital.type.*;
import orbital.world.*;

public class LunarGenerator extends QuatiaPlanetGenerator{
    @Override public boolean allowLanding(Sector sector){
        return LunarContent.open(sector);
    }

    @Override public void generate(Tiles tiles, Sector sector, WorldParams params){
        new QuatiaSectorGenerator(8001 + sector.id, sector).generate(tiles, params);
        Rand rng = new Rand(4800 + sector.id);
        for(Tile tile : tiles){
            if(tile.build != null) continue;
            Block ore = tile.overlay();
            boolean frost = tile.floor().isLiquid;
            tile.setFloor((frost ? Blocks.ice : Blocks.stone).asFloor());
            if(tile.block() != Blocks.air) tile.setBlock(Blocks.air);
            tile.setOverlay(ore.itemDrop == null ? Blocks.air : ore);
        }
        for(int i = 0; i < 55; i++){
            int x = rng.random(7, tiles.width - 8), y = rng.random(7, tiles.height - 8);
            if(Mathf.dst(x, y, tiles.width / 2f, tiles.height / 2f) < 22f) continue;
            int radius = rng.random(2, 6);
            for(int dx = -radius; dx <= radius; dx++){
                for(int dy = -radius; dy <= radius; dy++){
                    if(dx * dx + dy * dy > radius * radius) continue;
                    Tile tile = tiles.get(x + dx, y + dy);
                    if(tile.overlay() == Blocks.air) tile.setFloor((i % 4 == 0 ? Blocks.sand : Blocks.craters).asFloor());
                }
            }
        }
    }
}

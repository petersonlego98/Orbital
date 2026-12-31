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
        paintLunar(tiles, sector);
    }

    /** Same floors, liquids and signature ores as a landing, without placing a core: for the space scan. */
    public void generateResources(Tiles tiles, Sector sector, WorldParams params){
        new QuatiaSectorGenerator(8001 + sector.id, sector).generateResources(tiles, params);
        paintLunar(tiles, sector);
    }

    private void paintLunar(Tiles tiles, Sector sector){
        Rand rng = new Rand(4800 + sector.id);
        for(Tile tile : tiles){
            if(tile.build != null) continue;
            Block ore = tile.overlay();
            boolean frost = tile.floor().isLiquid;
            //cryofluid pools in the deepest frost, away from the landing clearing
            float n = arc.util.noise.Simplex.noise2d(4800 + sector.id, 4, 0.55, 0.037, tile.x, tile.y);
            boolean centre = Mathf.dst(tile.x, tile.y, tiles.width / 2f, tiles.height / 2f) < 15f;
            if(!centre && frost && n < 0.30f){
                tile.setFloor(Blocks.cryofluid.asFloor());
                if(tile.block() != Blocks.air) tile.setBlock(Blocks.air);
                tile.setOverlay(Blocks.air);
                continue;
            }
            if(!centre && !frost && n > 0.82f && ore.itemDrop == null){
                tile.setFloor(Blocks.stoneVent.asFloor());
                if(tile.block() != Blocks.air) tile.setBlock(Blocks.air);
                tile.setOverlay(Blocks.air);
                continue;
            }
            tile.setFloor((frost ? Blocks.ice : Blocks.stone).asFloor());
            if(tile.block() != Blocks.air) tile.setBlock(Blocks.air);
            tile.setOverlay(AtlasGenerator.signatureOre(ore, tile.x, tile.y, 8001 + sector.id, WorldBiome.frost));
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

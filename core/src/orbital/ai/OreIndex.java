package orbital.ai;

import arc.func.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.environment.*;

import static orbital.Vars.*;

/** Spatial index of exposed deposits, updated when the floor, overlay or block changes. */
final class OreIndex{
    private static final int quadrantSize = 20;
    private final IntSeq[][][] deposits;
    private final int[] counts;
    private final boolean wall;
    private final int width, height;

    OreIndex(boolean wall){
        deposits = new IntSeq[content.items().size][][];
        counts = new int[deposits.length];
        this.wall = wall;
        width = Mathf.ceil(world.width() / (float)quadrantSize);
        height = Mathf.ceil(world.height() / (float)quadrantSize);
    }

    @Nullable Item item(Tile tile, Floor floor, Floor overlay){
        if(wall){
            if(!tile.block().solid) return null;
            if(tile.block().itemDrop != null) return tile.block().itemDrop;
            return overlay.wallOre && !tile.block().synthetic() ? overlay.itemDrop : null;
        }
        if(tile.block() != Blocks.air) return null;
        return overlay.itemDrop == null ? floor.itemDrop : overlay.itemDrop;
    }

    boolean add(Tile tile){
        Item item = item(tile, tile.floor(), tile.overlay());
        if(item == null || item.id >= deposits.length) return false;

        int x = tile.x / quadrantSize, y = tile.y / quadrantSize;
        if(deposits[item.id] == null) deposits[item.id] = new IntSeq[width][height];
        IntSeq[][] quadrants = deposits[item.id];
        if(quadrants[x][y] == null) quadrants[x][y] = new IntSeq(false, 16);
        return quadrants[x][y].addUnique(tile.pos()) && counts[item.id]++ == 0;
    }

    boolean remove(Tile tile, @Nullable Item item){
        if(!has(item)) return false;
        IntSeq tiles = deposits[item.id][tile.x / quadrantSize][tile.y / quadrantSize];
        return tiles != null && tiles.removeValue(tile.pos()) && --counts[item.id] == 0;
    }

    boolean has(@Nullable Item item){
        return item != null && item.id < counts.length && counts[item.id] > 0;
    }

    @Nullable Tile closest(float x, float y, Item item, Boolf<Tile> valid){
        if(!has(item)) return null;
        Tile best = null;
        float bestDistance = Float.POSITIVE_INFINITY;
        for(int qx = 0; qx < width; qx++){
            for(int qy = 0; qy < height; qy++){
                IntSeq tiles = deposits[item.id][qx][qy];
                if(tiles == null || tiles.isEmpty()) continue;
                float left = qx * quadrantSize * tilesize, bottom = qy * quadrantSize * tilesize;
                float span = (quadrantSize - 1) * tilesize;
                if(Mathf.dst2(x, y, Mathf.clamp(x, left, left + span), Mathf.clamp(y, bottom, bottom + span)) >= bestDistance) continue;
                for(int i = 0; i < tiles.size; i++){
                    Tile tile = world.tile(tiles.get(i));
                    if(tile == null || item(tile, tile.floor(), tile.overlay()) != item) continue;
                    float distance = tile.dst2(x, y);
                    if(distance < bestDistance && valid.get(tile)){
                        best = tile;
                        bestDistance = distance;
                    }
                }
            }
        }
        return best;
    }
}

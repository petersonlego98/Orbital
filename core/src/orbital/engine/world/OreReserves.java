package orbital.engine.world;

import arc.math.Mathf;
import arc.struct.Seq;
import orbital.content.Blocks;
import orbital.io.SaveFileReader.CustomChunk;
import orbital.type.Item;
import orbital.type.ItemRarity;
import orbital.world.Block;
import orbital.world.Tile;

import java.io.*;

import static orbital.Vars.net;
import static orbital.Vars.world;

/** Finite sector deposits. The remaining item count lives in {@link Tile#extraData}, saved with the map. */
public final class OreReserves implements CustomChunk{
    public static final String chunkName = "ore-reserves";

    public OreReserves(){
    }

    /** @return the reserve limit of one ore tile, never inferred from a replaced or depleting reserve. */
    public static int capacity(Tile tile){
        if(tile == null || tile.overlay().itemDrop == null) return 0;
        sync(tile, tile.overlay().itemDrop);
        return tile.oreLimit;
    }

    /** @return how many items the tile can still accept before reaching its real limit. */
    public static int space(Tile tile){
        if(tile == null || tile.overlay().itemDrop == null) return 0;
        int left = remaining(tile);
        return Math.max(0, tile.oreLimit - left);
    }

    /** @return total free space across the ore tiles of {@code item}. */
    public static int space(Seq<Tile> tiles, Item item){
        int total = 0;
        if(tiles == null) return 0;
        for(Tile tile : tiles){
            if(tile != null && tile.overlay().itemDrop == item) total += space(tile);
        }
        return total;
    }

    /** @return items left in one deposit tile, or 0 when it holds no ore. */
    public static int remaining(Tile tile){
        if(tile == null || tile.overlay().itemDrop == null) return 0;
        sync(tile, tile.overlay().itemDrop);
        return tile.extraData;
    }

    /** @return items left in the ore tiles of {@code item} among {@code tiles}. */
    public static int remaining(Seq<Tile> tiles, Item item){
        int total = 0;
        for(Tile tile : tiles){
            if(tile != null && tile.overlay().itemDrop == item) total += remaining(tile);
        }
        return total;
    }

    /** @return how many of {@code amount} items were actually taken from the tile. */
    public static int consume(Tile tile, int amount){
        int left = remaining(tile);
        if(left <= 0 || amount <= 0) return 0;

        int used = Math.min(left, amount);
        tile.extraData -= used;
        if(tile.extraData <= 0){
            tile.extraData = 0;
            if(net != null && net.server()) tile.setOverlayNet(Blocks.air);
            else tile.setOverlay(Blocks.air);
            SectorResources.invalidate();
        }
        return used;
    }

    /**
     * Puts items back into one deposit tile, up to its own stored limit (used by the planetary
     * drill's reactivation). @return how many items were actually restored.
     */
    public static int restore(Tile tile, int amount){
        if(tile == null || tile.overlay().itemDrop == null || amount <= 0) return 0;

        int left = remaining(tile);
        int room = Math.max(0, tile.oreLimit - left);
        int used = Math.min(room, amount);
        if(used <= 0) return 0;

        tile.extraData += used;
        return used;
    }

    /** Defines a fresh deposit with an explicit capacity, for maps with graded/custom reserves. */
    public static void setReserve(Tile tile, Block ore, int remaining, int capacity){
        if(tile == null || ore == null) return;
        tile.setOverlay(ore);
        int limit = Math.max(1, capacity);
        tile.oreLimit = limit;
        tile.extraData = Mathf.clamp(remaining, 1, limit);
    }

    private static void sync(Tile tile, Item drop){
        if(tile.oreLimit <= 0){
            tile.oreLimit = tile.extraData > 0 ? tile.extraData : defaultReserve(drop);
            if(tile.extraData <= 0) tile.extraData = tile.oreLimit;
        }else if(tile.extraData <= 0){
            tile.extraData = tile.oreLimit;
        }else if(tile.extraData > tile.oreLimit){
            tile.extraData = tile.oreLimit;
        }
    }

    private static int defaultReserve(Item drop){
        ItemRarity rarity = ItemRarity.of(drop);
        return rarity == null ? 1 : rarity.reserve();
    }

    /** Takes items from the ore tiles of {@code item} in a drill footprint. */
    public static int consume(Seq<Tile> tiles, Item item, int amount){
        int left = amount;
        for(Tile tile : tiles){
            if(left <= 0) break;
            if(tile == null || tile.overlay().itemDrop != item) continue;
            left -= consume(tile, left);
        }
        return amount - left;
    }

    @Override
    public boolean writeNet(){
        return false;
    }

    @Override
    public void write(DataOutput stream) throws IOException{
        int count = 0;
        if(world != null && world.tiles != null){
            for(Tile tile : world.tiles){
                if(!persistable(tile)) continue;
                count++;
            }
        }
        stream.writeInt(count);
        if(count == 0) return;
        for(Tile tile : world.tiles){
            if(!persistable(tile)) continue;
            stream.writeInt(tile.pos());
            stream.writeInt(tile.oreLimit);
        }
    }

    private static boolean persistable(Tile tile){
        if(tile == null) return false;
        Item drop = tile.overlay().itemDrop;
        return drop != null && tile.oreLimit > 0 && tile.oreLimit != defaultReserve(drop);
    }

    @Override
    public void read(DataInput stream) throws IOException{
        int count = stream.readInt();
        for(int i = 0; i < count; i++){
            int pos = stream.readInt();
            int limit = stream.readInt();
            if(world == null || world.tiles == null || limit <= 0) continue;
            Tile tile = world.tile(pos);
            if(tile != null && tile.overlay().itemDrop != null){
                tile.oreLimit = limit;
            }
        }
    }
}

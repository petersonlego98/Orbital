package orbital.engine.world;

import arc.struct.Seq;
import orbital.content.Blocks;
import orbital.type.Item;
import orbital.type.ItemRarity;
import orbital.world.Tile;

import static orbital.Vars.net;

/** Finite Quatia deposits. The remaining item count lives in {@link Tile#extraData}, saved with the map. */
public final class OreReserves{
    private OreReserves(){
    }

    /** @return items left in one deposit tile, or 0 when it holds no ore. */
    public static int remaining(Tile tile){
        if(tile == null || tile.overlay().itemDrop == null) return 0;
        //Old saves have no reserve yet: give their deposits a fresh one.
        if(tile.extraData <= 0) tile.extraData = ItemRarity.of(tile.overlay().itemDrop).reserve();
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
            if(net != null && net.server()) tile.setOverlayNet(Blocks.air);
            else tile.setOverlay(Blocks.air);
            SectorResources.invalidate();
        }
        return used;
    }

    /**
     * Puts items back into one deposit tile, up to its fresh reserve (used by the planetary
     * drill's reactivation). @return how many items were actually restored.
     */
    public static int restore(Tile tile, int amount){
        if(tile == null || tile.overlay().itemDrop == null || amount <= 0) return 0;

        int max = ItemRarity.of(tile.overlay().itemDrop).reserve();
        int used = Math.min(max - remaining(tile), amount);
        if(used <= 0) return 0;

        tile.extraData += used;
        return used;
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
}

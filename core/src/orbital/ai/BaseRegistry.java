package orbital.ai;

import arc.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import orbital.ctype.*;
import orbital.game.*;
import orbital.game.Schematic.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.environment.*;
import orbital.world.blocks.production.*;
import orbital.world.blocks.sandbox.*;
import orbital.world.blocks.storage.*;
import orbital.world.meta.*;

import java.io.*;

import static orbital.Vars.*;

public class BaseRegistry{
    /** cores, sorted by tier */
    public Seq<BasePart> cores = new Seq<>();
    /** parts with no requirement */
    public Seq<BasePart> parts = new Seq<>();
    public ObjectMap<Content, Seq<BasePart>> reqParts = new ObjectMap<>();
    public ObjectMap<Item, OreBlock> ores = new ObjectMap<>();
    public ObjectMap<Item, Floor> oreFloors = new ObjectMap<>();

    public Seq<BasePart> forResource(Content item){
        return reqParts.get(item, Seq::new);
    }

    public void load(){
        cores.clear();
        parts.clear();
        reqParts.clear();

        //load ore types and corresponding items
        for(Block block : content.blocks()){
            if(block instanceof OreBlock ore && ore.itemDrop != null && !ore.wallOre && !ores.containsKey(ore.itemDrop)){
                ores.put(ore.itemDrop, ore);
            }else if(block.isFloor() && block.asFloor().itemDrop != null && !oreFloors.containsKey(block.asFloor().itemDrop)){
                oreFloors.put(block.asFloor().itemDrop, block.asFloor());
            }
        }

        //base parts used to be saved schematics; that system is gone, so AI bases are no longer
        //generated from them. Only the ore lookup above is still needed by map generation.
    }

    public static class BasePart implements Comparable<BasePart>{
        public final Schematic schematic;

        //offsets for drills
        public int centerX, centerY;

        public @Nullable Content required;
        public @Nullable Block core;

        //total build cost
        public float tier;

        public BasePart(Schematic schematic){
            this.schematic = schematic;
        }

        @Override
        public int compareTo(BasePart other){
            return Float.compare(tier, other.tier);
        }
    }
}

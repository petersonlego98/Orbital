package orbital.type;

import arc.Core;
import arc.graphics.Color;
import orbital.world.Block;

/** Rarity tiers for naturally mineable minerals, derived from the ore hardness. */
public enum ItemRarity{
    /** Hardness 1-2: the everyday ores of any sector. */
    common,
    /** Hardness 3-4: deeper, less frequent deposits. */
    rare,
    /** Hardness 5-6: scarce high-tier minerals and Petrônio. */
    legendary;

    public static ItemRarity of(Item item){
        if(item == null) return null;
        if(item.hardness <= 2) return common;
        if(item.hardness <= 4) return rare;
        return legendary;
    }

    /** Rarity of whatever a block drops, so ore floors and walls classify like items. */
    public static ItemRarity of(Block block){
        return block == null ? null : of(block.itemDrop);
    }

    public Color color(){
        return switch(this){
            case common -> Color.valueOf("b8c4d0");
            case rare -> Color.valueOf("67dccb");
            case legendary -> Color.valueOf("ffc52e");
        };
    }

    public String localized(){
        return Core.bundle.get("rarity." + name(), name());
    }

    /** Items a single deposit tile yields before it is exhausted. */
    public int reserve(){
        return switch(this){
            case common -> 400;
            case rare -> 200;
            case legendary -> 100;
        };
    }

    /** Deposit count used by the showcase sector: rarer ores get fewer clusters. */
    public int showcaseClusters(boolean daily){
        return switch(this){
            case common -> daily ? 5 : 6;
            case rare -> daily ? 2 : 3;
            case legendary -> 1;
        };
    }

    /** Noise threshold and placement chance for scattered deposits in normal sectors. */
    public float generationThreshold(){
        return switch(this){
            case common -> 0.78f;
            case rare -> 0.84f;
            case legendary -> 0.89f;
        };
    }

    public float generationChance(){
        return switch(this){
            case common -> 0.55f;
            case rare -> 0.32f;
            case legendary -> 0.15f;
        };
    }
}

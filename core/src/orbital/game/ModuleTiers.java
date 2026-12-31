package orbital.game;

import arc.struct.ObjectMap;
import orbital.content.WeaponModules;
import orbital.world.Block;

/**
 * Research tier (T1-T5) of every module offered by the loadout catalogue.
 *
 * <p>Native weapon groups already carry their own tiers, one definition per hull research line.
 * Block modules do not: their tier is an explicit table, reviewed against the original research
 * and material progression. Keeping it here avoids inventing a tier from footprint or cost every
 * time the catalogue is rebuilt.</p>
 *
 * <p>A module without a table entry falls back to T1, so modded blocks stay visible in the
 * catalogue instead of disappearing from every tier filter.</p>
 */
public final class ModuleTiers{
    /** Lowest and highest research tier. */
    public static final int min = 1, max = 5;
    /** Value used by the "all tiers" button. */
    public static final int all = 0;

    private static final ObjectMap<String, Integer> blockTiers = new ObjectMap<>();

    static{
        set(1,
            "arc", "duo", "hail", "scorch",
            "mender", "repair-point",
            "copper-wall-large", "scrap-wall-large",
            "mechanical-drill"
        );
        set(2,
            "lancer", "scatter", "swarmer", "wave",
            "mend-projector",
            "titanium-wall-large",
            "pneumatic-drill",
            "container", "liquid-container"
        );
        set(3,
            "breach", "cyclone", "diffuse", "fuse", "ripple", "salvo", "sublimate", "tsunami",
            "mass-driver", "overdrive-projector", "parallax", "repair-turret",
            "beryllium-wall-large", "plastanium-wall-large", "thorium-wall-large",
            "laser-drill", "plasma-bore",
            "vault", "liquid-tank"
        );
        set(4,
            "afflict", "disperse", "lustre", "meltdown", "scathe", "titan",
            "force-projector", "overdrive-dome", "regen-projector", "segment", "unit-repair-tower",
            "force-projector-alpha", "force-projector-impulse", "force-projector-regenerating",
            "force-projector-omega", "force-projector-blast", "force-projector-mirror",
            "force-projector-ally", "force-projector-motion",
            "phase-wall-large", "reinforced-surge-wall-large", "surge-wall-large", "tungsten-wall-large",
            "blast-drill", "impact-drill", "large-plasma-bore"
        );
        set(5,
            "foreshadow", "malign", "smite", "spectre",
            "shockwave-tower",
            "carbide-wall-large", "shielded-wall",
            "eruption-drill"
        );
    }

    private ModuleTiers(){
    }

    private static void set(int tier, String... names){
        for(String name : names) blockTiers.put(name, tier);
    }

    /** @return the tier of a block module, T1 when the block is unknown to the table. */
    public static int of(Block block){
        return block == null || block.name == null ? min : blockTiers.get(block.name, min);
    }

    /** @return true when the combined weapon module has a definition of this tier. */
    public static boolean hasTier(WeaponModules.Group group, int tier){
        return group != null && tier >= min && tier <= max && group.tiers[tier - 1] != null;
    }

    /** @return the short label used by the tier filter buttons. */
    public static String label(int tier){
        return "T" + tier;
    }
}

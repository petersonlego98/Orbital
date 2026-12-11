package orbital.content;

import arc.graphics.*;
import arc.struct.*;
import orbital.type.*;

import static orbital.Vars.*;

public class Items{
    public static Item
    scrap, copper, lead, graphite, coal, titanium, thorium, silicon, plastanium,
    phaseFabric, surgeAlloy, sporePod, sand, blastCompound, pyratite, metaglass,
    beryllium, tungsten, oxide, carbide, fissileMatter, dormantCyst,
    /** The universal ore: the junction of every mineral in Orbital. */
    petronio,
    /** Expedition petronio variants: refine into the ores their module category consumes. */
    petronioRed, petronioGreen, petronioYellow,
    /** Currency of the Gargantua dive: dropped by Eclipse Heralds, spent on permanent upgrades. */
    eclipseEcho;

    /** All non-hidden resources of the single playable world, used by the universal loadout. */
    public static final Seq<Item> universalItems = new Seq<>();

    /** Kept as aliases so older code and mods still compile. */
    public static final Seq<Item> serpuloItems = universalItems, erekirItems = universalItems, erekirOnlyItems = new Seq<>();

    public static void load(){
        copper = new Item("copper", Color.valueOf("d99d73")){{
            hardness = 1;
            cost = 0.5f;
            alwaysUnlocked = true;
        }};

        lead = new Item("lead", Color.valueOf("8c7fa9")){{
            hardness = 1;
            cost = 0.7f;
        }};

        metaglass = new Item("metaglass", Color.valueOf("ebeef5")){{
            hardness = 2;
            cost = 1.5f;
        }};

        graphite = new Item("graphite", Color.valueOf("b2c6d2")){{
            hardness = 2;
            cost = 1f;
        }};

        sand = new Item("sand", Color.valueOf("f7cba4")){{
            hardness = 1;
            lowPriority = true;
            buildable = false;
            //needed to show up as requirement
            alwaysUnlocked = true;
        }};

        coal = new Item("coal", Color.valueOf("272727")){{
            explosiveness = 0.2f;
            flammability = 1f;
            hardness = 2;
            buildable = false;
        }};

        titanium = new Item("titanium", Color.valueOf("8da1e3")){{
            hardness = 3;
            cost = 1f;
        }};

        thorium = new Item("thorium", Color.valueOf("f9a3c7")){{
            explosiveness = 0.2f;
            hardness = 4;
            radioactivity = 1f;
            cost = 1.1f;
            healthScaling = 0.2f;
        }};

        scrap = new Item("scrap", Color.valueOf("777777")){{
            cost = 0.5f;
        }};

        silicon = new Item("silicon", Color.valueOf("53565c")){{
            hardness = 2;
            cost = 0.8f;
        }};

        plastanium = new Item("plastanium", Color.valueOf("cbd97f")){{
            hardness = 3;
            flammability = 0.1f;
            explosiveness = 0.2f;
            cost = 1.3f;
            healthScaling = 0.1f;
        }};

        phaseFabric = new Item("phase-fabric", Color.valueOf("f4ba6e")){{
            hardness = 4;
            cost = 1.3f;
            radioactivity = 0.6f;
            healthScaling = 0.25f;
        }};

        surgeAlloy = new Item("surge-alloy", Color.valueOf("f3e979")){{
            hardness = 5;
            cost = 1.2f;
            charge = 0.75f;
            healthScaling = 0.25f;
        }};

        sporePod = new Item("spore-pod", Color.valueOf("7457ce")){{
            hardness = 1;
            flammability = 1.15f;
            buildable = false;
        }};

        blastCompound = new Item("blast-compound", Color.valueOf("ff795e")){{
            hardness = 3;
            flammability = 0.4f;
            explosiveness = 1.2f;
            buildable = false;
        }};

        pyratite = new Item("pyratite", Color.valueOf("ffaa5f")){{
            hardness = 3;
            flammability = 1.4f;
            explosiveness = 0.4f;
            buildable = false;
        }};

        beryllium = new Item("beryllium", Color.valueOf("3a8f64")){{
            hardness = 3;
            cost = 1.2f;
            healthScaling = 0.6f;
        }};

        tungsten = new Item("tungsten", Color.valueOf("768a9a")){{
            hardness = 5;
            cost = 1.5f;
            healthScaling = 0.8f;
        }};

        oxide = new Item("oxide", Color.valueOf("e4ffd6")){{
            hardness = 3;
            cost = 1.2f;
            healthScaling = 0.5f;
        }};

        carbide = new Item("carbide", Color.valueOf("89769a")){{
            hardness = 5;
            cost = 1.4f;
            healthScaling = 1.1f;
        }};

        //Quatia minerals: now visible and generated as finite deposits.
        fissileMatter = new Item("fissile-matter", Color.valueOf("5e988d")){{
            hardness = 5;
            radioactivity = 1.5f;
        }};

        dormantCyst = new Item("dormant-cyst", Color.valueOf("df824d")){{
            hardness = 5;
            flammability = 0.1f;
        }};

        //One ore to replace them all. Hardness 6 needs the strongest drills and an evolved hull.
        petronio = new Item("petronio", Color.valueOf("ffc52e")){{
            hardness = 6;
            cost = 1.5f;
            healthScaling = 0.2f;
        }};

        //expedition variants, mineable with mid-tier drills like the common ores were
        petronioRed = new Item("petronio-red", Color.valueOf("ff2d2d")){{
            hardness = 1;
            cost = 1.5f;
        }};

        petronioGreen = new Item("petronio-green", Color.valueOf("3cff5a")){{
            hardness = 1;
            cost = 1.5f;
        }};

        petronioYellow = new Item("petronio-yellow", Color.valueOf("ffd23b")){{
            hardness = 1;
            cost = 1.5f;
        }};

        eclipseEcho = new Item("eclipse-echo", Color.valueOf("9a7bff")){{
            hardness = 3;
            cost = 4f;
        }};

        serpuloItems.addAll(
        scrap, copper, lead, graphite, coal, titanium, thorium, silicon, plastanium,
        phaseFabric, surgeAlloy, sporePod, sand, blastCompound, pyratite, metaglass
        );

        erekirItems.addAll(
        graphite, thorium, silicon, phaseFabric, surgeAlloy, sand,
        beryllium, tungsten, oxide, carbide, fissileMatter, dormantCyst
        );

        //One unified catalogue: every non-hidden item, regardless of its old planet.
        universalItems.clear();
        for(Item item : content.items()){
            if(!item.hidden) universalItems.add(item);
        }
        erekirOnlyItems.clear();

    }
}

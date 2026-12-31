package orbital.content;

import arc.graphics.*;
import orbital.world.*;
import static orbital.content.Blocks.*;

/** Shared palette for the globe, the debug landing scene and the terrain generator. */
public enum WorldBiome{
    iron("Metálico", "342c39", "b65e41", "f8be73", ferricStone, ferricCraters, carbonStone),
    frost("Glacial", "234067", "62b9dd", "eefbff", ice, snow, dacite),
    magma("Vulcânico", "1d1927", "713734", "ff892b", carbonStone, redStone, hotrock),
    ocean("Oceânico", "092659", "159baf", "9ce7c1", sand, grass, water),
    prism("Cristalino", "302958", "835bcc", "efaaff", crystallineStone, crystalFloor, arkyicStone),
    sandsea("Desértico", "663537", "e39247", "ffe5a2", sand, yellowStone, yellowStonePlates),
    forest("Florestal", "15354b", "459456", "ccdb75", grass, dirt, water),
    ash("Carbonáceo", "15192b", "465065", "a2a7ac", carbonStone, craters, stone),
    storm("Atmosfera em faixas", "633055", "de9060", "ffedc4", yellowStonePlates, yellowStone, redStone),
    jade("Mineral", "103038", "299589", "b0ffda", beryllicStone, arkyicStone, crystallineStone),
    scarlet("Gelo vermelho", "431932", "be415a", "ffbfab", redIce, denseRedStone, snow),
    dusk("Crepuscular", "191434", "59409d", "76dbff", arkyicStone, carbonStone, crystalFloor);

    public final String label;
    public final Color dark, mid, light;
    public final Block base, ridge, basin;
    /** Signature ores of this biome: what a landing here is rich in, beyond the basics found everywhere. */
    public Block[] ores;
    /** Liquid that pools in this biome's deep basins, and its steam vent floor (null: none). */
    public Block liquid, vent;
    /** Weather that visits this biome's sectors, and the sector environment flags. */
    public orbital.type.Weather weather;
    public int env;
    /** Peak daylight brightness of this biome, 0..1: dusk worlds never get fully bright. */
    public float daylight = 1f;

    WorldBiome(String label, String dark, String mid, String light, Block base, Block ridge, Block basin){
        this.label = label;
        this.dark = Color.valueOf(dark);
        this.mid = Color.valueOf(mid);
        this.light = Color.valueOf(light);
        this.base = base;
        this.ridge = ridge;
        this.basin = basin;
    }

    static{
        iron.ores = new Block[]{oreTitanium, oreTungsten, oreScrap, orePetronio};
        frost.ores = new Block[]{oreDormantCyst, oreTitanium, oreMetaglass, orePetronio};
        magma.ores = new Block[]{orePyratite, oreOxide, oreThorium, orePetronio};
        ocean.ores = new Block[]{oreMetaglass, orePlastanium, oreSporePod, orePetronio};
        prism.ores = new Block[]{oreCrystalThorium, orePhaseFabric, oreSurgeAlloy, orePetronio};
        sandsea.ores = new Block[]{oreScrap, oreSilicon, oreMetaglass, orePetronio};
        forest.ores = new Block[]{oreSporePod, orePlastanium, oreCoal, orePetronio};
        ash.ores = new Block[]{oreCoal, oreScrap, oreCarbide, orePetronio};
        storm.ores = new Block[]{oreSurgeAlloy, orePhaseFabric, oreOxide, orePetronio};
        jade.ores = new Block[]{oreBeryllium, oreTungsten, oreCarbide, orePetronio};
        scarlet.ores = new Block[]{oreBlastCompound, orePyratite, oreDormantCyst, orePetronio};
        iron.daylight = 0.85f; frost.daylight = 1f; magma.daylight = 0.7f; ocean.daylight = 1f;
        prism.daylight = 0.9f; sandsea.daylight = 1f; forest.daylight = 0.95f; ash.daylight = 0.65f;
        storm.daylight = 0.8f; jade.daylight = 0.85f; scarlet.daylight = 0.9f; dusk.daylight = 0.55f;
        iron.weather = Weathers.fog; iron.env = orbital.world.meta.Env.terrestrial | orbital.world.meta.Env.groundOil;
        frost.weather = Weathers.snow; frost.env = orbital.world.meta.Env.terrestrial;
        magma.weather = Weathers.fog; magma.env = orbital.world.meta.Env.terrestrial;
        ocean.weather = Weathers.rain; ocean.env = orbital.world.meta.Env.terrestrial | orbital.world.meta.Env.groundWater;
        prism.weather = Weathers.suspendParticles; prism.env = orbital.world.meta.Env.terrestrial;
        sandsea.weather = Weathers.sandstorm; sandsea.env = orbital.world.meta.Env.terrestrial | orbital.world.meta.Env.groundOil;
        forest.weather = Weathers.rain; forest.env = orbital.world.meta.Env.terrestrial | orbital.world.meta.Env.groundWater | orbital.world.meta.Env.groundOil;
        ash.weather = Weathers.fog; ash.env = orbital.world.meta.Env.terrestrial | orbital.world.meta.Env.groundOil;
        storm.weather = Weathers.sandstorm; storm.env = orbital.world.meta.Env.terrestrial;
        jade.weather = Weathers.sporestorm; jade.env = orbital.world.meta.Env.terrestrial;
        scarlet.weather = Weathers.snow; scarlet.env = orbital.world.meta.Env.terrestrial;
        dusk.weather = Weathers.fog; dusk.env = orbital.world.meta.Env.terrestrial;
        iron.liquid = tar; iron.vent = stoneVent;
        frost.liquid = cryofluid; frost.vent = stoneVent;
        magma.liquid = slag; magma.vent = basaltVent;
        ocean.liquid = water;
        prism.liquid = arkyciteFloor; prism.vent = crystallineVent;
        sandsea.liquid = tar; sandsea.vent = yellowStoneVent;
        forest.liquid = water;
        ash.liquid = tar; ash.vent = carbonVent;
        storm.liquid = slag; storm.vent = yellowStoneVent;
        jade.liquid = arkyciteFloor; jade.vent = arkyicVent;
        scarlet.liquid = cryofluid; scarlet.vent = redStoneVent;
        dusk.liquid = arkyciteFloor; dusk.vent = arkyicVent;
        dusk.ores = new Block[]{oreFissileMatter, orePhaseFabric, oreCrystalThorium, orePetronio};
    }
}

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

    WorldBiome(String label, String dark, String mid, String light, Block base, Block ridge, Block basin){
        this.label = label;
        this.dark = Color.valueOf(dark);
        this.mid = Color.valueOf(mid);
        this.light = Color.valueOf(light);
        this.base = base;
        this.ridge = ridge;
        this.basin = basin;
    }
}

import arc.struct.Seq;
import orbital.content.Blocks;
import orbital.content.Items;
import orbital.graphics.OreMapRenderer;
import orbital.world.Tiles;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies the deposit grouping used by the full-sector ore map. */
class OreMapRendererTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void contiguousOreOfTheSameMineralFormsOneDeposit(){
        Tiles tiles = new Tiles(12, 12);
        world.tiles = tiles;
        world.beginMapLoad();
        tiles.fill();

        for(int y = 2; y <= 4; y++){
            for(int x = 2; x <= 3; x++) tiles.get(x, y).setOverlay(Blocks.oreCopper);
        }
        tiles.get(8, 8).setOverlay(Blocks.oreLead);
        tiles.get(9, 8).setOverlay(Blocks.oreLead);
        tiles.get(8, 9).setOverlay(Blocks.oreCopper);

        world.endMapLoad();

        OreMapRenderer.markDirty();
        OreMapRenderer.rebuild();

        Seq<OreMapRenderer.Deposit> deposits = OreMapRenderer.deposits();
        assertEquals(3, deposits.size, "three separate contiguous patches");

        int copper = 0, lead = 0, strayCopper = 0;
        for(OreMapRenderer.Deposit deposit : deposits){
            if(deposit.item == Items.copper && deposit.count == 6) copper++;
            else if(deposit.item == Items.lead && deposit.count == 2) lead++;
            else if(deposit.item == Items.copper && deposit.count == 1) strayCopper++;
        }
        assertEquals(1, copper, "the 2x3 copper patch is one deposit");
        assertEquals(1, lead, "the two lead tiles are one deposit");
        assertEquals(1, strayCopper, "copper next to lead is still its own deposit");
    }
}

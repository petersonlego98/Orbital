import arc.Core;
import arc.graphics.Color;
import orbital.content.*;
import orbital.type.Item;
import orbital.world.Block;
import orbital.world.blocks.environment.Floor;
import orbital.world.modules.ItemModule;
import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Contrato do Petrônio: curinga universal que convive com os depósitos de minério reais. */
class PetronioTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void itemIsTheHardestGoldOre(){
        assertNotNull(Items.petronio);
        assertEquals(6, Items.petronio.hardness);
        assertEquals(Color.valueOf("ffc52e"), Items.petronio.color);
        assertTrue(Items.universalItems.contains(Items.petronio));
    }

    @Test
    void naturalOresDropTheirOwnMinerals(){
        Object[][] ores = {
            {Blocks.oreCopper, Items.copper}, {Blocks.oreLead, Items.lead},
            {Blocks.oreCoal, Items.coal}, {Blocks.oreTitanium, Items.titanium},
            {Blocks.oreThorium, Items.thorium}, {Blocks.oreBeryllium, Items.beryllium},
            {Blocks.oreTungsten, Items.tungsten}, {Blocks.oreGraphite, Items.graphite},
            {Blocks.oreSilicon, Items.silicon}, {Blocks.oreMetaglass, Items.metaglass},
            {Blocks.orePlastanium, Items.plastanium}, {Blocks.orePhaseFabric, Items.phaseFabric},
            {Blocks.oreSurgeAlloy, Items.surgeAlloy}, {Blocks.orePyratite, Items.pyratite},
            {Blocks.oreBlastCompound, Items.blastCompound}, {Blocks.oreOxide, Items.oxide},
            {Blocks.oreCarbide, Items.carbide}, {Blocks.oreSporePod, Items.sporePod}
        };
        for(Object[] entry : ores){
            Block ore = (Block)entry[0];
            assertSame(entry[1], ore.itemDrop, ore.name + " must drop its own mineral");
            assertTrue(((Floor)ore).oreDefault, ore.name + " must generate naturally");
            assertTrue(((Item)entry[1]).hardness <= 6, ore.name + " must be mineable");
        }
        assertSame(Items.petronio, Blocks.orePetronio.itemDrop);
        assertTrue(((Floor)Blocks.orePetronio).oreDefault, "the universal ore still generates");
    }

    @Test
    void petronioSatisfiesAnyMineralRequirement(){
        ItemModule items = new ItemModule();
        items.add(Items.petronio, 10);

        assertTrue(items.has(Items.copper, 5), "wildcard satisfies copper");
        assertTrue(items.has(Items.thorium, 10), "wildcard satisfies hard ore");
        items.remove(Items.copper, 4);
        assertEquals(6, items.get(Items.petronio), "the wildcard is actually spent");
    }

    @Test
    void codexKeysExistInBothLocales() throws Exception{
        String[] keys = {"petronio.button", "petronio.title", "petronio.text", "item.petronio.name"};
        for(String file : new String[]{"bundles/bundle.properties", "bundles/bundle_pt_BR.properties"}){
            String content = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(file)), java.nio.charset.StandardCharsets.UTF_8);
            for(String key : keys){
                assertTrue(content.contains(key + " ="), "missing " + key + " in " + file);
            }
        }
    }
}

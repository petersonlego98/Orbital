import arc.graphics.Color;
import orbital.content.*;
import orbital.type.*;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/** Contrato dos níveis de raridade dos minerais mineráveis. */
class ItemRarityTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void rarityFollowsHardness(){
        assertSame(ItemRarity.common, ItemRarity.of(Items.copper));
        assertSame(ItemRarity.common, ItemRarity.of(Items.silicon));
        assertSame(ItemRarity.rare, ItemRarity.of(Items.titanium));
        assertSame(ItemRarity.rare, ItemRarity.of(Items.phaseFabric));
        assertSame(ItemRarity.legendary, ItemRarity.of(Items.tungsten));
        assertSame(ItemRarity.legendary, ItemRarity.of(Items.petronio));
        assertSame(ItemRarity.legendary, ItemRarity.of(Blocks.orePetronio));
    }

    @Test
    void rarerOresGenerateLessOften(){
        assertTrue(ItemRarity.common.generationThreshold() < ItemRarity.rare.generationThreshold());
        assertTrue(ItemRarity.rare.generationThreshold() < ItemRarity.legendary.generationThreshold());
        assertTrue(ItemRarity.common.generationChance() > ItemRarity.rare.generationChance());
        assertTrue(ItemRarity.rare.generationChance() > ItemRarity.legendary.generationChance());
        assertTrue(ItemRarity.common.showcaseClusters(false) > ItemRarity.rare.showcaseClusters(false));
        assertTrue(ItemRarity.rare.showcaseClusters(false) > ItemRarity.legendary.showcaseClusters(false));
    }

    @Test
    void tierColorsAndTextsExist() throws Exception{
        assertEquals(Color.valueOf("b8c4d0"), ItemRarity.common.color());
        assertEquals(Color.valueOf("67dccb"), ItemRarity.rare.color());
        assertEquals(Color.valueOf("ffc52e"), ItemRarity.legendary.color());

        for(String file : new String[]{"bundles/bundle.properties", "bundles/bundle_pt_BR.properties"}){
            String content = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(file)), java.nio.charset.StandardCharsets.UTF_8);
            for(String key : new String[]{"rarity.common", "rarity.rare", "rarity.legendary", "minerals.button", "minerals.title"}){
                assertTrue(content.contains(key + " ="), "missing " + key + " in " + file);
            }
        }
    }
}

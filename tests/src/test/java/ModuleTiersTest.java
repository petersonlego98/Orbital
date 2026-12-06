import orbital.content.*;
import orbital.game.ModuleTiers;
import orbital.gen.*;
import orbital.world.*;
import org.junit.jupiter.api.*;

import java.nio.file.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Contract for the reviewed T1-T5 table used by the loadout catalogue's tier filter. */
class ModuleTiersTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void everyCatalogueBlockHasAnExplicitTier(){
        int[] counts = new int[ModuleTiers.max + 1];
        int total = 0;
        for(Block block : content.blocks()){
            if(block == null || !block.moduleOnly) continue;
            int tier = ModuleTiers.of(block);
            assertTrue(tier >= ModuleTiers.min && tier <= ModuleTiers.max, block.name + " has no tier");
            counts[tier]++;
            total++;
        }
        assertEquals(59, total, "the live catalogue has 59 module blocks");
        assertArrayEquals(new int[]{0, 9, 7, 17, 18, 8}, counts);
    }

    @Test
    void knownModulesUseTheApprovedTier(){
        assertEquals(1, ModuleTiers.of(content.block("duo")));
        assertEquals(3, ModuleTiers.of(content.block("mass-driver")));
        assertEquals(4, ModuleTiers.of(content.block("surge-wall-large")));
        assertEquals(5, ModuleTiers.of(content.block("smite")));
        assertEquals(5, ModuleTiers.of(content.block("eruption-drill")));
    }

    @Test
    void unknownModulesFallBackToT1(){
        assertEquals(ModuleTiers.min, ModuleTiers.of(null));
        assertEquals("T3", ModuleTiers.label(3));
    }

    @Test
    void theCatalogueWiresTheTierFilterAndItsLabels() throws Exception{
        String dialog = Files.readString(Path.of("../../core/src/orbital/ui/dialogs/TurretLoadoutDialog.java"));
        assertTrue(dialog.contains("setTierFilter(value)"), "the T1-T5 buttons must change the tier filter");
        assertTrue(dialog.contains("ModuleTiers.of(turret) != tierFilter"), "turret cards must obey the tier");
        assertTrue(dialog.contains("ModuleTiers.hasTier(group, tierFilter)"), "combined weapons appear in every tier they define");
        assertTrue(dialog.contains("ModuleTiers.of(block) != tierFilter"), "support and wall cards must obey the tier");

        for(String locale : new String[]{"", "_pt_BR", "_pt_PT"}){
            String bundle = Files.readString(Path.of("../../core/assets/bundles/bundle" + locale + ".properties"));
            assertTrue(bundle.contains("turret.loadout.tier.all = "), "missing tier label in bundle" + locale);
            assertTrue(bundle.contains("turret.loadout.notier = "), "missing empty-tier message in bundle" + locale);
        }
    }

    @Test
    void nativeGroupsAppearInEveryTierTheyDefine(){
        WeaponModules.Group bullet = WeaponModules.groups().find(g -> g.key.equals("bullet"));
        assertNotNull(bullet);
        for(int tier = ModuleTiers.min; tier <= ModuleTiers.max; tier++){
            assertTrue(ModuleTiers.hasTier(bullet, tier), "bullet has a T" + tier + " definition");
        }
        WeaponModules.Group flame = WeaponModules.groups().find(g -> g.key.equals("flame"));
        assertNotNull(flame);
        assertFalse(ModuleTiers.hasTier(flame, 1));
        assertTrue(ModuleTiers.hasTier(flame, 2));
        assertFalse(ModuleTiers.hasTier(flame, 5));
    }
}

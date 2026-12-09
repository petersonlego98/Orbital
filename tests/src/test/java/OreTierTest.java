import orbital.content.*;
import orbital.game.SectorInfo;
import orbital.io.JsonIO;
import orbital.type.*;
import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Contrato do grau (T) da carga minerada: vem da quantidade, e no setor vira número. */
class OreTierTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void gradeFollowsTheMinedAmount(){
        assertEquals(1, OreTier.of(1));
        assertEquals(1, OreTier.of(4));
        assertEquals(2, OreTier.of(5));
        assertEquals(2, OreTier.of(9));
        assertEquals(3, OreTier.of(10));
        assertEquals(3, OreTier.of(19));
        assertEquals(4, OreTier.of(20));
        assertEquals(4, OreTier.of(39));
        assertEquals(5, OreTier.of(40));
        assertEquals(5, OreTier.of(79));
        assertEquals(6, OreTier.of(80));
        assertEquals(6, OreTier.of(5000));
    }

    @Test
    void gradeNeverLeavesTheScale(){
        assertEquals(OreTier.min, OreTier.of(0));
        assertEquals(OreTier.max, OreTier.of(Integer.MAX_VALUE));
        assertEquals("T1", OreTier.tierLabel(0));
        assertEquals("T6", OreTier.tierLabel(99));
    }

    @Test
    void labelCarriesTheOreNameAndTheGrade(){
        assertEquals(Items.copper.localizedName + " T1", OreTier.label(Items.copper, 2));
        assertEquals(Items.copper.localizedName + " T3", OreTier.label(Items.copper, 10));
        assertEquals(Items.petronio.localizedName + " T6", OreTier.label(Items.petronio, 120));
        assertEquals("", OreTier.label(null, 10));
    }

    @Test
    void rangesDescribeEachGrade(){
        assertEquals("1-4", OreTier.range(1));
        assertEquals("5-9", OreTier.range(2));
        assertEquals("10-19", OreTier.range(3));
        assertEquals("80+", OreTier.range(6));
        assertEquals(OreTier.lowerBound(4), 20);
        assertEquals(OreTier.upperBound(4), 39);
    }

    @Test
    void theSectorKeepsPlainCounts(){
        //the grade never becomes an item: the sector ledger only counts the ore itself
        ItemSeq seq = new ItemSeq();
        seq.add(Items.copper, 37);

        assertEquals(37, seq.get(Items.copper));
        assertEquals(1, seq.toSeq().size, "the load is a single entry, with no grade variant");
        assertFalse(Items.copper.name.contains("T"), "no tiered item exists for the ore");
    }

    @Test
    void cargoTooltipExistsInBothBundles() throws Exception{
        for(String file : new String[]{"bundles/bundle.properties", "bundles/bundle_pt_BR.properties"}){
            String content = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(file)), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(content.contains("hud.cargo.tip ="), "missing hud.cargo.tip in " + file);
        }
    }

    @Test
    void theUnitLabelAndTheHudUseTheTieredName() throws Exception{
        File unitType = source("core/src/orbital/type/UnitType.java");
        File hud = source("core/src/orbital/ui/fragments/HudFragment.java");
        assumeTrue(unitType != null && hud != null, "sources not reachable from this working directory");

        String unitText = java.nio.file.Files.readString(unitType.toPath());
        assertTrue(unitText.contains("OreTier.label(unit.item(), unit.stack.amount)"),
            "the unit draws the ore name with its grade");
        assertFalse(unitText.contains("unit.stack.amount + \"\""),
            "the bare amount must not come back above the unit");

        String hudText = java.nio.file.Files.readString(hud.toPath());
        assertTrue(hudText.contains("addCargoTable"), "the HUD shows the load of the selected unit");
        assertTrue(hudText.contains("OreTier.label(unit.item(), unit.stack().amount)"),
            "the HUD reads the same tiered name");
    }

    @Test
    void gradeValuesDoubleEachLevel(){
        assertEquals(1, OreTier.value(1));
        assertEquals(2, OreTier.value(2));
        assertEquals(4, OreTier.value(3));
        assertEquals(8, OreTier.value(4));
        assertEquals(16, OreTier.value(5));
        assertEquals(32, OreTier.value(6));
        assertEquals(1, OreTier.value(0), "out of range grades clamp to the lowest value");
        assertEquals(32, OreTier.value(99), "out of range grades clamp to the highest value");
        assertEquals(OreTier.value(4), OreTier.valueOf(20), "the T4 band prices a 20-item load");
    }

    @Test
    void sectorValueLedgerIsSeparateFromTheCount(){
        SectorInfo info = new SectorInfo();
        info.handleOreValue(Items.copper, 10, 3); //10 x 4
        info.handleOreValue(Items.copper, 2, 1); //2 x 1

        assertEquals(42, info.oreValue(Items.copper));
        assertEquals(0, info.items.get(Items.copper), "the physical stock stays a plain count");
        assertEquals(0, info.oreValue(Items.lead));

        info.handleOreValue(null, 5, 6);
        info.handleOreValue(Items.copper, 0, 6);
        assertEquals(42, info.oreValue(Items.copper), "null and empty batches are ignored");
    }

    @Test
    void oreValueSurvivesSectorInfoJson(){
        SectorInfo info = new SectorInfo();
        info.handleOreValue(Items.titanium, 3, 4); //3 x 8

        SectorInfo loaded = JsonIO.read(SectorInfo.class, JsonIO.write(info));
        assertEquals(24, loaded.oreValue(Items.titanium));
    }

    @Test
    void miningCreditsTheSectorValue() throws Exception{
        File miner = source("core/src/orbital/entities/comp/MinerComp.java");
        assumeTrue(miner != null, "sources not reachable from this working directory");
        String text = java.nio.file.Files.readString(miner.toPath());

        assertTrue(text.contains("handleOreValue(item, produced, OreTier.of(stack().amount + produced))"),
            "the mined batch must be priced by the grade the unit carries");
        assertTrue(text.contains("if(!net.client())"), "the value must be credited once, on the authority");
    }

    private static File source(String relative){
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return file;
        }
        return null;
    }
}

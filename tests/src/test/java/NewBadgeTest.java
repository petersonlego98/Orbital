import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Contracts for the golden blinking NEW tag on first constructions, level-1 modules and available evolutions. */
public class NewBadgeTest{

    @Test
    void badgeIsGoldenAndBlinksSlowly() throws Exception{
        String styles = read(source("core/src/orbital/ui/Styles.java"));

        assertTrue(styles.contains("public static Label newBadge()"), "missing shared NEW badge helper");
        assertTrue(styles.contains("Color.gold"), "the NEW tag must be golden");
        assertTrue(styles.contains("Math.sin(Time.time * 0.05)"), "the NEW tag must blink slowly (~2s period)");
    }

    @Test
    void constructionsAreFlaggedWhenAffordableAndNeverBuilt() throws Exception{
        String catalog = read(source("core/src/orbital/ui/dialogs/BuildCatalogDialog.java"));
        assertTrue(catalog.contains("GlobalInventory.canPay"), "catalog must check affordability with core plus global inventory");
        assertTrue(catalog.contains("placedBlockCount.get(block, 0) == 0"), "catalog NEW must mean first construction");
        assertTrue(catalog.contains("Styles.newBadge()"), "catalog entries need the NEW badge");
        assertTrue(catalog.contains("icon.setColor(Color.gray)"), "unaffordable constructions must dim until resources suffice");

        String classic = read(source("core/src/orbital/ui/fragments/PlacementFragment.java"));
        assertTrue(classic.contains("Styles.newBadge(() -> showNewBlock(block))"), "classic palette needs the dynamic NEW badge");
        assertTrue(classic.contains("showNewBlock"), "classic palette needs the first-construction affordability check");
    }

    @Test
    void levelOneModulesAndAvailableEvolutionsAreFlagged() throws Exception{
        String research = read(source("core/src/orbital/ui/dialogs/ResearchDialog.java"));
        assertTrue(research.contains("ModuleLevels.level(entry.key) == 1"), "level-1 module cards must show NEW");
        assertTrue(research.contains("Styles.newBadge()"), "module cards need the NEW badge");

        String evolution = read(source("core/src/orbital/ui/dialogs/BuildingEvolutionDialog.java"));
        //one card per block type: the badge follows the whole group's affordability
        String group = read(source("core/src/orbital/game/BuildingGroup.java"));
        assertTrue(evolution.contains("group.badge()"), "evolution NEW must follow the group's badge");
        assertTrue(group.contains("if(canEvolve()) return true;"), "the group badge follows the group upgrade cost");
        assertTrue(group.contains("factory.canLevelUp()"), "factory evolution NEW must follow canLevelUp");
        assertTrue(evolution.contains("Styles.newBadge()"), "evolution cards need the NEW badge");
    }

    @Test
    void firstLegacyLaunchPadIsFreeGreenAndLaunchesTheExpedition() throws Exception{
        String clock = read(source("core/src/orbital/game/ExpeditionClock.java"));
        assertTrue(clock.contains("padFreeUsed()"), "the free first pad needs its spent flag");
        assertTrue(clock.contains("launchExpedition"), "the pad must launch the expedition through the clock");
        assertTrue(clock.contains("control.playSector(origin, gier)"), "launching must enter the Gier sector");

        String catalog = read(source("core/src/orbital/ui/dialogs/BuildCatalogDialog.java"));
        assertTrue(catalog.contains("\"GRÁTIS\""), "the first pad must show GRÁTIS instead of NEW");
        assertTrue(catalog.contains("52ff52"), "the GRÁTIS tag must be green");
        assertTrue(catalog.contains("padFreeUsed()"), "the catalog must know the pad is free only once");

        String classic = read(source("core/src/orbital/ui/fragments/PlacementFragment.java"));
        assertTrue(classic.contains("\"GRÁTIS\""), "the classic palette must show GRÁTIS on the first pad");

        String logic = read(source("core/src/orbital/core/Logic.java"));
        assertTrue(logic.contains("usePadFree()"), "finishing the first pad must spend the free use");

        String pad = read(source("core/src/orbital/world/blocks/campaign/LaunchPad.java"));
        assertTrue(pad.contains("ExpeditionClock.launchExpedition"), "tapping the legacy pad must launch the expedition");

        String blocks = read(source("core/src/orbital/content/Blocks.java"));
        assertTrue(blocks.contains("alwaysUnlocked = true;"), "the legacy pad must be activated in the menu");
    }

    @Test
    void constructionInfoMenuOpensFromTheCatalogHeader() throws Exception{
        String catalog = read(source("core/src/orbital/ui/dialogs/BuildCatalogDialog.java"));
        assertTrue(!catalog.contains(".name(\"construction-info\")"),
            "the construction info menu button moved out of the catalogue header");

        assertTrue(catalog.contains("openConstructionInfo(block)"), "each card needs its own info button");
        assertTrue(catalog.contains("mobile ? 132f : 124f"), "cards grew so the info button fits");

        String research = read(source("core/src/orbital/ui/dialogs/ResearchDialog.java"));
        assertTrue(!research.contains("research.constructions.title"), "the Construções menu must leave the research screen");
        assertTrue(research.contains("research.modules.title"), "the Módulos title is a toggle button in the same menu");
        assertTrue(research.contains("building.level.evolution"), "the research menu hosts the Evolução das construções button");
        assertTrue(research.contains("setEvolutionMode"), "tapping the title buttons alternates the shown menu");
        assertTrue(research.contains("evo.renderList("), "the evolution toggle shows the construction evolution list");
        assertTrue(research.contains("evo.renderDetail("), "clicking a construction opens its evolution detail inside the research menu");

        String info = read(source("core/src/orbital/ui/dialogs/ConstructionInfoDialog.java"));
        assertTrue(info.contains("showBlock(Block block)"), "a card's info button must open the detail directly");
        assertTrue(info.contains("buildList()"), "the info menu needs its construction list");
        assertTrue(info.contains("buildDetail()"), "clicking a construction must open its detail");
        assertTrue(info.contains("buildInfo(infoBox, selected"), "the detail must reuse the in-game block info panel");
        assertTrue(info.contains("control.input.block = selected"), "placing from the detail must arm the block");
        assertTrue(info.contains("onBack.run()"), "Voltar from a card's detail returns to the build menu");
    }

    @Test
    void planetaryDrillReactivatesAndBattleRoyalePaysDaily() throws Exception{
        String drill = read(source("core/src/orbital/world/blocks/production/InterplanetaryDrill.java"));
        assertTrue(drill.contains("rechargeNearby()"), "the planetary drill must recharge nearby deposits");
        assertTrue(drill.contains("OreReserves.restore"), "the recharge must go through the finite-reserve API");

        String br = read(source("core/src/orbital/game/BattleRoyaleMode.java"));
        assertTrue(br.contains("claimDailyReward()"), "a finished battle royale must claim the daily reward");
        assertTrue(br.contains("br-daily-reward-date"), "the daily reward must be once-per-day");
    }

    private static String read(File file) throws Exception{
        assumeTrue(file != null, "sources not reachable from this working directory");
        return Files.readString(file.toPath());
    }

    /** @return a project source file, walking upward from the test working directory. */
    private static File source(String relative){
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return file;
        }
        return null;
    }
}

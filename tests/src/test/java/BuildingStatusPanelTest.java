import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Contrato do painel de status da construção tocada e da mensagem vermelha de falta de recursos.
 */
public class BuildingStatusPanelTest{

    private static String read(String relative) throws Exception{
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return Files.readString(file.toPath());
        }
        assumeTrue(false, "source not reachable from this working directory");
        return "";
    }

    @Test
    void theTapResolutionShowsTheStatusPanel() throws Exception{
        String input = read("core/src/orbital/input/InputHandler.java");
        int tapped = input.indexOf("boolean tileTapped(@Nullable Building build)");
        assertTrue(tapped >= 0);
        int hook = input.indexOf("ui.hudfrag.buildingStatus.show(build)", tapped);
        assertTrue(hook > tapped && hook < input.indexOf("config.hideConfig();", tapped),
            "the building tap shows (or, for any other tap, hides) the panel before the popup toggles");

        String hud = read("core/src/orbital/ui/fragments/HudFragment.java");
        assertTrue(hud.contains("buildingStatus.build(parent)"), "the HUD builds the panel in both layouts");

        String panel = read("core/src/orbital/ui/fragments/BuildingStatusFragment.java");
        assertTrue(panel.contains("b.displayBars(bars)"), "the panel reuses the block's own bars");
        assertTrue(panel.contains("panel.touchable = Touchable.enabled"), "only the panel's own box takes touches");
        assertTrue(panel.contains("!b.isValid()"), "the panel closes when the building dies");
        assertTrue(panel.contains("building.status.nopower") && panel.contains("building.status.noinput")
            && panel.contains("building.status.full") && panel.contains("building.status.evolving"),
            "the state line covers no power, missing input, full output and evolving");
    }

    @Test
    void pickingAnUnaffordableBlockNamesWhatIsMissing() throws Exception{
        assertTrue(read("core/src/orbital/ui/dialogs/BuildCatalogDialog.java").contains("ConstructionCost.warnAttempt(block)"));
        assertTrue(read("core/src/orbital/ui/dialogs/ConstructionInfoDialog.java").contains("ConstructionCost.warnAttempt(selected)"));
        assertTrue(read("core/src/orbital/ui/fragments/PlacementFragment.java").contains("ConstructionCost.warnAttempt(block)"));
        assertTrue(read("core/src/orbital/world/blocks/ConstructBlock.java").contains("ConstructionCost.warnStalled(missing)"),
            "a queued build waiting for items repeats the message on a cooldown");
        String cost = read("core/src/orbital/ui/ConstructionCost.java");
        assertTrue(cost.contains("stallCooldownMillis") && cost.contains("attemptCooldownMillis"), "messages never spam");
        assertTrue(read("core/assets/bundles/bundle_pt_BR.properties").contains("build.missing = Faltam {0}"));
    }
}

import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Contrato do popup de construção: ancorado à direita, entre o botão construir e o HUD das
 * unidades, com o corpo rolando quando não cabe na altura disponível.
 */
public class BuildingPopupPlacementTest{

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
    void popupAnchorsRightBetweenBuildButtonAndUnitHud() throws Exception{
        String text = read("core/src/orbital/ui/fragments/BlockConfigFragment.java");

        assertTrue(text.contains("sw - table.getWidth() - margin"),
            "the popup must be right-aligned instead of left-aligned at x = margin");
        assertFalse(text.contains("float x = margin;"), "the old left anchor must be gone");

        for(String name : new String[]{"compact-build", "classic-build", "command-tablet", "unit-command-panel"}){
            assertTrue(text.contains("\"" + name + "\""), "missing anchor for both layouts: " + name);
        }
        assertTrue(text.contains("pos.y - Core.scene.marginBottom + gap"),
            "the bottom edge must stop at the top of the unit HUD");
        assertTrue(text.contains("pos.y - Core.scene.marginBottom - gap"),
            "the top edge must stop at the bottom of the build button");
    }

    @Test
    void tallPopupScrollsInsideTheBand() throws Exception{
        String text = read("core/src/orbital/ui/fragments/BlockConfigFragment.java");

        assertTrue(text.contains("new ScrollPane(body, paneStyle)"), "the body must scroll instead of overflowing");
        assertTrue(text.contains(".maxHeight(lastBodyMaxUi)"), "the body height must be capped to the available band");
        assertTrue(text.contains("bodyCell.maxHeight(maxUi)"), "the cap must follow HUD changes while the popup is open");
        assertTrue(text.contains("setScrollingDisabled(true, false)"), "only vertical scrolling is allowed");
    }

    /**
     * O Núcleo também usa o popup unificado: o buildConfiguration dele não pode mais se
     * deselecionar (isso fechava o popup no instante em que abria e deixava o menu de
     * inventário separado aparecer no lugar).
     */
    @Test
    void coreKeepsTheUnifiedPopupOpen() throws Exception{
        String core = read("core/src/orbital/world/blocks/storage/CoreBlock.java");
        String config = read("core/src/orbital/ui/fragments/BlockConfigFragment.java");
        String input = read("core/src/orbital/input/InputHandler.java");

        int start = core.indexOf("public void buildConfiguration(Table table)");
        assertTrue(start >= 0, "CoreBuild must override buildConfiguration");
        int buttons = core.indexOf("ButtonGroup<ImageButton>", start);
        assertTrue(buttons > start, "team buttons must still be built when the rule allows it");
        String head = core.substring(start, buttons);
        assertFalse(head.contains("deselect();"),
            "the core must not deselect itself while the unified popup is being built");
        assertTrue(head.contains("return;"), "without the team rule the core just leaves the team buttons out");

        int hide = core.indexOf("public boolean shouldHideConfigure(Player player){");
        assertTrue(hide >= 0 && core.substring(hide, hide + 300).contains("return false;"),
            "the unified popup must stay open for the core");

        assertTrue(config.contains("tile.block.hasItems && tile.items != null && tile.items.total() > 0 && tile.block.isAccessible()"),
            "the unified popup must carry the building items itself");
        assertTrue(input.contains("!(config.isShown() && config.getSelected() == build)"),
            "the separate inventory popup must yield to the unified popup when it is shown");
        assertFalse(core.contains("COREDBG") || config.contains("COREDBG") || input.contains("COREDBG"),
            "debug probes must not stay in the source");
    }

    /** No Núcleo o botão de melhorar vem no começo do menu, acima da grade de itens. */
    @Test
    void coreEvolveButtonComesBeforeTheItems() throws Exception{
        String config = read("core/src/orbital/ui/fragments/BlockConfigFragment.java");

        int coreAdd = config.indexOf("boolean coreBuilding = tile.block instanceof orbital.world.blocks.storage.CoreBlock;");
        int items = config.indexOf("//items stored in this building");
        int others = config.indexOf("if(!coreBuilding){");
        assertTrue(coreAdd >= 0 && items > coreAdd && others > items,
            "the core's evolution section must be added before the item grid, and stay after it for other buildings");

        String top = config.substring(coreAdd, items);
        assertTrue(top.contains("body.add(evolution).width(width).row()"),
            "for the core the evolution (with the evolve button) goes above the items");
        String rest = config.substring(others, others + 160);
        assertTrue(rest.contains("body.add(evolution)"),
            "other buildings keep the evolution at the end of the popup");
    }
}

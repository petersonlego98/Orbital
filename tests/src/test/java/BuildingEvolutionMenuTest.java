import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Contrato do menu de evolução das construções: o retângulo inteiro do card abre o detalhe e o
 * detalhe segue o padrão do menu de evolução dos módulos.
 */
public class BuildingEvolutionMenuTest{

    /** @return a project source file, walking upward from the test working directory. */
    private static File source(String relative){
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return file;
        }
        return null;
    }

    private static String read(String relative) throws Exception{
        File src = source(relative);
        assumeTrue(src != null, "source not reachable from this working directory");
        return Files.readString(src.toPath());
    }

    @Test
    void theWholeCardRectangleOpensTheBuilding() throws Exception{
        String text = read("core/src/orbital/ui/dialogs/BuildingEvolutionDialog.java");

        assertTrue(text.contains("card.touchable = Touchable.childrenOnly"),
            "the whole card must be touchable, not only its icon");
        assertTrue(text.contains("new Stack()"), "an invisible layer must cover the whole card");
        assertTrue(text.contains("stack.add(hit)"), "the hit layer sits above the card");
        assertFalse(text.contains("ImageButton"),
            "no small icon button: the rectangle itself is the click area");
    }

    @Test
    void theBuildingDetailFollowsTheModuleMenuStandard() throws Exception{
        String text = read("core/src/orbital/ui/dialogs/BuildingEvolutionDialog.java");

        assertTrue(text.contains("cont.background(TurretLoadoutDialog.tinted(Tex.pane, ResearchDialog.panel))"),
            "the screen background follows the module menu");
        assertTrue(text.contains("ResearchDialog.framed("), "the boxes use the module menu's frame");
        assertTrue(text.contains("ResearchDialog.cardBg"), "cards and boxes share the module background");
        assertTrue(text.contains("head.add(icon).size(72f)"), "the detail head shows the building icon");
        assertTrue(text.contains("new Label(this::gainText)"), "the head shows the next-level gain in green");
        assertTrue(text.contains("statGains()"), "stat rows show the green gain values");
        assertTrue(text.contains("@research.detail.requirements"), "the upgrade box lists the items");
        assertTrue(text.contains("research.modules.upgrade"), "the action label matches the module menu");
        assertTrue(text.contains("hit.addListener(new ElementGestureListener()"),
            "the whole upgrade box is the button");
    }

    @Test
    void theEvolutionMenuKeepsTheHeaderCloseAndEscape() throws Exception{
        String text = read("core/src/orbital/ui/dialogs/BuildingEvolutionDialog.java");

        assertTrue(text.contains("header.button(Icon.cancel"), "close stays in the menu header");
        assertTrue(text.contains("addCloseListener()"), "Escape/back closes the menu");
        assertFalse(text.contains("buttons.button(\"@back\""), "no Back button in the footer");
    }

    @Test
    void theMenuShowsUpToThreeEvolutionsInProgress() throws Exception{
        String text = read("core/src/orbital/ui/dialogs/BuildingEvolutionDialog.java");

        assertTrue(text.contains("refreshActive(groups)"), "the list needs the active evolution strip");
        assertTrue(text.contains("group.evolvingCount > 0"), "only block types with a running timer join the strip");
        assertTrue(text.contains("shown++ >= 3"), "the strip shows at most three block types, like the module menu");
        assertTrue(text.contains("research.modules.upgrading"), "the strip reuses the module menu's upgrading label");
        assertTrue(text.contains("building.level.evolving.none"), "an empty strip says that no building is evolving");
        assertTrue(text.contains("sample.evolutionProgress()"), "the bar follows the running evolution");
        assertTrue(text.contains("Math.max(0f, sample.evolveDuration - sample.evolveTimer)"),
            "the bar label shows the remaining time");
    }

    @Test
    void theMenuShowsOneCardPerBlockTypeAndEvolvesTheGroup() throws Exception{
        String text = read("core/src/orbital/ui/dialogs/BuildingEvolutionDialog.java");

        assertTrue(text.contains("BuildingGroup.collect(player.team())"), "cards come from one group per block type");
        assertTrue(text.contains("buildingCard(BuildingGroup group)"), "a card represents a whole group");
        assertTrue(text.contains("\\u00d7\" + group.count()"), "the card shows how many copies the group has");
        assertTrue(text.contains("building.level.range"), "mixed levels show the range");
        assertTrue(text.contains("group.evolve()"), "the upgrade box evolves the whole group at once");
        assertFalse(text.contains("BuildingLevels.upgrade(selected"), "no single-building upgrade from the menu");
        assertFalse(text.contains("for(Building build : Groups.build)"), "the dialog does not scan the map itself");
        assertTrue(text.contains("refreshTicks"), "the open screen refreshes on a timer, not every frame");
        assertTrue(text.contains("ConstructionCost.missingText(group.missing())"), "the detail names what is missing in red");
    }
}
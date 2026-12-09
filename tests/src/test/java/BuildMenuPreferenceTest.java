import arc.*;
import orbital.ui.*;
import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Checks the opt-in preference for the classic fixed construction menu. */
public class BuildMenuPreferenceTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @AfterEach
    void clearPreference(){
        Core.settings.remove(BuildMenuPreference.oldMenuKey);
    }

    @Test
    void classicMenuIsDisabledByDefault(){
        Core.settings.remove(BuildMenuPreference.oldMenuKey);

        assertFalse(BuildMenuPreference.oldMenuEnabled(),
            "the classic fixed construction menu must be disabled by default");
    }

    @Test
    void classicMenuCanBeEnabled(){
        Core.settings.put(BuildMenuPreference.oldMenuKey, true);
        assertTrue(BuildMenuPreference.oldMenuEnabled());

        Core.settings.put(BuildMenuPreference.oldMenuKey, false);
        assertFalse(BuildMenuPreference.oldMenuEnabled());
    }

    @Test
    void theNewBuildMenuFollowsTheModuleMenuClosePattern() throws Exception{
        File src = source("core/src/orbital/ui/dialogs/BuildCatalogDialog.java");
        assumeTrue(src != null, "build menu source not reachable from this working directory");
        String text = java.nio.file.Files.readString(src.toPath());

        assertTrue(text.contains("header.button(Icon.cancel"), "close stays in the menu header");
        assertTrue(text.contains("addCloseListener()"), "Escape/back closes the menu");
        assertFalse(text.contains("buttons.button(\"@back\""), "no Back button in the footer");
        assertFalse(text.contains("buttons.button(Icon.cancel"), "no X button in the footer");
        assertTrue(text.contains("control.input.block ="), "picking a block arms the build tool");
        assertTrue(text.contains("block.category != category"), "the icons must actually filter the grid");
        assertFalse(text.contains("button.update(() -> button.setChecked"),
            "per-frame checks make the pane jitter while scrolling");
    }

    @Test
    void theBuildMenuFiltersCategoriesShowsNamesAndOpensEvolution() throws Exception{
        File src = source("core/src/orbital/ui/dialogs/BuildCatalogDialog.java");
        assumeTrue(src != null, "build menu source not reachable from this working directory");
        String text = java.nio.file.Files.readString(src.toPath());

        assertTrue(text.contains("cat == Category.turret || cat == Category.defense || cat == Category.distribution"),
            "empty turrets, walls and hidden distribution must not get filter buttons");
        assertTrue(text.contains("Category category = Category.power"), "power must be the opening category");
        assertTrue(text.contains("filter.label("), "filter buttons must show the category name");
        assertTrue(text.contains("entry.label("), "buildings must show their name under the icon");
        assertTrue(text.contains("this::openEvolution"), "the header must open construction evolution");
        assertTrue(text.contains("fontScale(0.6f)"), "category and block names use the compact 0.6x font");
        assertTrue(text.contains("padBottom(10f)"), "the search field must not overlap the pane");
        assertTrue(text.contains("height(38f)"), "category cards need room for two lines");
        assertTrue(text.contains("width(122f)"), "the label must not inherit the icon column width");
        assertTrue(text.contains("paneStyle.vScroll = null"), "the visible scrollbar must be removed");
        assertTrue(text.contains("% 3 == 0) cats.row()"), "filters use three per row");
        assertTrue(text.contains(".replace(\"/\", \"\\n\")"), "the crafting category must split Entrada/Saída");
        assertTrue(text.contains("filter.addListener(new ClickListener()"), "the whole category card must be clickable");
        assertTrue(text.contains("entry.addListener(new ClickListener()"), "the whole build card must be clickable");
        assertTrue(text.contains("private static Drawable border(Color color)"), "cards must have a frame");
    }

    @Test
    void evolutionKeysExistInBothBundles() throws Exception{
        String[] files = {"bundles/bundle.properties", "bundles/bundle_pt_BR.properties"};
        String[] keys = {"building.level.evolution", "building.level.none", "building.level.evolving"};

        for(String file : files){
            String content = java.nio.file.Files.readString(Path.of(file));
            for(String key : keys){
                assertTrue(content.contains("\n" + key + " =") || content.startsWith(key + " ="),
                    "missing " + key + " in " + file);
            }
        }
    }

    @Test
    void thePortugueseMenuKeysExistInTheEuropeanBundle() throws Exception{
        String content = java.nio.file.Files.readString(Path.of("bundles/bundle_pt_PT.properties"));
        String[] keys = {
            "settings.constructions", "category.production", "category.liquid",
            "category.units", "category.effect", "category.logic",
            "building.level.evolution", "building.level.evolving", "building.level.none", "loading"
        };
        for(String key : keys){
            assertTrue(content.contains("\n" + key + " =") || content.startsWith(key + " ="),
                "missing " + key + " in bundle_pt_PT.properties");
        }
        assertTrue(content.contains("loading = A carregar..."),
            "the loading line is drawn with a plain font and must not contain [accent] tags");
    }

    @Test
    void theInterplanetaryAcceleratorWasRenamedInEveryLocale() throws Exception{
        String[] files = {
            "bundles/bundle.properties", "bundles/bundle_pt_BR.properties",
            "bundles/bundle_pt_PT.properties", "bundles/bundle_es.properties"
        };
        for(String file : files){
            String content = java.nio.file.Files.readString(Path.of(file));
            assertTrue(content.contains("block.interplanetary-accelerator.name = Broca Planetária"),
                "missing renamed accelerator in " + file);
        }
    }

    @Test
    void theLaunchPadsAreNamedExpedition() throws Exception{
        String[] files = {
            "bundles/bundle.properties", "bundles/bundle_pt_BR.properties"
        };
        for(String file : files){
            String content = java.nio.file.Files.readString(Path.of(file));
            assertTrue(content.contains("block.launch-pad.name = Expedição"),
                "missing expedition name for the legacy launch pad in " + file);
            assertTrue(content.contains("block.advanced-launch-pad.name = Expedição"),
                "missing expedition name for the advanced launch pad in " + file);
        }
    }

    @Test
    void theClassicPaletteIsHiddenOnTheCompactHud() throws Exception{
        File src = source("core/src/orbital/ui/fragments/PlacementFragment.java");
        assumeTrue(src != null, "palette source not reachable from this working directory");
        String text = java.nio.file.Files.readString(src.toPath());

        assertTrue(text.contains("!HudFragment.compactHudActive() && BuildMenuPreference.oldMenuEnabled()"),
            "the classic palette must not open under the new compact build menu");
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

    @Test
    void preferenceTextExistsInBothBundles() throws Exception{
        String[] files = {"bundles/bundle.properties", "bundles/bundle_pt_BR.properties"};
        String[] keys = {
            "setting.oldbuildmenu.name", "setting.oldbuildmenu.description",
            "settings.constructions", "category.production", "category.liquid",
            "category.units", "category.effect", "category.logic"
        };

        for(String file : files){
            String content = java.nio.file.Files.readString(Path.of(file));
            for(String key : keys){
                assertTrue(content.contains("\n" + key + " =") || content.startsWith(key + " ="),
                    "missing " + key + " in " + file);
            }
        }
    }
}

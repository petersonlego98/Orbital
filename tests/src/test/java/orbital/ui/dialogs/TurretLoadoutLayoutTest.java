package orbital.ui.dialogs;

import arc.scene.Element;
import arc.scene.ui.layout.Table;
import org.junit.jupiter.api.Test;

import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class TurretLoadoutLayoutTest{
    @Test
    void entireTileIsClickableWithoutTakingOverChildButtons(){
        Table tile = new Table();
        tile.setSize(120f, 100f);
        Element info = new Element();
        info.setBounds(90f, 70f, 25f, 25f);
        tile.addChild(info);
        assertNull(tile.hit(1f, 1f, true));

        TurretLoadoutLayout.clickable(tile, () -> {});
        for(int x = 0; x < 120; x++){
            for(int y = 0; y < 100; y++){
                boolean overInfo = x >= 90 && x < 115 && y >= 70 && y < 95;
                assertSame(overInfo ? info : tile, tile.hit(x, y, true));
            }
        }
        assertNull(tile.hit(-1f, 50f, true));
        assertNull(tile.hit(120f, 50f, true));
        assertNull(tile.hit(60f, 100f, true));
    }

    @Test
    void narrowOrPortraitWindowsUsePages(){
        assertTrue(TurretLoadoutLayout.separatePages(390f, true));
        assertTrue(TurretLoadoutLayout.separatePages(900f, true));
        assertTrue(TurretLoadoutLayout.separatePages(650f, false));
        assertFalse(TurretLoadoutLayout.separatePages(900f, false));
        assertFalse(TurretLoadoutLayout.separatePages(1600f, false));
    }

    @Test
    void slotsAndCardsFitAfterPaddingAndScrollbars(){
        for(float width : new float[]{320f, 360f, 500f, 720f, 870f, 960f, 1280f, 1600f, 1920f, 2560f}){
            float scale = Math.max(1f, Math.min(1.9f, width / 1100f));
            boolean pages = TurretLoadoutLayout.separatePages(width, false);
            float rail = pages ? width - 44f : TurretLoadoutLayout.railWidth(width, scale);
            float cards = pages ? width - 44f : width - rail - 78f;
            checkRow(rail - 16f, 96f * scale);
            checkRow(cards - 12f, 104f * scale);
        }
    }

    private static void checkRow(float available, float minimum){
        int columns = TurretLoadoutLayout.columns(available, minimum);
        float cell = TurretLoadoutLayout.cellWidth(available, columns, 6f);
        assertTrue(columns >= 1 && columns <= 8);
        assertTrue(cell >= minimum - 7f);
        assertTrue(columns * (cell + 6f) <= available);
    }

    @Test
    void pageLabelsAreLocalized(){
        for(String language : List.of("", "_pt_BR", "_pt_PT")){
            Properties bundle = new Properties();
            try(var reader = Files.newBufferedReader(Path.of("../../core/assets/bundles/bundle" + language + ".properties"))){
                bundle.load(reader);
            }catch(java.io.IOException e){
                throw new AssertionError(e);
            }
            for(String key : List.of("catalogue", "equipped", "dorsal", "armor", "capacity", "empty", "locked",
                "help", "cargo", "tank")){
                assertFalse(bundle.getProperty("turret.loadout." + key, "").isBlank(), language + " " + key);
            }
        }
    }
}

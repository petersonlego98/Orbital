import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Contrato da remoção definitiva de radar e mina de choque, e da volta da carga de unidades. */
class RemovedStructuresTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void cargoRadarAndShockMineAreGone(){
        assertNull(content.block("radar"));
        assertNull(content.block("shock-mine"));
    }

    @Test
    void unitCargoIsBuildableAgain(){
        //the cargo line is back in the build menu and always unlocked
        for(String name : new String[]{"unit-cargo-loader", "unit-cargo-unload-point"}){
            var block = content.block(name);
            assertNotNull(block, name + " must exist");
            assertTrue(block.isVisible(), name + " must be in the build menu");
            assertTrue(block.alwaysUnlocked, name + " must be unlocked for the player");
        }
        assertEquals(3, content.block("unit-cargo-loader").size);
        assertEquals(2, content.block("unit-cargo-unload-point").size);
    }

    @Test
    void interplanetaryDrillReplacedTheAccelerator(){
        //same content id, drill logic and name; the old planet drill and accelerator class are gone
        assertNotNull(content.block("interplanetary-accelerator"));
        assertNull(content.block("planet-drill"));
    }
}

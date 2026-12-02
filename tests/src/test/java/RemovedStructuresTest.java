import org.junit.jupiter.api.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/** Contrato da remoção definitiva de carga de unidades, radar e mina de choque. */
class RemovedStructuresTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void cargoRadarAndShockMineAreGone(){
        assertNull(content.block("unit-cargo-loader"));
        assertNull(content.block("unit-cargo-unload-point"));
        assertNull(content.block("radar"));
        assertNull(content.block("shock-mine"));
    }

    @Test
    void interplanetaryDrillReplacedTheAccelerator(){
        //same content id, drill logic and name; the old planet drill and accelerator class are gone
        assertNotNull(content.block("interplanetary-accelerator"));
        assertNull(content.block("planet-drill"));
    }
}

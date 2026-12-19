import arc.files.Fi;
import orbital.io.MapIO;
import org.junit.jupiter.api.*;
import java.util.ArrayList;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class MapPreviewStabilityTest{
    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test void canPreviewEveryBundledMapWithoutReplacingTheWorld(){
        Fi folder = new Fi("maps");
        var files = folder.findAll(f -> f.extEquals("msav"));
        assertTrue(files.size > 0, folder.absolutePath());
        var errors = new ArrayList<String>();
        var tiles = world.tiles;
        for(Fi file : files){
            try{
                var map = MapIO.createMap(file, false);
                var pix = MapIO.generatePreview(map);
                try{
                    assertEquals(map.width, pix.width);
                    assertEquals(map.height, pix.height);
                }finally{
                    pix.dispose();
                }
            }catch(Exception e){
                Throwable cause = e;
                while(cause.getCause() != null) cause = cause.getCause();
                errors.add(file.path() + " " + cause);
            }
            assertSame(tiles, world.tiles);
        }
        System.out.println("Bundled map previews " + files.size + " failed " + errors.size());
        assertTrue(errors.isEmpty(), () -> String.join("\n", errors));
    }
}

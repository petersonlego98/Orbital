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

    @Test void earlyRockDecodeIsSharedAndReleasedOnCampaignExit(){
        var previous = mainExecutor;
        var queue = new java.util.concurrent.LinkedBlockingQueue<Runnable>();
        var pool = new java.util.concurrent.ThreadPoolExecutor(1, 1, 0L, java.util.concurrent.TimeUnit.SECONDS, queue){
            @Override public void execute(Runnable work){
                queue.add(work);
            }
        };
        try{
            mainExecutor = pool;
            orbital.graphics.g3d.ScenePreparation.clear();
            orbital.graphics.g3d.ScenePreparation.update(orbital.content.Planets.lumen);
            orbital.graphics.g3d.ScenePreparation.update(orbital.content.Planets.qatia);
            assertEquals(1, queue.size());
            orbital.graphics.g3d.ScenePreparation.update(null);
            queue.remove().run();
            orbital.graphics.g3d.ScenePreparation.update(orbital.content.Planets.lumen);
            assertEquals(1, queue.size());
            queue.remove().run();
            orbital.graphics.g3d.ScenePreparation.update(null);
            assertTrue(queue.isEmpty());
        }finally{
            orbital.graphics.g3d.ScenePreparation.clear();
            mainExecutor = previous;
            pool.shutdownNow();
        }
    }

    @Test void packagedPreviewsMatchDefaultMapMetadataAndRejectCustomMaps() throws Exception{
        var defaults = maps.defaultMaps();
        assertEquals(18, defaults.size);
        for(var original : defaults){
            var map = MapIO.createMap(original.file, false);
            var preview = orbital.maps.BundledPreview.read(map);
            assertNotNull(preview, original.file.path());
            try{
                assertEquals(map.width, preview.width);
                assertEquals(map.height, preview.height);
                var reference = MapIO.createMap(original.file, false);
                MapIO.generatePreview(reference).dispose();
                assertEquals(reference.spawns, map.spawns);
                assertEquals(reference.teams.size, map.teams.size);
                var it = reference.teams.iterator();
                while(it.hasNext) assertTrue(map.teams.contains(it.next()));
            }finally{
                preview.dispose();
            }
            assertNull(orbital.maps.BundledPreview.read(MapIO.createMap(original.file, true)));
            map.width++;
            assertNull(orbital.maps.BundledPreview.read(map));
        }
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

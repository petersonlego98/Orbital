package orbital.graphics;

import arc.assets.AssetDescriptor;
import arc.graphics.*;
import arc.struct.Seq;
import arc.util.ArcNativesLoader;
import java.util.ArrayDeque;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class StartupAtlasTest{
    @BeforeAll static void natives(){
        ArcNativesLoader.load();
    }

    @Test void firstPageUsesExactPath(){
        var mode = StartupAtlas.Upload.firstPage;
        assertTrue(mode.usesRows("sprites/sprites.png"));
        assertFalse(mode.usesRows("sprites/fallback/sprites.png"));
        assertFalse(mode.usesRows("other/sprites.png"));
        for(int i = 2; i <= 5; i++) assertFalse(mode.usesRows("sprites/sprites" + i + ".png"));
    }

    @Test void bothLargePagesUseRows(){
        var mode = StartupAtlas.Upload.largePages;
        assertTrue(mode.usesRows("sprites/sprites.png"));
        assertTrue(mode.usesRows("sprites/sprites4.png"));
        for(int i : new int[]{2, 3, 5}) assertFalse(mode.usesRows("sprites/sprites" + i + ".png"));
    }

    @Test void uploadControls(){
        for(String path : new String[]{StartupAtlas.first, StartupAtlas.last}){
            assertFalse(StartupAtlas.Upload.arc.usesRows(path));
            assertTrue(StartupAtlas.Upload.allPages.usesRows(path));
        }
    }

    @Test void batchesCoverEveryRow(){
        Pixmap pixels = new Pixmap(4096, 129);
        try{
            pixels.pixels.position(3);
            int[] next = {0};
            AtlasStorage.batches(pixels, (y, height, data) -> {
                assertEquals(next[0], y);
                assertEquals(y == 128 ? 1 : 64, height);
                assertEquals(4096 * height * 4, data.remaining());
                assertTrue(data.isDirect());
                data.put(0, (byte)(y + 1));
                assertEquals((byte)(y + 1), pixels.pixels.get(y * 4096 * 4));
                next[0] += height;
            });
            assertEquals(129, next[0]);
            assertEquals(3, pixels.pixels.position());
        }finally{
            pixels.dispose();
        }
    }

    @Test void storageOwnsPixels(){
        Pixmap pixels = new Pixmap(4, 2);
        var data = new AtlasStorage(null, pixels, true);
        data.prepare();
        assertTrue(data.isCustom());
        assertTrue(data.useMipMaps());
        assertSame(pixels, data.consumePixmap());
        assertTrue(data.disposePixmap());
        pixels.dispose();
    }

    @Test void resourceLimits(){
        assertTrue(StartupAtlas.eligible(3500, 768, 4, false));
        assertFalse(StartupAtlas.eligible(3499, 768, 4, false));
        assertFalse(StartupAtlas.eligible(4096, 767, 4, false));
        assertFalse(StartupAtlas.eligible(4096, 1024, 3, false));
        assertFalse(StartupAtlas.eligible(4096, 1024, 4, true));
    }

    @Test void reordersOnlyKnownPagesAndRetainsDescriptors(){
        var a = new AssetDescriptor<>(StartupAtlas.first, Texture.class);
        var b = new AssetDescriptor<>(StartupAtlas.last, Texture.class);
        var c = new AssetDescriptor<>("other.png", Texture.class);
        Seq<AssetDescriptor> pages = new Seq<>();
        pages.add(a);
        pages.add(c);
        StartupAtlas.order(pages);
        assertSame(a, pages.first());
        pages.add(b);
        StartupAtlas.order(pages);
        assertSame(a, pages.pop());
        assertSame(c, pages.pop());
        assertSame(b, pages.pop());
    }

    @Test void onePageOneOwner(){
        var jobs = new ArrayDeque<Runnable>();
        var slot = new AtlasPageQueue();
        slot.submit("first", jobs::add, () -> new Pixmap(2, 2));
        slot.submit("second", jobs::add, () -> fail("second queued"));
        assertEquals(1, jobs.size());
        assertNull(slot.take("wrong"));
        jobs.remove().run();
        var page = slot.take("first");
        assertNotNull(page);
        slot.close();
        assertNull(slot.take("first"));
        assertFalse(page.isDisposed());
        page.dispose();
    }

    @Test void shutdownDisposesLateImageAndPreventsResubmission(){
        var jobs = new ArrayDeque<Runnable>();
        var slot = new AtlasPageQueue();
        var pixels = new Pixmap(1, 1);
        slot.submit("first", jobs::add, () -> pixels);
        slot.close();
        jobs.remove().run();
        assertTrue(pixels.isDisposed());
        slot.submit("second", jobs::add, () -> null);
        assertTrue(jobs.isEmpty());
    }

    @Test void failedOrRejectedDecodeFallsBack(){
        var slot = new AtlasPageQueue();
        slot.submit("first", job -> { throw new RejectedExecutionException(); }, () -> null);
        assertNull(slot.take("first"));
        slot.submit("second", Runnable::run, () -> { throw new IllegalStateException("test"); });
        assertNull(slot.take("second"));
        slot.close();
    }
}

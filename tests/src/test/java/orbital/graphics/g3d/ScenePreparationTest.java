package orbital.graphics.g3d;

import arc.graphics.Color;
import orbital.content.WorldBiome;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ScenePreparationTest{
    @Test void menuMapPassesRespectCooldownAndFinish(){
        var order = "target starMesh surface planetMesh planet corona ring portal release".split(" ");
        for(int i = 0; i < order.length; i++){
            if(i > 0) assertNull(MenuMapPasses.due(false, i, 99, 100));
            assertEquals(order[i], MenuMapPasses.due(false, i, 100, 100).name());
        }
        assertNull(MenuMapPasses.due(false, order.length, 500, 100));
    }

    @Test void groupedMenuRetainsOriginalOrder(){
        var order = "surface planet corona portal".split(" ");
        for(int i = 0; i < order.length; i++){
            assertEquals(order[i], MenuMapPasses.due(true, i, 100, 100).name());
        }
        assertNull(MenuMapPasses.due(true, 4, 500, 100));
    }

    @Test void menuPreparationReportsMaximaAndClears(){
        var times = new MenuPrepTimes();
        times.begin(0);
        times.record(5000);
        times.record(2000);
        times.select(MenuPrepTimes.Stage.ring);
        times.record(7000);
        assertTrue(times.report().contains(" rock=5 "));
        assertTrue(times.report().contains(" ring=7 "));
        assertEquals(7000, times.peak());
        times.clear();
        assertEquals(0, times.peak());
        assertTrue(times.report().contains(" ring=0 "));
    }

    @Test void portalDecodeWorksOffThreadAndKeepsTextureCoordinates(){
        var old = arc.Core.files;
        try{
            arc.Core.files = new arc.mock.MockFiles(){
                @Override public arc.files.Fi internal(String path){ return new arc.files.Fi(path); }
            };
            var job = CompletableFuture.supplyAsync(() -> new ModelGeometry("portal", 1f, 1f));
            var scaled = new ModelGeometry("portal", .5f, .25f);
            var original = job.join();
            assertTrue(original.count > 0);
            assertEquals(original.count * 9, original.vertices.length);
            assertArrayEquals(original.top, scaled.top);
            for(int i = 0; i < original.vertices.length; i++){
                float scale = i % 9 == 6 ? .5f : i % 9 == 7 ? .25f : 1f;
                assertEquals(original.vertices[i] * scale, scaled.vertices[i]);
            }
        }finally{
            arc.Core.files = old;
        }
    }

    @Test void departureNeverWaitsPastFadeOrReopensOnClockRewind(){
        var window = new DepartureWindow();
        assertTrue(window.allows(0, 4, 0));
        assertTrue(window.allows(.15f, 4, 150_000_000));
        assertFalse(window.allows(.2f, 4, 160_000_000));
        assertFalse(window.allows(0, 4, 170_000_000));
        assertFalse(new DepartureWindow().allows(1, 6, 0));
    }

    @Test void pausedDepartureHasAWallClockLimit(){
        var window = new DepartureWindow();
        assertTrue(window.allows(0, 6, 100));
        assertFalse(window.allows(0, 6, 250_000_100L));
        assertFalse(new DepartureWindow().allows(0, 0, 0));
    }

    @Test void immediateMapPollsOneJobAndConsumesOnlyOnce(){
        var content = orbital.Vars.content;
        var executor = orbital.Vars.mainExecutor;
        var queue = new java.util.concurrent.LinkedBlockingQueue<Runnable>();
        var pool = new java.util.concurrent.ThreadPoolExecutor(1, 1, 0L, java.util.concurrent.TimeUnit.SECONDS, queue){
            @Override public void execute(Runnable work){
                if(isShutdown()) throw new java.util.concurrent.RejectedExecutionException();
                queue.add(work);
            }
        };
        try{
            orbital.Vars.content = new orbital.core.ContentLoader();
            orbital.Vars.mainExecutor = pool;
            var planet = new orbital.type.Planet("early-map", null, .33f);
            var moon = new LunarMesh(planet, 7, Color.gray);
            var other = new LunarMesh(planet, 8, Color.gray);
            planet.mesh = moon;
            CampaignGeometry.reset(planet);
            assertFalse(CampaignGeometry.defer(other));
            assertTrue(CampaignGeometry.defer(moon));
            assertTrue(CampaignGeometry.defer(moon));
            assertEquals(1, queue.size());
            assertNull(CampaignGeometry.take(moon));
            queue.remove().run();
            assertFalse(CampaignGeometry.defer(moon));
            assertNull(CampaignGeometry.take(other));
            assertNotNull(CampaignGeometry.take(moon));
            assertNull(CampaignGeometry.take(moon));
            assertFalse(CampaignGeometry.defer(moon));
            assertTrue(queue.isEmpty());

            CampaignGeometry.reset(planet);
            assertTrue(CampaignGeometry.defer(moon));
            CampaignGeometry.reset(null);
            queue.remove().run();
            assertFalse(CampaignGeometry.defer(moon));
            assertNull(CampaignGeometry.take(moon));

            MapGeometry.clear();
            assertTrue(MapGeometry.defer(moon));
            assertTrue(MapGeometry.defer(other));
            assertEquals(1, queue.size());
            queue.remove().run();
            assertNull(MapGeometry.take(other));
            assertTrue(MapGeometry.defer(other));
            assertNull(MapGeometry.take(moon));
            queue.remove().run();
            assertFalse(MapGeometry.defer(other));
            assertNotNull(MapGeometry.take(other));
            assertNull(MapGeometry.take(other));
            assertTrue(MapGeometry.defer(moon));
            MapGeometry.clear();
            queue.remove().run();
            assertNull(MapGeometry.take(moon));

            pool.shutdown();
            assertFalse(MapGeometry.defer(moon));
            CampaignGeometry.reset(planet);
            assertFalse(CampaignGeometry.defer(moon));
            assertTrue(CampaignGeometry.finished());
        }finally{
            CampaignGeometry.reset(null);
            orbital.Vars.content = content;
            orbital.Vars.mainExecutor = executor;
            MapGeometry.clear();
            pool.shutdownNow();
        }
    }

    private void compare(LunarGeometry.Surface source, LunarGeometry.Surface copy, float radius, int rows){
        var task = CompletableFuture.supplyAsync(() -> new LunarGeometry(copy, radius, rows));
        var direct = new LunarGeometry(source, radius, rows);
        var prepared = task.join();
        assertArrayEquals(direct.vertices, prepared.vertices);
        assertArrayEquals(direct.indices, prepared.indices);
    }

    @Test void lunarDetailKeepsEveryVertexAndIndex(){
        var moon = new LunarRelief(7, 0.33f, Color.gray);
        compare(moon, new LunarRelief(moon), 0.33f, 128);
    }

    @Test void planetDetailKeepsEveryVertexAndIndex(){
        var planet = new WorldRelief(83, WorldBiome.forest, false, 1.7f, .25f, .56f);
        compare(planet, planet.copy(), 1f, 112);
    }

    @Test void parallelTerrainDoesNotShareScratchData(){
        for(boolean air : new boolean[]{true, false}){
            var terrain = new VoyageTerrain(-42, air ? WorldBiome.ocean : WorldBiome.ash, air);
            var task = CompletableFuture.supplyAsync(terrain::buildVertices);
            var direct = terrain.buildVertices();
            assertEquals((1 + VoyageGeometry.rings * VoyageGeometry.spokes) * VoyageGeometry.stride, direct.length);
            assertArrayEquals(direct, task.join());
        }
    }
}

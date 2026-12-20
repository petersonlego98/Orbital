package orbital.graphics.g3d;

import arc.graphics.Color;
import orbital.content.WorldBiome;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ScenePreparationTest{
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

            pool.shutdown();
            CampaignGeometry.reset(planet);
            assertFalse(CampaignGeometry.defer(moon));
            assertTrue(CampaignGeometry.finished());
        }finally{
            CampaignGeometry.reset(null);
            orbital.Vars.content = content;
            orbital.Vars.mainExecutor = executor;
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

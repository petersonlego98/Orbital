import arc.Core;
import orbital.content.*;
import orbital.game.*;
import orbital.type.Sector;
import org.junit.jupiter.api.*;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class OfflineStorageTest{
    private static final long hour = 3_600_000L;
    private Sector a, b;
    private SectorInfo oldA, oldB;
    private Saves.SaveSlot saveA, saveB;
    private long global;

    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
        Core.settings.setJson(orbital.io.JsonIO.json);
        if(Core.assets == null) Core.assets = new arc.assets.AssetManager();
    }

    @BeforeEach void prepare(){
        a = Planets.lumen.sectors.get(0);
        b = Planets.lumen.sectors.get(1);
        oldA = a.info;
        oldB = b.info;
        saveA = a.save;
        saveB = b.save;
        Saves saves = new Saves();
        a.save = saves.new SaveSlot(saves.getSectorFile(a));
        b.save = saves.new SaveSlot(saves.getSectorFile(b));
        a.info = new SectorInfo();
        b.info = new SectorInfo();
        a.info.waves = b.info.waves = false;
        a.info.storageCapacity = b.info.storageCapacity = 1000;
        global = GlobalInventory.items().total;
    }

    @AfterEach void restore(){
        a.info = oldA;
        b.info = oldB;
        a.save = saveA;
        b.save = saveB;
        a.saveInfo();
        b.saveInfo();
        assertEquals(global, GlobalInventory.items().total);
    }

    @Test void ranksShortfallsAndStoresOnlyWhatFits(){
        a.info.items.add(Items.copper, 1000);
        b.info.items.add(Items.copper, 900);
        a.info.production.get(Items.copper, SectorInfo.ExportStat::new).mean = 0.25f;
        b.info.production.get(Items.copper, SectorInfo.ExportStat::new).mean = 1f;
        b.info.production.get(Items.lead, SectorInfo.ExportStat::new).mean = 0.05f;
        var result = OfflineStorage.collect(4 * hour);
        assertEquals(2, result.full.size);
        assertSame(b, result.full.first().sector());
        assertEquals(14300, result.full.first().blocked());
        assertEquals(3600, result.full.get(1).blocked());
        assertEquals(100, result.produced.get(Items.copper));
        assertEquals(720, result.produced.get(Items.lead));
        b.loadInfo();
        assertEquals(1000, b.info.items.get(Items.copper));
        assertEquals(720, b.info.items.get(Items.lead));
    }

    @Test void ignoresAttackedMissingAndNonProducingStocks(){
        a.info.attack = true;
        b.save = null;
        for(Sector s : new Sector[]{a,b}){
            s.info.production.get(Items.copper, SectorInfo.ExportStat::new).mean = 1;
            s.info.items.add(Items.copper, 1000);
        }
        assertTrue(OfflineStorage.collect(hour).full.isEmpty());
        a.info.attack = false;
        a.info.production.get(Items.copper).mean = 0;
        assertTrue(OfflineStorage.collect(hour).full.isEmpty());
        assertEquals(0, OfflineStorage.collect(0).produced.total);
    }

    @Test void exactFillIsNotLostProduction(){
        a.info.production.get(Items.copper, SectorInfo.ExportStat::new).mean = 1;
        var result = OfflineStorage.collect(1000000L);
        assertEquals(1000, result.produced.get(Items.copper));
        assertEquals(0, result.full.first().blocked());
        assertEquals(1000, a.info.items.get(Items.copper));
    }

    @Test void comparesCapsWithAndWithoutFreeStorage(){
        a.info.production.get(Items.copper, SectorInfo.ExportStat::new).mean = 1;
        b.info.production.get(Items.copper, SectorInfo.ExportStat::new).mean = 1;
        a.info.storageCapacity = 50000;
        b.info.storageCapacity = 20000;
        for(int level = 1; level <= 3; level++){
            a.info.items.clear();
            b.info.items.clear();
            long elapsed = OfflineProgression.creditedMillis(1, 12 * hour + 1, OfflineProgression.capMillisForLevel(level));
            OfflineStorage.collect(elapsed);
            assertEquals(level * 14400, a.info.items.get(Items.copper));
            assertEquals(Math.min(level * 14400, 20000), b.info.items.get(Items.copper));
        }
    }

    @Test void fullyBlockedProductionReportsOnlyOnce(){
        String cursor = "offline-last-processed-at";
        long previous = Core.settings.getLong(cursor, 0);
        try{
            a.info.items.add(Items.copper, 1000);
            a.info.production.get(Items.copper, SectorInfo.ExportStat::new).mean = 1;
            Core.settings.put(cursor, System.currentTimeMillis() - 12 * hour);
            var report = OfflineProgression.processOnce();
            assertTrue(report.shouldShow());
            assertEquals(0, report.itemsProduced.total);
            assertEquals(1, report.fullStocks.size);
            assertSame(report, OfflineProgression.takePendingReport());
            assertNull(OfflineProgression.takePendingReport());
            assertFalse(OfflineProgression.processOnce().shouldShow());
            long future = System.currentTimeMillis() + hour;
            Core.settings.put(cursor, future);
            OfflineProgression.checkpoint(false);
            assertEquals(future, Core.settings.getLong(cursor, 0L));
        }finally{
            Core.settings.put(cursor, previous);
        }
    }
}

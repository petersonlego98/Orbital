import arc.Core;
import arc.assets.AssetManager;
import orbital.content.*;
import orbital.game.*;
import orbital.game.cloud.*;
import orbital.io.*;
import org.junit.jupiter.api.*;
import java.io.IOException;
import java.util.Arrays;
import static orbital.Vars.*;
import static orbital.game.cloud.CampaignPacket.*;
import static orbital.game.cloud.CampaignPacket.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class CampaignCloudTest{
    @BeforeAll
    static void launch(){
        ApplicationTests.launchApplication(false);
        Core.settings.setJson(JsonIO.json);
        if(Core.assets == null) Core.assets = new AssetManager();
    }

    @Test
    void decisionsNeverUseDeviceClocks(){
        assertEquals(nothing, decide("", "a", "a", false));
        assertEquals(upload, decide("", "a", null, false));
        assertEquals(restore, decide("", null, "a", false));
        assertEquals(askRestore, decide("a", null, "b", false));
        assertEquals(askRestore, decide("", null, "a", true));
        assertEquals(conflict, decide("", "a", "b", false));
        assertEquals(conflict, decide("a", "b", "c", false));
        assertEquals(restore, decide("a", "a", "b", false));
        assertEquals(upload, decide("a", "b", "a", false));
    }

    @Test
    void damagedOrMisroutedDataIsRejected() throws Exception{
        var p = new CampaignPacket("a", new byte[]{1,2}, new byte[]{3}, 42);
        byte[] data = p.encode();
        assertEquals(p.hash, decode("a", data).hash);
        assertThrows(IOException.class, () -> decode("b", data));
        assertThrows(IOException.class, () -> decode("a", Arrays.copyOf(data, data.length - 1)));
        data[data.length - 1]++;
        assertThrows(IOException.class, () -> decode("a", data));
    }

    @Test
    void founderReceiptIsNotACampaignItemOrUnlock() throws Exception{
        for(String key : new String[]{CampaignProfile.inventory, CampaignProfile.unlocks}){
            var before = CampaignProfile.capture(key);
            var bytes = new java.io.ByteArrayOutputStream();
            try(var out = new java.io.DataOutputStream(bytes)){
                out.writeUTF("founder_test");
                out.writeInt(1);
            }
            var packet = new CampaignPacket(key, bytes.toByteArray(), new byte[0], 42);
            var restored = decode(key, packet.encode());
            assertThrows(IOException.class, () -> CampaignProfile.restore(restored));
            assertEquals(before.hash, CampaignProfile.capture(key).hash);
        }
    }

    @Test
    void conflictingInventoriesKeepBothCopiesAndRestoreExactlyOne() throws Exception{
        var items = GlobalInventory.items();
        var original = items.copy();
        try{
            items.clear();
            items.add(Items.copper, 100);
            var base = CampaignProfile.capture(CampaignProfile.inventory);
            items.add(Items.copper, 200);
            var device = CampaignProfile.capture(CampaignProfile.inventory);
            items.clear();
            items.add(Items.lead, 400);
            var cloud = CampaignProfile.capture(CampaignProfile.inventory);
            assertEquals(conflict, decide(base.hash, device.hash, cloud.hash, false));
            for(var version : new CampaignPacket[]{device, cloud}){
                CampaignBackup.keep(version);
                var backup = dataDirectory.child("campaign-backups").child(version.key).child(version.hash).child("snapshot.bin");
                assertEquals(version.hash, decode(version.key, backup.readBytes()).hash);
            }
            CampaignProfile.restore(device);
            assertEquals(300, items.get(Items.copper));
            assertEquals(0, items.get(Items.lead));
            CampaignProfile.restore(cloud);
            assertEquals(0, items.get(Items.copper));
            assertEquals(400, items.get(Items.lead));
        }finally{
            items.clear();
            items.add(original);
            GlobalInventory.save();
        }
    }

    @Test
    void inventoryReplacesInsteadOfMultiplying() throws Exception{
        var items = GlobalInventory.items();
        var before = items.copy();
        try{
            items.clear();
            items.add(Items.copper, 75);
            var packet = CampaignProfile.capture(CampaignProfile.inventory);
            items.add(Items.copper, 333);
            CampaignProfile.restore(packet);
            CampaignProfile.restore(packet);
            assertEquals(75, items.get(Items.copper));
            assertThrows(IOException.class, () -> CampaignProfile.union(packet, packet));
        }finally{
            items.clear();
            items.add(before);
            GlobalInventory.save();
        }
    }

    @Test
    void permanentPlanetsHaveIndependentNamesAndExpeditionsStayLocal(){
        var a = Planets.qatia.sectors.first();
        var b = Planets.gargantua.sectors.first();
        assertTrue(CampaignStore.eligible(a));
        assertTrue(CampaignStore.eligible(b));
        assertNotEquals(CampaignStore.key(a), CampaignStore.key(b));
        assertFalse(CampaignStore.eligible(ExpeditionClock.sector()));
        long seed = a.squadSeed;
        try{
            a.squadSeed = 15;
            assertFalse(CampaignStore.eligible(a));
        }finally{
            a.squadSeed = seed;
        }
    }

    @Test
    void twoDevicesKeepTheirUniqueUnlocks() throws Exception{
        var a = Blocks.microProcessor;
        var b = Blocks.logicProcessor;
        boolean wasA = a.unlocked(), wasB = b.unlocked();
        try{
            a.quietUnlock();
            b.clearUnlock();
            var left = CampaignProfile.capture(CampaignProfile.unlocks);
            a.clearUnlock();
            b.quietUnlock();
            var right = CampaignProfile.capture(CampaignProfile.unlocks);
            var merged = CampaignProfile.union(left, right);
            assertEquals(merged.hash, CampaignProfile.union(right, left).hash);
            CampaignProfile.restore(merged);
            assertTrue(a.unlocked());
            assertTrue(b.unlocked());
        }finally{
            if(!wasA) a.clearUnlock();
            if(!wasB) b.clearUnlock();
        }
    }

    @Test
    void sectorRoundTripPreservesOreBuildingsAndLevels() throws Exception{
        logic.reset();
        Saves saves = new Saves();
        var sector = Planets.qatia.sectors.get(0);
        var store = new CampaignStore(CampaignStore.key(sector), sector, saves);
        var oldDir = saveDirectory;
        saveDirectory = new arc.files.Fi(java.nio.file.Files.createTempDirectory("orbital-cloud").toFile());
        var file = saves.getSectorFile(sector);
        try{
            state.rules.sector = sector;
            world.resize(32, 32);
            world.beginMapLoad();
            world.tiles.fill();
            world.endMapLoad();
            world.tile(5, 5).setBlock(Blocks.coreShard, Team.sharded);
            Team.sharded.core().items.add(Items.copper, 123);
            world.tile(14, 14).setBlock(Blocks.microProcessor, Team.sharded);
            world.tile(14, 14).build.setLevel(7);
            sector.info.oreValues.put(Items.copper, 456);
            String receipt = java.util.UUID.randomUUID().toString();
            sector.info.freightReceipts = arc.struct.Seq.with(receipt);
            FreightTrip cargo = new FreightTrip();
            cargo.planet = Planets.lumen.name;
            cargo.sector = 0;
            cargo.item = Items.copper.name;
            cargo.amount = 30;
            cargo.departure = 1000L;
            cargo.arrival = 46000L;
            sector.info.freight = cargo;
            SaveIO.save(file);
            var legacy = store.capture();
            store.validate(legacy);
            cargo.id = "invalid";
            sector.saveInfo();
            var invalid = store.capture();
            assertThrows(IOException.class, () -> store.validate(invalid));
            cargo.id = java.util.UUID.randomUUID().toString();
            sector.info.freightFuel = 101;
            sector.saveInfo();
            var overfilled = store.capture();
            assertThrows(IOException.class, () -> store.validate(overfilled));
            sector.info.freightFuel = 81;
            sector.info.contracts = new SectorContracts();
            sector.info.contracts.supply.started = 500;
            sector.info.contracts.supply.delivered = 100;
            sector.info.contracts.supply.claimed = true;
            sector.saveInfo();
            var badContract = store.capture();
            assertThrows(IOException.class, () -> store.validate(badContract));
            sector.info.contracts.supply.claimed = false;
            sector.info.contracts.research.started = 1000;
            sector.info.contracts.research.delivered = LocalContract.research.goal;
            sector.info.contracts.research.claimed = true;
            sector.info.freightRefill = 1000;
            sector.info.freightCorridors = arc.struct.Seq.with(cargo.planet + "/0");
            cargo.route = "corridor";
            cargo.distance = 360;
            cargo.fuel = 19;
            cargo.arrival = 37000;
            sector.saveInfo();
            var packet = decode(store.key, store.capture().encode());
            store.validate(packet);
            CampaignBackup.keep(packet);
            var backup = dataDirectory.child("campaign-backups").child(store.key).child(packet.hash);
            assertArrayEquals(packet.data, backup.child("sector.msav").readBytes());
            assertEquals(packet.hash, decode(store.key, backup.child("snapshot.bin").readBytes()).hash);
            var broken = new CampaignPacket(store.key, Arrays.copyOf(packet.data, packet.data.length - 10), packet.info, 0);
            assertThrows(IOException.class, () -> store.validate(broken));
            file.delete();
            sector.clearInfo();
            logic.reset();
            store.restore(legacy);
            assertNull(sector.info.freight.id);
            assertEquals(100, sector.info.freightFuel);
            assertNull(sector.info.contracts);
            assertNull(sector.info.freight.route);
            assertThrows(IOException.class, () -> store.restore(invalid));
            assertEquals(legacy.hash, store.capture().hash);
            store.restore(packet);
            store.restore(packet);
            assertEquals(cargo.id, sector.info.freight.id);
            assertEquals(30, sector.info.freight.amount);
            assertEquals(81, sector.info.freightFuel);
            assertTrue(sector.info.contracts.research.claimed);
            assertEquals(100, sector.info.contracts.supply.delivered);
            assertFalse(sector.info.contracts.supply.claimed);
            assertEquals(1000, sector.info.freightRefill);
            assertEquals(cargo.planet + "/0", sector.info.freightCorridors.first());
            assertEquals("corridor", sector.info.freight.route);
            assertEquals(19, sector.info.freight.fuel);
            assertEquals(360, sector.info.freight.distance);
            assertEquals(1, sector.info.freightReceipts.size);
            assertEquals(receipt, sector.info.freightReceipts.first());
            assertSame(sector, sector.save.getSector());
            assertEquals(456, sector.info.oreValues.get(Items.copper, 0));
            assertEquals(packet.hash, store.capture().hash);
            SaveIO.load(file);
            assertEquals(7, world.tile(14, 14).build.level);
            assertEquals(123, Team.sharded.core().items.get(Items.copper));
            sector.save.delete();
            assertTrue(store.deleted());
            assertTrue(backup.child("sector.msav").exists());
            store.synced(packet.hash);
            assertFalse(store.deleted());
        }finally{
            logic.reset();
            sector.save = null;
            file.delete();
            saveDirectory.delete();
            saveDirectory = oldDir;
        }
    }
}

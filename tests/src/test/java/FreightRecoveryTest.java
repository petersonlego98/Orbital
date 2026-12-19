import arc.*;
import orbital.content.*;
import orbital.game.*;
import orbital.type.Sector;
import org.junit.jupiter.api.*;
import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

class FreightRecoveryTest{
    private Sector from, to;
    private SectorInfo first, second;
    private Saves.SaveSlot oldFrom, oldTo;
    private Rules rules;
    private boolean known;
    private int global;

    @BeforeAll static void setup(){
        ApplicationTests.launchApplication(false);
        if(Core.assets == null) Core.assets = new arc.assets.AssetManager();
    }

    @BeforeEach void prepare(){
        from = Planets.lumen.sectors.get(0);
        to = Planets.lumen.sectors.get(1);
        first = from.info;
        second = to.info;
        oldFrom = from.save;
        oldTo = to.save;
        known = Planets.lumen.unlocked();
        rules = state.rules;
        state.rules = new Rules();
        state.rules.sector = from;
        Planets.lumen.unlock();
        Saves saves = new Saves();
        from.save = saves.new SaveSlot(saves.getSectorFile(from));
        to.save = saves.new SaveSlot(saves.getSectorFile(to));
        from.info = new SectorInfo();
        to.info = new SectorInfo();
        from.info.colonyHub = true;
        from.info.storageCapacity = to.info.storageCapacity = 1000;
        from.info.items.add(Items.copper, 1000);
        to.info.items.add(Items.copper, 100);
        global = GlobalInventory.items().get(Items.copper);
        from.saveInfo();
        to.saveInfo();
    }

    @AfterEach void restore(){
        from.info = first;
        to.info = second;
        from.save = oldFrom;
        to.save = oldTo;
        from.saveInfo();
        to.saveInfo();
        state.rules = rules;
        if(!known) Planets.lumen.clearUnlock();
    }

    private void balances(int source, int transit, int target){
        from.loadInfo();
        to.loadInfo();
        assertEquals(source, from.info.items.get(Items.copper));
        assertEquals(transit, from.info.freight == null ? 0 : from.info.freight.amount);
        assertEquals(target, to.info.items.get(Items.copper));
        assertEquals(1100, source + transit + target);
        assertEquals(global, GlobalInventory.items().get(Items.copper));
    }

    private FreightTrip send(){
        assertTrue(FreightNetwork.send(from, to, Items.copper, 300, 0));
        balances(700, 300, 100);
        return from.info.freight;
    }

    @Test void blockMatchesExactCapacityAndReturnRequirements(){
        FreightTrip trip = send();
        to.info.storageCapacity = 400;
        assertEquals(FreightBlock.none, FreightBlock.check(from, to, trip, Items.copper));
        to.info.storageCapacity--;
        from.info.storageCapacity = 950;
        assertEquals(FreightBlock.full, FreightBlock.check(from, to, trip, Items.copper));
        assertEquals(1, FreightRecovery.missingSpace(to, Items.copper, trip.amount));
        assertEquals(50, FreightRecovery.missingSpace(from, Items.copper, trip.amount));
        assertFalse(FreightRecovery.canReturn(from, trip, trip.arrival));
        from.info.storageCapacity = 1000;
        assertTrue(FreightRecovery.canReturn(from, trip, trip.arrival));
    }

    @Test void missingBaseAndInvalidCargoAreDistinct(){
        FreightTrip trip = send();
        to.save = null;
        assertEquals(FreightBlock.lost, FreightBlock.check(from, to, trip, Items.copper));
        assertEquals(FreightBlock.lost, FreightBlock.check(from, null, trip, Items.copper));
        assertEquals(FreightBlock.invalid, FreightBlock.check(from, from, trip, Items.copper));
        assertEquals(FreightBlock.invalid, FreightBlock.check(from, to, trip, null));
        trip.amount = 1001;
        assertEquals(FreightBlock.invalid, FreightBlock.check(from, to, trip, Items.copper));
        assertFalse(FreightRecovery.canReturn(from, trip, trip.arrival));
    }

    @Test void directUsesActualLoadAndOnlyChargesOnce(){
        assertEquals(100, from.info.freightFuel);
        assertTrue(FreightNetwork.send(from, to, Items.copper, 1000, 700));
        FreightTrip trip = from.info.freight;
        int distance = FreightRoute.direct.distance(from, to);
        assertEquals(300, trip.amount);
        assertEquals(distance, trip.distance);
        assertEquals((distance * 1300 + 19999) / 20000, trip.fuel);
        assertEquals(FreightRoute.seconds(distance) * 1000L, trip.arrival - trip.departure);
        assertFalse(FreightNetwork.send(from, to, Items.copper, 20, 0));
        balances(700, 300, 100);
        assertEquals(100 - trip.fuel, from.info.freightFuel);
        FreightNetwork.deliver(from, trip.arrival);
        balances(700, 0, 400);
        assertEquals(100 - trip.fuel, from.info.freightFuel);
    }

    @Test void emptyTankRecoversLocallyAndCaps(){
        from.info.freightFuel = 0;
        long now = from.info.freightRefill = System.currentTimeMillis();
        assertFalse(FreightNetwork.send(from, to, Items.copper, 300, 0));
        assertEquals(1000, from.info.items.get(Items.copper));
        assertNull(from.info.freight);
        assertEquals(0, FreightFuel.available(from.info, now - 1));
        assertEquals(0, FreightFuel.available(from.info, now + 29999));
        assertEquals(1, FreightFuel.available(from.info, now + 30000));
        assertEquals(100, FreightFuel.available(from.info, now + 9999999));
        from.info.freightRefill -= 3000000;
        assertTrue(FreightNetwork.send(from, to, Items.copper, 300, 0, FreightRoute.economy));
        assertEquals("economy", from.info.freight.route);
        assertTrue(from.info.freightFuel < 100);
    }

    @Test void corridorPersistsOneWayAndNeverDiscountsTwice(){
        assertFalse(FreightNetwork.send(from, to, Items.copper, 300, 0, FreightRoute.corridor));
        assertFalse(FreightCorridor.build(from, to, 901));
        assertTrue(FreightCorridor.build(from, to, 900));
        from.loadInfo();
        assertTrue(FreightCorridor.built(from, to));
        assertFalse(FreightCorridor.built(to, from));
        assertFalse(FreightCorridor.build(from, to, 0));
        assertEquals(900, from.info.items.get(Items.copper));
        assertTrue(FreightNetwork.send(from, to, Items.copper, 300, 0, FreightRoute.corridor));
        int distance = (FreightRoute.direct.distance(from, to) * 3 + 3) / 4;
        assertEquals(distance, from.info.freight.distance);
        assertEquals((distance * 1300 + 19999) / 20000, from.info.freight.fuel);
        assertEquals(600, from.info.items.get(Items.copper));
        assertEquals(global, GlobalInventory.items().get(Items.copper));
    }

    @Test void interplanetaryRouteFitsTankAndEconomyTradesTimeForFuel(){
        Sector remote = Planets.qatia.getStartSector();
        int base = FreightRoute.direct.distance(from, remote);
        int slow = FreightRoute.economy.distance(from, remote);
        assertTrue(base > FreightRoute.direct.distance(from, to));
        assertTrue(slow > base);
        assertTrue(FreightRoute.economy.fuel(slow, 1000) < FreightRoute.direct.fuel(base, 1000));
        assertTrue(FreightRoute.direct.fuel(base, 1000) <= FreightFuel.capacity);
        assertTrue(FreightRoute.direct.fuel(base, 1000) > FreightRoute.direct.fuel(base, 1));
    }

    @Test void replaySourceAfterDestinationWasPersisted(){
        balances(1000, 0, 100);
        FreightTrip sent = send();
        assertNotNull(sent.id);
        FreightNetwork.deliver(from, sent.arrival - 1);
        balances(700, 300, 100);
        FreightNetwork.deliver(from, sent.arrival);
        balances(700, 0, 400);
        // Restore the pending source from before the final write, preserving destination credit.
        from.info.freight = sent;
        from.saveInfo();
        from.loadInfo();
        assertFalse(FreightRecovery.canReturn(from, from.info.freight, sent.arrival));
        FreightNetwork.deliver(from, sent.arrival);
        balances(700, 0, 400);
        FreightNetwork.deliver(from, sent.arrival + 1);
        balances(700, 0, 400);
        assertEquals(1, to.info.freightReceipts.size);
        assertTrue(FreightNetwork.send(from, to, Items.copper, 300, 0));
        assertNotEquals(sent.id, from.info.freight.id);
        FreightNetwork.deliver(from, Long.MAX_VALUE);
        balances(400, 0, 700);
    }

    @Test void blockedDeliveryReturnsOnlyIfSourceCanFitAndTripStillMatches(){
        FreightTrip sent = send();
        to.info.storageCapacity = 150;
        to.saveInfo();
        FreightNetwork.deliver(from, sent.arrival);
        balances(700, 300, 100);
        assertEquals(250, FreightRecovery.missingSpace(to, Items.copper, 300));
        assertFalse(FreightRecovery.returnCargo(from, sent, sent.arrival));
        from.info.storageCapacity = 999;
        assertFalse(FreightRecovery.returnCargo(from, from.info.freight, sent.arrival));
        from.info.storageCapacity = 1000;
        assertTrue(FreightRecovery.returnCargo(from, from.info.freight, sent.arrival));
        balances(1000, 0, 100);
        assertFalse(FreightRecovery.returnCargo(from, sent, sent.arrival));
    }

    @Test void lostBaseAndOldTripsRemainRecoverable(){
        FreightTrip sent = send();
        sent.id = null;
        from.saveInfo();
        to.save = null;
        FreightNetwork.deliver(from, sent.arrival);
        balances(700, 300, 100);
        assertNull(from.info.freight.id);
        assertTrue(FreightRecovery.returnCargo(from, from.info.freight, sent.arrival));
        balances(1000, 0, 100);
    }

    @Test void clockRollbackRestartsBoundedTravelAndLegacyReplayDoesNotDuplicate(){
        FreightTrip trip = send();
        trip.id = null;
        from.saveInfo();
        long earlier = trip.departure - 86_400_000L;
        FreightNetwork.deliver(from, earlier);
        balances(700, 300, 100);
        assertEquals(earlier + FreightRoute.seconds(trip.distance) * 1000L, from.info.freight.arrival);
        assertNotNull(from.info.freight.id);
        FreightNetwork.deliver(from, Long.MAX_VALUE);
        balances(700, 0, 400);
        FreightNetwork.deliver(from, earlier);
        balances(700, 0, 400);
    }
}

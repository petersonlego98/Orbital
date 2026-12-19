import orbital.game.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class FreightTripTest{
    @Test void arrivalIsInclusiveAndDoesNotDependOnElapsedSubtraction(){
        var trip = new FreightTrip();
        trip.departure = 1000;
        trip.arrival = 16000;
        assertFalse(trip.due(999));
        assertFalse(trip.due(15999));
        assertTrue(trip.due(16000));
        assertTrue(trip.due(Long.MAX_VALUE));
    }
    @Test void respectsReserveCapacityAndHold(){
        assertEquals(500, FreightTrip.load(1500, 1000, 900, 800));
        assertEquals(200, FreightTrip.load(1500, 1000, 900, 200));
        assertEquals(1000, FreightTrip.load(5000, 0, 3000, 4000));
        assertEquals(0, FreightTrip.load(15, 16, 1, 10));
        assertEquals(0, FreightTrip.load(15, -1, 10, 10));
    }

    @Test void timeIsBounded(){
        FreightTrip trip = new FreightTrip();
        trip.departure = 100;
        trip.arrival = 200;
        assertEquals(0f, trip.progress(40));
        assertEquals(0.5f, trip.progress(150));
        assertEquals(1f, trip.progress(320));
    }
}

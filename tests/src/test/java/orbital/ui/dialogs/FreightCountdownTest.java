package orbital.ui.dialogs;

import orbital.game.FreightTrip;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FreightCountdownTest{
    @Test void formatsOnlyOnVisibleSecondChanges(){
        FreightTrip trip = new FreightTrip();
        trip.arrival = 16000;
        int[] calls = {0};
        var countdown = new FreightCountdown(trip, now -> {
            calls[0]++;
            return FreightCountdown.seconds(trip.arrival, now) + " s";
        });
        for(int now = 0; now < trip.arrival; now += 5){
            assertEquals((16 - now / 1000) + " s", countdown.text(now));
        }
        assertEquals(16, calls[0]);
        assertEquals("2 s", countdown.text(14999));
        assertEquals("1 s", countdown.text(15000));
    }

    @Test void rescheduleAndDueStateStayLive(){
        FreightTrip trip = new FreightTrip();
        trip.arrival = 2000;
        var countdown = new FreightCountdown(trip, Long::toString);
        assertEquals("100", countdown.text(100));
        assertEquals("100", countdown.text(200));
        trip.arrival = 2100;
        assertEquals("300", countdown.text(300));
        assertEquals("2100", countdown.text(2100));
        assertEquals("2101", countdown.text(2101));
        assertEquals("400", countdown.text(400));
    }
}

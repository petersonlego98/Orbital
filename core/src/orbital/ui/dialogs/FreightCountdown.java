package orbital.ui.dialogs;

import orbital.game.FreightTrip;
import java.util.function.LongFunction;

/** One label per trip. After arrival, capacity and recovery actions can change at any time. */
final class FreightCountdown{
    private final FreightTrip trip;
    private final LongFunction<String> format;
    private String cached;
    private long lastSeconds, lastArrival;

    FreightCountdown(FreightTrip trip, LongFunction<String> format){
        this.trip = trip;
        this.format = format;
    }

    static long seconds(long arrival, long now){
        return (arrival - now + 999) / 1000;
    }

    String text(long now){
        if(trip.due(now)){
            cached = null;
            return format.apply(now);
        }
        long remaining = seconds(trip.arrival, now);
        if(cached == null || remaining != lastSeconds || lastArrival != trip.arrival){
            cached = format.apply(now);
            lastSeconds = remaining;
            lastArrival = trip.arrival;
        }
        return cached;
    }
}

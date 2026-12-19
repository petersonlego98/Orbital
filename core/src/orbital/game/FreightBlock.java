package orbital.game;

import orbital.type.*;


/** Shared delivery checks for the freight worker and both trip views. */
public enum FreightBlock{
    none, invalid, lost, full;

    public static FreightBlock check(Sector from, Sector to, FreightTrip trip, Item item){
        if(to == from || item == null || trip.amount <= 0 || trip.amount > 1000) return invalid;
        if(to == null || !to.hasBase()) return lost;
        return FreightRecovery.missingSpace(to, item, trip.amount) > 0 ? full : none;
    }
}

package orbital.game.metrics;

import orbital.type.Sector;

/** Only the preceding successful trip is retained, in memory, for this observation. */
final class DeliverySequence{
    private Sector origin, destination;
    private String mode;

    boolean repeat(Sector from, Sector to, String route){
        boolean repeated = from != null && to != null && from == origin && to == destination
            && route != null && route.equals(mode);
        origin = from;
        destination = to;
        mode = route;
        return repeated;
    }

    void clear(){
        origin = destination = null;
        mode = null;
    }
}

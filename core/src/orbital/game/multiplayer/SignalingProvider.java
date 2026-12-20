package orbital.game.multiplayer;

/** Pluggable candidate exchange. Implementations run in the background and report back through callbacks. */
public interface SignalingProvider extends AutoCloseable{
    interface Discovery{
        void onRoom(RoomAdvert advert);
        void onError(String message);
        void onDone(); //called once when the provider stops searching
    }

    /** Publishes or updates a room. Must not block the caller. */
    void publish(RoomAdvert advert);

    /** Removes a room announcement. */
    void unpublish(String code);

    /** Searches for a room code and reports every advert found; onDone ends the search. */
    void discover(String code, Discovery callback);

    /** Stops any in-flight search. */
    void cancelDiscovery();

    @Override
    void close();
}

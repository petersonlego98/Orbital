package orbital.game.multiplayer;

import java.util.List;

/** Transport abstraction decoupled from UI and rendering. All network I/O happens on the transport's own thread. */
public interface Transport extends AutoCloseable{
    enum Delivery{
        RELIABLE, UNRELIABLE_SEQUENCED
    }

    class Endpoint{
        public final String host;
        public final int port;
        public final long peerId;

        public Endpoint(String host, int port, long peerId){
            this.host = host;
            this.port = port;
            this.peerId = peerId;
        }

        @Override
        public String toString(){
            return host + ":" + port + "#" + Long.toHexString(peerId);
        }
    }

    class Event{
        public final Endpoint from;
        public final byte[] payload;
        public final boolean reliable;

        public Event(Endpoint from, byte[] payload, boolean reliable){
            this.from = from;
            this.payload = payload;
            this.reliable = reliable;
        }
    }

    class ProbeAnswer{
        public final String host;
        public final int port;
        public final long peerId;
        public final int rttMs;

        public ProbeAnswer(String host, int port, long peerId, int rttMs){
            this.host = host;
            this.port = port;
            this.peerId = peerId;
            this.rttMs = rttMs;
        }
    }

    void start(int port) throws Exception;

    int port();

    boolean dualStack();

    List<String> localAddresses();

    void send(Endpoint to, Delivery delivery, byte[] payload);

    /** Sends a small control probe without waiting; the answer appears in pollProbes(). */
    void probe(String host, int port);

    List<Event> pollEvents();

    List<ProbeAnswer> pollProbeAnswers();

    int latencyMs(long peerId);

    long lastSeen(long peerId);

    /** Registers this node (the host) with the optional UDP relay for a room. */
    void registerRelay(String relayHost, int relayPort, String roomCode);

    @Override
    void close();
}

package orbital.game.multiplayer;

/** Central configuration for the P2P battlefield. Every external endpoint is configurable here or by system property. */
public final class MpConfig{
    /** Optional HTTP signaling endpoint. Empty means LAN discovery only. */
    public static String signalingUrl = System.getProperty("orbital.mp.signaling", "");
    /** Derives the Worker root that serves /rooms/* from the CloudSync API base (…/api). */
    public static String signalingRoot(String apiUrl){
        String url = apiUrl == null ? "" : apiUrl.trim();
        while(url.endsWith("/")) url = url.substring(0, url.length() - 1);
        if(url.endsWith("/api")) url = url.substring(0, url.length() - 4);
        return url;
    }
    /** Optional lightweight UDP relay, used only as the last fallback for a client whose direct route failed. */
    public static String relayHost = System.getProperty("orbital.mp.relayHost", "");
    public static int relayPort = Integer.getInteger("orbital.mp.relayPort", 0);
    /** STUN servers tried asynchronously for the reflexive IPv4 candidate. */
    public static String[] stunServers = {
        "stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302", "stun:stun.cloudflare.com:3478"
    };
    /** Share link bases. The first is the game's own scheme; the second is ready for an HTTPS App Link. */
    public static String linkSchemeBase = "orbital://battle/";
    public static String linkHttpsBase = System.getProperty("orbital.mp.linkBase", "https://orbital.game/battle/");
    public static final int lanDiscoveryPort = 47777;

    /** Safe UDP payload ceiling below the common 1280/1500 MTU to avoid fragmentation. */
    public static final int maxDatagramBytes = 1200;
    /** Fixed transport header: magic/version/type/channel/seq/ack/sender/target/room hash/payload length. */
    public static final int transportHeaderBytes = 4 + 1 + 1 + 4 + 4 + 8 + 8 + 4 + 2;
    public static final int maxPayloadBytes = maxDatagramBytes - transportHeaderBytes;
    /** Configurable network rates and timers. */
    public static int inputRateHz = Integer.getInteger("orbital.mp.inputRate", 30);
    public static int snapshotRateHz = Integer.getInteger("orbital.mp.snapshotRate", 20);
    public static int pingIntervalMs = Integer.getInteger("orbital.mp.pingMs", 1000);
    public static int keepAliveMs = Integer.getInteger("orbital.mp.keepAliveMs", 15000);
    public static int timeoutMs = Integer.getInteger("orbital.mp.timeoutMs", 12000);
    public static int reconnectGraceMs = Integer.getInteger("orbital.mp.graceMs", 8000);
    public static int candidateTimeoutMs = Integer.getInteger("orbital.mp.candidateMs", 350);
    public static int joinTimeoutMs = Integer.getInteger("orbital.mp.joinMs", 5000);
    public static int reliableRetryMs = 150;
    public static int interpolationDelayMs = 70;

    private MpConfig(){}
}

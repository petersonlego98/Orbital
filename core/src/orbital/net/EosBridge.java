package orbital.net;

import arc.util.*;

/**
 * JNI bridge for the Epic Online Services (EOS) C SDK.
 *
 * <p>Attempts to load the native {@code orbital_eos} shared library at runtime. If the native
 * library has not been compiled yet (e.g., before the EOS C SDK is dropped into
 * {@code android/jni/eos-sdk/}), {@link #isAvailable()} returns {@code false} and
 * {@link EosNetProvider} gracefully delegates all traffic to {@link ArcNetProvider}.</p>
 */
public final class EosBridge{
    private static final String TAG = "[EOS]";
    private static boolean libraryLoaded;
    private static boolean initialized;
    /** Incremented on shutdown so providers can re-create the platform if the app resumes. */
    private static int generation;

    static{
        try{
            System.loadLibrary("orbital_eos");
            libraryLoaded = true;
            Log.info("@ Native library orbital_eos loaded", TAG);
        }catch(UnsatisfiedLinkError e){
            libraryLoaded = false;
            Log.info("@ Native library orbital_eos not found (using ArcNet fallback): @", TAG, e.getMessage());
        }
    }

    private EosBridge(){
    }

    public static boolean isAvailable(){
        return libraryLoaded && initialized;
    }

    public static boolean isLibraryLoaded(){
        return libraryLoaded;
    }

    /**
     * Initializes the EOS Platform and Connect interfaces.
     * Must be called once on startup with credentials from the Epic Developer Portal.
     */
    public static boolean init(String productId, String sandboxId, String deploymentId,
                               String clientId, String clientSecret, String productName){
        if(!libraryLoaded) return false;
        initialized = nativeInit(productId, sandboxId, deploymentId, clientId, clientSecret, productName);
        Log.info("@ Platform initialized: @", TAG, initialized);
        return initialized;
    }

    public static void tick(){
        if(isAvailable()) nativeTick();
    }

    public static void shutdown(){
        if(isAvailable()){
            nativeShutdown();
            initialized = false;
            generation++;
        }
    }

    /** @return how many times the platform has been shut down; used to detect a needed re-init. */
    public static int generation(){
        return generation;
    }

    // ── Native JNI methods (implemented in android/jni/eos_bridge.cpp) ──────

    public static native boolean nativeInit(String productId, String sandboxId, String deploymentId,
                                            String clientId, String clientSecret, String productName);

    public static native void nativeTick();

    public static native void nativeShutdown();

    /** Logs in via EOS Connect (Device ID or external token) and returns the local ProductUserId (PUID). */
    public static native String nativeConnectLogin(String displayName, String externalToken, int credentialType);

    /** Returns the local ProductUserId (PUID) once logged in, or empty string if not ready. */
    public static native String nativeGetLocalPuid();

    /** Sends a P2P packet to a remote PUID on the given socket name. */
    public static native boolean nativeSendPacket(String remotePuid, String socketName,
                                                  byte[] data, int length, boolean reliable);

    /**
     * Polls one incoming P2P packet.
     * @param outRemotePuid 1-element array populated with sender PUID
     * @param outBuffer     destination byte buffer
     * @return number of bytes written, or 0 if queue is empty
     */
    public static native int nativeReceivePacket(String[] outRemotePuid, byte[] outBuffer);

    /** Closes an active P2P session with the given remote PUID. */
    public static native void nativeCloseConnection(String remotePuid, String socketName);

    // ── Lobbies ─────────────────────────────────────────────────────────────

    /** Creates a public lobby with join-by-id enabled. Returns false when EOS is not ready. */
    public static native boolean nativeCreateLobby(int maxPlayers);
    public static native boolean nativeCreateMobaLobby();
    public static native void nativeSetMobaPeers(String[] puids);

    /** Joins an existing lobby by its lobby ID. */
    public static native boolean nativeJoinLobby(String lobbyId);

    /** Leaves the current lobby. */
    public static native void nativeLeaveLobby();

    /** @return 0 idle, 1 pending, 2 ready, 3 failed. */
    public static native int nativeLobbyStatus();

    /** @return the lobby ID of the current lobby, or an empty string. */
    public static native String nativeLobbyId();

    /** @return the error of the last failed lobby operation, or an empty string. */
    public static native String nativeLobbyError();

    /** @return the ProductUserId of the lobby owner, or an empty string. */
    public static native String nativeLobbyOwner();

    /** @return the ProductUserIds currently registered in the lobby. */
    public static native String[] nativeLobbyMembers();

    /** @return how many players the lobby accepts (the size chosen by the host). */
    public static native int nativeLobbyMaxMembers();

    // ── Connect login state ─────────────────────────────────────────────────

    /**
     * @return 0 idle, 1 pending, 2 logged in, 3 failed. A first login of an external account
     * creates its Product User automatically (EOS_InvalidUser + continuance token) and stays pending meanwhile.
     */
    public static native int nativeConnectLoginStatus();

    /** @return the EOS_EResult name of the last failed Connect login/create-user, or an empty string. */
    public static native String nativeConnectLoginError();

    /**
     * @return true once (then resets) when the Connect auth is about to expire or the session was lost.
     * Java must log in again with a fresh external token (new Play Games auth code).
     */
    public static native boolean nativeConsumeReloginRequest();

    // ── P2P connection events and accept policy ─────────────────────────────

    /** Reason value from {@link #nativePollClosedPeer} for an interrupted (possibly recoverable) connection. */
    public static final int PEER_EVENT_INTERRUPTED = 100;

    /**
     * Polls one closed/interrupted P2P connection event, on any socket.
     * @param out array of at least 2 elements: out[0] = remote PUID, out[1] = socket name
     * @return -1 when the queue is empty; {@link #PEER_EVENT_INTERRUPTED} for an interruption;
     * otherwise the EOS_EConnectionClosedReason (1 = closed by the local user, which also fires for our own closes).
     */
    public static native int nativePollClosedPeer(String[] out);

    /** While true, incoming connection requests on the game socket are accepted from any peer. */
    public static native void nativeSetHosting(boolean hosting);

    /** The host PUID this client is joining (empty to clear); its game-socket requests are accepted. */
    public static native void nativeSetRemoteHost(String puid);

    /** Replaces the PUIDs whose chat/voice socket requests are accepted (friends, lobby members). */
    public static native void nativeSetAllowedPeers(String[] puids);

    // ── Platform lifecycle ──────────────────────────────────────────────────

    /**
     * Forwards the app state to the SDK (EOS_EApplicationStatus: 0 background constrained,
     * 1 background unconstrained, 2 background suspended, 3 foreground). Call it on the thread
     * that ticks the SDK, and before the next tick when returning to foreground.
     */
    public static native boolean nativeSetApplicationStatus(int status);

    /** Forwards the network state to the SDK (EOS_ENetworkStatus: 0 disabled, 1 offline, 2 online). */
    public static native boolean nativeSetNetworkStatus(int status);
}

package orbital.net;

import arc.*;
import arc.func.*;
import arc.util.*;

/**
 * Manager for Epic Online Services lobbies.
 *
 * <p>A lobby is the discovery step of the EOS flow: the host creates one with
 * join-by-id enabled, shares the lobby ID, and every player that joins learns the
 * owner's ProductUserId (PUID). That PUID is the address used by
 * {@link EosNetProvider} to open a P2P session, which EOS relays through its free
 * TURN servers when a direct connection is not possible.</p>
 *
 * <p>The native calls are asynchronous, so the pending callbacks are fired from
 * {@link #poll()}, which runs on the game thread (Trigger.draw) on every tick.
 * The EOS SDK is not thread safe: do not move these calls to a worker thread.</p>
 */
public final class EosLobbies{
    private static final String TAG = "[EOS-Lobby]";

    /** No lobby operation in flight. */
    public static final int idle = 0;
    /** A create/join request was sent and has not answered yet. */
    public static final int pending = 1;
    /** The lobby is ready: {@link #id()} and {@link #owner()} are valid. */
    public static final int ready = 2;
    /** The last operation failed; {@link EosBridge#nativeLobbyError()} holds the reason. */
    public static final int failed = 3;

    private static final Object lock = new Object();
    private static @Nullable Cons<String> onReady;
    private static @Nullable Cons<String> onError;

    private EosLobbies(){
    }

    /**
     * @return whether lobbies can be used right now: the EOS platform must be up and
     * the player must have a ProductUserId (which comes from the Play Games login).
     */
    public static boolean available(){
        return EosBridge.isAvailable() && !EosBridge.nativeGetLocalPuid().isEmpty();
    }

    /**
     * Creates a lobby that others can join by ID.
     *
     * @param maxPlayers how many players the lobby accepts
     * @param ready      called with the lobby ID once it exists
     * @param error      called with the failure reason
     */
    public static boolean create(int maxPlayers, Cons<String> ready, Cons<String> error){
        if(!available()){
            fail(error, "EOS login required");
            return false;
        }

        synchronized(lock){
            onReady = ready;
            onError = error;
        }

        if(!EosBridge.nativeCreateLobby(maxPlayers)){
            fail(error, "could not create lobby");
            return false;
        }

        Log.info("@ Creating EOS lobby for @ players", TAG, maxPlayers);
        return true;
    }

    /**
     * Joins a lobby by its ID.
     *
     * @param lobbyId the ID shared by the host
     * @param ready   called with the lobby ID once joined
     * @param error   called with the failure reason
     */
    public static boolean join(String lobbyId, Cons<String> ready, Cons<String> error){
        if(!available()){
            fail(error, "EOS login required");
            return false;
        }
        if(lobbyId == null || lobbyId.trim().isEmpty()){
            fail(error, "empty lobby ID");
            return false;
        }

        synchronized(lock){
            onReady = ready;
            onError = error;
        }

        if(!EosBridge.nativeJoinLobby(lobbyId.trim())){
            fail(error, "could not join lobby");
            return false;
        }

        Log.info("@ Joining EOS lobby @", TAG, lobbyId.trim());
        return true;
    }

    /** Leaves the current lobby, if any. */
    public static void leave(){
        EosBridge.nativeLeaveLobby();
        synchronized(lock){
            onReady = null;
            onError = null;
        }
    }

    /** @return the lobby ID of the current lobby, or an empty string. */
    public static String id(){
        return EosBridge.nativeLobbyId();
    }

    /** @return the PUID of the lobby owner, or an empty string. */
    public static String owner(){
        return EosBridge.nativeLobbyOwner();
    }

    /** @return the PUIDs registered in the current lobby. */
    public static String[] members(){
        String[] members = EosBridge.nativeLobbyMembers();
        return members == null ? new String[0] : members;
    }

    /**
     * @return how many players the lobby accepts. The host picks this number in the
     * battle-royale setup, so a joining player learns the match size from the lobby.
     */
    public static int maxMembers(){
        return EosBridge.nativeLobbyMaxMembers();
    }

    /** @return the current operation state: idle, pending, ready or failed. */
    public static int status(){
        return EosBridge.nativeLobbyStatus();
    }

    /**
     * Fires the pending callbacks. Called from {@code EosNetProvider.pollFrame()}
     * on the game thread on every tick, together with the SDK tick.
     */
    public static void poll(){
        int state = status();
        if(state != ready && state != failed) return;

        Cons<String> readyCb, errorCb;
        synchronized(lock){
            readyCb = onReady;
            errorCb = onError;
            onReady = null;
            onError = null;
        }

        if(state == ready){
            String lobbyId = id();
            if(readyCb != null) post(() -> readyCb.get(lobbyId));
        }else{
            String reason = EosBridge.nativeLobbyError();
            if(errorCb != null) post(() -> errorCb.get(reason.isEmpty() ? "unknown error" : reason));
        }
    }

    private static void fail(Cons<String> error, String reason){
        Log.warn("@ @", TAG, reason);
        if(error != null) post(() -> error.get(reason));
    }

    private static void post(Runnable runnable){
        if(Core.app != null){
            Core.app.post(runnable);
        }else{
            runnable.run();
        }
    }
}

package orbital.net;

import arc.*;
import arc.func.*;
import arc.net.Server.*;
import arc.struct.*;
import arc.util.*;
import orbital.core.*;
import orbital.game.*;
import orbital.game.EventType.*;
import orbital.net.ArcNetProvider.*;
import orbital.net.Net.*;
import orbital.net.Packets.*;
import orbital.ui.Friends;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.concurrent.*;

import static orbital.Vars.*;

/**
 * {@link NetProvider} backed by Epic Online Services (EOS) P2P + free TURN/STUN relays,
 * wrapping a fallback {@link NetProvider} (typically {@link ArcNetProvider}) for standard
 * IP/LAN connections and when the native EOS library is not yet bundled.
 *
 * <p>Addresses prefixed with {@code eos:} (e.g. {@code eos:<ProductUserId>}) are routed
 * through EOS P2P; all other addresses are handled by the wrapped provider.</p>
 */
public class EosNetProvider implements NetProvider{
    public static final String PREFIX = "eos:";
    private static final String TAG = "[EOS]";
    private static final String SOCKET_NAME = "OrbitalP2P";
    private static final int BUFFER_SIZE = 32768;
    /** EOS_P2P_MAX_PACKET_SIZE: EOS_P2P_SendPacket refuses anything larger. */
    private static final int MAX_PACKET = 1170;
    /** Larger packets travel as fragments: magic, message id, index and count, then the payload. */
    private static final byte[] FRAGMENT_MAGIC = "ORBFRAG1".getBytes(StandardCharsets.US_ASCII);
    private static final int FRAGMENT_HEADER = FRAGMENT_MAGIC.length + 4 + 2 + 2;
    private static final int FRAGMENT_PAYLOAD = MAX_PACKET - FRAGMENT_HEADER;
    private static final int MAX_FRAGMENTS = (BUFFER_SIZE + FRAGMENT_PAYLOAD - 1) / FRAGMENT_PAYLOAD;
    private static final int MAX_ASSEMBLIES = 64;
    /** EOS_EConnectionClosedReason values used here. */
    private static final int CLOSED_BY_LOCAL_USER = 1, CLOSED_BY_PEER = 2, CLOSED_TIMED_OUT = 3;
    /** EOS_EApplicationStatus values used here. */
    private static final int APP_BACKGROUND_SUSPENDED = 2, APP_FOREGROUND = 3;
    /** Delay between a server-side close and the native close, so the kick packet still leaves. */
    private static final long CLOSE_DELAY_MILLIS = 1000;
    /** Host-side inactivity limits: playing clients send snapshots constantly, loading ones only after the world arrives. */
    private static final long IDLE_TIMEOUT_MILLIS = 60_000, LOADING_TIMEOUT_MILLIS = 120_000;
    /** Client-side: how long to wait for the first packet of the host before giving up. */
    private static final long HANDSHAKE_TIMEOUT_MILLIS = 15_000;
    /** How long packets from a peer that is not (yet) a lobby member are held before it is refused. */
    private static final long ADMISSION_GRACE_MILLIS = 5000;
    /** Window of the packet-spam check; the limit setting is per 3 seconds and scales with it. */
    private static final long SPAM_WINDOW_MILLIS = 30000;
    private static final int MAX_HELD_PEERS = 16, MAX_HELD_PACKETS = 32;

    /** Last known EOS_ENetworkStatus reported by the platform, or -1; applied on the game thread. */
    private static volatile int networkStatus = -1;

    private final NetProvider fallback;
    private final PacketSerializer serializer = new PacketSerializer();

    //these must be heap buffers: the packet serializer copies them through
    //ByteBuffer.array(), which throws on direct buffers and would silently drop
    //every packet coming from the EOS transport.
    private final ByteBuffer writeBuffer = ByteBuffer.allocate(BUFFER_SIZE);
    private final ByteBuffer readBuffer = ByteBuffer.allocate(BUFFER_SIZE);
    private final byte[] pollBytes = new byte[BUFFER_SIZE];
    private final String[] pollSender = new String[1];
    private final String[] closedPeer = new String[2];
    private final byte[] fragmentBytes = new byte[MAX_PACKET];

    private final CopyOnWriteArrayList<EosConnection> connections = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<String, EosConnection> puidMap = new ConcurrentHashMap<>();
    /** Peers closed on the server side whose native close is deferred (PUID -> due time). */
    private final ConcurrentHashMap<String, Long> closing = new ConcurrentHashMap<>();
    /** Fragmented packets being rebuilt, per sender. */
    private final ConcurrentHashMap<String, Assembly> assemblies = new ConcurrentHashMap<>();
    /** Game-thread only: packets of peers waiting for their lobby membership to show up. */
    private final ObjectMap<String, Held> held = new ObjectMap<>();
    private final Ratekeeper sendErrorRate = new Ratekeeper(), refusedLogRate = new Ratekeeper();

    private volatile boolean hosting;
    private volatile String remoteServerPuid;
    private volatile long clientConnectTime;
    private volatile boolean clientReceived;
    /** Generation of the last init attempt; -1 means "not attempted yet". */
    private int initGeneration = -1;
    /** The thread that drives the SDK; every native call must run on it. */
    private volatile Thread gameThread;
    private boolean lifecycleHooked;
    private boolean appliedHosting;
    private String appliedRemoteHost = "", appliedPeers = "";
    private int appliedNetworkStatus = -1, appliedNetworkGeneration = -1;
    private long lastPeerRefresh;
    private int nextFragmentId, packetSpamLimit;

    public EosNetProvider(NetProvider fallback){
        this.fallback = fallback;
        //The EOS SDK is not thread safe: every call (tick, receive, send, login) must happen
        //on the same thread. The game loop is that thread. Trigger.update fires every frame,
        //also in the menu where the lobby is opened and during the client handshake;
        //Trigger.draw does not run there.
        Events.run(Trigger.update, this::pollFrame);
    }

    /** Reports the device network state (EOS_ENetworkStatus: 0 disabled, 1 offline, 2 online). Any thread. */
    public static void setNetworkStatus(int status){
        networkStatus = status;
    }

    private boolean isGameThread(){
        return Thread.currentThread() == gameThread;
    }

    /** Runs native work on the thread that ticks the SDK. */
    private void runOnGame(Runnable runnable){
        if(isGameThread()){
            runnable.run();
        }else{
            Core.app.post(runnable);
        }
    }

    /**
     * Hands a received packet to the game. The SDK is drained on the game thread, at the start
     * of Logic.update (the first listener), which is about where Core.app.post runnables run
     * anyway; posting from there only delayed every packet by one whole frame on each side.
     * Disconnects stay posted: they can come from inside a packet handler (kick, close). The one
     * exception is a peer closed by EOS, see drainClosedPeers.
     */
    private void dispatch(Runnable handler){
        if(isGameThread()){
            handler.run();
        }else{
            Core.app.post(handler);
        }
    }

    public boolean isEosActive(){
        return EosBridge.isAvailable();
    }

    /** Runs once per frame on the game thread: advances the SDK and drains incoming packets. */
    private void pollFrame(){
        gameThread = Thread.currentThread();
        hookLifecycle();

        if(!EosBridge.isAvailable()){
            //the platform must be created on the thread that drives the SDK: the EOS
            //SDK is not thread safe and mixing the init and the tick crashes it.
            if(initGeneration != EosBridge.generation()){
                initGeneration = EosBridge.generation();
                boolean ready = EosIdentityBridge.configured() && EosIdentityBridge.init();
                //a stub library (32-bit ABIs, SDK not provisioned) or a failed platform create
                //does not recover: a queued auth code must still reach the cloud account
                EosIdentityBridge.setPlatformUnavailable(!ready);
            }
            if(!EosBridge.isAvailable()){
                EosIdentityBridge.flushPending();
                return;
            }
        }

        //A Play Games auth code can arrive before the first frame, when the platform did not
        //exist yet. Replay it now that the SDK is up; the code is single-use and cannot be
        //re-requested without a new interactive sign-in.
        EosIdentityBridge.flushPending();

        try{
            //the network status and accept policy must be in place before the tick uses them
            applyPlatformState();
            if(EosBridge.nativeConsumeReloginRequest()){
                EosIdentityBridge.requestRelogin();
            }

            EosBridge.tick();
            //lobby create/join answers arrive through the EOS tick
            EosLobbies.poll();
            MobaEos.poll();
            packetSpamLimit = Administration.Config.packetSpamLimit.num();

            drainClosedPeers();

            int read;
            boolean received = false;
            while((read = EosBridge.nativeReceivePacket(pollSender, pollBytes)) > 0){
                String sender = pollSender[0];
                if(sender == null || sender.isEmpty()) continue;
                received = true;
                receive(sender, read);
            }

            if(hosting) admitHeld();
            //the packets above were handled inline and their answers (pingResponse among them) were
            //queued after this frame's tick: tick again so they do not wait for the next frame in
            //case the SDK only flushes its sockets while ticking
            if(received) EosBridge.tick();
            pruneAssemblies();
            checkTimeouts();
            flushClosing();
            //pending friend messages and unacknowledged resends also go out while the HUD is closed (throttled inside)
            if(!headless) FriendsChat.flushOutbox();
        }catch(Throwable e){
            Log.err("@ Poll error: @", TAG, e.getMessage());
        }
    }

    private void receive(String sender, int length){
        readBuffer.clear();
        readBuffer.put(pollBytes, 0, length);
        readBuffer.flip();

        //friend chat and voice ride the P2P transport with their own magics; peel them off before gameplay parsing
        if(MobaEos.receive(sender, readBuffer)) return;
        if(VoiceChat.tryReceive(sender, readBuffer)) return;
        if(FriendsChat.tryReceive(sender, readBuffer)) return;

        boolean fromHost = sender.equals(remoteServerPuid);
        if(!fromHost && (!hosting || closing.containsKey(sender))) return;
        if(!fromHost && !puidMap.containsKey(sender) && blocked(sender)) return;

        if(isFragment(readBuffer)){
            Assembly done = reassemble(sender, readBuffer);
            if(done == null) return;
            readBuffer.clear();
            readBuffer.put(done.data, 0, done.size);
            readBuffer.flip();
        }

        //a malformed packet must not kill the whole read loop
        Object obj;
        try{
            obj = serializer.read(readBuffer);
        }catch(Throwable e){
            Log.err("@ Malformed packet from @: @", TAG, sender, e.getMessage());
            return;
        }
        if(!(obj instanceof Packet packet)) return;

        //a packet that throws while being handled must only cost its own connection, never the
        //whole game (same as ArcNetProvider). The drain already runs on the game thread, so the
        //packets are handled right away instead of a frame later through Core.app.post (see dispatch).
        if(fromHost){
            clientReceived = true;
            dispatch(() -> {
                if(!sender.equals(remoteServerPuid)) return;
                try{
                    net.handleClientReceived(packet);
                }catch(Throwable e){
                    net.handleException(e);
                }
            });
            return;
        }

        EosConnection con = puidMap.get(sender);
        if(con == null){
            if(!admitted(sender)){
                hold(sender, packet);
                return;
            }
            con = openServerConnection(sender);
        }
        receiveServer(con, packet);
    }

    private void receiveServer(EosConnection con, Packet packet){
        con.lastReceived = Time.millis();
        //Packets are drained once per frame, so after a stall on either side (app in the
        //background, Wi-Fi asleep) seconds of backlog land in one frame. Measured over the
        //3 s window ArcNet uses, that backlog reads as spam and bans an honest player.
        if(packetSpamLimit > 0 && !con.packetRate.allow(SPAM_WINDOW_MILLIS, packetSpamLimit * (int)(SPAM_WINDOW_MILLIS / 3000))){
            Log.warn("@ Blacklisting @ as potential DOS attack - packet spam.", TAG, con.address);
            con.close();
            con.blacklist();
            return;
        }
        dispatch(() -> {
            try{
                net.handleServerReceived(con, packet);
            }catch(Throwable e){
                serverError(con, e);
            }
        });
    }

    private void serverError(EosConnection con, Throwable e){
        //only drop the peer if there are two errors within a short span of time
        if(Time.timeSinceMillis(con.lastErrorTime) < 2000){
            Log.err("Closing connection due to error: " + con.address + " / " + con.uuid, e);
            con.close();
        }else{
            con.lastErrorTime = Time.millis();
            Log.err("Error reading packet from connection: " + con.address + " / " + con.uuid, e);
        }
    }

    private EosConnection openServerConnection(String puid){
        EosConnection con = new EosConnection(puid);
        connections.add(con);
        puidMap.put(puid, con);
        //must take the same path as the packets, or the first ones would be handled before the Connect
        dispatch(() -> {
            Connect c = new Connect();
            c.addressTCP = PREFIX + puid;
            try{
                net.handleServerReceived(con, c);
            }catch(Throwable e){
                serverError(con, e);
            }
        });
        return con;
    }

    /**
     * The lobby is the door of an EOS match: only members of the lobby this host owns get in,
     * up to its size. Without a lobby nobody joins over EOS, since the host PUID never changes
     * and anyone who learned it could otherwise walk in.
     */
    private boolean admitted(String puid){
        if(blocked(puid) || !EosLobbies.ownsCurrentLobby()) return false;

        boolean member = false;
        for(String other : EosLobbies.members()){
            if(puid.equals(other)){
                member = true;
                break;
            }
        }
        int max = EosLobbies.maxMembers();
        //the host itself takes one of the lobby slots
        return member && (max <= 0 || connections.size() < max - 1);
    }

    private boolean blocked(String puid){
        if(netServer == null) return false;
        Administration admins = netServer.admins;
        String address = PREFIX + puid;
        var info = admins.getInfoOptional(EosPlayerIdentity.uuid(puid));
        return admins.isDosBlacklisted(address) || admins.isIPBanned(address) || (info != null && info.banned);
    }

    boolean hasRemoteServer(){
        return remoteServerPuid != null;
    }

    private void hold(String puid, Packet packet){
        Held entry = held.get(puid);
        if(entry == null){
            if(held.size >= MAX_HELD_PEERS) return;
            held.put(puid, entry = new Held());
        }
        if(entry.packets.size < MAX_HELD_PACKETS) entry.packets.add(packet);
    }

    /** A new member's first P2P packets can arrive before the lobby update that lists it reaches the host. */
    private void admitHeld(){
        if(held.isEmpty()) return;
        long now = Time.millis();
        for(String puid : held.keys().toSeq()){
            Held entry = held.get(puid);
            //packets are handled inline now: one of them may have closed the server and cleared held
            if(entry == null) continue;
            if(admitted(puid)){
                held.remove(puid);
                EosConnection con = puidMap.get(puid);
                if(con == null) con = openServerConnection(puid);
                for(Packet packet : entry.packets) receiveServer(con, packet);
            }else if(now - entry.since > ADMISSION_GRACE_MILLIS){
                held.remove(puid);
                assemblies.remove(puid);
                if(refusedLogRate.allow(5000, 3)){
                    Log.info("@ Refused P2P peer @: not a member of this host's lobby, or the lobby is full", TAG, puid);
                }
                EosBridge.nativeCloseConnection(puid, SOCKET_NAME);
            }
        }
    }

    private void drainClosedPeers(){
        int reason;
        while((reason = EosBridge.nativePollClosedPeer(closedPeer)) != -1){
            String puid = closedPeer[0], socket = closedPeer[1];
            //our own closes report "closed by local user" and were handled when we made them;
            //an interruption may recover, and the inactivity timeouts cover it if it does not
            if(puid == null || puid.isEmpty() || !SOCKET_NAME.equals(socket)
                || reason == CLOSED_BY_LOCAL_USER || reason == EosBridge.PEER_EVENT_INTERRUPTED) continue;

            //the old session is already gone: a deferred close would only hit a reconnection of the same peer
            closing.remove(puid);
            String why = reason == CLOSED_TIMED_OUT ? "timeout" : reason == CLOSED_BY_PEER ? "closed" : "error";
            EosConnection con = puidMap.get(puid);
            if(con != null){
                con.disconnect(why, false, true);
            }else if(puid.equals(remoteServerPuid)){
                dropClient(why);
            }
            held.remove(puid);
            assemblies.remove(puid);
        }
    }

    /** Any peer can start an assembly before admission: drop those of peers that never became a connection. */
    private void pruneAssemblies(){
        if(assemblies.isEmpty()) return;
        long now = Time.millis();
        String host = remoteServerPuid;
        for(var entry : assemblies.entrySet()){
            String puid = entry.getKey();
            if(!puidMap.containsKey(puid) && !puid.equals(host) && now - entry.getValue().touched > ADMISSION_GRACE_MILLIS){
                assemblies.remove(puid);
            }
        }
    }

    private void checkTimeouts(){
        long now = Time.millis();
        for(EosConnection con : connections){
            long limit = con.hasConnected ? IDLE_TIMEOUT_MILLIS : LOADING_TIMEOUT_MILLIS;
            if(now - con.lastReceived > limit){
                Log.info("@ Closing idle P2P connection @", TAG, con.address);
                con.disconnect("timeout", true);
            }
        }
        if(remoteServerPuid != null && !clientReceived && now - clientConnectTime > HANDSHAKE_TIMEOUT_MILLIS){
            Log.warn("@ No answer from the EOS host @", TAG, remoteServerPuid);
            dropClient("timeout");
        }
    }

    private void flushClosing(){
        if(closing.isEmpty()) return;
        long now = Time.millis();
        for(var entry : closing.entrySet()){
            if(now >= entry.getValue()){
                closing.remove(entry.getKey());
                EosBridge.nativeCloseConnection(entry.getKey(), SOCKET_NAME);
            }
        }
    }

    /** Client side: the host went away. Cleans up like {@link #disconnectClient()}, but tells the game why. */
    private void dropClient(String reason){
        String host = remoteServerPuid;
        if(host == null) return;
        remoteServerPuid = null;
        EosLobbyRoster.clear();
        assemblies.remove(host);
        EosBridge.nativeCloseConnection(host, SOCKET_NAME);
        EosLobbies.leave();
        Disconnect disconnect = new Disconnect();
        disconnect.reason = reason;
        Core.app.post(() -> net.handleClientReceived(disconnect));
    }

    private void applyPlatformState(){
        int status = networkStatus;
        if(status >= 0 && (status != appliedNetworkStatus || appliedNetworkGeneration != EosBridge.generation())){
            EosBridge.nativeSetNetworkStatus(status);
            appliedNetworkStatus = status;
            appliedNetworkGeneration = EosBridge.generation();
        }

        //incoming game connections are accepted natively only while hosting, or from the joined host
        boolean host = hosting;
        if(host != appliedHosting){
            EosBridge.nativeSetHosting(host);
            appliedHosting = host;
        }
        String remote = remoteServerPuid == null ? "" : remoteServerPuid;
        if(!remote.equals(appliedRemoteHost)){
            EosBridge.nativeSetRemoteHost(remote);
            appliedRemoteHost = remote;
        }

        //friend chat and voice sockets only accept saved friends with a known PUID
        if(Time.timeSinceMillis(lastPeerRefresh) > 2000){
            lastPeerRefresh = Time.millis();
            Seq<String> peers = new Seq<>();
            for(Friends.Friend friend : Friends.load()){
                if(friend.puid != null && !friend.puid.isEmpty()) peers.add(friend.puid);
            }
            peers.sort();
            String key = peers.toString(",");
            if(!key.equals(appliedPeers)){
                EosBridge.nativeSetAllowedPeers(peers.toArray(String.class));
                appliedPeers = key;
            }
        }
    }

    private void hookLifecycle(){
        if(lifecycleHooked || Core.app == null) return;
        lifecycleHooked = true;
        if(!Core.app.isAndroid()) return;
        //EOS must know when a mobile app leaves the foreground; Arc calls pause/resume on the
        //thread that ticks the SDK, and resume before the next update (and so before the tick).
        //Added from a posted runnable: this runs while the app iterates its listeners.
        Core.app.post(() -> Core.app.addListener(new ApplicationListener(){
            @Override
            public void pause(){
                if(EosBridge.isAvailable()) EosBridge.nativeSetApplicationStatus(APP_BACKGROUND_SUSPENDED);
            }

            @Override
            public void resume(){
                if(EosBridge.isAvailable()) EosBridge.nativeSetApplicationStatus(APP_FOREGROUND);
            }
        }));
    }

    private static boolean isFragment(ByteBuffer buffer){
        if(buffer.remaining() < FRAGMENT_HEADER) return false;
        int start = buffer.position();
        for(int i = 0; i < FRAGMENT_MAGIC.length; i++){
            if(buffer.get(start + i) != FRAGMENT_MAGIC[i]) return false;
        }
        return true;
    }

    /** @return the finished assembly when its last fragment arrives, otherwise null. */
    private @Nullable Assembly reassemble(String sender, ByteBuffer buffer){
        buffer.position(buffer.position() + FRAGMENT_MAGIC.length);
        int id = buffer.getInt();
        int index = buffer.getShort() & 0xffff;
        int count = buffer.getShort() & 0xffff;
        int length = buffer.remaining();
        if(count < 2 || count > MAX_FRAGMENTS || index >= count || length > FRAGMENT_PAYLOAD) return null;

        Assembly assembly = assemblies.get(sender);
        if(assembly != null) assembly.touched = Time.millis();
        if(index == 0){
            if(assembly == null){
                if(assemblies.size() >= MAX_ASSEMBLIES) return null;
                assemblies.put(sender, assembly = new Assembly());
            }
            assembly.id = id;
            assembly.count = count;
            assembly.next = 0;
            assembly.size = 0;
        }else if(assembly == null || assembly.id != id || assembly.count != count || assembly.next != index){
            //fragments travel on the reliable ordered channel: a gap means the message is lost, wait for the next one
            if(assembly != null) assembly.next = -1;
            return null;
        }
        if(assembly.size + length > BUFFER_SIZE){
            assembly.next = -1;
            return null;
        }
        buffer.get(assembly.data, assembly.size, length);
        assembly.size += length;
        if(++assembly.next < assembly.count) return null;
        assembly.next = -1;
        return assembly;
    }

    // ── NetProvider implementation ──────────────────────────────────────────

    @Override
    public void connectClient(String ip, int port, Runnable success) throws IOException{
        if(ip != null && ip.startsWith(PREFIX)){
            if(!EosBridge.isAvailable()){
                throw new IOException("EOS P2P native library is not available.");
            }
            String host = ip.substring(PREFIX.length()).trim();
            //without a PUID of our own every packet is refused natively; fail now instead of
            //waiting for the data timeout with no hint of the cause
            String local = EosBridge.nativeGetLocalPuid();
            //a joined lobby would keep a slot for a guest that never connects
            if(local == null || local.isEmpty()){
                EosLobbies.leave();
                throw new IOException("EOS login required: no ProductUserId yet.");
            }
            if(host.isEmpty() || host.equals(local)){
                EosLobbies.leave();
                throw new IOException("Invalid EOS host address: " + ip);
            }
            assemblies.remove(host);
            clientReceived = false;
            clientConnectTime = Time.millis();
            remoteServerPuid = host;
            Core.app.post(() -> {
                //the connect packet carries the server address; the client reads it
                //to derive the session id, so it cannot be left null.
                Connect connect = new Connect();
                connect.addressTCP = PREFIX + host;
                net.handleClientReceived(connect);
                if(success != null) success.run();
            });
        }else{
            fallback.connectClient(ip, port, success);
        }
    }

    @Override
    public void sendClient(Object object, boolean reliable){
        if(remoteServerPuid != null && EosBridge.isAvailable()){
            sendInternal(remoteServerPuid, object, reliable);
        }else{
            fallback.sendClient(object, reliable);
        }
    }

    @Override
    public void disconnectClient(){
        String host = remoteServerPuid;
        if(host != null){
            remoteServerPuid = null;
            EosLobbyRoster.clear();
            assemblies.remove(host);
            //a guest stays in the lobby for the whole match and leaves it with the match
            runOnGame(() -> {
                if(EosBridge.isAvailable()) EosBridge.nativeCloseConnection(host, SOCKET_NAME);
                EosLobbies.leave();
            });
            Core.app.post(() -> net.handleClientReceived(new Disconnect()));
        }
        fallback.disconnectClient();
    }

    @Override
    public void discoverServers(Cons<Host> callback, Runnable done){
        // Delegate LAN/standard discovery to fallback. EOS lobbies are not browsed:
        //the player joins one by ID and the owner PUID comes from the lobby itself.
        fallback.discoverServers(callback, done);
    }

    @Override
    public void pingHost(String address, int port, Cons<Host> valid, Cons<Exception> failed){
        if(address != null && address.startsWith(PREFIX)){
            //this runs on the ping executor: answer on the game thread like ArcNetProvider
            if(!EosBridge.isAvailable()){
                Core.app.post(() -> failed.get(new IOException("EOS P2P is not available.")));
                return;
            }
            Host host = new Host(0, "EOS P2P Host", address, "", 0, 1, Version.build, Version.type, Gamemode.survival, 0, "", null);
            Core.app.post(() -> valid.get(host));
        }else{
            fallback.pingHost(address, port, valid, failed);
        }
    }

    @Override
    public void hostServer(int port) throws IOException{
        fallback.hostServer(port);
        //also when the platform comes up later: pollFrame forwards the flag to the native accept policy
        hosting = true;
    }

    @Override
    public Iterable<? extends NetConnection> getConnections(){
        if(!hosting) return fallback.getConnections();
        Seq<NetConnection> all = new Seq<>();
        for(NetConnection c : fallback.getConnections()) all.add(c);
        for(EosConnection c : connections) all.add(c);
        return all;
    }

    @Override
    public void closeServer(){
        boolean wasHosting = hosting;
        hosting = false;
        //Net.reset() closes the server before every client connect too: only a host leaves its
        //lobby here, a guest that just joined one must stay in it
        if(wasHosting) runOnGame(EosLobbies::leave);
        long due = Time.millis() + CLOSE_DELAY_MILLIS;
        for(EosConnection c : connections){
            //the serverClose kick was just queued; closing now would drop it (see EosConnection.close)
            c.connected = false;
            closing.put(c.puid, due);
            assemblies.remove(c.puid);
        }
        connections.clear();
        puidMap.clear();
        if(wasHosting){
            runOnGame(held::clear);
            //assemblies of peers that never got admitted are not tied to any connection
            String host = remoteServerPuid;
            //through Map: ConcurrentHashMap.keySet() returns KeySetView, a signature Android 9 lacks
            ((java.util.Map<String, Assembly>)assemblies).keySet().removeIf(puid -> !puid.equals(host));
        }
        fallback.closeServer();
    }

    @Override
    public void setConnectFilter(ServerConnectFilter connectFilter){
        fallback.setConnectFilter(connectFilter);
    }

    @Override
    public @Nullable ServerConnectFilter getConnectFilter(){
        return fallback.getConnectFilter();
    }

    private void sendInternal(String targetPuid, Object object, boolean reliable){
        byte[] data;
        synchronized(writeBuffer){
            writeBuffer.clear();
            serializer.write(writeBuffer, object);
            writeBuffer.flip();
            data = new byte[writeBuffer.remaining()];
            writeBuffer.get(data);
        }
        //streams are sent from NetServer's executor; the SDK may only be touched by the game thread
        if(isGameThread()){
            sendBytes(targetPuid, data, reliable);
        }else{
            Core.app.post(() -> sendBytes(targetPuid, data, reliable));
        }
    }

    private void sendBytes(String targetPuid, byte[] data, boolean reliable){
        if(!EosBridge.isAvailable()) return;
        int length = data.length;
        boolean sent;
        if(length <= MAX_PACKET){
            sent = EosBridge.nativeSendPacket(targetPuid, SOCKET_NAME, data, length, reliable);
        }else{
            //rules, team lists and block configs can exceed one EOS packet: split them on the
            //reliable ordered channel, which delivers the pieces in order
            int count = (length + FRAGMENT_PAYLOAD - 1) / FRAGMENT_PAYLOAD;
            int id = nextFragmentId++;
            ByteBuffer fragment = ByteBuffer.wrap(fragmentBytes);
            sent = true;
            for(int i = 0; i < count && sent; i++){
                int offset = i * FRAGMENT_PAYLOAD, size = Math.min(FRAGMENT_PAYLOAD, length - offset);
                fragment.clear();
                fragment.put(FRAGMENT_MAGIC).putInt(id).putShort((short)i).putShort((short)count).put(data, offset, size);
                sent = EosBridge.nativeSendPacket(targetPuid, SOCKET_NAME, fragmentBytes, fragment.position(), true);
            }
        }
        if(!sent && sendErrorRate.allow(5000, 3)){
            Log.warn("@ EOS refused a @ packet of @ bytes to @", TAG, reliable ? "reliable" : "unreliable", length, targetPuid);
        }
    }

    /** A fragmented packet being rebuilt. */
    private static class Assembly{
        final byte[] data = new byte[BUFFER_SIZE];
        int id, count, size, next = -1;
        long touched = Time.millis();
    }

    /** Packets of a peer waiting for admission. */
    private static class Held{
        final long since = Time.millis();
        final Seq<Packet> packets = new Seq<>();
    }

    public class EosConnection extends NetConnection{
        public final String puid;
        private volatile boolean connected = true;
        volatile long lastReceived = Time.millis();
        long lastErrorTime;

        public EosConnection(String puid){
            super(PREFIX + puid);
            this.puid = puid;
        }

        @Override
        public void send(Object object, boolean reliable){
            if(connected) sendInternal(puid, object, reliable);
        }

        @Override
        public boolean isConnected(){
            return connected;
        }

        @Override
        public void close(){
            disconnect(null, true);
        }

        /**
         * @param reason      the Disconnect reason handed to the server
         * @param closeNative whether our side of the P2P session still has to be closed
         */
        void disconnect(@Nullable String reason, boolean closeNative){
            disconnect(reason, closeNative, false);
        }

        /**
         * @param inline handle the Disconnect right away. Only for callers on the game thread outside
         *               any packet handler (drainClosedPeers): a reconnection of the same peer drained in
         *               the same frame is handled inline, and must not find the old player still there.
         */
        void disconnect(@Nullable String reason, boolean closeNative, boolean inline){
            if(!connected) return;
            connected = false;
            connections.remove(this);
            puidMap.remove(puid, this);
            assemblies.remove(puid);
            //EOS_P2P_CloseConnection drops packets still queued locally, and a kick is sent right
            //before the close: close natively a moment later and ignore the peer meanwhile
            if(closeNative) closing.put(puid, Time.millis() + CLOSE_DELAY_MILLIS);
            Disconnect disconnect = new Disconnect();
            disconnect.reason = reason;
            if(inline && isGameThread()){
                try{
                    net.handleServerReceived(this, disconnect);
                }catch(Throwable e){
                    Log.err("Error handling disconnect of " + address, e);
                }
            }else{
                Core.app.post(() -> net.handleServerReceived(this, disconnect));
            }
        }
    }
}

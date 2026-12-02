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

import java.io.*;
import java.nio.*;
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

    private final NetProvider fallback;
    private final PacketSerializer serializer = new PacketSerializer();

    //these must be heap buffers: the packet serializer copies them through
    //ByteBuffer.array(), which throws on direct buffers and would silently drop
    //every packet coming from the EOS transport.
    private final ByteBuffer writeBuffer = ByteBuffer.allocate(BUFFER_SIZE);
    private final ByteBuffer readBuffer = ByteBuffer.allocate(BUFFER_SIZE);
    private final byte[] pollBytes = new byte[BUFFER_SIZE];
    private final String[] pollSender = new String[1];

    private final CopyOnWriteArrayList<EosConnection> connections = new CopyOnWriteArrayList<>();
    private final ObjectMap<String, EosConnection> puidMap = new ObjectMap<>();

    private volatile boolean hosting;
    private volatile String remoteServerPuid;
    private volatile EosConnection clientConnection;
    /** Generation of the last init attempt; -1 means "not attempted yet". */
    private int initGeneration = -1;

    public EosNetProvider(NetProvider fallback){
        this.fallback = fallback;
        //The EOS SDK is not thread safe: every call (tick, receive, send, login) must happen
        //on the same thread. The game loop is that thread, so the provider is driven from
        //the render/update event instead of a background thread.
        Events.run(Trigger.draw, this::pollFrame);
    }

    public boolean isEosActive(){
        return EosBridge.isAvailable();
    }

    /** Runs once per frame on the game thread: advances the SDK and drains incoming packets. */
    private void pollFrame(){
        if(!EosBridge.isAvailable()){
            //the platform must be created on the thread that drives the SDK: the EOS
            //SDK is not thread safe and mixing the init and the tick crashes it.
            if(initGeneration != EosBridge.generation() && EosIdentityBridge.configured()){
                initGeneration = EosBridge.generation();
                EosIdentityBridge.init();
            }
            if(!EosBridge.isAvailable()) return;
        }

        //A Play Games auth code can arrive before the first frame, when the platform did not
        //exist yet. Replay it now that the SDK is up; the code is single-use and cannot be
        //re-requested without a new interactive sign-in.
        EosIdentityBridge.flushPending();

        try{
            EosBridge.tick();
            //lobby create/join answers arrive through the EOS tick
            EosLobbies.poll();

            int read;
            while((read = EosBridge.nativeReceivePacket(pollSender, pollBytes)) > 0){
                String sender = pollSender[0];
                if(sender == null || sender.isEmpty()) continue;

                readBuffer.clear();
                readBuffer.put(pollBytes, 0, read);
                readBuffer.flip();

                //a malformed packet must not kill the whole read loop
                Object obj;
                try{
                    obj = serializer.read(readBuffer);
                }catch(Throwable e){
                    Log.err("@ Malformed packet from @: @", TAG, sender, e.getMessage());
                    continue;
                }
                if(!(obj instanceof Packet packet)) continue;
                //the packets are handled in the update queue, not during rendering
                if(hosting){
                    EosConnection con = getOrCreateServerConnection(sender);
                    if(con != null){
                        Core.app.post(() -> net.handleServerReceived(con, packet));
                    }
                }else if(remoteServerPuid != null && remoteServerPuid.equals(sender)){
                    Core.app.post(() -> net.handleClientReceived(packet));
                }
            }
        }catch(Throwable e){
            Log.err("@ Poll error: @", TAG, e.getMessage());
        }
    }

    private EosConnection getOrCreateServerConnection(String puid){
        EosConnection con = puidMap.get(puid);
        if(con == null){
            con = new EosConnection(puid);
            EosConnection finalCon = con;
            connections.add(con);
            puidMap.put(puid, con);
            Core.app.post(() -> {
                Connect c = new Connect();
                c.addressTCP = PREFIX + puid;
                net.handleServerReceived(finalCon, c);
            });
        }
        return con;
    }

    // ── NetProvider implementation ──────────────────────────────────────────

    @Override
    public void connectClient(String ip, int port, Runnable success) throws IOException{
        if(ip != null && ip.startsWith(PREFIX)){
            if(!EosBridge.isAvailable()){
                throw new IOException("EOS P2P native library is not available.");
            }
            remoteServerPuid = ip.substring(PREFIX.length());
            clientConnection = new EosConnection(remoteServerPuid);
            Core.app.post(() -> {
                //the connect packet carries the server address; the client reads it
                //to derive the session id, so it cannot be left null.
                Connect connect = new Connect();
                connect.addressTCP = PREFIX + remoteServerPuid;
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
        if(remoteServerPuid != null){
            EosBridge.nativeCloseConnection(remoteServerPuid, SOCKET_NAME);
            remoteServerPuid = null;
            clientConnection = null;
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
            if(!EosBridge.isAvailable()){
                failed.get(new IOException("EOS P2P is not available."));
                return;
            }
            valid.get(new Host(0, "EOS P2P Host", address, "", 0, 1, Version.build, Version.type, Gamemode.survival, 0, "", null));
        }else{
            fallback.pingHost(address, port, valid, failed);
        }
    }

    @Override
    public void hostServer(int port) throws IOException{
        fallback.hostServer(port);
        if(EosBridge.isAvailable()){
            hosting = true;
        }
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
        hosting = false;
        EosLobbies.leave();
        for(EosConnection c : connections){
            EosBridge.nativeCloseConnection(c.puid, SOCKET_NAME);
        }
        connections.clear();
        puidMap.clear();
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
        synchronized(writeBuffer){
            writeBuffer.clear();
            serializer.write(writeBuffer, object);
            writeBuffer.flip();
            int len = writeBuffer.remaining();
            byte[] data = new byte[len];
            writeBuffer.get(data);
            EosBridge.nativeSendPacket(targetPuid, SOCKET_NAME, data, len, reliable);
        }
    }

    public class EosConnection extends NetConnection{
        public final String puid;
        private volatile boolean connected = true;

        public EosConnection(String puid){
            super(PREFIX + puid);
            this.puid = puid;
        }

        @Override
        public void send(Object object, boolean reliable){
            if(connected) sendInternal(puid, object, reliable);
        }

        @Override
        public void close(){
            if(connected){
                connected = false;
                EosBridge.nativeCloseConnection(puid, SOCKET_NAME);
                connections.remove(this);
                puidMap.remove(puid);
                Core.app.post(() -> net.handleServerReceived(this, new Disconnect()));
            }
        }
    }
}

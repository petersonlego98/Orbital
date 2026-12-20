package orbital.game.multiplayer;

import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Own P2P UDP transport. One non-blocking dual-stack socket and one multiplexed I/O thread per node
 * (never one thread per player). Supports unreliable-sequenced and reliable fragmented channels,
 * binary heartbeats/pings, latency measurement, NAT keep-alive and relay routing via the target id in the header.
 */
public final class UdpTransport implements Transport{
    private static final int magic = 0x4F4D5431;
    private static final byte TYPE_DATA = 1, TYPE_ACK = 2, TYPE_PING = 3, TYPE_PONG = 4, TYPE_KEEPALIVE = 5, TYPE_RELAY_REGISTER = 6;
    private static final int headerBytes = 36, fragHeaderBytes = 8;
    private static final int maxPayload = MpConfig.maxDatagramBytes - headerBytes;
    private static final int maxReliableChunk = maxPayload - fragHeaderBytes;

    private final long selfId;
    private final boolean ipv6Requested;
    private volatile int roomHash;
    private DatagramChannel channel;
    private volatile InetSocketAddress stunServer;
    private final BlockingQueue<byte[]> stunReplies = new ArrayBlockingQueue<>(4);

    byte[] bindingRequest(InetSocketAddress server, byte[] request, int timeout) throws Exception{
        stunReplies.clear();
        stunServer = server;
        try{
            channel.send(ByteBuffer.wrap(request), server);
            return stunReplies.poll(timeout, TimeUnit.MILLISECONDS);
        }finally{
            stunServer = null;
        }
    }
    private Selector selector;
    private Thread thread;
    private volatile boolean running;
    private boolean dualStack;
    private int port;

    private final ConcurrentLinkedQueue<Out> outQueue = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Event> events = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<ProbeAnswer> probeAnswers = new ConcurrentLinkedQueue<>();
    private final ConcurrentHashMap<String, Pending> pending = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Peer> peers = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, AtomicInteger> reliableSeq = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, AtomicInteger> unreliableSeq = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Recent> reliableRecent = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Integer> lastUnreliable = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Assembler> fragments = new ConcurrentHashMap<>();
    private final AtomicInteger fragmentIds = new AtomicInteger();
    private long lastKeepAlive, lastPing;
    private volatile Out relayRegistration;

    private static class Out{
        final String host; final int port; final byte[] packet;
        Out(String host, int port, byte[] packet){ this.host = host; this.port = port; this.packet = packet; }
    }

    private static class Pending{
        final Out out; volatile long nextAt; volatile int attempts;
        Pending(Out out, long nextAt){ this.out = out; this.nextAt = nextAt; }
    }

    private static class Peer{
        final long id;
        volatile String host;
        volatile int port;
        volatile int latencyMs;
        volatile long lastSeen;
        Peer(long id, String host, int port){
            this.id = id; this.host = host; this.port = port; this.lastSeen = System.currentTimeMillis();
        }
    }

    private static class Recent{
        final LinkedHashSet<Integer> values = new LinkedHashSet<>();
        boolean add(int seq){
            if(values.contains(seq)) return false;
            values.add(seq);
            if(values.size() > 1024){
                Iterator<Integer> it = values.iterator();
                if(it.hasNext()){ it.next(); it.remove(); }
            }
            return true;
        }
    }

    private static class Assembler{
        final long created = System.currentTimeMillis();
        final byte[][] chunks;
        final boolean[] got;
        int received;
        Assembler(int count){ chunks = new byte[count][]; got = new boolean[count]; }
        boolean complete(){ return received == chunks.length; }
        byte[] join(){
            int total = 0;
            for(byte[] c : chunks) total += c == null ? 0 : c.length;
            byte[] out = new byte[total];
            int at = 0;
            for(byte[] c : chunks){ if(c != null){ System.arraycopy(c, 0, out, at, c.length); at += c.length; } }
            return out;
        }
    }

    public UdpTransport(long selfId){
        this(selfId, true);
    }

    public UdpTransport(long selfId, boolean ipv6Requested){
        this.selfId = selfId;
        this.ipv6Requested = ipv6Requested;
    }

    public void setRoomCode(String code){
        this.roomHash = code == null || code.isEmpty() ? 0 : NetUtil.roomHash(code);
    }

    @Override
    public void start(int requestedPort) throws Exception{
        if(running) return;
        if(ipv6Requested) open(true, requestedPort);
        if(channel == null) open(false, requestedPort);
        channel.configureBlocking(false);
        selector = Selector.open();
        channel.register(selector, SelectionKey.OP_READ);
        running = true;
        thread = new Thread(this::loop, "Orbital-MP-IO-" + Long.toHexString(selfId));
        thread.setDaemon(true);
        thread.start();
    }

    private void open(boolean ipv6, int requestedPort) throws IOException{
        DatagramChannel candidate = null;
        try{
            candidate = DatagramChannel.open(ipv6 ? StandardProtocolFamily.INET6 : StandardProtocolFamily.INET);
            candidate.configureBlocking(false);
            try{ candidate.setOption(StandardSocketOptions.SO_REUSEADDR, true); }catch(Exception ignored){}
            InetAddress bind = ipv6 ? InetAddress.getByName("::") : InetAddress.getByName("0.0.0.0");
            candidate.bind(new InetSocketAddress(bind, requestedPort));
            channel = candidate;
            port = ((InetSocketAddress)candidate.getLocalAddress()).getPort();
            ipv6Socket = ipv6;
            dualStack = ipv6;
        }catch(Exception e){
            if(candidate != null){ try{ candidate.close(); }catch(Exception ignored){} }
            if(!ipv6) throw e instanceof IOException ? (IOException)e : new IOException(e);
        }
    }

    private boolean ipv6Socket;

    @Override public int port(){ return port; }
    @Override public boolean dualStack(){ return dualStack; }
    @Override public List<String> localAddresses(){
        List<String> out = new ArrayList<>();
        out.addAll(NetUtil.localLanIpv4());
        out.addAll(NetUtil.localGlobalIpv6());
        return out;
    }

    @Override
    public void send(Endpoint to, Delivery delivery, byte[] payload){
        if(to == null || payload == null) return;
        if(delivery == Delivery.UNRELIABLE_SEQUENCED && payload.length > MpConfig.maxDatagramBytes - headerBytes){
            throw new IllegalArgumentException("payload too large for safe UDP MTU");
        }
        Peer peer = peers.computeIfAbsent(to.peerId, id -> new Peer(id, to.host, to.port));
        peer.host = to.host;
        peer.port = to.port;
        if(delivery == Delivery.RELIABLE){
            int fragId = fragmentIds.incrementAndGet();
            int count = Math.max(1, (payload.length + maxReliableChunk - 1) / maxReliableChunk);
            if(count > 120) throw new IllegalArgumentException("payload requires too many fragments");
            int base = reliableSeq.computeIfAbsent(to.peerId, id -> new AtomicInteger()).getAndAdd(count);
            for(int i = 0; i < count; i++){
                int from = i * maxReliableChunk, toByte = Math.min(payload.length, from + maxReliableChunk);
                byte[] chunk = Arrays.copyOfRange(payload, from, toByte);
                byte[] body = new byte[fragHeaderBytes + chunk.length];
                ByteBuffer.wrap(body).putInt(fragId).putShort((short)i).putShort((short)count).put(chunk);
                int seq = base + i;
                byte[] packet = buildPacket(TYPE_DATA, (byte)1, seq, 0, selfId, to.peerId, roomHash, body, 0, body.length);
                Out out = new Out(to.host, to.port, packet);
                pending.put(to.peerId + ":" + seq, new Pending(out, System.currentTimeMillis() + MpConfig.reliableRetryMs));
                enqueue(out);
            }
        }else{
            int seq = unreliableSeq.computeIfAbsent(to.peerId, id -> new AtomicInteger()).incrementAndGet();
            byte[] packet = buildPacket(TYPE_DATA, (byte)0, seq, 0, selfId, to.peerId, roomHash, payload, 0, payload.length);
            enqueue(new Out(to.host, to.port, packet));
        }
    }

    private void enqueue(Out out){
        outQueue.add(out);
        Selector s = selector;
        if(s != null) s.wakeup();
    }

    @Override
    public void probe(String host, int port){
        byte[] token = new byte[8];
        ByteBuffer.wrap(token).putLong(System.currentTimeMillis());
        byte[] packet = buildPacket(TYPE_PING, (byte)0, 0, 0, selfId, 0, roomHash, token, 0, token.length);
        enqueue(new Out(host, port, packet));
    }

    @Override
    public List<Event> pollEvents(){
        List<Event> drained = new ArrayList<>();
        Event e;
        while((e = events.poll()) != null) drained.add(e);
        return drained;
    }

    @Override
    public List<ProbeAnswer> pollProbeAnswers(){
        List<ProbeAnswer> drained = new ArrayList<>();
        ProbeAnswer e;
        while((e = probeAnswers.poll()) != null) drained.add(e);
        return drained;
    }

    /** Current transport address learned from the peer's latest datagram (supports Wi-Fi/mobile roaming). */
    public Transport.Endpoint endpointFor(long peerId){
        Peer p = peers.get(peerId);
        return p == null ? null : new Transport.Endpoint(p.host, p.port, peerId);
    }

    @Override public int latencyMs(long peerId){
        Peer p = peers.get(peerId);
        return p == null ? -1 : p.latencyMs;
    }

    @Override public long lastSeen(long peerId){
        Peer p = peers.get(peerId);
        return p == null ? 0 : p.lastSeen;
    }

    @Override
    public void registerRelay(String relayHost, int relayPort, String roomCode){
        if(relayHost == null || relayHost.isEmpty() || relayPort <= 0) return;
        byte[] body = (roomCode == null ? "" : roomCode).getBytes(StandardCharsets.UTF_8);
        int hash = roomCode == null ? roomHash : NetUtil.roomHash(roomCode);
        byte[] packet = buildPacket(TYPE_RELAY_REGISTER, (byte)1, 0, 0, selfId, 0, hash, body, 0, body.length);
        relayRegistration = new Out(relayHost, relayPort, packet);
        enqueue(relayRegistration);
    }

    @Override
    public void close(){
        try{ drainOutgoing(); }catch(Throwable ignored){}
        running = false;
        Selector s = selector;
        if(s != null) s.wakeup();
        if(channel != null){ try{ channel.close(); }catch(Exception ignored){} }
        if(selector != null){ try{ selector.close(); }catch(Exception ignored){} }
        if(thread != null){ try{ thread.join(500); }catch(Exception ignored){} }
        pending.clear(); outQueue.clear(); fragments.clear();
    }

    private void loop(){
        ByteBuffer buffer = ByteBuffer.allocate(MpConfig.maxDatagramBytes + 64);
        while(running){
            try{
                drainOutgoing();
                long now = System.currentTimeMillis();
                retransmit(now);
                periodic(now);
                cleanAssemblers(now);
                int ready = selector.select(8);
                if(ready > 0){
                    Iterator<SelectionKey> keys = selector.selectedKeys().iterator();
                    while(keys.hasNext()){
                        SelectionKey key = keys.next();
                        keys.remove();
                        if(!key.isReadable()) continue;
                        while(true){
                            buffer.clear();
                            SocketAddress source = channel.receive(buffer);
                            if(source == null) break;
                            buffer.flip();
                            byte[] data = new byte[buffer.remaining()];
                            buffer.get(data);
                            handlePacket(source, data, now);
                        }
                    }
                }
            }catch(Throwable ignored){
                running = running && channel != null && channel.isOpen();
            }
        }
    }

    private void drainOutgoing(){
        Out out;
        while((out = outQueue.poll()) != null){
            sendRaw(out.host, out.port, out.packet);
        }
    }

    private void sendRaw(String host, int port, byte[] packet){
        try{
            InetSocketAddress target = NetUtil.target(host, port, dualStack, ipv6Socket);
            if(target == null) return;
            channel.send(ByteBuffer.wrap(packet), target);
        }catch(Exception ignored){}
    }

    private void retransmit(long now){
        for(Map.Entry<String, Pending> entry : pending.entrySet()){
            Pending p = entry.getValue();
            if(now >= p.nextAt){
                if(p.attempts++ > 120){ pending.remove(entry.getKey()); continue; }
                p.nextAt = now + MpConfig.reliableRetryMs;
                sendRaw(p.out.host, p.out.port, p.out.packet);
            }
        }
    }

    private void periodic(long now){
        if(now - lastKeepAlive >= MpConfig.keepAliveMs){
            lastKeepAlive = now;
            if(relayRegistration != null) enqueue(relayRegistration);
            for(Peer p : peers.values()){
                byte[] packet = buildPacket(TYPE_KEEPALIVE, (byte)0, 0, 0, selfId, p.id, roomHash, null, 0, 0);
                enqueue(new Out(p.host, p.port, packet));
            }
        }
        if(now - lastPing >= MpConfig.pingIntervalMs){
            lastPing = now;
            byte[] token = new byte[8];
            ByteBuffer.wrap(token).putLong(now);
            for(Peer p : peers.values()){
                byte[] packet = buildPacket(TYPE_PING, (byte)0, 0, 0, selfId, p.id, roomHash, token, 0, token.length);
                enqueue(new Out(p.host, p.port, packet));
            }
        }
    }

    private void cleanAssemblers(long now){
        if(fragments.isEmpty()) return;
        long cutoff = now - Math.max(5000, MpConfig.timeoutMs);
        fragments.entrySet().removeIf(e -> e.getValue().created < cutoff);
    }

    private void handlePacket(SocketAddress source, byte[] data, long now){
        if(source.equals(stunServer)){
            stunReplies.offer(data);
            return;
        }
        if(data.length < headerBytes) return;
        ByteBuffer buf = ByteBuffer.wrap(data);
        if(buf.getInt() != magic) return;
        int type = buf.get() & 0xff;
        int channelFlag = buf.get() & 0xff;
        int seq = buf.getInt();
        int ack = buf.getInt();
        long senderId = buf.getLong();
        long targetId = buf.getLong();
        int remoteRoom = buf.getInt();
        int length = buf.getShort() & 0xffff;
        if(remoteRoom != roomHash || senderId == 0 || senderId == selfId || (targetId != 0 && targetId != selfId)) return;
        if(type < TYPE_DATA || type > TYPE_KEEPALIVE || data.length > MpConfig.maxDatagramBytes) return;
        if(length > data.length - headerBytes) return;
        byte[] payload = Arrays.copyOfRange(data, headerBytes, headerBytes + length);
        InetSocketAddress sourceAddr = (InetSocketAddress)source;
        String fromHost = NetUtil.normalizeHost(sourceAddr.getAddress());
        int fromPort = sourceAddr.getPort();

        if(type != TYPE_PING && (type != TYPE_PONG || !peers.containsKey(senderId))){
            Peer peer = peers.get(senderId);
            if(peer == null){
                peer = new Peer(senderId, fromHost, fromPort);
                Peer previous = peers.putIfAbsent(senderId, peer);
                if(previous != null) peer = previous;
            }
            peer.host = fromHost;
            peer.port = fromPort;
            peer.lastSeen = now;
        }

        if(type == TYPE_DATA){
            if(targetId != 0 && targetId != selfId) return;
            if(channelFlag == 1){
                Recent recent = reliableRecent.computeIfAbsent(senderId, id -> new Recent());
                boolean fresh = recent.add(seq);
                sendControl(TYPE_ACK, seq, 0, senderId, fromHost, fromPort);
                if(!fresh) return;
                if(payload.length < fragHeaderBytes) return;
                ByteBuffer pb = ByteBuffer.wrap(payload);
                int fragId = pb.getInt();
                int index = pb.getShort() & 0xffff;
                int count = pb.getShort() & 0xffff;
                byte[] chunk = Arrays.copyOfRange(payload, fragHeaderBytes, payload.length);
                if(count <= 0 || index >= count || count > 120) return;
                String key = senderId + ":" + fragId;
                Assembler assembler = fragments.computeIfAbsent(key, k -> new Assembler(count));
                if(assembler.got.length != count) return;
                if(!assembler.got[index]){
                    assembler.got[index] = true;
                    assembler.chunks[index] = chunk;
                    assembler.received++;
                }
                if(assembler.complete()){
                    fragments.remove(key);
                    events.add(new Event(new Endpoint(fromHost, fromPort, senderId), assembler.join(), true));
                }
            }else{
                Integer last = lastUnreliable.get(senderId);
                if(last != null && seq - last <= 0) return;
                lastUnreliable.put(senderId, seq);
                events.add(new Event(new Endpoint(fromHost, fromPort, senderId), payload, false));
            }
        }else if(type == TYPE_ACK){
            pending.remove(senderId + ":" + seq);
        }else if(type == TYPE_PING){
            byte[] pong = buildPacket(TYPE_PONG, (byte)0, 0, 0, selfId, senderId, roomHash, payload, 0, payload.length);
            enqueue(new Out(fromHost, fromPort, pong));
        }else if(type == TYPE_PONG){
            if(targetId != 0 && targetId != selfId) return;
            long sent = 0;
            if(payload.length >= 8) sent = ByteBuffer.wrap(payload).getLong();
            int rtt = sent > 0 ? (int)Math.max(0, Math.min(Integer.MAX_VALUE, now - sent)) : 0;
            if(senderId != 0){
                Peer peer = peers.get(senderId);
                if(peer != null && peer.host.equals(fromHost) && peer.port == fromPort){
                    peer.latencyMs = rtt;
                    peer.lastSeen = now;
                }
                probeAnswers.add(new ProbeAnswer(fromHost, fromPort, senderId, rtt));
            }
        }else if(type == TYPE_KEEPALIVE){
            //lastSeen already refreshed above
        }else if(type == TYPE_RELAY_REGISTER){
            //handled by the optional external relay server, not by game nodes
        }
    }

    private void sendControl(int type, int seq, int ack, long targetId, String host, int port){
        byte[] packet = buildPacket(type, (byte)1, seq, ack, selfId, targetId, roomHash, null, 0, 0);
        enqueue(new Out(host, port, packet));
    }

    private byte[] buildPacket(int type, byte channelFlag, int seq, int ack, long senderId, long targetId, int roomHashValue, byte[] payload, int payloadOffset, int payloadLength){
        byte[] packet = new byte[headerBytes + payloadLength];
        ByteBuffer b = ByteBuffer.wrap(packet);
        b.putInt(magic);
        b.put((byte)type);
        b.put(channelFlag);
        b.putInt(seq);
        b.putInt(ack);
        b.putLong(senderId);
        b.putLong(targetId);
        b.putInt(roomHashValue);
        b.putShort((short)payloadLength);
        if(payloadLength > 0 && payload != null) b.put(payload, payloadOffset, payloadLength);
        return packet;
    }
}

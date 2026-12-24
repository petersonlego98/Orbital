package orbital.game.multiplayer;

import orbital.game.space.MpMatch;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Authoritative star-topology room host: owns the transport, colour assignment, roster and battle start. */
public final class MpHost implements AutoCloseable{
    public enum State{ PREPARING, OPEN, STARTED, CLOSED }

    private static class Entry{
        final MpPackets.PlayerInfo info;
        final MpPackets.Message lastInput;
        long staleSince;
        boolean stale;
        Entry(MpPackets.PlayerInfo info){
            this.info = info;
            this.lastInput = new MpPackets.Message(MpPackets.Type.INPUT);
        }
    }

    public final long hostId;
    public final String hostName;
    public final String roomCode;
    public final RoomAdvert advert;
    private final UdpTransport transport;
    private final LanSignaling lan = new LanSignaling();
    private final HttpSignaling http;
    private final Object lock = new Object();
    private final LinkedHashMap<Long, Entry> entries = new LinkedHashMap<>();
    private final Map<Long, Entry> byId = new ConcurrentHashMap<>();
    private final List<MpPackets.Message> pendingInputs = new ArrayList<>();
    private volatile State state = State.PREPARING;
    private volatile String networkStatus = "Rede: analisando NAT/UPnP...";
    private volatile NetworkDiagnostics.Diagnosis diagnosis = NetworkDiagnostics.diagnose(null, null, false, false);
    private volatile String error = "";
    private Thread probeThread;
    private NatMapper.Mapping mapping;
    private volatile boolean released, probeRunning = true;
    private long seedForBattle;
    private int nextColorIndex;
    private long lastRosterBroadcast;

    public MpHost(){
        hostId = MpPlayerIdentity.id();
        hostName = MpPlayerIdentity.name();
        roomCode = ShortCode.generate();
        transport = new UdpTransport(hostId);
        transport.setRoomCode(roomCode);
        advert = new RoomAdvert();
        advert.code = roomCode;
        advert.hostId = hostId;
        advert.hostName = hostName;
        advert.relayHost = MpConfig.relayHost == null ? "" : MpConfig.relayHost;
        advert.relayPort = MpConfig.relayPort;
        String base = MpConfig.signalingUrl;
        http = base == null || base.trim().isEmpty() ? null : new HttpSignaling(base.trim());
        try{
            transport.start(0);
            advert.port = transport.port();
            MpPackets.PlayerInfo hostInfo = new MpPackets.PlayerInfo(hostId, hostName, PlayerColors.colorForIndex(0), true);
            nextColorIndex = 1;
            Entry hostEntry = new Entry(hostInfo);
            entries.put(hostId, hostEntry);
            byId.put(hostId, hostEntry);

            //LAN candidates are immediately available; external IPv6/UPnP/STUN are added asynchronously.
            for(String ip : NetUtil.localLanIpv4()) addCandidate(new RouteLadder.Candidate(RouteLadder.RouteType.LAN, ip, advert.port));
            if(transport.dualStack()){
                for(String ip : NetUtil.localGlobalIpv6()) addCandidate(new RouteLadder.Candidate(RouteLadder.RouteType.IPV6, ip, advert.port));
            }
            if(advert.relayHost != null && !advert.relayHost.isEmpty() && advert.relayPort > 0){
                transport.registerRelay(advert.relayHost, advert.relayPort, roomCode);
            }
            publishAdvert();
            if(http != null) http.listenForPorts(roomCode, transport);
            state = State.OPEN;
            probeThread = new Thread(this::probeNetwork, "Orbital-MP-Probe-Host");
            probeThread.setDaemon(true);
            probeThread.start();
        }catch(Exception e){
            error = "Não foi possível abrir a sala: " + e.getMessage();
            state = State.CLOSED;
            close();
        }
    }

    private void addCandidate(RouteLadder.Candidate candidate){
        synchronized(lock){
            for(RouteLadder.Candidate c : advert.candidates){
                if(c.type == candidate.type && c.host.equalsIgnoreCase(candidate.host) && c.port == candidate.port) return;
            }
            advert.candidates.add(candidate);
        }
    }

    private synchronized void publishAdvert(){
        if(!probeRunning) return;
        RoomAdvert copy;
        synchronized(lock){
            advert.updatedAt = System.currentTimeMillis();
            copy = advert.copy();
        }
        lan.publish(copy);
        if(http != null) http.publish(copy);
    }

    /** Background zero-config diagnostics: UPnP/PCP/NAT-PMP, STUN and double-NAT detection. */
    private void probeNetwork(){
        NatMapper.Mapping map = null;
        StunClient.Reflexive reflexive = null;
        boolean ipv6Available = transport.dualStack() && !NetUtil.localGlobalIpv6().isEmpty();
        boolean relayAvailable = advert.relayHost != null && !advert.relayHost.isEmpty() && advert.relayPort > 0;
        boolean upnpUsable = false;
        boolean upnpBehindNat = false;
        String upnpExternal = null;
        try{
            if(probeRunning) map = NatMapper.tryMap(advert.port, 3500);
            if(map != null){
                upnpExternal = map.externalHost;
                if(upnpExternal != null && !upnpExternal.isEmpty() && !NetworkDiagnostics.isPublicIpv4(upnpExternal)){
                    //Router WAN is private/CGNAT: the rule exists, but no internet peer can reach it.
                    upnpBehindNat = true;
                }else{
                    if(upnpExternal == null || upnpExternal.isEmpty()){
                        if(probeRunning) reflexive = StunClient.queryAny(transport, MpConfig.stunServers, 1000);
                        upnpExternal = reflexive == null ? null : reflexive.host;
                    }
                    upnpUsable = upnpExternal != null && NetworkDiagnostics.isPublicIpv4(upnpExternal);
                }
                if(!upnpUsable){
                    NatMapper.unmap(map);
                    map = null;
                }
            }
            if(map != null){
                boolean stored = false;
                synchronized(this){
                    if(probeRunning && mapping == null){
                        mapping = map;
                        stored = true;
                    }
                }
                if(!stored){
                    NatMapper.unmap(map);
                    map = null;
                    upnpUsable = false;
                }
            }
            if(map != null && upnpUsable){
                addCandidate(new RouteLadder.Candidate(RouteLadder.RouteType.UPNP_IPV4, upnpExternal, map.externalPort));
            }
            if(probeRunning && reflexive == null){
                reflexive = StunClient.queryAny(transport, MpConfig.stunServers, 1000);
            }
            if(!probeRunning) return;
            if(reflexive != null){
                addCandidate(new RouteLadder.Candidate(RouteLadder.RouteType.HOLE_PUNCH, reflexive.host, reflexive.port));
            }
            if(relayAvailable){
                addCandidate(new RouteLadder.Candidate(RouteLadder.RouteType.RELAY, advert.relayHost, advert.relayPort));
            }
            String firstLan = NetUtil.localLanIpv4().stream().findFirst().orElse(null);
            String observed = reflexive == null ? upnpExternal : reflexive.host;
            NetworkDiagnostics.Diagnosis d = NetworkDiagnostics.diagnose(firstLan, observed, ipv6Available, reflexive != null);
            if(upnpBehindNat){
                d.doubleNat = true;
                if(NetworkDiagnostics.isCgnatIpv4(upnpExternal)) d.cgnat = true;
                if(!d.notes.contains("UPnP bloqueado por CGNAT/duplo NAT")) d.notes.add("UPnP bloqueado por CGNAT/duplo NAT");
            }
            diagnosis = d;
            networkStatus = routeStatus(ipv6Available, upnpUsable, reflexive != null, relayAvailable);
            publishAdvert();
        }catch(Throwable ignored){
            //Zero-config is best-effort: never block or close a room because a probe failed.
            if(probeRunning){
                diagnosis = NetworkDiagnostics.diagnose(NetUtil.localLanIpv4().stream().findFirst().orElse(null), null, ipv6Available, false);
                networkStatus = routeStatus(ipv6Available, false, false, relayAvailable);
            }
        }
    }

    private String routeStatus(boolean ipv6, boolean upnp, boolean holePunch, boolean relay){
        if(diagnosis != null && diagnosis.doubleNat) return "Duplo NAT detectado — fallback ativo";
        String label = RouteLadder.statusLabel(false, ipv6, upnp, holePunch, relay, false);
        return "Rede: LAN".equals(label) ? "Rede: LAN (UPnP indisponível)" : label;
    }

    public State state(){ return state; }
    public String error(){ return error; }
    public String networkStatus(){ return networkStatus; }
    public NetworkDiagnostics.Diagnosis diagnosis(){ return diagnosis; }
    public String link(){ return InviteLink.ownLink(roomCode); }
    public String httpsLink(){ return InviteLink.httpsLink(roomCode); }

    public RoomAdvert advertCopy(){
        synchronized(lock){ return advert.copy(); }
    }

    public List<MpPackets.PlayerInfo> players(){
        List<MpPackets.PlayerInfo> out = new ArrayList<>();
        synchronized(lock){
            for(Entry entry : entries.values()){
                MpPackets.PlayerInfo copy = new MpPackets.PlayerInfo(entry.info.id, entry.info.name, entry.info.color, entry.info.host);
                copy.route = entry.info.route;
                copy.latencyMs = transport.latencyMs(entry.info.id);
                if(entry.stale) copy.latencyMs = -1;
                out.add(copy);
            }
        }
        return out;
    }

    public int playerCount(){
        synchronized(lock){ return entries.size(); }
    }

    /** Drains transport events and timeout checks. Call once per frame from the lobby or battle dialog. */
    public void poll(){
        if(state == State.CLOSED || released) return;
        long now = System.currentTimeMillis();
        for(Transport.Event event : transport.pollEvents()){
            if(event.from.peerId != 0) transportPeerHostCache.put(event.from.peerId, event.from.host);
            MpPackets.Message message;
            try{
                message = MpPackets.decode(event.payload);
            }catch(Exception e){
                continue;
            }
            handle(event, message, now);
        }
        transport.pollProbeAnswers(); //host does not dial, drains anyway
        checkTimeouts(now);
        if(now - lastRosterBroadcast >= MpConfig.pingIntervalMs){
            lastRosterBroadcast = now;
            for(MpPackets.PlayerInfo p : players()){
                Entry entry = byId.get(p.id);
                if(p.host || entry == null || p.latencyMs == entry.info.latencyMs) continue;
                entry.info.latencyMs = p.latencyMs;
                MpPackets.Message update = new MpPackets.Message(MpPackets.Type.PLAYER_JOINED);
                update.player = p;
                broadcastReliable(update, p.id);
            }
        }
    }

    private void handle(Transport.Event event, MpPackets.Message message, long now){
        if(message.type == MpPackets.Type.JOIN_REQUEST){
            handleJoin(event, message, now);
        }else if(message.type == MpPackets.Type.INPUT){
            Entry entry = byId.get(event.from.peerId);
            if(entry != null){
                entry.lastInput.moveX = message.moveX;
                entry.lastInput.moveY = message.moveY;
                entry.lastInput.moveZ = message.moveZ;
                entry.lastInput.boost = message.boost;
                entry.stale = false;
                entry.staleSince = 0;
            }
        }else if(message.type == MpPackets.Type.PLAYER_LEFT){
            removePlayer(event.from.peerId, true);
        }
    }

    private void handleJoin(Transport.Event event, MpPackets.Message message, long now){
        Transport.Endpoint reply = new Transport.Endpoint(event.from.host, event.from.port, event.from.peerId);
        String requested = ShortCode.normalize(message.roomCode);
        if(!roomCode.equalsIgnoreCase(requested)){
            send(reply, Transport.Delivery.RELIABLE, reject(MpPackets.RejectReason.INVALID_CODE, "Código inválido"));
            return;
        }
        if(state != State.OPEN){
            send(reply, Transport.Delivery.RELIABLE, reject(MpPackets.RejectReason.GAME_STARTED, "Partida já iniciada"));
            return;
        }
        long playerId = message.playerId;
        if(playerId == 0 || playerId == hostId || playerId != event.from.peerId){
            send(reply, Transport.Delivery.RELIABLE, reject(MpPackets.RejectReason.BAD_VERSION, "Identificador inválido"));
            return;
        }
        Entry existing;
        MpPackets.PlayerInfo info;
        synchronized(lock){
            existing = entries.get(playerId);
            if(existing != null){
                //Silent reconnect within the grace window keeps playerId, colour and state.
                existing.stale = false;
                existing.staleSince = 0;
                info = existing.info;
                if(message.playerName != null && !message.playerName.isEmpty()) info.name = MpPlayerIdentity.trim(message.playerName);
                info.route = classifyRoute(event.from.host);
            }else{
                int index = nextColorIndex++;
                int color = PlayerColors.colorForIndex(index);
                info = new MpPackets.PlayerInfo(playerId, MpPlayerIdentity.trim(message.playerName), color, false);
                info.route = classifyRoute(event.from.host);
                Entry entry = new Entry(info);
                entries.put(playerId, entry);
                byId.put(playerId, entry);
            }
        }
        MpPackets.Message accept = new MpPackets.Message(MpPackets.Type.JOIN_ACCEPT);
        accept.roomCode = roomCode;
        accept.playerId = playerId;
        accept.color = info.color;
        accept.seed = hostId;
        accept.host = false;
        send(reply, Transport.Delivery.RELIABLE, accept);

        //Send the complete current roster to the joining client.
        for(MpPackets.PlayerInfo p : players()){
            MpPackets.Message joined = new MpPackets.Message(MpPackets.Type.PLAYER_JOINED);
            joined.player = p;
            //advert copy with route/latency; latency is local UI info only
            send(reply, Transport.Delivery.RELIABLE, joined);
        }
        if(existing == null){
            MpPackets.Message joined = new MpPackets.Message(MpPackets.Type.PLAYER_JOINED);
            joined.player = info;
            broadcastReliable(joined, playerId);
        }else{
            MpPackets.Message joined = new MpPackets.Message(MpPackets.Type.PLAYER_JOINED);
            joined.player = info;
            broadcastReliable(joined, -1);
        }
    }

    private String classifyRoute(String host){
        if(host == null) return "P2P";
        if(advert.relayHost != null && !advert.relayHost.isEmpty() && host.equalsIgnoreCase(advert.relayHost)) return "Relay";
        if(host.contains(":")) return "IPv6";
        if(NetworkDiagnostics.isPrivateIpv4(host) || NetUtil.localLanIpv4().contains(host)) return "LAN";
        return "P2P";
    }

    private MpPackets.Message reject(MpPackets.RejectReason reason, String detail){
        MpPackets.Message reject = new MpPackets.Message(MpPackets.Type.JOIN_REJECT);
        reject.reason = reason;
        reject.detail = detail;
        return reject;
    }

    private void checkTimeouts(long now){
        List<Long> removed = new ArrayList<>();
        List<MpPackets.PlayerInfo> updated = new ArrayList<>();
        synchronized(lock){
            for(Entry entry : entries.values()){
                if(entry.info.id == hostId) continue;
                long seen = transport.lastSeen(entry.info.id);
                if(seen == 0 || now - seen > MpConfig.timeoutMs){
                    if(!entry.stale){
                        entry.stale = true;
                        entry.staleSince = now;
                        entry.info.route = "Reconectando…";
                    }else if(now - entry.staleSince > MpConfig.reconnectGraceMs){
                        removed.add(entry.info.id);
                    }
                }else if(entry.stale){
                    entry.stale = false;
                    entry.staleSince = 0;
                    entry.info.route = classifyRoute(transportPeerHost(entry.info.id));
                    updated.add(entry.info);
                }
            }
        }
        for(Long id : removed) removePlayer(id, true);
        for(MpPackets.PlayerInfo p : updated){
            MpPackets.Message joined = new MpPackets.Message(MpPackets.Type.PLAYER_JOINED);
            joined.player = p;
            broadcastReliable(joined, -1);
        }
    }

    private String transportPeerHost(long id){
        //The transport updates peer addresses transparently; classify by the transport's probe/source info when available.
        return transportPeerHostCache.getOrDefault(id, "");
    }

    private final Map<Long, String> transportPeerHostCache = new ConcurrentHashMap<>();

    private void removePlayer(long id, boolean notify){
        if(id == hostId) return;
        boolean removed;
        MpPackets.PlayerInfo info;
        synchronized(lock){
            Entry entry = entries.remove(id);
            removed = entry != null;
            info = entry == null ? null : entry.info;
        }
        if(removed){
            byId.remove(id);
            if(notify){
                MpPackets.Message left = new MpPackets.Message(MpPackets.Type.PLAYER_LEFT);
                left.playerId = id;
                broadcastReliable(left, -1);
            }
        }
    }

    private void send(Transport.Endpoint to, Transport.Delivery delivery, MpPackets.Message message){
        try{
            transport.send(to, delivery, MpPackets.encode(message));
        }catch(Exception ignored){}
    }

    private void broadcastReliable(MpPackets.Message message, long exceptId){
        try{
            byte[] data = MpPackets.encode(message);
            List<MpPackets.PlayerInfo> players = players();
            for(MpPackets.PlayerInfo p : players){
                if(p.id == hostId || p.id == exceptId) continue;
                transport.send(endpointFor(p.id), Transport.Delivery.RELIABLE, data);
            }
        }catch(Exception ignored){}
    }

    private Transport.Endpoint endpointFor(long peerId){
        //UdpTransport keeps the most recent source address per peer; for relay peers this is the relay endpoint seen on receive.
        Transport.Endpoint endpoint = transportEndpoint(peerId);
        return endpoint == null ? new Transport.Endpoint(advert.relayHost == null ? "" : advert.relayHost, advert.relayPort, peerId) : endpoint;
    }

    private Transport.Endpoint transportEndpoint(long peerId){
        //Endpoint address is supplied by the transport's peer table via reflection-free helper in UdpTransport.
        if(transport instanceof UdpTransport) return ((UdpTransport)transport).endpointFor(peerId);
        return null;
    }

    /** Transitions all clients into the authoritative battle with the same seed and colours. */
    public MpMatch startMatch(){
        if(state != State.OPEN) return null;
        long seed = System.nanoTime() ^ (hostId * 31L);
        seedForBattle = seed;
        state = State.STARTED;
        advert.started = true;
        MpPackets.Message start = new MpPackets.Message(MpPackets.Type.START_BATTLE);
        start.seed = seed;
        broadcastReliable(start, -1);
        publishAdvert(); //keeps the advert discoverable enough for a clear GAME_STARTED rejection
        released = true;
        List<MpPackets.PlayerInfo> roster = players();
        MpMatch match = new MpMatch(MpMatch.Role.HOST, transport, hostId, hostId, roomCode, seed, roster);
        match.onClose(this::finishRoom);
        //Host keeps its input map and roster; match owns the transport now.
        for(Entry entry : byId.values()){
            if(entry.info.id != hostId){
                match.registerPeer(entry.info, entry.lastInput);
            }
        }
        return match;
    }

    @Override
    public void close(){
        if(!released) finishRoom();
    }

    private synchronized void finishRoom(){
        if(state == State.CLOSED) return;
        probeRunning = false;
        if(probeThread != null) probeThread.interrupt();
        if(!released){
            MpPackets.Message closed = new MpPackets.Message(MpPackets.Type.HOST_CLOSED);
            closed.reason = MpPackets.RejectReason.ROOM_CLOSED;
            closed.detail = "Sala fechada pelo host";
            broadcastReliable(closed, -1);
            state = State.CLOSED;
            transport.close();
        }
        lan.close();
        if(http != null){ http.unpublish(roomCode); http.close(); }
        if(mapping != null){
            Thread cleanup = new Thread(() -> NatMapper.unmap(mapping), "Orbital-MP-NAT-Cleanup");
            cleanup.setDaemon(true);
            cleanup.start();
        }
        state = State.CLOSED;
    }
}

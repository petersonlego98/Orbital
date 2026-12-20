package orbital.game.multiplayer;

import orbital.game.space.MpMatch;

import java.util.*;

/** Non-blocking client state machine: discovery -> candidate negotiation -> lobby -> battle. */
public final class MpClient implements AutoCloseable{
    public enum State{ SEARCHING, NEGOTIATING, JOINING, LOBBY, FAILED, STARTED, CLOSED }

    public final long clientId;
    public final String playerName;
    public final String roomCode;
    private final UdpTransport transport;
    private final LanSignaling lan = new LanSignaling();
    private final HttpSignaling http;
    private final Object lock = new Object();
    private final LinkedHashMap<Long, MpPackets.PlayerInfo> players = new LinkedHashMap<>();
    private volatile State state = State.SEARCHING;
    private volatile String errorCode = "";
    private volatile String errorText = "";
    private volatile String progress = "Procurando sala...";
    private volatile RoomAdvert advert;
    private volatile int ownColor;
    private List<RouteLadder.Candidate> candidates = new ArrayList<>();
    private final Map<String, Transport.Endpoint> reachable = new LinkedHashMap<>();
    private final Map<String, Integer> latency = new LinkedHashMap<>();
    private List<RouteLadder.Candidate> attempts = new ArrayList<>();
    private int attemptIndex;
    private RouteLadder.Candidate currentAttempt;
    private Transport.Endpoint currentEndpoint;
    private long joinStartedAt, lastJoinSent, negotiationStarted, discoveryStarted, lastProbeAt, lastHostMessage, reconnectRetryAt;
    private long seedForBattle;
    private boolean released, discoveryActive;
    private int providersPending;
    private volatile boolean closed;
    private volatile RoomAdvert discoveredAdvert;
    private MpMatch readyMatch;

    public MpClient(String code){
        clientId = MpPlayerIdentity.id();
        playerName = MpPlayerIdentity.name();
        roomCode = ShortCode.normalize(code);
        transport = new UdpTransport(clientId);
        transport.setRoomCode(roomCode);
        String base = MpConfig.signalingUrl;
        http = base == null || base.trim().isEmpty() ? null : new HttpSignaling(base.trim());
        if(roomCode.isEmpty()){
            state = State.FAILED;
            errorCode = "invalid_code";
            errorText = "Código inválido";
            progress = errorText;
            return;
        }
        try{
            transport.start(0);
        }catch(Exception e){
            state = State.FAILED;
            errorCode = "network";
            errorText = "Não foi possível abrir a rede UDP: " + e.getMessage();
            progress = errorText;
            return;
        }
    }

    public State state(){ return state; }
    public String errorCode(){ return errorCode; }
    public String errorText(){ return errorText; }
    public String progress(){ return progress; }
    public int ownColor(){ return ownColor; }
    public long hostId(){ RoomAdvert a = advert; return a == null ? 0 : a.hostId; }
    public String routeLabel(){ return currentAttempt == null ? "LAN" : currentAttempt.type.label; }
    public int latencyMs(){ RoomAdvert a = advert; return a == null ? 0 : Math.max(0, transport.latencyMs(a.hostId)); }

    public List<MpPackets.PlayerInfo> players(){
        synchronized(lock){
            List<MpPackets.PlayerInfo> out = new ArrayList<>();
            for(MpPackets.PlayerInfo p : players.values()){
                MpPackets.PlayerInfo copy = new MpPackets.PlayerInfo(p.id, p.name, p.color, p.host);
                copy.route = p.route;
                copy.latencyMs = p.id == clientId ? 0 : (p.host ? latencyMs() : p.latencyMs);
                out.add(copy);
            }
            return out;
        }
    }

    /** Starts LAN discovery immediately and HTTP discovery when an endpoint is configured. */
    public void startDiscovery(){
        if(state == State.FAILED || state == State.CLOSED) return;
        discoveryStarted = System.currentTimeMillis();
        discoveryActive = true;
        providersPending = http == null ? 1 : 2;
        SignalingProvider.Discovery callback = new SignalingProvider.Discovery(){
            @Override public void onRoom(RoomAdvert found){ if(discoveredAdvert == null) discoveredAdvert = found; }
            @Override public void onError(String message){}
            @Override public void onDone(){ providerDone(); }
        };
        lan.discover(roomCode, callback);
        if(http != null) http.discover(roomCode, callback);
    }

    private void providerDone(){
        synchronized(lock){
            providersPending--;
            if(providersPending <= 0 && advert == null && !closed){
                //LAN keeps listening until its own timeout in poll(); mark HTTP finished without failing early.
            }
        }
    }

    private void onAdvert(RoomAdvert found){
        if(found != null && found.started){
            fail("game_started", "Partida já iniciada — entrada tardia bloqueada");
            return;
        }
        if(found == null || !roomCode.equalsIgnoreCase(ShortCode.normalize(found.code))) return;
        RoomAdvert current = advert;
        if(current != null) return;
        advert = found.copy();
        discoveryActive = false;
        lan.cancelDiscovery();
        if(http != null) http.cancelDiscovery();
        beginNegotiation();
    }

    private void beginNegotiation(){
        RoomAdvert a = advert;
        if(a == null) return;
        List<RouteLadder.Candidate> list = new ArrayList<>(a.candidates);
        if(a.relayHost != null && !a.relayHost.isEmpty() && a.relayPort > 0){
            boolean hasRelay = list.stream().anyMatch(c -> c.type == RouteLadder.RouteType.RELAY && c.host.equalsIgnoreCase(a.relayHost) && c.port == a.relayPort);
            if(!hasRelay) list.add(new RouteLadder.Candidate(RouteLadder.RouteType.RELAY, a.relayHost, a.relayPort));
        }else if(MpConfig.relayHost != null && !MpConfig.relayHost.isEmpty() && MpConfig.relayPort > 0){
            list.add(new RouteLadder.Candidate(RouteLadder.RouteType.RELAY, MpConfig.relayHost, MpConfig.relayPort));
        }
        candidates = RouteLadder.sort(list);
        if(http != null && list.stream().anyMatch(c -> c.type == RouteLadder.RouteType.HOLE_PUNCH)){
            http.offerPort(roomCode, transport);
        }
        state = State.NEGOTIATING;
        progress = "Encontrando melhor rota...";
        negotiationStarted = System.currentTimeMillis();
        lastProbeAt = 0;
        reachable.clear();
        latency.clear();
    }

    /** Drains network work and advances the non-blocking state machine. Call once per frame from the UI. */
    public void poll(){
        if(closed || released) return;
        long now = System.currentTimeMillis();
        for(Transport.ProbeAnswer answer : transport.pollProbeAnswers()){
            recordProbe(answer);
        }
        for(Transport.Event event : transport.pollEvents()){
            handleEvent(event, now);
        }
        if(state == State.SEARCHING){
            pollDiscovery(now);
        }else if(state == State.NEGOTIATING){
            pollNegotiation(now);
        }else if(state == State.JOINING || state == State.LOBBY){
            pollJoining(now);
        }
    }

    private void pollDiscovery(long now){
        RoomAdvert found = discoveredAdvert;
        if(found != null){ discoveredAdvert = null; onAdvert(found); return; }
        if(now - discoveryStarted > Math.max(4500, MpConfig.joinTimeoutMs + 1500)){
            discoveryActive = false;
            lan.cancelDiscovery();
            if(http != null) http.cancelDiscovery();
            fail("room_not_found", "Sala não encontrada ou fechada");
        }
    }

    private void pollNegotiation(long now){
        RoomAdvert a = advert;
        if(a == null){ fail("room_not_found", "Sala não encontrada ou fechada"); return; }
        //Repeated probes give UDP hole punching several chances to open the NAT mapping.
        if(now - lastProbeAt > 120){
            lastProbeAt = now;
            for(RouteLadder.Candidate c : candidates){
                if(c.type == RouteLadder.RouteType.RELAY || c.host.isEmpty() || c.port <= 0) continue;
                transport.probe(c.host, c.port);
            }
        }
        if(now - negotiationStarted < MpConfig.candidateTimeoutMs) return;
        if(http != null && reachable.isEmpty() && now - negotiationStarted < 3200) return;

        List<RouteLadder.Candidate> reachableCandidates = new ArrayList<>();
        for(RouteLadder.Candidate c : candidates){
            if(reachable.containsKey(c.key())) reachableCandidates.add(c);
        }
        reachableCandidates = RouteLadder.sort(reachableCandidates, latency);
        attempts = new ArrayList<>(reachableCandidates);
        //Relay is only appended when no direct/UPnP/hole-punch path was reachable, or as final fallback after them.
        for(RouteLadder.Candidate c : candidates){
            if(c.type == RouteLadder.RouteType.RELAY) attempts.add(c);
        }
        if(attempts.isEmpty()){
            fail("no_route", "Falha ao conectar após esgotar todas as rotas automáticas (incluindo relay)");
            return;
        }
        attemptIndex = 0;
        beginAttempt(now);
    }

    private void recordProbe(Transport.ProbeAnswer answer){
        RoomAdvert a = advert;
        if(a == null) return;
        if(answer.peerId != a.hostId && a.hostId != 0) return;
        for(RouteLadder.Candidate c : candidates){
            if(c.type == RouteLadder.RouteType.RELAY) continue;
            boolean sameHost = c.host.equalsIgnoreCase(answer.host);
            boolean samePort = c.port == answer.port;
            if(sameHost && samePort){
                String key = c.key();
                reachable.put(key, new Transport.Endpoint(answer.host, answer.port, answer.peerId));
                latency.put(key, answer.rttMs);
                break;
            }
        }
        //Some NATs answer from the mapped public port that differs from the advertised local port.
        if(reachable.isEmpty()){
            for(RouteLadder.Candidate c : candidates){
                if(c.type == RouteLadder.RouteType.LAN && c.port == answer.port){
                    reachable.put(c.key(), new Transport.Endpoint(answer.host, answer.port, answer.peerId));
                    latency.put(c.key(), answer.rttMs);
                    break;
                }
            }
        }
    }

    private void beginAttempt(long now){
        RoomAdvert a = advert;
        currentAttempt = attempts.get(attemptIndex);
        if(currentAttempt.type == RouteLadder.RouteType.RELAY){
            String relayHost = currentAttempt.host;
            int relayPort = currentAttempt.port;
            if(relayHost == null || relayHost.isEmpty() || relayPort <= 0){
                relayHost = MpConfig.relayHost;
                relayPort = MpConfig.relayPort;
            }
            currentEndpoint = new Transport.Endpoint(relayHost, relayPort, a.hostId);
            progress = "Conectando via relay...";
        }else{
            Transport.Endpoint ep = reachable.get(currentAttempt.key());
            if(ep == null) ep = new Transport.Endpoint(currentAttempt.host, currentAttempt.port, a.hostId);
            currentEndpoint = ep;
            progress = "Conectando...";
        }
        state = State.JOINING;
        joinStartedAt = now;
        lastJoinSent = 0;
        sendJoin(now);
    }

    private void sendJoin(long now){
        if(currentEndpoint == null) return;
        MpPackets.Message join = new MpPackets.Message(MpPackets.Type.JOIN_REQUEST);
        join.roomCode = roomCode;
        join.playerId = clientId;
        join.playerName = playerName;
        try{
            transport.send(currentEndpoint, Transport.Delivery.RELIABLE, MpPackets.encode(join));
        }catch(Exception ignored){}
        lastJoinSent = now;
    }

    private void pollJoining(long now){
        RoomAdvert a = advert;
        if(a == null){ fail("room_not_found", "Sala não encontrada ou fechada"); return; }
        if(state == State.JOINING){
            if(now - lastJoinSent > 700 && now - joinStartedAt < MpConfig.joinTimeoutMs){
                sendJoin(now);
            }
            if(now - joinStartedAt > MpConfig.joinTimeoutMs){
                if(attemptIndex + 1 < attempts.size()){
                    attemptIndex++;
                    beginAttempt(now);
                }else{
                    fail(a.started ? "game_started" : "timeout",
                        a.started ? "Partida já iniciada — entrada tardia bloqueada" : "Falha ao conectar após esgotar todas as rotas automáticas (incluindo relay)");
                }
            }
        }else if(state == State.LOBBY){
            long last = Math.max(lastHostMessage, transport.lastSeen(a.hostId));
            if(now - last > 1500 && now - reconnectRetryAt > 1200){
                //Silent reconnect: same playerId/colour is reattached by the host inside its grace window.
                reconnectRetryAt = now;
                progress = "Reconectando...";
                sendJoin(now);
            }
            if(now - last > MpConfig.timeoutMs + MpConfig.reconnectGraceMs){
                fail("host_disconnected", "Host desconectado");
            }else if(progress.startsWith("Reconectando") && now - last < 1200){
                progress = "Aguardando o host iniciar";
            }
        }
    }

    private void handleEvent(Transport.Event event, long now){
        MpPackets.Message message;
        try{
            message = MpPackets.decode(event.payload);
        }catch(Exception e){
            return;
        }
        RoomAdvert a = advert;
        if(a == null || event.from.peerId != a.hostId) return;
        lastHostMessage = now;
        switch(message.type){
            case JOIN_ACCEPT -> {
                ownColor = message.color;
                state = State.LOBBY;
                lastHostMessage = now;
                progress = "Aguardando o host iniciar";
                synchronized(lock){
                    MpPackets.PlayerInfo self = players.get(clientId);
                    if(self == null){
                        self = new MpPackets.PlayerInfo(clientId, playerName, ownColor, false);
                        players.put(clientId, self);
                    }
                    self.color = ownColor;
                    String route = currentAttempt == null ? "LAN" : currentAttempt.type.label;
                    self.route = route;
                }
            }
            case PLAYER_JOINED -> {
                MpPackets.PlayerInfo p = message.player;
                if(p == null) return;
                if(p.id == clientId){ ownColor = p.color; p.route = currentAttempt == null ? p.route : currentAttempt.type.label; }
                else if(p.host) p.route = classifyRoute(event.from.host, a);
                synchronized(lock){
                    MpPackets.PlayerInfo existing = players.get(p.id);
                    if(existing != null){
                        existing.name = p.name;
                        existing.color = p.color;
                        existing.host = p.host;
                        existing.route = p.route;
                        existing.latencyMs = p.latencyMs;
                    }else{
                        players.put(p.id, p);
                    }
                }
            }
            case PLAYER_LEFT -> {
                synchronized(lock){ players.remove(message.playerId); }
            }
            case START_BATTLE -> {
                seedForBattle = message.seed;
                state = State.STARTED;
                released = true;
                discoveryActive = false;
                lan.cancelDiscovery();
                lan.close();
                if(http != null) http.close();
                List<MpPackets.PlayerInfo> roster = players();
                readyMatch = new MpMatch(MpMatch.Role.CLIENT, transport, clientId, a == null ? 0 : a.hostId, roomCode, seedForBattle, roster);
                readyMatch.setRemoteEndpoint(currentEndpoint);
            }
            case JOIN_REJECT -> {
                String code = switch(message.reason){
                    case INVALID_CODE -> "invalid_code";
                    case ROOM_NOT_FOUND -> "room_not_found";
                    case ROOM_CLOSED -> "room_closed";
                    case GAME_STARTED -> "game_started";
                    case HOST_DISCONNECTED -> "host_disconnected";
                    case TIMEOUT -> "timeout";
                    default -> "network";
                };
                String text = switch(message.reason){
                    case INVALID_CODE -> "Código inválido";
                    case ROOM_NOT_FOUND -> "Sala não encontrada ou fechada";
                    case ROOM_CLOSED -> "Sala fechada pelo host";
                    case GAME_STARTED -> "Partida já iniciada — entrada tardia bloqueada";
                    case HOST_DISCONNECTED -> "Host desconectado";
                    case TIMEOUT -> "Tempo esgotado ao conectar";
                    default -> "Não foi possível entrar na sala";
                };
                fail(code, text);
            }
            case HOST_CLOSED -> fail("host_disconnected", "Host desconectado ou sala fechada");
            default -> {}
        }
    }

    private String classifyRoute(String host, RoomAdvert a){
        if(a == null) return "LAN";
        if(a.relayHost != null && !a.relayHost.isEmpty() && host != null && host.equalsIgnoreCase(a.relayHost)) return "Relay";
        if(host != null && host.contains(":")) return "IPv6";
        if(host != null && NetworkDiagnostics.isPrivateIpv4(host)) return "LAN";
        return "P2P";
    }

    private void fail(String code, String text){
        if(state == State.FAILED) return;
        state = State.FAILED;
        errorCode = code;
        errorText = text;
        progress = text;
    }

    /** @return the match once START_BATTLE was received, otherwise null. */
    public MpMatch takeMatch(){
        MpMatch result = readyMatch;
        readyMatch = null;
        return result;
    }

    public void cancel(){
        if(state == State.LOBBY || state == State.JOINING){
            //best-effort immediate leave notice; the host also removes by timeout
            RoomAdvert a = advert;
            if(a != null && currentEndpoint != null){
                try{
                    MpPackets.Message left = new MpPackets.Message(MpPackets.Type.PLAYER_LEFT);
                    left.playerId = clientId;
                    transport.send(currentEndpoint, Transport.Delivery.RELIABLE, MpPackets.encode(left));
                }catch(Exception ignored){}
            }
        }
        close();
    }

    @Override
    public void close(){
        closed = true;
        discoveryActive = false;
        lan.cancelDiscovery();
        lan.close();
        if(http != null) http.close();
        if(!released){
            released = true;
            transport.close();
            state = State.CLOSED;
        }
    }
}

import arc.math.geom.*;
import orbital.game.multiplayer.*;
import orbital.game.multiplayer.MpPackets.*;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import orbital.game.space.SpaceBattle;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Pure unit tests for the zero-config multiplayer core: codes, colours, deep links, packets, ladder, NAT diagnostics and transport. */
public class MultiplayerTest{
    @Test
    void shortCodesAreReadableAndUnambiguous(){
        Set<String> seen = new HashSet<>();
        for(int i = 0; i < 500; i++){
            String code = ShortCode.generate();
            assertEquals(ShortCode.length, code.length());
            assertTrue(ShortCode.isValid(code), code);
            for(char c : code.toCharArray()){
                assertFalse("01OIL".indexOf(c) >= 0, "ambiguous char in " + code);
            }
            assertTrue(seen.add(code), "duplicate code " + code);
        }
        assertEquals("", ShortCode.normalize("0OIL11"));
        assertEquals("AB23CD", ShortCode.normalize("ab-23 cd"));
        assertFalse(ShortCode.isValid("abc"));
        assertFalse(ShortCode.isValid("ABCDEFG"));
    }

    @Test
    void colorsAreDistinctForAtLeastFiftyPlayersAndDeterministic(){
        Set<Integer> seen = new HashSet<>();
        for(int i = 0; i < 60; i++){
            int color = PlayerColors.colorForIndex(i);
            assertTrue(seen.add(color), "colour duplicated at index " + i);
            assertEquals(color, PlayerColors.colorForIndex(i), "not deterministic at " + i);
        }
        assertEquals(PlayerColors.palette.length, Arrays.stream(PlayerColors.palette).distinct().count());
        assertTrue(PlayerColors.palette.length >= 16);
    }

    @Test
    void inviteLinkParsesOwnSchemeAndHttpsAndIgnoresOldServerLinks(){
        assertEquals("ABC234", InviteLink.parse("orbital://battle/ABC234"));
        assertEquals("ABC234", InviteLink.parse("orbital://battle?code=abc234"));
        assertEquals("ABC234", InviteLink.parse("orbital:///battle/ABC234"));
        assertEquals("ABC234", InviteLink.parse("https://orbital.game/battle/ABC234"));
        assertEquals("", InviteLink.parse("orbital://192.168.0.10:6567"));
        assertEquals("", InviteLink.parse("https://example.com/battle/ABC234"));
        String own = InviteLink.ownLink("abc234");
        String https = InviteLink.httpsLink("abc234");
        assertEquals("ABC234", InviteLink.parse(own));
        assertEquals("ABC234", InviteLink.parse(https));
        assertTrue(own.startsWith("orbital://battle/"));
        assertTrue(https.contains("/battle/"));
    }

    @Test
    void packetsRoundTripAndRespectSafeMtu() throws Exception{
        Message join = new Message(Type.JOIN_REQUEST);
        join.roomCode = "ABC234"; join.playerId = 123456789L; join.playerName = "Piloto";
        Message decoded = MpPackets.decode(MpPackets.encode(join));
        assertEquals(Type.JOIN_REQUEST, decoded.type);
        assertEquals("ABC234", decoded.roomCode);
        assertEquals(123456789L, decoded.playerId);
        assertEquals("Piloto", decoded.playerName);

        Message accept = new Message(Type.JOIN_ACCEPT);
        accept.roomCode = "ABC234"; accept.playerId = 42L; accept.color = PlayerColors.colorForIndex(3); accept.seed = 99L;
        Message decAccept = MpPackets.decode(MpPackets.encode(accept));
        assertEquals(accept.color, decAccept.color);
        assertEquals(99L, decAccept.seed);

        Message input = new Message(Type.INPUT);
        input.moveX = 0.25f; input.moveY = -0.5f; input.moveZ = 0.75f; input.boost = true;
        Message decInput = MpPackets.decode(MpPackets.encode(input));
        assertEquals(0.25f, decInput.moveX, 1e-5f);
        assertTrue(decInput.boost);

        Message joined = new Message(Type.PLAYER_JOINED);
        joined.player = new PlayerInfo(7L, "Oct", 0x4ADE80, true);
        joined.player.route = "IPv6";
        Message decJoined = MpPackets.decode(MpPackets.encode(joined));
        assertEquals("Oct", decJoined.player.name);
        assertEquals(0x4ADE80, decJoined.player.color);
        assertTrue(decJoined.player.host);

        assertTrue(MpConfig.maxDatagramBytes <= 1200);

        //Snapshot parts always fit the safe datagram size, even for dozens of players.
        Snapshot full = new Snapshot();
        full.snapshotId = 5; full.state = 0; full.wave = 2; full.kills = 10; full.time = 12.5f;
        for(int i = 0; i < 60; i++){
            PlayerState p = new PlayerState();
            p.id = i + 1; p.x = i * 3f; p.y = 1f; p.z = -i; p.yaw = i * 7f; p.roll = 0.2f;
            p.health = 1000f; p.shield = 400f; p.fuel = 100f; p.color = PlayerColors.colorForIndex(i);
            p.host = i == 0;
            full.players.add(p);
        }
        //A single oversized snapshot message is rejected by the MTU guard; the split helper makes it legal.
        Message giant = new Message(Type.SNAPSHOT);
        giant.snapshot = full;
        assertThrows(IOException.class, () -> MpPackets.encode(giant));
        List<byte[]> parts = MpPackets.encodeSnapshotParts(full);
        assertFalse(parts.isEmpty());
        int players = 0;
        for(byte[] part : parts){
            assertTrue(part.length + MpConfig.transportHeaderBytes <= MpConfig.maxDatagramBytes, "part exceeds MTU: " + part.length);
            Snapshot decodedPart = MpPackets.decode(part).snapshot;
            players += decodedPart.players.size();
        }
        assertEquals(60, players);
    }

    @Test
    void routeLadderPrioritizesLanThenIpv6ThenUpnpThenHolePunchThenRelay(){
        List<RouteLadder.Candidate> list = Arrays.asList(
            new RouteLadder.Candidate(RouteLadder.RouteType.RELAY, "relay", 9000),
            new RouteLadder.Candidate(RouteLadder.RouteType.HOLE_PUNCH, "203.0.113.9", 5000),
            new RouteLadder.Candidate(RouteLadder.RouteType.UPNP_IPV4, "203.0.113.8", 4000),
            new RouteLadder.Candidate(RouteLadder.RouteType.IPV6, "2001:db8::1", 3000),
            new RouteLadder.Candidate(RouteLadder.RouteType.LAN, "192.168.1.20", 2000)
        );
        List<RouteLadder.Candidate> sorted = RouteLadder.sort(list);
        assertEquals(RouteLadder.RouteType.LAN, sorted.get(0).type);
        assertEquals(RouteLadder.RouteType.IPV6, sorted.get(1).type);
        assertEquals(RouteLadder.RouteType.UPNP_IPV4, sorted.get(2).type);
        assertEquals(RouteLadder.RouteType.HOLE_PUNCH, sorted.get(3).type);
        assertEquals(RouteLadder.RouteType.RELAY, sorted.get(4).type);

        Set<String> reachable = new HashSet<>();
        reachable.add(list.get(0).key()); //relay only
        reachable.add(list.get(1).key()); //hole punch
        Map<String, Integer> latency = new HashMap<>();
        latency.put(list.get(1).key(), 30);
        RouteLadder.Candidate chosen = RouteLadder.choose(list, reachable, latency);
        assertNotNull(chosen);
        assertEquals(RouteLadder.RouteType.HOLE_PUNCH, chosen.type);
        assertTrue(RouteLadder.statusLabel(false, false, false, false, false, true).contains("Duplo NAT"));
    }

    @Test
    void networkDiagnosticsDetectCgnatPrivateAndDoubleNatAndIpv6(){
        assertTrue(NetworkDiagnostics.isPrivateIpv4("192.168.1.5"));
        assertTrue(NetworkDiagnostics.isPrivateIpv4("10.0.0.2"));
        assertTrue(NetworkDiagnostics.isPrivateIpv4("172.16.4.2"));
        assertFalse(NetworkDiagnostics.isPrivateIpv4("8.8.8.8"));
        assertTrue(NetworkDiagnostics.isCgnatIpv4("100.64.10.20"));
        assertTrue(NetworkDiagnostics.isCgnatIpv4("100.127.255.1"));
        assertFalse(NetworkDiagnostics.isCgnatIpv4("100.63.1.1"));
        assertFalse(NetworkDiagnostics.isCgnatIpv4("100.128.1.1"));
        assertTrue(NetworkDiagnostics.isGlobalIpv6("2001:4860:4860::8888"));
        assertFalse(NetworkDiagnostics.isGlobalIpv6("fe80::1"));
        assertFalse(NetworkDiagnostics.isGlobalIpv6("fc00::1"));
        assertFalse(NetworkDiagnostics.isGlobalIpv6("::1"));
        assertFalse(NetworkDiagnostics.isGlobalIpv6("::ffff:192.168.0.2"));

        NetworkDiagnostics.Diagnosis cgnat = NetworkDiagnostics.diagnose("192.168.1.10", "100.64.1.9", true, true);
        assertTrue(cgnat.cgnat);
        assertTrue(cgnat.doubleNat);
        assertTrue(cgnat.ipv6);
        assertTrue(cgnat.summary().contains("Duplo NAT"));
        NetworkDiagnostics.Diagnosis normal = NetworkDiagnostics.diagnose("192.168.1.10", "203.0.113.5", false, true);
        assertFalse(normal.cgnat);
        assertFalse(normal.doubleNat);
        NetworkDiagnostics.Diagnosis doubleNat = NetworkDiagnostics.diagnose("192.168.1.10", "10.0.0.2", false, false);
        assertTrue(doubleNat.doubleNat);
    }

    @Test
    void qrCodeBuildsLocalMatrix(){
        QrCode qr = QrCode.encode("orbital://battle/ABC234");
        assertTrue(qr.version >= 1 && qr.version <= 10);
        assertEquals(qr.version * 4 + 17, qr.size);
        //finder pattern corners: 7x7 dark/light/dark rings
        assertTrue(qr.modules[0][0]);
        assertTrue(qr.modules[0][6]);
        assertFalse(qr.modules[1][1]);
        assertTrue(qr.modules[1][1] || qr.modules[3][3]);
        assertTrue(qr.modules[3][3]);
        assertFalse(qr.modules[1][3]);
    }

    @Test
    void udpTransportRoundTripsReliableUnreliableAndFragmentedPacketsOnLoopback() throws Exception{
        long aId = 111L, bId = 222L;
        String code = "ABC234";
        try(UdpTransport a = new UdpTransport(aId); UdpTransport b = new UdpTransport(bId)){
            a.setRoomCode(code);
            b.setRoomCode(code);
            a.start(0);
            b.start(0);
            assertTrue(a.port() > 0 && b.port() > 0);

            //Probe discovers the host id and RTT on localhost.
            a.probe("127.0.0.1", b.port());
            long deadline = System.currentTimeMillis() + 3000;
            Transport.ProbeAnswer answer = null;
            while(System.currentTimeMillis() < deadline && answer == null){
                List<Transport.ProbeAnswer> answers = a.pollProbeAnswers();
                if(!answers.isEmpty()) answer = answers.get(0);
                if(answer == null) Thread.sleep(20);
            }
            assertNotNull(answer, "loopback probe got no answer (dual-stack IPv4-mapped socket failed)");
            assertEquals(bId, answer.peerId);
            assertTrue(answer.rttMs >= 0);

            Transport.Endpoint toB = new Transport.Endpoint("127.0.0.1", b.port(), bId);
            Transport.Endpoint toA = new Transport.Endpoint("127.0.0.1", a.port(), aId);
            byte[] reliable = MpPackets.encode(joinMessage());
            a.send(toB, Transport.Delivery.RELIABLE, reliable);
            Transport.Event gotReliable = waitEvent(b, 3000);
            assertNotNull(gotReliable, "reliable message not delivered");
            assertTrue(gotReliable.reliable);
            assertEquals(reliable.length, gotReliable.payload.length);

            byte[] unreliable = MpPackets.encode(inputMessage());
            b.send(toA, Transport.Delivery.UNRELIABLE_SEQUENCED, unreliable);
            Transport.Event gotUnreliable = waitEvent(a, 3000);
            assertNotNull(gotUnreliable, "unreliable message not delivered");
            assertFalse(gotUnreliable.reliable);

            //Fragment a payload much larger than the safe MTU through the reliable channel.
            byte[] big = new byte[2600];
            new Random(7).nextBytes(big);
            a.send(toB, Transport.Delivery.RELIABLE, big);
            Transport.Event gotBig = waitEvent(b, 4000);
            assertNotNull(gotBig, "fragmented reliable message not delivered");
            assertArrayEquals(big, gotBig.payload);
        }
    }

    @Test
    void hostAndClientMeetByLanWithoutSignalingServerAndStartSynchronized() throws Exception{
        MpHost host = new MpHost();
        MpClient client = new MpClient(host.roomCode);
        client.startDiscovery();
        try{
            assertFalse(host.roomCode.isEmpty());
            long deadline = System.currentTimeMillis() + 9000;
            while(System.currentTimeMillis() < deadline && client.state() != MpClient.State.LOBBY && client.state() != MpClient.State.FAILED){
                host.poll();
                client.poll();
                Thread.sleep(20);
            }
            assertEquals(MpClient.State.LOBBY, client.state(), "client did not reach lobby: " + client.errorText());
            assertTrue(client.ownColor() != 0);
            assertTrue(host.playerCount() >= 2, "host roster did not include the client");
            assertNotEquals(host.players().get(0).color, client.ownColor());
            assertTrue(host.players().stream().anyMatch(p -> p.color == client.ownColor()));

            orbital.game.space.MpMatch hostMatch = host.startMatch();
            assertNotNull(hostMatch);
            deadline = System.currentTimeMillis() + 4000;
            orbital.game.space.MpMatch clientMatch = null;
            while(System.currentTimeMillis() < deadline && clientMatch == null){
                client.poll();
                clientMatch = client.takeMatch();
                if(clientMatch == null) Thread.sleep(20);
            }
            assertNotNull(clientMatch, "client did not transition to battle");
            assertEquals(hostMatch.seed, clientMatch.seed);
            assertTrue(hostMatch.isHost());
            assertFalse(clientMatch.isHost());
            host.close();
            SpaceBattle server = new SpaceBattle(hostMatch.seed), view = new SpaceBattle(clientMatch.seed);
            view.input.set(1, 0, 0);
            view.boost = true;
            view.firing = true;
            view.sight.set(13f, 4f, -31f);
            deadline = System.currentTimeMillis() + 3000;
            while(System.currentTimeMillis() < deadline && view.fuel >= SpaceBattle.maxFuel){
                clientMatch.updateClient(view, 0.02f);
                server.update(0.02f);
                hostMatch.updateHost(server, 0.02f);
                Thread.sleep(20);
            }
            assertEquals(1, server.remoteOcts.size);
            assertEquals(1, view.remoteOcts.size);
            assertTrue(server.remoteOcts.first().vel.x > 0);
            assertTrue(server.remoteOcts.first().firing);
            assertEquals(0f, server.remoteOcts.first().sight.dst(view.sight));
            assertFalse(server.firing);
            assertTrue(view.fuel < SpaceBattle.maxFuel && view.fuel > 0);
            assertEquals(hostMatch.localColor(), view.remoteOcts.first().color);
            hostMatch.close();
            deadline = System.currentTimeMillis() + 2000;
            while(clientMatch.failure().isEmpty() && System.currentTimeMillis() < deadline){
                clientMatch.updateClient(view, 0.02f);
                Thread.sleep(20);
            }
            assertFalse(clientMatch.failure().isEmpty());
            clientMatch.close();
        }finally{
            host.close();
            client.close();
        }
    }

    @Test
    void stunReportsThePortUsedForGameplay() throws Exception{
        try(DatagramSocket server = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"));
            UdpTransport transport = new UdpTransport(1)){
            transport.start(0);
            server.setSoTimeout(2000);
            var query = java.util.concurrent.CompletableFuture.supplyAsync(() ->
                StunClient.queryAny(transport, new String[]{"stun:127.0.0.1:" + server.getLocalPort()}, 2000));
            DatagramPacket request = new DatagramPacket(new byte[20], 20);
            server.receive(request);
            assertEquals(transport.port(), request.getPort());
            byte[] reply = ByteBuffer.allocate(32).putShort((short)0x101).putShort((short)12)
                .put(request.getData(), 4, 16).putShort((short)32).putShort((short)8)
                .putShort((short)1).putShort((short)(request.getPort() ^ 0x2112)).putInt(0x7f000001 ^ 0x2112a442).array();
            server.send(new DatagramPacket(reply, reply.length, request.getSocketAddress()));
            var result = query.get(3, java.util.concurrent.TimeUnit.SECONDS);
            assertNotNull(result);
            assertEquals("127.0.0.1", result.host);
            assertEquals(transport.port(), result.port);
        }
    }

    @Test
    void remoteOctAbsorbsDamageAndTeamSurvivesHostShipLoss(){
        SpaceBattle battle = new SpaceBattle(123);
        SpaceBattle.RemoteOct oct = new SpaceBattle.RemoteOct();
        oct.pos.set(100, 100, 100);
        battle.remoteOcts.add(oct);
        battle.player.health = 0;
        SpaceBattle.Shot shot = new SpaceBattle.Shot();
        shot.pos.set(oct.pos);
        shot.life = 1;
        shot.enemy = true;
        shot.damage = 10;
        battle.shots.add(shot);
        float shield = oct.shield;
        battle.update(0.02f);
        assertTrue(battle.shots.isEmpty());
        assertEquals(shield, oct.shield);
        //Segment intercepted the first shot; the second arrives during its cooldown.
        battle.shots.add(shot);
        battle.update(0.02f);
        assertEquals(shield - 10, oct.shield);
        assertEquals(SpaceBattle.State.fighting, battle.state);
        oct.health = 0;
        battle.update(0.02f);
        assertEquals(SpaceBattle.State.lost, battle.state);
    }

    private static Message joinMessage(){
        Message m = new Message(Type.JOIN_REQUEST);
        m.roomCode = "ABC234"; m.playerId = 111L; m.playerName = "Host";
        return m;
    }

    private static Message inputMessage(){
        Message m = new Message(Type.INPUT);
        m.moveX = 1f; m.moveZ = -0.5f; m.boost = true;
        return m;
    }

    private static Transport.Event waitEvent(Transport transport, long timeoutMs) throws Exception{
        long deadline = System.currentTimeMillis() + timeoutMs;
        while(System.currentTimeMillis() < deadline){
            List<Transport.Event> events = transport.pollEvents();
            if(!events.isEmpty()) return events.get(0);
            Thread.sleep(15);
        }
        return null;
    }
}

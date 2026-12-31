package orbital.game.moba;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MobaRoomTest{
    private final Map<String, MobaRoom> rooms = new TreeMap<>();
    private final Queue<Runnable> packets = new ArrayDeque<>();

    private byte[] lastPacket;

    private MobaRoom connect(String id){
        MobaRoom room = new MobaRoom("lobby", id, (to, bytes) -> {
            assertTrue(bytes.length <= 1100);
            lastPacket = bytes;
            packets.add(() -> rooms.get(to).receive(id, bytes));
        });
        rooms.put(id, room);
        return room;
    }

    private void refresh(){
        String[] ids = rooms.keySet().toArray(new String[0]);
        rooms.values().forEach(room -> room.refresh(ids[0], ids));
    }

    private void drain(){
        while(!packets.isEmpty()) packets.remove().run();
    }

    private void sync(MobaRoom host){
        for(int i = 0; i < 12; i++){
            host.publish();
            drain();
            for(MobaRoom room : rooms.values()) if(room != host) room.step();
        }
        for(MobaRoom room : rooms.values()){
            var a = host.game;
            var b = room.game;
            assertEquals(a.size(), b.size());
            assertEquals(a.tick(), b.tick());
            assertEquals(a.prefix(a.size()), b.prefix(b.size()));
            assertEquals(a.match.winner, b.match.winner);
            for(int team = 0; team < 2; team++){
                assertEquals(a.match.towersDestroyed(team), b.match.towersDestroyed(team));
                assertEquals(a.match.capturedCount(team), b.match.capturedCount(team));
            }
            for(int seat = 0; seat < 10; seat++){
                assertEquals(a.actor(seat).x, b.actor(seat).x);
                assertEquals(a.actor(seat).y, b.actor(seat).y);
                assertEquals(a.actor(seat).hp, b.actor(seat).hp);
                assertEquals(a.actor(seat).gold, b.actor(seat).gold);
            }
        }
    }

    private MobaRoom start(int count){
        for(int i = 0; i < count; i++) connect("p" + i);
        refresh();
        MobaRoom host = rooms.get("p0");
        assertTrue(host.start(42));
        sync(host);
        return host;
    }

    @Test void twoPlayersDelayDuplicateAndReconnect(){
        MobaRoom host = start(2), guest = rooms.get("p1");
        assertEquals(8, host.game.match.champions.stream().filter(c -> !c.human).count());
        assertFalse(host.game.submit("stranger", 1, MobaCommand.move(1, 0)));
        guest.command(MobaCommand.move(-1, 0));
        Runnable delayed = packets.remove();
        host.step();
        delayed.run();
        delayed.run();
        assertEquals(1, host.game.size());
        assertEquals(5, host.game.get(0).seat);
        for(int i = 0; i < 70; i++){
            host.command(MobaCommand.move(0, 1));
            host.step();
        }
        host.publish();
        packets.clear();
        sync(host);
        rooms.remove("p1");
        refresh();
        host.step();
        connect("p1");
        refresh();
        sync(host);
    }

    @Test void reserveSeatsAndRejectStaleChoices(){
        MobaRoom host = connect("a"), guest = connect("b");
        refresh();
        host.publish();
        drain();
        guest.choose(7);
        host.choose(7);
        drain();
        host.publish();
        drain();
        assertTrue(host.chosen(7));
        assertFalse(guest.chosen(7));
        assertTrue(guest.occupied(7));
        guest.choose(3);
        drain();
        connect("c");
        refresh();
        host.publish();
        drain();
        assertTrue(guest.chosen(3));
        rooms.remove("c");
        refresh();
        assertTrue(host.start(99));
        sync(host);
        assertEquals(3, guest.game.seat("b"));
        assertEquals(7, guest.game.seat("a"));
    }

    @Test void incompleteBatchDoesNotCommitItsPrefix(){
        MobaRoom host = start(2), guest = rooms.get("p1");
        assertTrue(host.command(MobaCommand.move(1, 0)));
        host.step();
        assertTrue(host.command(MobaCommand.move(0, 1)));
        host.step();
        host.publish();
        guest.receive("p0", Arrays.copyOf(lastPacket, lastPacket.length - 1));
        assertEquals(0, guest.game.size());
        assertEquals(0, guest.game.serial(0));
        drain();
        sync(host);
        assertEquals(2, guest.game.size());
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "moba.full", matches = "true")
    void twoPlayersUntilCoreFalls(){
        MobaRoom host = start(2), guest = rooms.get("p1");
        assertTrue(guest.command(MobaCommand.move(-1, 0)));
        drain();
        while(!host.game.match.over && host.game.tick() < 330000){
            host.step();
            if(host.game.tick() % 6 == 0){
                host.publish();
                drain();
                guest.step();
            }
        }
        assertTrue(host.game.match.over);
        host.publish();
        packets.clear();
        sync(host);
        assertTrue(guest.game.match.over);
        assertTrue(guest.game.match.structures.stream().anyMatch(s -> s.isCore && !s.alive));
        assertFalse(guest.command(MobaCommand.move(1, 0)));
        System.out.println("Final tick=" + host.game.tick() + " winner=" + host.game.match.winner);
    }

    @Test void reconnectRecoversLongHistoryWithLostAndDuplicateBatches(){
        MobaRoom host = start(2);
        rooms.remove("p1");
        refresh();
        for(int tick = 0; tick < 3600; tick++){
            assertTrue(host.command(MobaCommand.move(0, 0)));
            host.step();
        }
        MobaRoom guest = connect("p1");
        refresh();
        int publications = 0;
        while((guest.game == null || guest.game.tick() != host.game.tick()) && publications < 200){
            host.publish();
            publications++;
            if(publications % 17 == 0) packets.clear();
            else if(publications % 11 == 0) packets.add(packets.element());
            drain();
            // One publication per 100 ms, three fixed simulation steps.
            for(int i = 0; i < 3; i++) guest.step();
        }
        assertTrue(publications < 200);
        assertEquals(3601, guest.game.size());
        assertEquals(5, guest.game.seat("p1"));
        sync(host);
        System.out.println("Recovered " + guest.game.size() + " commands in " + publications + " publications");
    }

    @Test void tenPlayersMigrate(){
        MobaRoom host = start(10);
        for(MobaRoom room : rooms.values()) room.command(MobaCommand.move(1, 0));
        drain();
        assertEquals(10, host.game.size());
        for(int i = 0; i < 30; i++) host.step();
        sync(host);
        rooms.remove("p0");
        refresh();
        MobaRoom next = rooms.get("p1");
        assertTrue(next.host());
        next.step();
        assertEquals(31, next.game.tick());
        sync(next);
        assertEquals(11, next.game.size());
    }
}

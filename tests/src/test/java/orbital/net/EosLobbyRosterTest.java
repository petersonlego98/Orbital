package orbital.net;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EosLobbyRosterTest{
    @Test
    void readsPlayerIdsAndIgnoresMalformedEntries(){
        var roster = EosLobbyRoster.decode("10\t0123456789abcdef0123456789abcdef\ninvalid\tpeer\n12\tinvalid puid\n");

        assertEquals(1, roster.size);
        assertEquals("0123456789abcdef0123456789abcdef", roster.get(10));
    }

    @Test
    void boundsTheNumberAndSizeOfEntries(){
        StringBuilder snapshot = new StringBuilder();
        for(int id = 0; id < 80; id++) snapshot.append(id).append("\tpeer").append(id).append('\n');

        assertEquals(64, EosLobbyRoster.decode(snapshot.toString()).size);
        assertEquals(0, EosLobbyRoster.decode("0\t" + "a".repeat(129)).size);
        assertEquals(0, EosLobbyRoster.decode("").size);
    }

    @Test
    void usesAStableDistinctIdentityForEachAuthenticatedPeer(){
        assertEquals(EosPlayerIdentity.uuid("peerA"), EosPlayerIdentity.uuid("peerA"));
        assertNotEquals(EosPlayerIdentity.uuid("peerA"), EosPlayerIdentity.uuid("peerB"));
        assertDoesNotThrow(() -> java.util.UUID.fromString(EosPlayerIdentity.uuid("peerA")));
    }
}

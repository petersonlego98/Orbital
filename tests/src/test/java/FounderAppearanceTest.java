import orbital.service.FounderAppearance;
import orbital.service.FounderInventory.Status;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FounderAppearanceTest{
    @Test void everyDenialRevokesAndBlocksLateRenewal(){
        var state = new FounderAppearance();
        for(Status denial : Status.values()){
            if(denial == Status.entitled) continue;
            int id = state.reset();
            state.receive(id, Status.entitled);
            assertTrue(state.active());
            state.receive(id, denial);
            state.receive(id, Status.entitled);
            assertFalse(state.active());
        }
    }

    @Test void renewalExtendsTheLease(){
        long[] now = {0};
        var state = new FounderAppearance(() -> now[0]);
        int id = state.reset();
        state.receive(id, Status.entitled);
        now[0] += 60_000_000_000L;
        state.receive(id, Status.entitled);
        now[0] += 60_000_000_000L;
        assertTrue(state.active());
    }

    @Test void onlyEntitledStatusActivates(){
        var state = new FounderAppearance();
        assertFalse(state.active());
        assertNull(state.status());

        int session = state.reset();
        state.receive(session, Status.checking);
        assertFalse(state.active());
        assertEquals(Status.checking, state.status());

        //a non-entitled answer closes the session: a late entitled for it is ignored
        state.receive(session, Status.entitled);
        assertFalse(state.active());
        assertEquals(Status.checking, state.status());
    }

    @Test void entitledActivatesForTheSessionOnly(){
        var state = new FounderAppearance();
        int session = state.reset();
        state.receive(session, Status.entitled);
        assertTrue(state.active());
        assertEquals(Status.entitled, state.status());

        //nothing is persisted: a new instance starts inactive
        assertFalse(new FounderAppearance().active());

        //reset ends the session and clears the answer
        int next = state.reset();
        assertNotEquals(session, next);
        assertFalse(state.active());
        assertNull(state.status());

        //an answer for the previous session no longer counts
        state.receive(session, Status.entitled);
        assertFalse(state.active());
        state.receive(next, Status.entitled);
        assertTrue(state.active());
    }

    @Test void entitledExpiresInMemory(){
        long[] now = {1_000_000_000L};
        var state = new FounderAppearance(() -> now[0]);
        int session = state.reset();
        state.receive(session, Status.entitled);
        assertTrue(state.active());

        now[0] += 119_000_000_000L;
        assertTrue(state.active(), "ainda dentro dos 120 s");

        now[0] += 1_000_000_000L;
        assertFalse(state.active(), "expirou aos 120 s");
        assertEquals(Status.serverError, state.status());

        //expiry also closes the session
        state.receive(session, Status.entitled);
        assertFalse(state.active());
    }
}

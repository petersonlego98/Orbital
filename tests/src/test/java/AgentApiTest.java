import arc.util.serialization.JsonReader;
import org.junit.jupiter.api.*;
import orbital.agent.AgentServer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The agent protocol must fail soft: with no player/control live (headless test app) every
 * command answers a well-formed {@code ok:false} instead of throwing across the socket.
 */
public class AgentApiTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void snapshotIsWellFormedWithoutLiveGame(){
        String snapshot = AgentServer.buildSnapshot();
        assertTrue(snapshot.contains("\"ok\":true"), snapshot);
        assertTrue(snapshot.contains("\"units\""), snapshot);
        assertTrue(snapshot.contains("\"alliedCount\""), snapshot);
    }

    @Test
    void mutatingCommandsFailSoftlyWithoutAPlayer(){
        assertTrue(AgentServer.handleAction(new JsonReader().parse("{\"cmd\":\"move\",\"ids\":[1],\"x\":10,\"y\":10}"))
            .contains("\"ok\":false"));
        assertTrue(AgentServer.handleAction(new JsonReader().parse("{\"cmd\":\"playSector\",\"planet\":\"qatia\",\"id\":0}"))
            .contains("\"ok\":false"), "no Control in the headless app must be an error answer, not a crash");
        assertTrue(AgentServer.handleAction(new JsonReader().parse("{\"cmd\":\"defend\"}"))
            .contains("\"ok\":false"));
        assertTrue(AgentServer.handleAction(new JsonReader().parse("{\"cmd\":\"bogus\"}"))
            .contains("\"ok\":false"));
    }
}

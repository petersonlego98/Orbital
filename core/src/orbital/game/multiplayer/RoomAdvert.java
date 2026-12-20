package orbital.game.multiplayer;

import java.util.ArrayList;
import java.util.List;

/** Public description of a room that signaling publishes and clients discover. */
public class RoomAdvert{
    public String code = "";
    public long hostId;
    public String hostName = "";
    public int port;
    public String networkLabel = "Rede: LAN";
    public String relayHost = "";
    public int relayPort;
    public final List<RouteLadder.Candidate> candidates = new ArrayList<>();
    public long updatedAt;
    public boolean started;

    public RoomAdvert copy(){
        RoomAdvert c = new RoomAdvert();
        c.code = code;
        c.hostId = hostId;
        c.hostName = hostName;
        c.port = port;
        c.networkLabel = networkLabel;
        c.relayHost = relayHost;
        c.relayPort = relayPort;
        c.candidates.addAll(candidates);
        c.updatedAt = updatedAt;
        c.started = started;
        return c;
    }
}

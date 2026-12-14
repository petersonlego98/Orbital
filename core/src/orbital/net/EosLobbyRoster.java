package orbital.net;

import arc.struct.*;
import orbital.gen.*;

import static orbital.Vars.*;

/** A snapshot of the current EOS match's player IDs and authenticated PUIDs. */
public final class EosLobbyRoster{
    public static final String packetType = "orbital.eos.roster";
    private static final int maxMembers = 64, maxPuidLength = 128;
    private static IntMap<String> remote = new IntMap<>();

    private EosLobbyRoster(){
    }

    public static void broadcast(){
        if(!EosLobbies.ownsCurrentLobby()) return;
        StringBuilder snapshot = new StringBuilder();
        for(Player member : Groups.player){
            String puid = member == player ? EosBridge.nativeGetLocalPuid() : connectionPuid(member);
            if(!puid.isEmpty()) snapshot.append(member.id()).append('\t').append(puid).append('\n');
        }
        String contents = snapshot.toString();
        for(NetConnection connection : net.getConnections()){
            if(connection instanceof EosNetProvider.EosConnection && connection.hasConnected && connection.isConnected()){
                Call.clientPacketReliable(connection, packetType, contents);
            }
        }
    }

    public static void receive(String snapshot){
        if(net.isEosClient()) remote = decode(snapshot);
    }

    static IntMap<String> decode(String snapshot){
        IntMap<String> result = new IntMap<>();
        if(snapshot == null || snapshot.length() > maxMembers * (maxPuidLength + 13)) return result;
        for(String row : snapshot.split("\n", maxMembers + 2)){
            int separator = row.indexOf('\t');
            if(separator <= 0 || separator > 11 || row.length() - separator - 1 > maxPuidLength) continue;
            String puid = row.substring(separator + 1);
            if(puid.isEmpty() || !puid.chars().allMatch(Character::isLetterOrDigit)) continue;
            try{
                result.put(Integer.parseInt(row.substring(0, separator)), puid);
            }catch(NumberFormatException ignored){
                // Ignore malformed entries from the server.
            }
            if(result.size >= maxMembers) break;
        }
        return result;
    }

    public static String puid(Player member){
        if(member == player || !net.active()) return "";
        if(net.server()) return connectionPuid(member);
        return net.isEosClient() ? remote.get(member.id(), "") : "";
    }

    static void clear(){
        remote.clear();
    }

    private static String connectionPuid(Player member){
        return member.con instanceof EosNetProvider.EosConnection eos && eos.isConnected() ? eos.puid : "";
    }
}

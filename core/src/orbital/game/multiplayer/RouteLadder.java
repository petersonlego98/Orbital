package orbital.game.multiplayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Candidate rank and route ladder. The earlier the type, the better the path. */
public final class RouteLadder{
    public enum RouteType{
        LAN("LAN", 1),
        IPV6("IPv6", 2),
        UPNP_IPV4("P2P", 3),
        HOLE_PUNCH("P2P", 4),
        RELAY("Relay", 5);

        public final String label;
        public final int priority;

        RouteType(String label, int priority){
            this.label = label;
            this.priority = priority;
        }
    }

    public static class Candidate{
        public final RouteType type;
        public final String host;
        public final int port;

        public Candidate(RouteType type, String host, int port){
            this.type = type;
            this.host = host == null ? "" : host;
            this.port = port;
        }

        public String key(){
            return type.name() + "|" + host + "|" + port;
        }

        @Override
        public String toString(){
            return type.name() + "@" + host + ":" + port;
        }
    }

    private RouteLadder(){}

    /** Sorts candidates in ladder order; equal types keep lower-latency entries first when latency is known. */
    public static List<Candidate> sort(List<Candidate> candidates, java.util.Map<String, Integer> latencyByKey){
        List<Candidate> out = new ArrayList<>(candidates);
        out.sort(Comparator.comparingInt((Candidate c) -> c.type.priority)
            .thenComparingInt(c -> latencyByKey == null ? 0 : latencyByKey.getOrDefault(c.key(), Integer.MAX_VALUE))
            .thenComparing(c -> c.host)
            .thenComparingInt(c -> c.port));
        return out;
    }

    public static List<Candidate> sort(List<Candidate> candidates){
        return sort(candidates, null);
    }

    /** First reachable candidate in priority order, or null when none answered. */
    public static Candidate choose(List<Candidate> candidates, java.util.Set<String> reachableKeys, java.util.Map<String, Integer> latencyByKey){
        for(Candidate c : sort(candidates, latencyByKey)){
            if(reachableKeys == null || reachableKeys.contains(c.key())) return c;
        }
        return null;
    }

    /** Builds the best route label for the host network status. */
    public static String statusLabel(boolean lan, boolean ipv6, boolean upnp, boolean holePunch, boolean relay, boolean doubleNat){
        if(doubleNat) return "Duplo NAT detectado — fallback ativo";
        if(lan) return "Rede: Direta (LAN)";
        if(ipv6) return "Rede: Direta (IPv6)";
        if(upnp) return "Rede: Direta (UPnP)";
        if(holePunch) return "Rede: Hole Punching";
        if(relay) return "Rede: Via Relay";
        return "Rede: LAN";
    }
}

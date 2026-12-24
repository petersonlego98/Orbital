package orbital.game.multiplayer;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

/** Pure classification of network addresses and common home-router conditions. Never blocks or throws on bad input. */
public final class NetworkDiagnostics{
    public static class Diagnosis{
        public boolean cgnat;
        public boolean doubleNat;
        public boolean ipv6;
        public boolean stunReachable;
        public final List<String> notes = new ArrayList<>();

        public String summary(){
            if(doubleNat) return "Duplo NAT detectado — fallback ativo";
            if(cgnat) return "CGNAT detectado — priorizando IPv6/relay";
            if(ipv6) return "IPv6 disponível";
            return "IPv4";
        }
    }

    private NetworkDiagnostics(){}

    public static boolean isPrivateIpv4(String ip){
        int[] octets = ipv4(ip);
        if(octets == null) return false;
        return octets[0] == 10
            || (octets[0] == 172 && octets[1] >= 16 && octets[1] <= 31)
            || (octets[0] == 192 && octets[1] == 168)
            || octets[0] == 127
            || (octets[0] == 169 && octets[1] == 254)
            || (octets[0] == 100 && octets[1] >= 64 && octets[1] <= 127);
    }

    public static boolean isCgnatIpv4(String ip){
        int[] octets = ipv4(ip);
        return octets != null && octets[0] == 100 && octets[1] >= 64 && octets[1] <= 127;
    }

    /** True for a routable public IPv4 address (not private, CGNAT, loopback, link-local, multicast or unspecified). */
    public static boolean isPublicIpv4(String ip){
        int[] octets = ipv4(ip);
        if(octets == null || isPrivateIpv4(ip)) return false;
        return octets[0] > 0 && octets[0] < 224;
    }

    /** @return true for a globally routable unicast IPv6 address (not loopback, link-local, ULA or multicast). */
    public static boolean isGlobalIpv6(String ip){
        if(ip == null) return false;
        String value = stripZone(ip.trim());
        if(value.isEmpty() || !value.contains(":")) return false;
        try{
            InetAddress address = InetAddress.getByName(value);
            if(!(address instanceof java.net.Inet6Address)) return false;
            byte[] b = address.getAddress();
            int first = b[0] & 0xff, second = b[1] & 0xff;
            if((first & 0xfe) == 0xfc) return false; //fc00::/7 unique local
            if(first == 0xfe && (second & 0xc0) == 0x80) return false; //fe80::/10 link local
            if(first == 0xff) return false; //multicast
            if(address.isLoopbackAddress() || address.isAnyLocalAddress()) return false;
            //::ffff:0:0/96 mapped IPv4 is not a native global IPv6 candidate
            boolean mapped = true;
            for(int i = 0; i < 10; i++) mapped &= b[i] == 0;
            if(mapped && (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff) return false;
            return true;
        }catch(Exception e){
            return false;
        }
    }

    public static boolean isIpv6Literal(String host){
        return host != null && stripZone(host).contains(":");
    }

    public static String stripZone(String host){
        int pct = host.indexOf('%');
        return pct < 0 ? host : host.substring(0, pct);
    }

    public static Diagnosis diagnose(String localIpv4, String reflexiveIpv4, boolean ipv6, boolean stunReachable){
        Diagnosis d = new Diagnosis();
        d.ipv6 = ipv6;
        d.stunReachable = stunReachable;
        d.cgnat = isCgnatIpv4(reflexiveIpv4) || isCgnatIpv4(localIpv4);
        //A private/CGNAT reflexive address in front of an already private LAN means another NAT hop.
        d.doubleNat = d.cgnat || (reflexiveIpv4 != null && isPrivateIpv4(reflexiveIpv4) && localIpv4 != null && isPrivateIpv4(localIpv4));
        if(d.doubleNat) d.notes.add("Duplo NAT detectado — fallback ativo");
        if(d.cgnat) d.notes.add("CGNAT 100.64.0.0/10");
        if(d.ipv6) d.notes.add("IPv6 disponível");
        if(!d.stunReachable) d.notes.add("STUN indisponível");
        return d;
    }

    static int[] ipv4(String ip){
        if(ip == null) return null;
        String[] parts = ip.trim().split("\\.");
        if(parts.length != 4) return null;
        int[] out = new int[4];
        try{
            for(int i = 0; i < 4; i++){
                out[i] = Integer.parseInt(parts[i]);
                if(out[i] < 0 || out[i] > 255) return null;
            }
            return out;
        }catch(NumberFormatException e){
            return null;
        }
    }
}

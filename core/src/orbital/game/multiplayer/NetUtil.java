package orbital.game.multiplayer;

import java.net.*;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

/** Address collection and IPv4/IPv6 normalization shared by the socket transport and network probe. */
public final class NetUtil{
    private NetUtil(){}

    public static List<String> localLanIpv4(){
        List<String> out = new ArrayList<>();
        try{
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            while(nics != null && nics.hasMoreElements()){
                NetworkInterface nic = nics.nextElement();
                if(!nic.isUp() || nic.isLoopback()) continue;
                Enumeration<InetAddress> addresses = nic.getInetAddresses();
                while(addresses.hasMoreElements()){
                    InetAddress a = addresses.nextElement();
                    if(!(a instanceof Inet4Address)) continue;
                    String host = a.getHostAddress();
                    if(NetworkDiagnostics.isPrivateIpv4(host) && !host.startsWith("169.254.") && !out.contains(host)) out.add(host);
                }
            }
        }catch(Exception ignored){}
        if(out.isEmpty()){
            try{
                InetAddress local = InetAddress.getLocalHost();
                if(local instanceof Inet4Address && NetworkDiagnostics.isPrivateIpv4(local.getHostAddress())) out.add(local.getHostAddress());
            }catch(Exception ignored){}
        }
        return out;
    }

    public static List<String> localGlobalIpv6(){
        List<String> out = new ArrayList<>();
        try{
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            while(nics != null && nics.hasMoreElements()){
                NetworkInterface nic = nics.nextElement();
                if(!nic.isUp() || nic.isLoopback()) continue;
                Enumeration<InetAddress> addresses = nic.getInetAddresses();
                while(addresses.hasMoreElements()){
                    InetAddress a = addresses.nextElement();
                    if(!(a instanceof Inet6Address)) continue;
                    String host = normalizeHost(a);
                    if(NetworkDiagnostics.isGlobalIpv6(host) && !out.contains(host)) out.add(host);
                }
            }
        }catch(Exception ignored){}
        return out;
    }

    /** Converts v4-mapped IPv6 to IPv4 text and strips zone ids from link-local IPv6. */
    public static String normalizeHost(InetAddress address){
        if(address == null) return "";
        byte[] bytes = address.getAddress();
        if(bytes.length == 16 && isMapped(bytes)){
            try{
                byte[] v4 = new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]};
                return InetAddress.getByAddress(v4).getHostAddress();
            }catch(Exception ignored){}
        }
        String host = address.getHostAddress();
        int pct = host.indexOf('%');
        return pct < 0 ? host : host.substring(0, pct);
    }

    public static boolean isMapped(byte[] bytes){
        if(bytes == null || bytes.length != 16) return false;
        for(int i = 0; i < 10; i++) if(bytes[i] != 0) return false;
        return (bytes[10] & 0xff) == 0xff && (bytes[11] & 0xff) == 0xff;
    }

    public static InetAddress mappedIpv4(InetAddress ipv4){
        byte[] source = ipv4.getAddress();
        byte[] bytes = new byte[16];
        bytes[10] = (byte)0xff;
        bytes[11] = (byte)0xff;
        System.arraycopy(source, 0, bytes, 12, 4);
        try{
            return InetAddress.getByAddress(bytes);
        }catch(Exception e){
            return ipv4;
        }
    }

    public static int roomHash(String code){
        String normalized = ShortCode.normalize(code);
        return normalized.isEmpty() ? code.hashCode() : normalized.hashCode();
    }

    static InetSocketAddress target(String host, int port, boolean dualStack, boolean ipv6Socket){
        try{
            InetAddress address = InetAddress.getByName(NetworkDiagnostics.stripZone(host));
            if(ipv6Socket && address instanceof Inet4Address) address = mappedIpv4(address);
            return new InetSocketAddress(address, port);
        }catch(Exception e){
            return null;
        }
    }

    static ByteBuffer peek(ByteBuffer input){
        return input;
    }
}

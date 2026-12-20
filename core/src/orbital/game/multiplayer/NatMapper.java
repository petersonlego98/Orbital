package orbital.game.multiplayer;

import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/**
 * Best-effort automatic UDP port mapping. Tries UPnP IGD first, then NAT-PMP/PCP on the local gateway.
 * Failures are silent: the lobby still opens and falls back to IPv6/STUN/direct candidates.
 */
public final class NatMapper{
    public static class Mapping{
        public String externalHost;
        public int externalPort;
        public int internalPort;
        public String protocol; //UPnP, NAT-PMP, PCP
        public String controlUrl;
        public String serviceType;
        public String gateway;
        private byte[] pcpRequest;
    }

    private NatMapper(){}

    public static Mapping tryMap(int internalPort, long timeoutMs){
        try{
            Mapping upnp = tryUpnp(internalPort, Math.min(2500, timeoutMs));
            if(upnp != null) return upnp;
        }catch(Throwable ignored){}
        for(String gateway : candidateGateways()){
            try{
                Mapping pmp = tryNatPmp(gateway, internalPort, timeoutMs / 2 + 500);
                if(pmp != null) return pmp;
                Mapping pcp = tryPcp(gateway, internalPort, timeoutMs / 2 + 500);
                if(pcp != null) return pcp;
            }catch(Throwable ignored){}
        }
        return null;
    }

    public static void unmap(Mapping mapping){
        if(mapping == null) return;
        try{
            if("UPnP".equals(mapping.protocol) && mapping.controlUrl != null && mapping.serviceType != null){
                String body = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:DeletePortMapping xmlns:u=\"" + mapping.serviceType + "\"><NewRemoteHost></NewRemoteHost><NewExternalPort>" + mapping.externalPort + "</NewExternalPort><NewProtocol>UDP</NewProtocol></u:DeletePortMapping></s:Body></s:Envelope>";
                soap(mapping.controlUrl, mapping.serviceType + "#DeletePortMapping", body, 1500);
            }else if("NAT-PMP".equals(mapping.protocol)){
                try(DatagramSocket socket = new DatagramSocket()){
                    socket.setSoTimeout(500);
                    InetAddress gateway = InetAddress.getByName(mapping.gateway);
                    byte[] request = new byte[12];
                    request[0] = 0; request[1] = 1; //UDP map with lifetime 0
                    ByteBuffer.wrap(request, 4, 8).putShort((short)mapping.internalPort).putShort((short)0).putInt(0);
                    socket.send(new DatagramPacket(request, request.length, gateway, 5351));
                }
            }else if("PCP".equals(mapping.protocol)){
                try(DatagramSocket socket = new DatagramSocket()){
                    socket.setSoTimeout(500);
                    InetAddress gateway = InetAddress.getByName(mapping.gateway);
                    byte[] request = mapping.pcpRequest.clone();
                    ByteBuffer.wrap(request).putInt(4, 0);
                    socket.send(new DatagramPacket(request, request.length, gateway, 5351));
                }
            }
        }catch(Throwable ignored){}
    }

    private static List<String> candidateGateways(){
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for(String local : NetUtil.localLanIpv4()){
            int dot = local.lastIndexOf('.');
            if(dot > 0){
                String prefix = local.substring(0, dot + 1);
                out.add(prefix + "1");
                out.add(prefix + "254");
            }
        }
        return new ArrayList<>(out);
    }

    private static Mapping tryUpnp(int internalPort, long timeoutMs) throws Exception{
        String location = null;
        String search = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n";
        try(DatagramSocket socket = new DatagramSocket()){
            socket.setSoTimeout((int)Math.min(700, timeoutMs));
            byte[] data = search.getBytes(StandardCharsets.US_ASCII);
            socket.send(new DatagramPacket(data, data.length, InetAddress.getByName("239.255.255.250"), 1900));
            long end = System.currentTimeMillis() + Math.min(timeoutMs, 1200);
            while(System.currentTimeMillis() < end){
                try{
                    byte[] buffer = new byte[2048];
                    DatagramPacket response = new DatagramPacket(buffer, buffer.length);
                    socket.receive(response);
                    String text = new String(buffer, 0, response.getLength(), StandardCharsets.US_ASCII);
                    Matcher m = Pattern.compile("(?i)LOCATION:\\s*(\\S+)").matcher(text);
                    if(m.find()){
                        URL url = new URL(m.group(1));
                        if(!"http".equals(url.getProtocol()) || !url.getHost().equals(response.getAddress().getHostAddress())
                            || !response.getAddress().isSiteLocalAddress()) continue;
                        location = url.toString();
                        break;
                    }
                }catch(SocketTimeoutException timeout){ break; }
            }
        }
        if(location == null) return null;
        String xml = httpGet(location, 1500);
        Matcher services = Pattern.compile("<service>(.*?)</service>", Pattern.DOTALL).matcher(xml);
        String controlUrl = null, serviceType = null;
        while(services.find()){
            String type = firstGroup(services.group(1), "<serviceType>([^<]+)</serviceType>");
            if(type == null || !type.matches("urn:schemas-upnp-org:service:WAN(IP|PPP)Connection:[0-9]+")) continue;
            serviceType = type;
            controlUrl = firstGroup(services.group(1), "<controlURL>([^<]+)</controlURL>");
            if(controlUrl != null) break;
        }
        if(controlUrl == null || serviceType == null) return null;
        URL gateway = new URL(location);
        URL control = new URL(gateway, controlUrl.trim());
        if(!control.getProtocol().equals("http") || !gateway.getHost().equals(control.getHost())) return null;
        String fullControl = control.toString();
        String ip = soapGetExternalIp(fullControl, serviceType);
        String internalClient;
        try(DatagramSocket route = new DatagramSocket()){
            route.connect(InetAddress.getByName(gateway.getHost()), 1900);
            internalClient = route.getLocalAddress().getHostAddress();
        }
        String body = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:AddPortMapping xmlns:u=\"" + serviceType + "\"><NewRemoteHost></NewRemoteHost><NewExternalPort>" + internalPort + "</NewExternalPort><NewProtocol>UDP</NewProtocol><NewInternalPort>" + internalPort + "</NewInternalPort><NewInternalClient>" + internalClient + "</NewInternalClient><NewEnabled>1</NewEnabled><NewPortMappingDescription>OrbitalBattle</NewPortMappingDescription><NewLeaseDuration>3600</NewLeaseDuration></u:AddPortMapping></s:Body></s:Envelope>";
        if(!soap(fullControl, serviceType + "#AddPortMapping", body, 1500)) return null;
        if(ip == null || ip.isEmpty()) ip = soapGetExternalIp(fullControl, serviceType);
        Mapping mapping = new Mapping();
        mapping.externalHost = ip;
        mapping.externalPort = internalPort;
        mapping.internalPort = internalPort;
        mapping.protocol = "UPnP";
        mapping.controlUrl = fullControl;
        mapping.serviceType = serviceType;
        return mapping;
    }

    private static String soapGetExternalIp(String controlUrl, String serviceType){
        try{
            String body = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:GetExternalIPAddress xmlns:u=\"" + serviceType + "\"></u:GetExternalIPAddress></s:Body></s:Envelope>";
            String response = soapResponse(controlUrl, serviceType + "#GetExternalIPAddress", body, 1500);
            return firstGroup(response, "<NewExternalIPAddress>([^<]+)</NewExternalIPAddress>");
        }catch(Exception e){ return null; }
    }

    private static boolean soap(String url, String action, String body, int timeout){
        try{
            String response = soapResponse(url, action, body, timeout);
            return response != null && response.startsWith("200");
        }catch(Exception e){ return false; }
    }

    private static String soapResponse(String url, String action, String body, int timeout) throws IOException{
        HttpURLConnection c = (HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
        c.setRequestProperty("SOAPAction", "\"" + action + "\"");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        try(OutputStream out = c.getOutputStream()){ out.write(bytes); }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        if(in == null) return String.valueOf(code);
        try(in){ return code + "\n" + readAll(in); }
    }

    private static String readAll(InputStream in) throws IOException{
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(512);
        byte[] buffer = new byte[512];
        int read;
        while((read = in.read(buffer)) != -1){
            if(bytes.size() + read > 1024 * 1024) throw new IOException("Excessive IGD response");
            bytes.write(buffer, 0, read);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String httpGet(String url, int timeout) throws IOException{
        HttpURLConnection c = (HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(timeout);
        c.setReadTimeout(timeout);
        c.setRequestMethod("GET");
        try(InputStream in = c.getInputStream()){ return readAll(in); }
    }

    private static String firstGroup(String text, String regex){
        if(text == null) return null;
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(text);
        return m.find() ? m.group(1).trim() : null;
    }

    private static Mapping tryNatPmp(String gateway, int port, long timeoutMs){
        try(DatagramSocket socket = new DatagramSocket()){
            socket.setSoTimeout(700);
            InetAddress gw = InetAddress.getByName(gateway);
            socket.connect(gw, 5351);
            byte[] externalRequest = new byte[]{0, 0};
            socket.send(new DatagramPacket(externalRequest, 2, gw, 5351));
            byte[] buffer = new byte[64];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);
            socket.receive(response);
            if(response.getLength() < 12 || buffer[0] != 0 || buffer[1] != (byte)128 || ByteBuffer.wrap(buffer).getShort(2) != 0) return null;
            String external = InetAddress.getByAddress(Arrays.copyOfRange(buffer, 8, 12)).getHostAddress();
            byte[] map = new byte[12];
            map[1] = 1; //UDP
            ByteBuffer.wrap(map, 4, 8).putShort((short)port).putShort((short)port).putInt(3600);
            socket.send(new DatagramPacket(map, 12, gw, 5351));
            DatagramPacket mapped = new DatagramPacket(buffer, buffer.length);
            socket.receive(mapped);
            if(mapped.getLength() < 16 || buffer[0] != 0 || buffer[1] != (byte)129 || ByteBuffer.wrap(buffer).getShort(2) != 0
                || ByteBuffer.wrap(buffer).getShort(8) != (short)port || ByteBuffer.wrap(buffer).getInt(12) == 0) return null;
            int externalPort = ((buffer[10] & 0xff) << 8) | (buffer[11] & 0xff);
            Mapping m = new Mapping();
            m.externalHost = external;
            m.externalPort = externalPort;
            m.internalPort = port;
            m.protocol = "NAT-PMP";
            m.gateway = gateway;
            return m;
        }catch(Exception e){ return null; }
    }

    private static byte[] pcpMapRequest(int port, int lifetime, InetAddress local){
        byte[] request = new byte[60];
        request[0] = 2; //PCP version 2
        request[1] = 1; //MAP
        ByteBuffer.wrap(request, 4, 4).putInt(lifetime);
        byte[] address = local.getAddress();
        if(address.length == 4) request[18] = request[19] = (byte)255;
        System.arraycopy(address, 0, request, 24 - address.length, address.length);
        byte[] nonce = new byte[12];
        new java.security.SecureRandom().nextBytes(nonce);
        System.arraycopy(nonce, 0, request, 24, 12);
        request[36] = 17; //UDP
        ByteBuffer.wrap(request, 40, 2).putShort((short)port);
        ByteBuffer.wrap(request, 42, 2).putShort((short)port);
        return request;
    }

    private static Mapping tryPcp(String gateway, int port, long timeoutMs){
        try(DatagramSocket socket = new DatagramSocket()){
            socket.setSoTimeout(700);
            InetAddress gw = InetAddress.getByName(gateway);
            socket.connect(gw, 5351);
            byte[] request = pcpMapRequest(port, 3600, socket.getLocalAddress());
            socket.send(new DatagramPacket(request, 60, gw, 5351));
            byte[] buffer = new byte[128];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);
            socket.receive(response);
            if(response.getLength() < 60 || buffer[0] != 2 || buffer[1] != (byte)129 || ByteBuffer.wrap(buffer).getInt(4) == 0) return null;
            for(int i = 24; i < 42; i++) if(buffer[i] != request[i]) return null;
            int result = buffer[3];
            if(result != 0) return null;
            int externalPort = ((buffer[42] & 0xff) << 8) | (buffer[43] & 0xff);
            Mapping m = new Mapping();
            m.pcpRequest = request;
            m.externalHost = InetAddress.getByAddress(Arrays.copyOfRange(buffer, 44, 60)).getHostAddress();
            m.externalPort = externalPort == 0 ? port : externalPort;
            m.internalPort = port;
            m.protocol = "PCP";
            m.gateway = gateway;
            return m;
        }catch(Exception e){ return null; }
    }
}

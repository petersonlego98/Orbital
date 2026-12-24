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

    private static final String SSDP_GROUP = "239.255.255.250";
    private static final int SSDP_PORT = 1900;
    private static final String IGD_1 = "urn:schemas-upnp-org:device:InternetGatewayDevice:1";
    private static final String IGD_2 = "urn:schemas-upnp-org:device:InternetGatewayDevice:2";
    private static final String WAN_SERVICE_PATTERN = "urn:schemas-upnp-org:service:WAN(IP|PPP)Connection:[0-9]+";
    private static final int LEASE_SECONDS = 3600;

    private NatMapper(){}

    public static Mapping tryMap(int internalPort, long timeoutMs){
        long deadline = System.currentTimeMillis() + Math.max(0, timeoutMs);
        try{
            Mapping upnp = tryUpnp(internalPort, Math.min(2600, Math.max(0, deadline - System.currentTimeMillis())));
            if(upnp != null) return upnp;
        }catch(Throwable ignored){}
        for(String gateway : candidateGateways()){
            long remaining = deadline - System.currentTimeMillis();
            if(remaining < 120) break;
            try{
                Mapping pmp = tryNatPmp(gateway, internalPort, Math.min(700, remaining));
                if(pmp != null) return pmp;
                remaining = deadline - System.currentTimeMillis();
                if(remaining < 120) break;
                Mapping pcp = tryPcp(gateway, internalPort, Math.min(700, remaining));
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
                if(soap(mapping.controlUrl, mapping.serviceType + "#DeletePortMapping", body, 1500)){
                    log("UPnP UDP " + mapping.externalPort + " removido de " + mapping.gateway);
                }
            }else if("NAT-PMP".equals(mapping.protocol) && mapping.gateway != null){
                try(DatagramSocket socket = new DatagramSocket()){
                    socket.setSoTimeout(500);
                    InetAddress gateway = InetAddress.getByName(mapping.gateway);
                    byte[] request = new byte[12];
                    request[0] = 0; request[1] = 1; //UDP map with lifetime 0
                    ByteBuffer.wrap(request, 4, 8).putShort((short)mapping.internalPort).putShort((short)0).putInt(0);
                    socket.send(new DatagramPacket(request, request.length, gateway, 5351));
                }
            }else if("PCP".equals(mapping.protocol) && mapping.gateway != null && mapping.pcpRequest != null){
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

    private static class GatewayCandidate{
        final String location;
        final int rank;

        GatewayCandidate(String location, int rank){
            this.location = location;
            this.rank = rank;
        }
    }

    private static Mapping tryUpnp(int internalPort, long timeoutMs){
        long deadline = System.currentTimeMillis() + Math.max(0, timeoutMs);
        List<GatewayCandidate> candidates;
        try{
            candidates = discoverGateways(deadline);
        }catch(Exception e){
            log("UPnP descoberta falhou: " + e.getMessage());
            return null;
        }
        if(candidates.isEmpty()){
            log("UPnP: nenhum IGD respondeu ao SSDP");
            return null;
        }
        for(GatewayCandidate candidate : candidates){
            if(deadline - System.currentTimeMillis() <= 150) break;
            try{
                Mapping mapping = mapViaDescription(candidate.location, internalPort, deadline);
                if(mapping != null) return mapping;
            }catch(Throwable ignored){}
        }
        return null;
    }

    private static List<GatewayCandidate> discoverGateways(long deadline) throws IOException{
        long now = System.currentTimeMillis();
        long window = Math.min(1400, Math.max(0, deadline - now - 300));
        if(window < 120) return Collections.emptyList();
        long end = now + window;
        Map<String, GatewayCandidate> found = new LinkedHashMap<>();
        try(DatagramSocket socket = new DatagramSocket()){
            socket.setSoTimeout(180);
            InetAddress ssdp = InetAddress.getByName(SSDP_GROUP);
            String[] searchTargets = {IGD_1, IGD_2, "ssdp:all"};
            long nextSend = 0;
            boolean stop = false;
            while(!stop && System.currentTimeMillis() < end){
                long t = System.currentTimeMillis();
                if(t >= nextSend){
                    boolean sent = false;
                    for(String st : searchTargets){
                        try{
                            byte[] data = searchPacket(st).getBytes(StandardCharsets.US_ASCII);
                            socket.send(new DatagramPacket(data, data.length, ssdp, SSDP_PORT));
                            sent = true;
                        }catch(IOException ignored){}
                    }
                    if(!sent) break;
                    nextSend = t + 450; //UDP M-SEARCH is lossy; retry during the discovery window.
                }
                try{
                    byte[] buffer = new byte[2048];
                    DatagramPacket response = new DatagramPacket(buffer, buffer.length);
                    socket.receive(response);
                    String text = new String(buffer, 0, response.getLength(), StandardCharsets.ISO_8859_1);
                    String rawLocation = header(text, "LOCATION");
                    if(rawLocation == null) continue;
                    String location = trustedLocation(rawLocation, response.getAddress());
                    if(location == null) continue;
                    String st = header(text, "ST");
                    boolean igd = (st != null && st.contains("InternetGatewayDevice")) || text.contains("InternetGatewayDevice");
                    int rank = igd ? 0 : 2;
                    GatewayCandidate existing = found.get(location);
                    if(existing == null || rank < existing.rank) found.put(location, new GatewayCandidate(location, rank));
                    if(rank == 0) stop = true;
                }catch(SocketTimeoutException ignored){}
            }
        }
        List<GatewayCandidate> out = new ArrayList<>(found.values());
        out.sort(Comparator.comparingInt(c -> c.rank));
        return out.size() > 6 ? new ArrayList<>(out.subList(0, 6)) : out;
    }

    private static String searchPacket(String st){
        return "M-SEARCH * HTTP/1.1\r\nHOST: " + SSDP_GROUP + ":" + SSDP_PORT
            + "\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nST: " + st + "\r\n\r\n";
    }

    private static String header(String text, String name){
        Matcher m = Pattern.compile("(?im)^" + Pattern.quote(name) + "\\s*:\\s*(\\S+)\\s*$").matcher(text);
        return m.find() ? m.group(1) : null;
    }

    /** Only accepts an IGD URL that points at the LAN peer which answered the SSDP request. */
    private static String trustedLocation(String raw, InetAddress source){
        try{
            if(source == null || !isLocalPeer(source)) return null;
            URL url = new URL(raw.trim());
            if(!"http".equalsIgnoreCase(url.getProtocol())) return null;
            String host = url.getHost();
            if(host == null || host.isEmpty()) return null;
            if(host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
            for(InetAddress resolved : InetAddress.getAllByName(host)){
                if(resolved.equals(source)) return url.toString();
            }
        }catch(Exception ignored){}
        return null;
    }

    private static boolean isLocalPeer(InetAddress address){
        if(address == null || address.isLoopbackAddress() || address.isAnyLocalAddress() || address.isMulticastAddress()) return false;
        if(address instanceof Inet4Address) return NetworkDiagnostics.isPrivateIpv4(address.getHostAddress());
        return address.isSiteLocalAddress() || address.isLinkLocalAddress();
    }

    /**
     * Fetches the IGD description, resolves the WAN connection service (URLBase aware) and installs the UDP mapping.
     * Package-private for a local fake-IGD test.
     */
    static Mapping mapViaDescription(String location, int internalPort, long deadline) throws Exception{
        int descTimeout = timeout(deadline, 1200);
        if(descTimeout <= 0) return null;
        String xml = httpGet(location, descTimeout);
        String[] service = findWanService(xml);
        if(service == null) return null;
        String serviceType = service[0];
        String controlPath = service[1];
        URL gateway = new URL(location);
        URL baseUrl = gateway;
        String urlBase = firstGroup(xml, "<URLBase>([^<]+)</URLBase>");
        if(urlBase != null && !urlBase.isEmpty()){
            URL declared = new URL(gateway, urlBase.trim());
            if(!"http".equalsIgnoreCase(declared.getProtocol()) || !sameHost(declared, gateway)) return null;
            baseUrl = declared;
        }
        URL control = new URL(baseUrl, controlPath);
        if(!"http".equalsIgnoreCase(control.getProtocol()) || !sameHost(control, baseUrl)) return null;
        String fullControl = control.toString();
        String internalClient = localIpv4Toward(gateway.getHost());
        if(internalClient == null) return null;
        int addTimeout = timeout(deadline, 1000);
        if(addTimeout <= 0) return null;
        String body = addMappingBody(serviceType, internalPort, internalPort, internalClient, LEASE_SECONDS);
        if(!soap(fullControl, serviceType + "#AddPortMapping", body, addTimeout)) return null;
        String ip = soapGetExternalIp(fullControl, serviceType, timeout(deadline, 900));
        Mapping mapping = new Mapping();
        mapping.externalHost = ip;
        mapping.externalPort = internalPort;
        mapping.internalPort = internalPort;
        mapping.protocol = "UPnP";
        mapping.controlUrl = fullControl;
        mapping.serviceType = serviceType;
        mapping.gateway = gateway.getHost();
        log("UPnP UDP " + internalPort + " -> " + (ip == null || ip.isEmpty() ? "?" : ip) + ":" + internalPort + " via " + fullControl);
        return mapping;
    }

    private static boolean sameHost(URL first, URL second){
        if(first.getHost().equalsIgnoreCase(second.getHost())) return true;
        try{
            Set<InetAddress> known = new HashSet<>(Arrays.asList(InetAddress.getAllByName(second.getHost())));
            for(InetAddress address : InetAddress.getAllByName(first.getHost())){
                if(known.contains(address)) return true;
            }
        }catch(Exception ignored){}
        return false;
    }

    private static String[] findWanService(String xml){
        Matcher services = Pattern.compile("<service(?:\\s[^>]*)?>(.*?)</service>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(xml);
        String[] ppp = null;
        while(services.find()){
            String block = services.group(1);
            String type = firstGroup(block, "<serviceType>([^<]+)</serviceType>");
            if(type == null || !type.trim().matches(WAN_SERVICE_PATTERN)) continue;
            String control = firstGroup(block, "<controlURL>([^<]+)</controlURL>");
            if(control == null || control.trim().isEmpty()) continue;
            String[] found = {type.trim(), control.trim()};
            if(type.contains("WANIPConnection")) return found; //IP is preferred over PPP when both exist.
            if(ppp == null) ppp = found;
        }
        return ppp;
    }

    private static String localIpv4Toward(String host){
        try(DatagramSocket route = new DatagramSocket()){
            route.connect(InetAddress.getByName(host), SSDP_PORT);
            InetAddress local = route.getLocalAddress();
            if(local instanceof Inet4Address && !local.isAnyLocalAddress()) return local.getHostAddress();
        }catch(Exception ignored){}
        List<String> locals = NetUtil.localLanIpv4();
        return locals.isEmpty() ? null : locals.get(0);
    }

    private static String addMappingBody(String serviceType, int externalPort, int internalPort, String internalClient, int leaseSeconds){
        return "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:AddPortMapping xmlns:u=\"" + serviceType + "\"><NewRemoteHost></NewRemoteHost><NewExternalPort>" + externalPort + "</NewExternalPort><NewProtocol>UDP</NewProtocol><NewInternalPort>" + internalPort + "</NewInternalPort><NewInternalClient>" + internalClient + "</NewInternalClient><NewEnabled>1</NewEnabled><NewPortMappingDescription>OrbitalBattle</NewPortMappingDescription><NewLeaseDuration>" + leaseSeconds + "</NewLeaseDuration></u:AddPortMapping></s:Body></s:Envelope>";
    }

    private static String soapGetExternalIp(String controlUrl, String serviceType, int timeout){
        if(timeout <= 0) return null;
        try{
            String body = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:GetExternalIPAddress xmlns:u=\"" + serviceType + "\"></u:GetExternalIPAddress></s:Body></s:Envelope>";
            String response = soapResponse(controlUrl, serviceType + "#GetExternalIPAddress", body, timeout);
            if(response == null || !response.startsWith("200")) return null;
            String ip = firstGroup(response, "<NewExternalIPAddress>([^<]+)</NewExternalIPAddress>");
            return ip == null ? null : ip.trim();
        }catch(Exception e){
            return null;
        }
    }

    private static boolean soap(String url, String action, String body, int timeout){
        if(timeout <= 0) return false;
        try{
            String response = soapResponse(url, action, body, timeout);
            boolean ok = response != null && response.startsWith("200");
            if(!ok && response != null){
                int nl = response.indexOf('\n');
                log("UPnP " + action + " falhou: " + (nl < 0 ? response : response.substring(0, nl)));
            }
            return ok;
        }catch(Exception e){
            log("UPnP " + action + " erro: " + e.getMessage());
            return false;
        }
    }

    private static String soapResponse(String url, String action, String body, int timeout) throws IOException{
        if(timeout <= 0) throw new SocketTimeoutException("SOAP timeout");
        HttpURLConnection c = (HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setConnectTimeout(Math.min(timeout, 800));
        c.setReadTimeout(timeout);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
        c.setRequestProperty("SOAPAction", "\"" + action + "\"");
        c.setRequestProperty("Connection", "close");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        //Many IGDs reject chunked requests: send a fixed Content-Length.
        c.setFixedLengthStreamingMode(bytes.length);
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
        if(timeout <= 0) throw new SocketTimeoutException("description timeout");
        HttpURLConnection c = (HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setConnectTimeout(Math.min(timeout, 800));
        c.setReadTimeout(timeout);
        c.setRequestMethod("GET");
        c.setRequestProperty("Connection", "close");
        int code = c.getResponseCode();
        if(code < 200 || code >= 300) throw new IOException("IGD description HTTP " + code);
        try(InputStream in = c.getInputStream()){ return readAll(in); }
    }

    private static String firstGroup(String text, String regex){
        if(text == null) return null;
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(text);
        return m.find() ? m.group(1).trim() : null;
    }

    private static int timeout(long deadline, int cap){
        return (int)Math.max(0, Math.min(cap, deadline - System.currentTimeMillis()));
    }

    private static void log(String message){
        try{
            arc.util.Log.info("[mp] " + message);
        }catch(Throwable ignored){}
    }

    private static Mapping tryNatPmp(String gateway, int port, long timeoutMs){
        long deadline = System.currentTimeMillis() + Math.max(0, timeoutMs);
        try(DatagramSocket socket = new DatagramSocket()){
            int firstTimeout = timeout(deadline, 700);
            if(firstTimeout <= 0) return null;
            socket.setSoTimeout(firstTimeout);
            InetAddress gw = InetAddress.getByName(gateway);
            socket.connect(gw, 5351);
            byte[] externalRequest = new byte[]{0, 0};
            socket.send(new DatagramPacket(externalRequest, 2, gw, 5351));
            byte[] buffer = new byte[64];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);
            socket.receive(response);
            if(response.getLength() < 12 || buffer[0] != 0 || buffer[1] != (byte)128 || ByteBuffer.wrap(buffer).getShort(2) != 0) return null;
            String external = InetAddress.getByAddress(Arrays.copyOfRange(buffer, 8, 12)).getHostAddress();
            int secondTimeout = timeout(deadline, 700);
            if(secondTimeout <= 0) return null;
            socket.setSoTimeout(secondTimeout);
            byte[] map = new byte[12];
            map[1] = 1; //UDP
            ByteBuffer.wrap(map, 4, 8).putShort((short)port).putShort((short)port).putInt(LEASE_SECONDS);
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
            log("NAT-PMP UDP " + port + " -> " + external + ":" + externalPort + " via " + gateway);
            return m;
        }catch(Exception e){
            return null;
        }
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
        long deadline = System.currentTimeMillis() + Math.max(0, timeoutMs);
        try(DatagramSocket socket = new DatagramSocket()){
            int wait = timeout(deadline, 700);
            if(wait <= 0) return null;
            socket.setSoTimeout(wait);
            InetAddress gw = InetAddress.getByName(gateway);
            socket.connect(gw, 5351);
            byte[] request = pcpMapRequest(port, LEASE_SECONDS, socket.getLocalAddress());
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
            m.externalHost = NetUtil.normalizeHost(InetAddress.getByAddress(Arrays.copyOfRange(buffer, 44, 60)));
            m.externalPort = externalPort == 0 ? port : externalPort;
            m.internalPort = port;
            m.protocol = "PCP";
            m.gateway = gateway;
            log("PCP UDP " + port + " -> " + m.externalHost + ":" + m.externalPort + " via " + gateway);
            return m;
        }catch(Exception e){
            return null;
        }
    }
}

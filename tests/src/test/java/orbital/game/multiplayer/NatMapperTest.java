package orbital.game.multiplayer;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** UPnP mapping flow against a local fake IGD, plus external-address and Worker URL helpers. */
public class NatMapperTest{
    @Test
    void upnpMapsAndRemovesTemporaryRuleThroughFakeIgd() throws Exception{
        try(FakeIgd igd = new FakeIgd()){
            NatMapper.Mapping mapping = NatMapper.mapViaDescription(igd.descriptionUrl(), 41234, System.currentTimeMillis() + 4000);
            assertNotNull(mapping);
            assertEquals("UPnP", mapping.protocol);
            assertEquals("203.0.113.7", mapping.externalHost);
            assertEquals(41234, mapping.externalPort);
            assertEquals(41234, mapping.internalPort);
            assertEquals(igd.controlUrl(), mapping.controlUrl);
            assertTrue(mapping.serviceType.contains("WANIPConnection"));
            assertEquals("127.0.0.1", mapping.gateway);

            assertEquals(1, igd.addBodies.size());
            String addBody = igd.addBodies.get(0);
            assertTrue(addBody.contains("<NewExternalPort>41234</NewExternalPort>"), addBody);
            assertTrue(addBody.contains("<NewInternalPort>41234</NewInternalPort>"), addBody);
            assertTrue(addBody.contains("<NewInternalClient>127.0.0.1</NewInternalClient>"), addBody);
            assertTrue(addBody.contains("<NewProtocol>UDP</NewProtocol>"), addBody);
            assertTrue(addBody.contains("<NewLeaseDuration>3600</NewLeaseDuration>"), addBody);

            boolean sawAdd = false;
            for(Map<String, String> headers : igd.headers){
                String action = headers.get("soapaction");
                if(action != null && action.contains("AddPortMapping")){
                    sawAdd = true;
                    assertNotNull(headers.get("content-length"), "SOAP body needs a fixed Content-Length");
                    assertFalse(String.valueOf(headers.get("transfer-encoding")).toLowerCase(Locale.ROOT).contains("chunked"));
                    assertEquals("close", headers.get("connection"));
                }
            }
            assertTrue(sawAdd);

            NatMapper.unmap(mapping);
            assertEquals(1, igd.deleteBodies.size());
            String deleteBody = igd.deleteBodies.get(0);
            assertTrue(deleteBody.contains("<NewExternalPort>41234</NewExternalPort>"), deleteBody);
            assertTrue(deleteBody.contains("<NewProtocol>UDP</NewProtocol>"), deleteBody);
        }
    }

    @Test
    void cgnatOrPrivateExternalAddressFromRouterIsNotPublic() throws Exception{
        try(FakeIgd igd = new FakeIgd()){
            igd.externalIp = "100.64.10.20";
            NatMapper.Mapping mapping = NatMapper.mapViaDescription(igd.descriptionUrl(), 41235, System.currentTimeMillis() + 4000);
            assertNotNull(mapping);
            assertEquals("100.64.10.20", mapping.externalHost);
            assertFalse(NetworkDiagnostics.isPublicIpv4(mapping.externalHost));
            NatMapper.unmap(mapping);
        }
    }

    @Test
    void externalAddressClassificationRejectsCgnatAndPrivateAddresses(){
        assertTrue(NetworkDiagnostics.isPublicIpv4("8.8.8.8"));
        assertTrue(NetworkDiagnostics.isPublicIpv4("200.161.107.150"));
        assertFalse(NetworkDiagnostics.isPublicIpv4("100.64.1.9"));
        assertFalse(NetworkDiagnostics.isPublicIpv4("192.168.0.10"));
        assertFalse(NetworkDiagnostics.isPublicIpv4("10.0.0.1"));
        assertFalse(NetworkDiagnostics.isPublicIpv4("172.16.5.4"));
        assertFalse(NetworkDiagnostics.isPublicIpv4("127.0.0.1"));
        assertFalse(NetworkDiagnostics.isPublicIpv4("0.0.0.0"));
        assertFalse(NetworkDiagnostics.isPublicIpv4("224.0.0.1"));
        assertFalse(NetworkDiagnostics.isPublicIpv4("not-an-ip"));
    }

    @Test
    void signalingRootDerivesWorkerRootFromCloudApiUrl(){
        assertEquals("https://orbital-online.petersonlego98.workers.dev",
            MpConfig.signalingRoot("https://orbital-online.petersonlego98.workers.dev/api"));
        assertEquals("https://orbital-online.petersonlego98.workers.dev",
            MpConfig.signalingRoot(" https://orbital-online.petersonlego98.workers.dev/api/ "));
        assertEquals("https://example.test", MpConfig.signalingRoot("https://example.test/"));
        assertEquals("", MpConfig.signalingRoot(null));
    }

    @Test
    void expiredDeadlineDoesNotStartIgdRequest() throws Exception{
        assertNull(NatMapper.mapViaDescription("http://127.0.0.1:1/desc.xml", 41234, System.currentTimeMillis() - 10));
    }

    private static class FakeIgd implements AutoCloseable{
        private final ServerSocket server;
        private final Thread thread;
        private final List<Map<String, String>> headers = Collections.synchronizedList(new ArrayList<>());
        private final List<String> addBodies = Collections.synchronizedList(new ArrayList<>());
        private final List<String> deleteBodies = Collections.synchronizedList(new ArrayList<>());
        private volatile boolean running = true;
        volatile String externalIp = "203.0.113.7";

        FakeIgd() throws IOException{
            server = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"));
            server.setSoTimeout(200);
            thread = new Thread(this::serve, "Fake-IGD");
            thread.setDaemon(true);
            thread.start();
        }

        private int port(){
            return server.getLocalPort();
        }

        String descriptionUrl(){
            return "http://127.0.0.1:" + port() + "/desc.xml";
        }

        String controlUrl(){
            return "http://127.0.0.1:" + port() + "/igd/ctl";
        }

        private void serve(){
            while(running){
                try(Socket socket = server.accept()){
                    socket.setSoTimeout(2000);
                    handle(socket);
                }catch(SocketTimeoutException ignored){
                }catch(IOException closed){
                    if(!running) return;
                }
            }
        }

        private void handle(Socket socket) throws IOException{
            InputStream in = socket.getInputStream();
            String requestLine = readLine(in);
            if(requestLine == null || requestLine.isEmpty()) return;
            Map<String, String> requestHeaders = new LinkedHashMap<>();
            String line;
            while((line = readLine(in)) != null && !line.isEmpty()){
                int colon = line.indexOf(':');
                if(colon > 0){
                    requestHeaders.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
                }
            }
            headers.add(requestHeaders);
            int length = 0;
            try{
                length = Integer.parseInt(requestHeaders.getOrDefault("content-length", "0"));
            }catch(NumberFormatException ignored){}
            byte[] body = length > 0 ? in.readNBytes(length) : new byte[0];
            String path = requestLine.split(" ")[1];
            int code = 200;
            String response = "";
            if(path.equals("/desc.xml")){
                response = description();
            }else if(path.equals("/igd/ctl") && requestLine.startsWith("POST")){
                String action = String.valueOf(requestHeaders.get("soapaction"));
                String text = new String(body, StandardCharsets.UTF_8);
                if(action.contains("GetExternalIPAddress")){
                    response = envelope("u:GetExternalIPAddressResponse xmlns:u=\"urn:schemas-upnp-org:service:WANIPConnection:1\"><NewExternalIPAddress>" + externalIp + "</NewExternalIPAddress></u:GetExternalIPAddressResponse");
                }else if(action.contains("AddPortMapping")){
                    addBodies.add(text);
                    response = envelope("u:AddPortMappingResponse xmlns:u=\"urn:schemas-upnp-org:service:WANIPConnection:1\"/");
                }else if(action.contains("DeletePortMapping")){
                    deleteBodies.add(text);
                    response = envelope("u:DeletePortMappingResponse xmlns:u=\"urn:schemas-upnp-org:service:WANIPConnection:1\"/");
                }else{
                    code = 500;
                }
            }else{
                code = 404;
            }
            byte[] payload = response.getBytes(StandardCharsets.UTF_8);
            String head = "HTTP/1.1 " + code + (code == 200 ? " OK" : " Error") + "\r\n"
                + "Content-Type: text/xml; charset=\"utf-8\"\r\n"
                + "Content-Length: " + payload.length + "\r\n"
                + "Connection: close\r\n\r\n";
            socket.getOutputStream().write(head.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().write(payload);
            socket.getOutputStream().flush();
        }

        private String description(){
            return "<?xml version=\"1.0\"?>"
                + "<root xmlns=\"urn:schemas-upnp-org:device-1-0\">"
                + "<URLBase>http://127.0.0.1:" + port() + "/igd/</URLBase>"
                + "<device><deviceType>urn:schemas-upnp-org:device:InternetGatewayDevice:1</deviceType>"
                + "<serviceList><service>"
                + "<serviceType>urn:schemas-upnp-org:service:WANIPConnection:1</serviceType>"
                + "<controlURL>ctl</controlURL>"
                + "</service></serviceList></device></root>";
        }

        private static String envelope(String inner){
            return "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body>"
                + "<" + inner + "></s:Body></s:Envelope>";
        }

        private static String readLine(InputStream in) throws IOException{
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            int c;
            while((c = in.read()) != -1){
                if(c == '\n'){
                    String text = line.toString(StandardCharsets.ISO_8859_1);
                    return text.endsWith("\r") ? text.substring(0, text.length() - 1) : text;
                }
                line.write(c);
            }
            return line.size() == 0 ? null : line.toString(StandardCharsets.ISO_8859_1);
        }

        @Override
        public void close() throws IOException{
            running = false;
            server.close();
            try{
                thread.join(1500);
            }catch(InterruptedException interrupted){
                Thread.currentThread().interrupt();
            }
        }
    }
}

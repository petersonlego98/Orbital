package orbital.game.multiplayer;

import java.io.*;
import java.net.*;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Minimal HTTP signaling client for internet play. Empty {@link MpConfig#signalingUrl} disables it.
 * Wire contract: PUT {base}/rooms/{code} with the binary roster advert, GET {base}/rooms/{code},
 * DELETE {base}/rooms/{code}. Any static server or tiny relay gateway can implement those three calls.
 */
public final class HttpSignaling implements SignalingProvider{
    private final String base;
    private final ScheduledExecutorService pool = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Orbital-MP-HTTP");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile boolean searching;
    private volatile HttpURLConnection discoveryConnection;
    private volatile String publishedCode;

    public HttpSignaling(String base){
        this.base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    void offerPort(String code, UdpTransport transport){
        pool.submit(() -> {
            StunClient.Reflexive endpoint = StunClient.queryAny(transport, MpConfig.stunServers, 700);
            if(endpoint == null || closed.get()) return;
            try{
                request("POST", "/rooms/" + code + "/ports", new byte[]{(byte)(endpoint.port >>> 8), (byte)endpoint.port});
            }catch(IOException ignored){}
        });
    }

    void listenForPorts(String code, UdpTransport transport){
        pool.scheduleWithFixedDelay(() -> {
            if(closed.get()) return;
            try(DataInputStream in = new DataInputStream(new ByteArrayInputStream(request("GET", "/rooms/" + code + "/ports", null)))){
                while(in.available() >= 6){
                    byte[] ip = new byte[4];
                    in.readFully(ip);
                    int port = in.readUnsignedShort();
                    String host = InetAddress.getByAddress(ip).getHostAddress();
                    if(port > 0 && (ip[0] & 255) > 0 && (ip[0] & 255) < 224 && !NetworkDiagnostics.isPrivateIpv4(host)){
                        transport.probe(host, port);
                    }
                }
            }catch(IOException ignored){}
        }, 400, 500, TimeUnit.MILLISECONDS);
    }

    @Override
    public void publish(RoomAdvert advert){
        publishedCode = advert.code;
        pool.submit(() -> {
            try{
                byte[] body = MpPackets.encodeRosterAdvert(advert);
                request("PUT", "/rooms/" + advert.code, body);
            }catch(Exception ignored){}
        });
    }

    @Override
    public void unpublish(String code){
        publishedCode = null;
        pool.submit(() -> {
            try{ request("DELETE", "/rooms/" + code, null); }catch(Exception ignored){}
        });
    }

    @Override
    public void discover(String code, Discovery callback){
        cancelDiscovery();
        searching = true;
        pool.submit(() -> {
            long end = System.currentTimeMillis() + Math.max(1000, MpConfig.joinTimeoutMs + 1500);
            try{
                while(searching && !closed.get() && System.currentTimeMillis() < end){
                    try{
                        byte[] data = request("GET", "/rooms/" + ShortCode.normalize(code), null);
                        RoomAdvert advert = MpPackets.decodeRosterAdvert(data);
                        if(advert != null && advert.code.equalsIgnoreCase(ShortCode.normalize(code))){
                            callback.onRoom(advert);
                            break;
                        }
                    }catch(IOException ignored){}
                    try{ Thread.sleep(350); }catch(InterruptedException e){ break; }
                }
            }finally{
                searching = false;
                callback.onDone();
            }
        });
    }

    @Override
    public void cancelDiscovery(){
        searching = false;
        HttpURLConnection c = discoveryConnection;
        if(c != null) c.disconnect();
    }

    private byte[] request(String method, String path, byte[] body) throws IOException{
        HttpURLConnection c = (HttpURLConnection)new URL(base + path).openConnection();
        c.setConnectTimeout(2500);
        c.setReadTimeout(2500);
        c.setRequestMethod(method);
        c.setUseCaches(false);
        if(body != null){
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/octet-stream");
            c.setFixedLengthStreamingMode(body.length);
            try(OutputStream out = c.getOutputStream()){ out.write(body); }
        }
        if(method.equals("GET")) discoveryConnection = c;
        try{
            int status = c.getResponseCode();
            if(status < 200 || status >= 300) throw new IOException("HTTP " + status);
            if(method.equals("GET")){
                try(InputStream in = c.getInputStream()){
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream(512);
                    byte[] buffer = new byte[512];
                    int read;
                    while((read = in.read(buffer)) != -1){
                        if(bytes.size() + read > 65536) throw new IOException("Resposta de sinalização excessiva");
                        bytes.write(buffer, 0, read);
                    }
                    return bytes.toByteArray();
                }
            }
            return null;
        }finally{
            if(method.equals("GET")) discoveryConnection = null;
        }
    }

    @Override
    public void close(){
        if(closed.compareAndSet(false, true)){
            cancelDiscovery();
            if(publishedCode != null) unpublish(publishedCode);
            pool.shutdown();
        }
    }
}

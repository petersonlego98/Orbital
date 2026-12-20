package orbital.game.multiplayer;

import java.net.*;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Zero-config local discovery: broadcast UDP adverts on the configured port. No server or manual IP needed.
 * The loopback destination lets two instances on the same machine find each other for local testing.
 */
public final class LanSignaling implements SignalingProvider{
    private static final byte[] advertMagic = "ORBM1".getBytes();
    private DatagramSocket sender, receiver;
    private Thread sendThread, listenThread;
    private volatile boolean running;
    private volatile RoomAdvert published;
    private final AtomicBoolean searching = new AtomicBoolean();
    private volatile Discovery discovery;
    private volatile String searchCode;
    private long lastPublish;

    @Override
    public void publish(RoomAdvert advert){
        RoomAdvert copy = advert.copy();
        published = copy;
        lastPublish = 0;
        ensureSender();
    }

    @Override
    public void unpublish(String code){
        if(published != null && published.code.equals(code)) published = null;
    }

    @Override
    public void discover(String code, Discovery callback){
        cancelDiscovery();
        searchCode = ShortCode.normalize(code);
        discovery = callback;
        searching.set(true);
        running = true;
        if(listenThread != null && listenThread.isAlive()) return;
        listenThread = new Thread(this::listenLoop, "Orbital-MP-LAN-Client");
        listenThread.setDaemon(true);
        listenThread.start();
    }

    @Override
    public void cancelDiscovery(){
        searching.set(false);
        discovery = null;
    }

    private void ensureSender(){
        if(sendThread != null) return;
        running = true;
        sendThread = new Thread(() -> {
            while(running){
                try{
                    long now = System.currentTimeMillis();
                    RoomAdvert advert = published;
                    if(advert != null && now - lastPublish > 450){
                        lastPublish = now;
                        if(sender == null || sender.isClosed()){
                            sender = new DatagramSocket();
                            sender.setBroadcast(true);
                        }
                        byte[] body = MpPackets.encodeRosterAdvert(advert);
                        byte[] packet = new byte[advertMagic.length + body.length];
                        System.arraycopy(advertMagic, 0, packet, 0, advertMagic.length);
                        System.arraycopy(body, 0, packet, advertMagic.length, body.length);
                        sendAnnouncement(packet);
                    }
                    Thread.sleep(60);
                }catch(InterruptedException e){
                    break;
                }catch(Throwable ignored){}
            }
        }, "Orbital-MP-LAN-Host");
        sendThread.setDaemon(true);
        sendThread.start();
    }

    private void sendAnnouncement(byte[] packet){
        try{ sender.send(new DatagramPacket(packet, packet.length, InetAddress.getByName("255.255.255.255"), MpConfig.lanDiscoveryPort)); }catch(Exception ignored){}
        try{ sender.send(new DatagramPacket(packet, packet.length, InetAddress.getByName("127.0.0.1"), MpConfig.lanDiscoveryPort)); }catch(Exception ignored){}
        try{ sender.send(new DatagramPacket(packet, packet.length, InetAddress.getByName("239.255.77.88"), MpConfig.lanDiscoveryPort)); }catch(Exception ignored){}
    }

    private void listenLoop(){
        try{
            DatagramSocket listen = new DatagramSocket(null);
            listen.setReuseAddress(true);
            listen.bind(new InetSocketAddress(MpConfig.lanDiscoveryPort));
            listen.setSoTimeout(120);
            receiver = listen;
        }catch(Exception e){
            try{
                DatagramSocket listen = new DatagramSocket();
                listen.setSoTimeout(120);
                receiver = listen;
            }catch(Exception ignored){}
        }
        if(receiver == null){ listenThread = null; return; }
        while(running && receiver != null){
            try{
                if(!searching.get()){
                    try{ Thread.sleep(30); }catch(InterruptedException e){ break; }
                    continue;
                }
                byte[] buffer = new byte[1400];
                DatagramPacket in = new DatagramPacket(buffer, buffer.length);
                try{
                    receiver.receive(in);
                }catch(SocketTimeoutException timeout){ continue; }
                byte[] data = Arrays.copyOf(buffer, in.getLength());
                if(data.length < advertMagic.length || !startsWith(data, advertMagic)) continue;
                RoomAdvert advert = MpPackets.decodeRosterAdvert(Arrays.copyOfRange(data, advertMagic.length, data.length));
                if(advert == null || searchCode == null || !advert.code.equalsIgnoreCase(searchCode)) continue;
                String source = in.getAddress() == null ? "" : in.getAddress().getHostAddress();
                boolean exists = advert.candidates.stream().anyMatch(c -> c.host.equals(source) && c.port == advert.port);
                if(!exists && !source.isEmpty()) advert.candidates.add(0, new RouteLadder.Candidate(RouteLadder.RouteType.LAN, source, advert.port));
                Discovery cb = discovery;
                if(cb != null && searching.get()) cb.onRoom(advert);
            }catch(Throwable ignored){}
        }
    }

    private static boolean startsWith(byte[] data, byte[] prefix){
        if(data.length < prefix.length) return false;
        for(int i = 0; i < prefix.length; i++) if(data[i] != prefix[i]) return false;
        return true;
    }

    @Override
    public void close(){
        running = false;
        searching.set(false);
        discovery = null;
        published = null;
        if(sendThread != null){ sendThread.interrupt(); sendThread = null; }
        if(listenThread != null){ listenThread.interrupt(); listenThread = null; }
        if(sender != null){ sender.close(); sender = null; }
        if(receiver != null){ receiver.close(); receiver = null; }
    }
}

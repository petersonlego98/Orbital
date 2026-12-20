package orbital.game.multiplayer;

import java.net.*;
import java.nio.ByteBuffer;
import java.security.SecureRandom;

/** Minimal RFC 5389 STUN binding client (IPv4 and IPv6 XOR-MAPPED-ADDRESS). Runs on a background worker. */
public final class StunClient{
    public static class Reflexive{
        public final String host;
        public final int port;
        public Reflexive(String host, int port){ this.host = host; this.port = port; }
    }

    private static final int magicCookie = 0x2112A442;
    private static final SecureRandom random = new SecureRandom();

    private StunClient(){}

    private static Reflexive query(UdpTransport transport, String server, int timeoutMs){
        String host = server;
        int port = 3478;
        String clean = server.trim();
        if(clean.startsWith("stun:")) clean = clean.substring(5);
        host = clean;
        int colon = clean.lastIndexOf(':');
        if(colon > 0 && clean.indexOf(']') < colon){
            host = clean.substring(0, colon);
            try{ port = Integer.parseInt(clean.substring(colon + 1)); }catch(Exception ignored){}
        }
        try{
            InetAddress address = InetAddress.getByName(NetworkDiagnostics.stripZone(host));
            byte[] transaction = new byte[12];
            random.nextBytes(transaction);
            ByteBuffer request = ByteBuffer.allocate(20);
            request.putShort((short)0x0001).putShort((short)0).putInt(magicCookie).put(transaction);
            byte[] buffer = transport.bindingRequest(new InetSocketAddress(address, port), request.array(), timeoutMs);
            if(buffer != null && buffer.length >= 20){
                ByteBuffer b = ByteBuffer.wrap(buffer);
                int type = b.getShort() & 0xffff;
                int length = b.getShort() & 0xffff;
                if(type != 0x0101 || b.getInt() != magicCookie) return null;
                byte[] replyTransaction = new byte[12];
                b.get(replyTransaction);
                boolean same = true;
                for(int i = 0; i < 12; i++) same &= replyTransaction[i] == transaction[i];
                if(!same) return null;
                int end = Math.min(buffer.length, 20 + length);
                while(b.position() + 4 <= end){
                    int attrType = b.getShort() & 0xffff;
                    int attrLength = b.getShort() & 0xffff;
                    if(b.position() + attrLength > end) break;
                    int start = b.position();
                    if((attrType == 0x0020 || attrType == 0x0001) && attrLength >= 8){
                        int family = b.get(start + 1) & 0xff;
                        int portValue = b.getShort(start + 2) & 0xffff;
                        if(attrType == 0x0020) portValue ^= (magicCookie >>> 16);
                        if(family == 1){
                            byte[] ip = new byte[4];
                            for(int i = 0; i < 4; i++){
                                byte value = buffer[start + 4 + i];
                                if(attrType == 0x0020){
                                    byte magicByte = (byte)((magicCookie >>> (24 - i * 8)) & 0xff);
                                    value ^= magicByte;
                                }
                                ip[i] = value;
                            }
                            return new Reflexive(InetAddress.getByAddress(ip).getHostAddress(), portValue);
                        }else if(family == 2 && attrLength >= 20){
                            byte[] ip = new byte[16];
                            for(int i = 0; i < 16; i++){
                                byte xor = 0;
                                if(attrType == 0x0020){
                                    xor = i < 4 ? (byte)((magicCookie >>> (24 - i * 8)) & 0xff) : transaction[i - 4];
                                }
                                ip[i] = (byte)(buffer[start + 4 + i] ^ xor);
                            }
                            return new Reflexive(NetUtil.normalizeHost(InetAddress.getByAddress(ip)), portValue);
                        }
                    }
                    b.position(start + ((attrLength + 3) & ~3));
                }
            }
        }catch(Exception ignored){}
        return null;
    }

    public static Reflexive queryAny(UdpTransport transport, String[] servers, int timeoutPerServerMs){
        if(servers == null) return null;
        for(String server : servers){
            if(server == null || server.trim().isEmpty()) continue;
            Reflexive result = query(transport, server, timeoutPerServerMs);
            if(result != null) return result;
        }
        return null;
    }
}

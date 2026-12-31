package orbital.net;

import java.nio.*;
import orbital.game.moba.*;

public final class MobaEos{
    private static MobaRoom room;
    private static long next;
    public static int count;
    private static final String socket = "OrbitalMoba";

    private MobaEos(){}

    public static MobaRoom enter(String lobby){
        next = 0;
        room = new MobaRoom(lobby, EosBridge.nativeGetLocalPuid(),
            (id, data) -> EosBridge.nativeSendPacket(id, socket, data, data.length, true));
        poll();
        return room;
    }

    public static void leave(){
        if(room == null) return;
        room = null;
        EosBridge.nativeSetMobaPeers(new String[0]);
        EosLobbies.leave();
    }

    static void poll(){
        if(room == null || System.nanoTime() < next) return;
        next = System.nanoTime() + 100_000_000L;
        String[] ids = EosLobbies.members();
        String leader = EosLobbies.owner();
        count = ids.length;
        if(count == 0 || leader == null || leader.isEmpty()) return;
        EosBridge.nativeSetMobaPeers(ids);
        room.refresh(leader, ids);
        room.publish();
    }

    static boolean receive(String sender, ByteBuffer buffer){
        if(buffer.remaining() < 4 || buffer.getInt(buffer.position()) != MobaRoom.magic) return false;
        if(room != null && buffer.remaining() <= 1100){
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            room.receive(sender, bytes);
        }
        return true;
    }
}

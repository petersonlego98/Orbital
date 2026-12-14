package orbital.game.cloud;

import java.io.*;
import java.security.*;
import java.util.*;

/** Versioned, self-identifying snapshot. The timestamp does not participate in change detection. */
public final class CampaignPacket{
    private static final int magic = 0x4f434d01;
    public static final int limit = 16 * 1024 * 1024;
    public final String key, hash;
    public final byte[] data, info;
    public final long time;

    public CampaignPacket(String key, byte[] data, byte[] info, long time) throws IOException{
        if((long)data.length + info.length > limit) throw new IOException("Campaign snapshot too large");
        this.key = key;
        this.data = data;
        this.info = info;
        this.time = time;
        hash = digest(body());
    }

    private byte[] body() throws IOException{
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try(DataOutputStream out = new DataOutputStream(bytes)){
            out.writeInt(magic);
            out.writeUTF(key);
            out.writeInt(data.length);
            out.write(data);
            out.writeInt(info.length);
            out.write(info);
        }
        return bytes.toByteArray();
    }

    public byte[] encode() throws IOException{
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try(DataOutputStream out = new DataOutputStream(bytes)){
            out.writeLong(time);
            out.writeUTF(hash);
            out.write(body());
        }
        return bytes.toByteArray();
    }

    public static CampaignPacket decode(String expected, byte[] bytes) throws IOException{
        if(bytes == null || bytes.length > limit + 1024) throw new IOException("Invalid campaign snapshot size");
        try(DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))){
            long time = in.readLong();
            String hash = in.readUTF();
            if(in.readInt() != magic || !expected.equals(in.readUTF())) throw new IOException("Wrong campaign slot or version");
            CampaignPacket value = new CampaignPacket(expected, read(in), read(in), time);
            if(in.available() != 0 || !value.hash.equals(hash)) throw new IOException("Damaged campaign snapshot");
            return value;
        }
    }

    private static byte[] read(DataInputStream in) throws IOException{
        int size = in.readInt();
        if(size < 0 || size > in.available()) throw new IOException("Invalid campaign section");
        byte[] bytes = new byte[size];
        in.readFully(bytes);
        return bytes;
    }

    private static String digest(byte[] bytes){
        try{
            StringBuilder hash = new StringBuilder();
            for(byte b : MessageDigest.getInstance("SHA-256").digest(bytes)){
                hash.append(Character.forDigit((b & 255) >>> 4, 16)).append(Character.forDigit(b & 15, 16));
            }
            return hash.toString();
        }catch(NoSuchAlgorithmException e){
            throw new IllegalStateException(e);
        }
    }

    public enum Action{ nothing, upload, restore, conflict, askRestore }

    /** Compare both copies to the last successfully synchronized contents, never device clocks. */
    public static Action decide(String base, String local, String cloud, boolean deleted){
        if(cloud == null) return local == null ? Action.nothing : Action.upload;
        if(local == null) return deleted || !base.isEmpty() ? Action.askRestore : Action.restore;
        if(local.equals(cloud)) return Action.nothing;
        if(cloud.equals(base)) return Action.upload;
        if(local.equals(base)) return Action.restore;
        return Action.conflict;
    }
}

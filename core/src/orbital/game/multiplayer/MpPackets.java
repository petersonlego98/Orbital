package orbital.game.multiplayer;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Compact binary protocol for the multiplayer lobby and battle. Every encoded datagram is checked against the safe UDP MTU. */
public final class MpPackets{
    // The gateway validates the stable advert header separately from gameplay packets.
    private static final int advertMagic = 0x4F4D5031; //OMP1
    private static final int magic = 0x4F4D5032; //OMP2 (per-player aiming and hit confirmations)

    public enum Type{
        JOIN_REQUEST(1), JOIN_ACCEPT(2), JOIN_REJECT(3), PLAYER_JOINED(4), PLAYER_LEFT(5),
        START_BATTLE(6), INPUT(7), SNAPSHOT(8), HOST_CLOSED(9);

        public final int id;

        Type(int id){ this.id = id; }

        static Type byId(int id){
            for(Type t : values()) if(t.id == id) return t;
            return null;
        }
    }

    public enum RejectReason{
        INVALID_CODE, ROOM_NOT_FOUND, ROOM_CLOSED, GAME_STARTED, HOST_DISCONNECTED, TIMEOUT, BAD_VERSION,
        HOST_CHANGED, UNKNOWN;

        public static RejectReason byOrdinal(int value){
            RejectReason[] all = values();
            return value >= 0 && value < all.length ? all[value] : UNKNOWN;
        }
    }

    public static class PlayerInfo{
        public long id;
        public String name = "";
        public int color;
        public boolean host;
        public String route = "LAN";
        public int latencyMs;

        public PlayerInfo(){}

        public PlayerInfo(long id, String name, int color, boolean host){
            this.id = id;
            this.name = name == null ? "" : name;
            this.color = color;
            this.host = host;
        }
    }

    public static class PlayerState{
        public int hits;
        public long id;
        public float x, y, z, vx, vy, vz, yaw, roll, health, shield, fuel;
        public int color;
        public boolean dead, host;
    }

    public static class EnemyState{
        public int enemyId;
        public byte kind;
        public int arachnusIndex;
        public float aimX, aimY, aimZ;
        public final byte[] legs = new byte[8];
        public float x, y, z, vx, vy, vz, yaw, roll, health, flash, age;
    }

    public static class ShotState{
        public float x, y, z, vx, vy, vz, life, size;
        public int color;
        public boolean enemy, missile;
    }

    public static class Snapshot{
        public int snapshotId;
        public int part, parts = 1;
        public int state;
        public int wave, kills, cleared = -1;
        public float countdown = -1f;
        public float time;
        public final List<PlayerState> players = new ArrayList<>();
        public final List<EnemyState> enemies = new ArrayList<>();
        public final List<ShotState> shots = new ArrayList<>();
    }

    public static class Message{
        public Type type;
        public String roomCode = "";
        public long playerId;
        public String playerName = "";
        public int color;
        public boolean host;
        public RejectReason reason = RejectReason.UNKNOWN;
        public String detail = "";
        public long seed;

        //input
        public float moveX, moveY, moveZ;
        public boolean boost, firing;
        public float sightX, sightY, sightZ;
        public int focusId, focusLeg = -1;

        //roster entry
        public PlayerInfo player;

        //snapshot
        public Snapshot snapshot;

        public Message(){}

        public Message(Type type){
            this.type = type;
        }
    }

    private MpPackets(){}

    public static byte[] encode(Message message) throws IOException{
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(128);
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(magic);
        out.writeByte(message.type.id);
        switch(message.type){
            case JOIN_REQUEST -> {
                writeString(out, message.roomCode);
                out.writeLong(message.playerId);
                writeString(out, message.playerName);
            }
            case JOIN_ACCEPT -> {
                writeString(out, message.roomCode);
                out.writeLong(message.playerId);
                out.writeInt(message.color);
                out.writeLong(message.seed); //host id while in lobby; seed after START
                out.writeBoolean(message.host);
            }
            case JOIN_REJECT, HOST_CLOSED -> {
                out.writeByte(message.reason.ordinal());
                writeString(out, message.detail);
            }
            case PLAYER_JOINED -> {
                PlayerInfo p = message.player == null ? new PlayerInfo(message.playerId, message.playerName, message.color, message.host) : message.player;
                out.writeLong(p.id);
                writeString(out, p.name);
                out.writeInt(p.color);
                out.writeBoolean(p.host);
                writeString(out, p.route);
                out.writeInt(p.latencyMs);
            }
            case PLAYER_LEFT -> out.writeLong(message.playerId);
            case START_BATTLE -> out.writeLong(message.seed);
            case INPUT -> {
                out.writeFloat(message.moveX);
                out.writeFloat(message.moveY);
                out.writeFloat(message.moveZ);
                out.writeBoolean(message.boost);
                out.writeBoolean(message.firing);
                out.writeInt(message.focusId);
                out.writeInt(message.focusLeg);
                out.writeFloat(message.sightX);
                out.writeFloat(message.sightY);
                out.writeFloat(message.sightZ);
            }
            case SNAPSHOT -> writeSnapshot(out, message.snapshot);
            default -> throw new IOException("Unsupported message type " + message.type);
        }
        byte[] data = bytes.toByteArray();
        if(data.length > MpConfig.maxPayloadBytes){
            throw new IOException("Packet exceeds safe MTU: " + data.length + " > " + MpConfig.maxPayloadBytes);
        }
        return data;
    }

    public static Message decode(byte[] data, int length) throws IOException{
        if(data == null || length < 5 || length > MpConfig.maxDatagramBytes) throw new IOException("Bad packet length: " + length);
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data, 0, length));
        if(in.readInt() != magic) throw new IOException("Bad packet magic");
        Type type = Type.byId(in.readUnsignedByte());
        if(type == null) throw new IOException("Unknown packet type");
        Message message = new Message(type);
        switch(type){
            case JOIN_REQUEST -> {
                message.roomCode = readString(in);
                message.playerId = in.readLong();
                message.playerName = readString(in);
            }
            case JOIN_ACCEPT -> {
                message.roomCode = readString(in);
                message.playerId = in.readLong();
                message.color = in.readInt();
                message.seed = in.readLong();
                message.host = in.readBoolean();
            }
            case JOIN_REJECT, HOST_CLOSED -> {
                message.reason = RejectReason.byOrdinal(in.readUnsignedByte());
                message.detail = readString(in);
            }
            case PLAYER_JOINED -> {
                PlayerInfo p = new PlayerInfo();
                p.id = in.readLong();
                p.name = readString(in);
                p.color = in.readInt();
                p.host = in.readBoolean();
                p.route = readString(in);
                p.latencyMs = in.readInt();
                message.player = p;
            }
            case PLAYER_LEFT -> message.playerId = in.readLong();
            case START_BATTLE -> message.seed = in.readLong();
            case INPUT -> {
                message.moveX = in.readFloat();
                message.moveY = in.readFloat();
                message.moveZ = in.readFloat();
                message.boost = in.readBoolean();
                message.firing = in.readBoolean();
                message.focusId = in.readInt();
                message.focusLeg = in.readInt();
                message.sightX = in.readFloat();
                message.sightY = in.readFloat();
                message.sightZ = in.readFloat();
                if(!(Math.abs(message.sightX) <= 100000f && Math.abs(message.sightY) <= 100000f && Math.abs(message.sightZ) <= 100000f)) throw new IOException("Invalid sight");
            }
            case SNAPSHOT -> message.snapshot = readSnapshot(in);
            default -> throw new IOException("Unsupported message type " + type);
        }
        return message;
    }

    public static Message decode(byte[] data) throws IOException{
        return decode(data, data.length);
    }

    /** Splits a snapshot into safe-MTU parts. Small snapshots produce one part. */
    public static List<byte[]> encodeSnapshotParts(Snapshot full) throws IOException{
        List<byte[]> parts = new ArrayList<>();
        //Six triples leave room for boss leg data and per-player feedback.
        List<List<PlayerState>> playerChunks = chunk(full.players, 6);
        List<List<EnemyState>> enemyChunks = chunk(full.enemies, 6);
        List<List<ShotState>> shotChunks = chunk(full.shots, 6);
        int partCount = Math.max(1, Math.max(playerChunks.size(), Math.max(enemyChunks.size(), shotChunks.size())));
        for(int i = 0; i < partCount; i++){
            Snapshot part = new Snapshot();
            part.snapshotId = full.snapshotId;
            part.part = i;
            part.parts = partCount;
            part.state = full.state;
            part.wave = full.wave;
            part.kills = full.kills;
            part.time = full.time;
            part.countdown = full.countdown;
            part.cleared = full.cleared;
            if(i < playerChunks.size()) part.players.addAll(playerChunks.get(i));
            if(i < enemyChunks.size()) part.enemies.addAll(enemyChunks.get(i));
            if(i < shotChunks.size()) part.shots.addAll(shotChunks.get(i));
            Message m = new Message(Type.SNAPSHOT);
            m.snapshot = part;
            byte[] encoded = encode(m);
            if(encoded.length > MpConfig.maxDatagramBytes){
                //fallback: one item per part
                return splitSingle(full);
            }
            parts.add(encoded);
        }
        return parts;
    }

    private static <T> List<List<T>> chunk(List<T> items, int size){
        List<List<T>> out = new ArrayList<>();
        for(int i = 0; i < items.size(); i += size) out.add(new ArrayList<>(items.subList(i, Math.min(items.size(), i + size))));
        return out;
    }

    private static List<byte[]> splitSingle(Snapshot full) throws IOException{
        List<byte[]> parts = new ArrayList<>();
        //count every item as its own part, grouped only if they fit
        List<List<PlayerState>> pc = chunk(full.players, 1);
        List<List<EnemyState>> ec = chunk(full.enemies, 1);
        List<List<ShotState>> sc = chunk(full.shots, 1);
        int count = Math.max(1, Math.max(pc.size(), Math.max(ec.size(), sc.size())));
        for(int i = 0; i < count; i++){
            Snapshot part = new Snapshot();
            part.snapshotId = full.snapshotId;
            part.part = (byte)i;
            part.parts = (byte)count;
            part.state = full.state;
            part.wave = full.wave;
            part.kills = full.kills;
            part.time = full.time;
            part.countdown = full.countdown;
            part.cleared = full.cleared;
            if(i < pc.size()) part.players.addAll(pc.get(i));
            if(i < ec.size()) part.enemies.addAll(ec.get(i));
            if(i < sc.size()) part.shots.addAll(sc.get(i));
            Message m = new Message(Type.SNAPSHOT);
            m.snapshot = part;
            parts.add(encode(m));
        }
        if(parts.size() > 127) throw new IOException("Snapshot has too many entities for one tick");
        return parts;
    }

    private static void writeSnapshot(DataOutputStream out, Snapshot s) throws IOException{
        if(s == null) throw new IOException("Missing snapshot");
        out.writeInt(s.snapshotId);
        out.writeInt(s.part);
        out.writeInt(s.parts);
        out.writeByte(s.state);
        out.writeInt(s.wave);
        out.writeInt(s.kills);
        out.writeFloat(s.time);
        out.writeShort(s.players.size());
        for(PlayerState p : s.players){
            out.writeLong(p.id);
            out.writeFloat(p.x); out.writeFloat(p.y); out.writeFloat(p.z);
            out.writeFloat(p.vx); out.writeFloat(p.vy); out.writeFloat(p.vz);
            out.writeFloat(p.yaw); out.writeFloat(p.roll);
            out.writeInt(p.hits);
            out.writeFloat(p.health); out.writeFloat(p.shield); out.writeFloat(p.fuel);
            out.writeInt(p.color);
            byte flags = (byte)((p.dead ? 1 : 0) | (p.host ? 2 : 0));
            out.writeByte(flags);
        }
        out.writeShort(s.enemies.size());
        for(EnemyState e : s.enemies){
            out.writeInt(e.enemyId);
            out.writeByte(e.kind);
            out.writeFloat(e.x); out.writeFloat(e.y); out.writeFloat(e.z);
            out.writeFloat(e.vx); out.writeFloat(e.vy); out.writeFloat(e.vz);
            out.writeFloat(e.yaw); out.writeFloat(e.roll);
            out.writeFloat(e.health); out.writeFloat(e.flash); out.writeFloat(e.age);
            if(e.kind == 3){
                out.writeInt(e.arachnusIndex);
                out.writeFloat(e.aimX); out.writeFloat(e.aimY); out.writeFloat(e.aimZ);
                out.write(e.legs);
            }
        }
        out.writeShort(s.shots.size());
        for(ShotState sh : s.shots){
            out.writeFloat(sh.x); out.writeFloat(sh.y); out.writeFloat(sh.z);
            out.writeFloat(sh.vx); out.writeFloat(sh.vy); out.writeFloat(sh.vz);
            out.writeFloat(sh.life); out.writeFloat(sh.size);
            out.writeInt(sh.color);
            out.writeByte((byte)((sh.enemy ? 1 : 0) | (sh.missile ? 2 : 0)));
        }
        // Optional trailer so older OMP2 clients still read the entity lists.
        out.writeFloat(s.countdown);
        out.writeInt(s.cleared);
    }

    private static Snapshot readSnapshot(DataInputStream in) throws IOException{
        Snapshot s = new Snapshot();
        s.snapshotId = in.readInt();
        s.part = in.readInt();
        s.parts = in.readInt();
        s.state = in.readUnsignedByte();
        s.wave = in.readInt();
        s.kills = in.readInt();
        s.time = in.readFloat();
        int pc = in.readUnsignedShort();
        if(pc > 4096) throw new IOException("Too many players in snapshot");
        for(int i = 0; i < pc; i++){
            PlayerState p = new PlayerState();
            p.id = in.readLong();
            p.x = in.readFloat(); p.y = in.readFloat(); p.z = in.readFloat();
            p.vx = in.readFloat(); p.vy = in.readFloat(); p.vz = in.readFloat();
            p.yaw = in.readFloat(); p.roll = in.readFloat();
            p.hits = in.readInt();
            p.health = in.readFloat(); p.shield = in.readFloat(); p.fuel = in.readFloat();
            p.color = in.readInt();
            int flags = in.readUnsignedByte();
            p.dead = (flags & 1) != 0;
            p.host = (flags & 2) != 0;
            s.players.add(p);
        }
        int ec = in.readUnsignedShort();
        if(ec > 4096) throw new IOException("Too many enemies in snapshot");
        for(int i = 0; i < ec; i++){
            EnemyState e = new EnemyState();
            e.enemyId = in.readInt();
            e.kind = in.readByte();
            e.x = in.readFloat(); e.y = in.readFloat(); e.z = in.readFloat();
            e.vx = in.readFloat(); e.vy = in.readFloat(); e.vz = in.readFloat();
            e.yaw = in.readFloat(); e.roll = in.readFloat();
            e.health = in.readFloat(); e.flash = in.readFloat(); e.age = in.readFloat();
            if(e.kind == 3){
                e.arachnusIndex = in.readInt();
                e.aimX = in.readFloat(); e.aimY = in.readFloat(); e.aimZ = in.readFloat();
                in.readFully(e.legs);
            }
            s.enemies.add(e);
        }
        int sc = in.readUnsignedShort();
        if(sc > 4096) throw new IOException("Too many shots in snapshot");
        for(int i = 0; i < sc; i++){
            ShotState sh = new ShotState();
            sh.x = in.readFloat(); sh.y = in.readFloat(); sh.z = in.readFloat();
            sh.vx = in.readFloat(); sh.vy = in.readFloat(); sh.vz = in.readFloat();
            sh.life = in.readFloat(); sh.size = in.readFloat();
            sh.color = in.readInt();
            int flags = in.readUnsignedByte();
            sh.enemy = (flags & 1) != 0;
            sh.missile = (flags & 2) != 0;
            s.shots.add(sh);
        }
        if(in.available() >= 8){
            s.countdown = in.readFloat();
            s.cleared = in.readInt();
        }
        return s;
    }

    public static byte[] encodeRosterAdvert(RoomAdvert advert) throws IOException{
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(256);
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(advertMagic);
        writeString(out, advert.code);
        out.writeLong(advert.hostId);
        writeString(out, advert.hostName);
        out.writeShort(advert.port);
        writeString(out, advert.networkLabel);
        writeString(out, advert.relayHost == null ? "" : advert.relayHost);
        out.writeInt(advert.relayPort);
        out.writeBoolean(advert.started);
        out.writeShort(advert.candidates.size());
        for(RouteLadder.Candidate c : advert.candidates){
            out.writeByte(c.type.ordinal());
            writeString(out, c.host);
            out.writeShort(c.port);
        }
        byte[] data = bytes.toByteArray();
        if(data.length > MpConfig.maxPayloadBytes){
            if(advert.candidates.isEmpty()) throw new IOException("Advert exceeds MTU");
            RoomAdvert smaller = advert.copy();
            smaller.candidates.remove(smaller.candidates.size() - 1);
            return encodeRosterAdvert(smaller);
        }
        return data;
    }

    public static RoomAdvert decodeRosterAdvert(byte[] data) throws IOException{
        if(data == null || data.length < 4) return null;
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
        int header = in.readInt();
        if(header != advertMagic && header != magic) return null;
        RoomAdvert advert = new RoomAdvert();
        advert.code = readString(in);
        advert.hostId = in.readLong();
        advert.hostName = readString(in);
        advert.port = in.readUnsignedShort();
        advert.networkLabel = readString(in);
        advert.relayHost = readString(in);
        advert.relayPort = in.readInt();
        advert.started = in.readBoolean();
        int count = in.readUnsignedShort();
        if(count > 256) return null;
        for(int i = 0; i < count; i++){
            int ordinal = in.readUnsignedByte();
            if(ordinal >= RouteLadder.RouteType.values().length) throw new IOException("Invalid route");
            RouteLadder.RouteType type = RouteLadder.RouteType.values()[ordinal];
            String host = readString(in);
            int port = in.readUnsignedShort();
            advert.candidates.add(new RouteLadder.Candidate(type, host, port));
        }
        return advert;
    }

    public static void writeString(DataOutputStream out, String value) throws IOException{
        String v = value == null ? "" : value;
        byte[] bytes = v.getBytes(StandardCharsets.UTF_8);
        int len = Math.min(bytes.length, 255);
        out.writeByte(len);
        out.write(bytes, 0, len);
    }

    public static String readString(DataInputStream in) throws IOException{
        int len = in.readUnsignedByte();
        byte[] bytes = new byte[len];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    public static float intColorToFloatR(int color){ return PlayerColors.red(color); }
}

package orbital.game.moba;

import java.io.*;
import java.util.*;
import java.util.function.*;

/** Transport independent. Membership and sender identities come from EOS. */
public final class MobaRoom{
    public static final int magic = 0x4d4f4201;
    private static final int header = 1, input = 2, batch = 3, ack = 4, pick = 5, choices = 6;
    private final MobaDraft draft = new MobaDraft();
    private long revision;
    private final String lobby, local;
    private final BiConsumer<String, byte[]> send;
    private final Map<String, Integer> offsets = new HashMap<>();
    private final Set<String> members = new TreeSet<>();
    private String owner = "";
    private int target;
    private boolean promoting;
    private long serial;
    public MobaTimeline game;

    public MobaRoom(String lobby, String local, BiConsumer<String, byte[]> send){
        this.lobby = lobby;
        this.local = local;
        this.send = send;
    }

    public boolean host(){ return local.equals(owner) && members.contains(local); }

    public void refresh(String leader, String[] ids){
        if(!owner.equals(leader)){
            offsets.clear();
            owner = leader;
            revision = 0;
            promoting = game != null && local.equals(leader);
        }
        Set<String> previous = new HashSet<>(members);
        members.clear();
        Collections.addAll(members, ids);
        offsets.keySet().retainAll(members);
        if(game == null && host() && !previous.equals(members)){
            draft.retain(members);
            revision++;
        }
        if(game == null || !host()) return;
        if(promoting){
            if(!game.advance(target, 60) || game.tick() != target) return;
            promoting = false;
            for(String id : game.players) if(!id.isEmpty()) previous.add(id);
        }
        for(String id : previous){
            int seat = game.seat(id);
            if(!members.contains(id) && seat >= 0) game.submit(id, game.serial(seat) + 1, MobaCommand.move(0, 0));
        }
    }

    public boolean start(long seed){
        if(!host() || game != null || members.size() > 10 || members.size() < 2) return false;
        game = new MobaTimeline(seed, draft.complete(members));
        return true;
    }

    public boolean chosen(int seat){ return local.equals(draft.occupant(seat)); }
    public boolean occupied(int seat){ return !draft.occupant(seat).isEmpty(); }

    public void choose(int seat){
        if(game != null || seat < 0 || seat >= 10 || occupied(seat) || !members.contains(owner)) return;
        if(host()){
            if(draft.reserve(local, seat)) revision++;
        }else packet(owner, pick, out -> {
            out.writeLong(revision);
            out.writeByte(seat);
        });
    }

    public boolean command(MobaCommand c){
        if(promoting || game == null || game.match.over || !members.contains(local) || !members.contains(owner)) return false;
        int seat = game.seat(local);
        if(seat < 0) return false;
        serial = Math.max(serial, game.serial(seat)) + 1;
        if(host()) return game.submit(local, serial, c);
        packet(owner, input, out -> {
            out.writeLong(game.seed);
            out.writeLong(serial);
            writeCommand(out, c);
        });
        return true;
    }

    public void step(){
        if(game == null || promoting) return;
        if(host()){
            if(!game.match.over) game.advance(game.tick() + 1, 1);
        }else if(!game.advance(target, 12)){
            game = null;
            target = 0;
        }
    }

    public void publish(){
        if(promoting || !host()) return;
        if(game == null){
            for(String id : members) if(!local.equals(id)) packet(id, choices, out -> {
                out.writeLong(revision);
                for(int i = 0; i < 10; i++) out.writeUTF(draft.occupant(i));
            });
            return;
        }
        for(String id : members){
            if(id.equals(local) || game.seat(id) < 0) continue;
            int start = offsets.getOrDefault(id, -1);
            if(start < 0){
                packet(id, header, out -> {
                    out.writeLong(game.seed);
                    out.writeBoolean(start == -2);
                    for(String player : game.players) out.writeUTF(player);
                });
                continue;
            }
            packet(id, batch, out -> {
                out.writeLong(game.seed);
                out.writeInt(start);
                out.writeInt(game.prefix(start));
                int end = Math.min(game.size(), start + 24);
                out.writeInt(end == game.size() ? game.tick() : game.get(end).tick);
                out.writeByte(end - start);
                for(int i = start; i < end; i++){
                    var e = game.get(i);
                    out.writeInt(e.tick);
                    out.writeByte(e.seat);
                    out.writeLong(e.serial);
                    writeCommand(out, e.command);
                }
            });
        }
    }

    private void acknowledge(){
        packet(owner, ack, out -> {
            out.writeLong(game.seed);
            out.writeInt(game.size());
            out.writeInt(game.prefix(game.size()));
        });
    }

    public void receive(String sender, byte[] bytes){
        if(!members.contains(sender) || local.equals(sender) || bytes.length > 1100) return;
        try(DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt() != magic || !lobby.equals(in.readUTF())) return;
            int type = in.readUnsignedByte();
            long seed = in.readLong();
            if(type == pick || type == choices){
                if(game != null) return;
                if(type == pick && host() && seed == revision && draft.reserve(sender, in.readUnsignedByte())) revision++;
                if(type == choices && sender.equals(owner) && seed >= revision){
                    String[] snapshot = new String[10];
                    for(int i = 0; i < 10; i++) snapshot[i] = in.readUTF();
                    if(draft.sync(snapshot)) revision = seed;
                }
                return;
            }
            if(type == header && sender.equals(owner)){
                boolean reset = in.readBoolean();
                String[] roster = new String[10];
                for(int i = 0; i < 10; i++) roster[i] = in.readUTF();
                if(!Arrays.asList(roster).contains(local)) return;
                if(reset || game == null || game.seed != seed || !Arrays.equals(game.players, roster)){
                    game = new MobaTimeline(seed, roster);
                    target = 0;
                }
                acknowledge();
                return;
            }
            if(game == null || seed != game.seed){
                if(type == batch && sender.equals(owner)) packet(owner, ack, out -> {
                    out.writeLong(seed);
                    out.writeInt(-1);
                    out.writeInt(0);
                });
                return;
            }
            if(host() && game.seat(sender) >= 0){
                if(type == input && !promoting) game.submit(sender, in.readLong(), readCommand(in));
                if(type == ack){
                    int n = in.readInt(), hash = in.readInt();
                    offsets.put(sender, n < 0 ? -1 : n <= game.size() && game.prefix(n) == hash ? n : -2);
                }
            }else if(type == batch && sender.equals(owner)){
                int offset = in.readInt(), prefix = in.readInt(), until = in.readInt(), count = in.readUnsignedByte();
                if(offset == game.size() && until < target){
                    packet(owner, ack, out -> {
                        out.writeLong(seed);
                        out.writeInt(Integer.MAX_VALUE);
                        out.writeInt(0);
                    });
                    return;
                }
                if(offset == game.size() && prefix == game.prefix(offset) && until >= target && count <= 24){
                    if(!game.receiveBatch(in, count, until)) return;
                    target = until;
                }
                acknowledge();
            }
        }catch(IOException | IllegalArgumentException ignored){
            // Truncated packets are discarded. Next publication uses the acknowledged offset.
        }
    }

    private interface Writer{ void write(DataOutputStream out) throws IOException; }

    private void packet(String id, int type, Writer writer){
        try{
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(buffer);
            out.writeInt(magic);
            out.writeUTF(lobby);
            out.writeByte(type);
            writer.write(out);
            send.accept(id, buffer.toByteArray());
        }catch(IOException invalid){
            throw new IllegalArgumentException(invalid);
        }
    }

    private static void writeCommand(DataOutputStream out, MobaCommand c) throws IOException{
        out.writeByte(c.action.ordinal());
        out.writeInt(c.index);
        out.writeInt(c.target);
        out.writeFloat(c.x);
        out.writeFloat(c.y);
    }

    static MobaCommand readCommand(DataInputStream in) throws IOException{
        int action = in.readUnsignedByte();
        if(action >= MobaCommand.Action.values().length) throw new IOException();
        return new MobaCommand(MobaCommand.Action.values()[action], in.readInt(), in.readInt(), in.readFloat(), in.readFloat());
    }
}

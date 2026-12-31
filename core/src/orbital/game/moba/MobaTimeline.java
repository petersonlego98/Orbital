package orbital.game.moba;

import java.util.*;
import orbital.game.moba.MobaMatch.Champion;

/** Ordered input history. Only the lobby owner can publish new events. */
public final class MobaTimeline{
    public static final int slots = 10;
    public final long seed;
    public final String[] players;
    public MobaMatch match;
    private final List<Entry> entries = new ArrayList<>();
    private final long[] sequence = new long[slots];
    private int tick, applied;

    public static final class Entry{
        public final int tick, seat;
        public final long serial;
        public final MobaCommand command;
        final int prefix;

        Entry(int tick, int seat, long serial, MobaCommand command, int previous){
            this.tick = tick;
            this.seat = seat;
            this.serial = serial;
            this.command = command;
            prefix = Objects.hash(previous, tick, seat, serial, command.action.ordinal(), command.index,
                command.target, command.x, command.y);
        }
    }

    public MobaTimeline(long seed, String[] roster){
        if(roster.length != slots) throw new IllegalArgumentException("roster");
        this.seed = seed;
        players = roster.clone();
        HashSet<String> unique = new HashSet<>();
        for(String id : players){
            if(id == null || id.length() > 64 || (!id.isEmpty() && !unique.add(id))) throw new IllegalArgumentException("member");
        }
        reset();
    }

    private void reset(){
        tick = applied = 0;
        match = new MobaMatch(MobaMap.standard(), seed);
        for(int i = 0; i < slots; i++){
            if(players[i].isEmpty()) continue;
            Champion c = actor(i);
            c.human = true;
            c.jungling = false;
        }
    }

    public int seat(String id){
        if(id == null || id.isEmpty()) return -1;
        for(int i = 0; i < slots; i++) if(players[i].equals(id)) return i;
        return -1;
    }

    public Champion actor(int seat){
        return match.champion(seat / 5, seat % 5);
    }

    public int tick(){ return tick; }
    public int size(){ return entries.size(); }
    public long serial(int seat){ return sequence[seat]; }
    public Entry get(int i){ return entries.get(i); }
    public int prefix(int length){ return length == 0 ? 0 : entries.get(length - 1).prefix; }

    public boolean submit(String sender, long serial, MobaCommand command){
        int seat = seat(sender);
        if(seat < 0 || serial <= sequence[seat] || applied != size() || match.over) return false;
        if(!MobaControl.submit(match, actor(seat), command)) return false;
        append(tick, seat, serial, command);
        applied++;
        return true;
    }

    private void append(int at, int seat, long serial, MobaCommand command){
        entries.add(new Entry(at, seat, serial, command, prefix(size())));
        sequence[seat] = serial;
    }

    // Commit only after every command in the packet has been decoded and validated.
    boolean receiveBatch(java.io.DataInputStream in, int count, int until) throws java.io.IOException{
        if(count == 0) return in.available() == 0;
        long[] pending = sequence.clone();
        List<Entry> batch = new ArrayList<>(count);
        int previous = prefix(size());
        int earliest = size() == 0 ? tick : Math.max(tick, get(size() - 1).tick);
        for(int i = 0; i < count; i++){
            int at = in.readInt(), seat = in.readUnsignedByte();
            long serial = in.readLong();
            if(at < earliest || at > until || seat >= slots || players[seat].isEmpty()
                || serial <= pending[seat]) return false;
            Entry entry = new Entry(at, seat, serial, MobaRoom.readCommand(in), previous);
            batch.add(entry);
            previous = entry.prefix;
            earliest = at;
            pending[seat] = serial;
        }
        if(in.available() != 0) return false;
        entries.addAll(batch);
        System.arraycopy(pending, 0, sequence, 0, slots);
        return true;
    }

    /** One fixed simulation step per tick. Catch up in bounded batches on reconnect. */
    public boolean advance(int until, int budget){
        if(until < tick) return false;
        while(true){
            while(applied < size() && get(applied).tick == tick){
                Entry next = get(applied);
                if(!MobaControl.submit(match, actor(next.seat), next.command)) return false;
                applied++;
            }
            if(tick == until || budget-- <= 0) return true;
            if(match.over) return false;
            match.update(MobaMatch.stepSeconds);
            tick++;
        }
    }
}

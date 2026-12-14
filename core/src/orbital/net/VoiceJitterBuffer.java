package orbital.net;

/**
 * Reorders incoming voice frames by their 16-bit sequence number and holds a small cushion
 * (about 80 ms) before playback starts, so network jitter does not chop the audio. Pure logic:
 * the caller supplies the clock and pops one frame per 20 ms. Thread safe (the game thread pushes,
 * the playback thread pops).
 */
public final class VoiceJitterBuffer{
    /** Slots; must divide 65536 so the slot of a sequence number survives the wrap. */
    public static final int capacity = 32;
    /** Frames buffered before playback starts (4 x 20 ms = 80 ms). */
    public static final int targetFrames = 4;
    /** A short burst that never reaches the target still plays after this long. */
    public static final long flushMillis = 200;
    /** A pause this long between frames starts a new stream (the sender may have restarted its counter). */
    public static final long idleResetMillis = 1000;
    /** Frames at most this far behind the playback position are dropped as late; further back means a new stream. */
    private static final int lateWindow = 64;

    private final byte[][] slots = new byte[capacity][];
    private boolean started, primed, played;
    private int nextSeq;
    private int buffered;
    private int lost;
    private long firstBufferedMillis;
    private long lastPushMillis;

    public synchronized void clear(){
        java.util.Arrays.fill(slots, null);
        started = primed = played = false;
        buffered = 0;
    }

    public synchronized int buffered(){
        return buffered;
    }

    /** Frames skipped because they never arrived in time. */
    public synchronized int lost(){
        return lost;
    }

    /** Stores one frame; false when it is late or a duplicate. */
    public synchronized boolean push(int seq, byte[] pcm, long nowMillis){
        if(pcm == null) return false;
        seq &= 0xFFFF;
        if(started && nowMillis - lastPushMillis > idleResetMillis) clear();
        lastPushMillis = nowMillis;
        if(!started){
            started = true;
            nextSeq = seq;
        }
        int diff = (short)(seq - nextSeq);
        if(diff < 0){
            if(!played && diff >= -targetFrames && highestOffset() - diff < capacity){
                //nothing played yet: an early frame that arrived out of order becomes the new start
                nextSeq = seq;
            }else if(diff > -lateWindow){
                return false;
            }else{
                restart(seq);
            }
        }else if(diff >= capacity){
            restart(seq);
        }
        int slot = seq % capacity;
        if(slots[slot] != null) return false;
        slots[slot] = pcm;
        if(buffered++ == 0) firstBufferedMillis = nowMillis;
        return true;
    }

    /** @return the next frame in sequence order, or null while buffering or when empty. */
    public synchronized byte[] pop(long nowMillis){
        if(buffered == 0){
            //underrun: build the cushion again before resuming
            primed = false;
            return null;
        }
        if(!primed){
            if(buffered < targetFrames && nowMillis - firstBufferedMillis < flushMillis) return null;
            primed = true;
        }
        //a missing frame is skipped: with the cushion in place it is already several frames late
        for(int i = 0; i < capacity; i++){
            int slot = nextSeq % capacity;
            byte[] frame = slots[slot];
            nextSeq = (nextSeq + 1) & 0xFFFF;
            if(frame != null){
                played = true;
                slots[slot] = null;
                buffered--;
                lost += i;
                return frame;
            }
        }
        return null;
    }

    private void restart(int seq){
        clear();
        started = true;
        nextSeq = seq;
    }

    /** Offset from the playback position of the newest buffered frame, -1 when empty. */
    private int highestOffset(){
        for(int offset = capacity - 1; offset >= 0; offset--){
            if(slots[(nextSeq + offset) % capacity] != null) return offset;
        }
        return -1;
    }
}

package orbital.net;

import arc.Core;
import arc.audio.Sound;
import orbital.ui.Friends;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import static orbital.Vars.*;

/**
 * Push-to-talk voice over EOS P2P (see docs/EOS_CONTACT_CHAT.md): raw 16 kHz mono PCM16
 * frames (20 ms each) on their own unreliable socket, peeled off in {@link EosNetProvider}
 * before gameplay parsing. Packets carry an "ORBVOICE2" magic and a 16-bit sequence number;
 * the older "ORBVOICE1" packets without one are still accepted. Only frames from saved friends
 * play, never while muted, at most one capture frame each and with a per-second cap.
 * Playback goes through a {@link VoiceJitterBuffer} into a platform audio stream
 * ({@link orbital.core.Platform#voicePlayback()}); where the platform has none, each frame is
 * wrapped in a WAV header loaded in memory into a small ring of sounds that are disposed on
 * reuse. Capture itself lives in the platform launchers behind {@link Vars#voiceCapture}
 * (Android AudioRecord / desktop line-in); silent frames are not sent ({@link VoiceGate}).
 */
public final class VoiceChat{
    public static final String socketName = "orbital-voice";
    /** Legacy packet: magic + PCM, no sequence number. Still accepted, no longer sent. */
    public static final byte[] magic = "ORBVOICE1".getBytes(StandardCharsets.UTF_8);
    /** Current packet: magic + 16-bit big-endian sequence number + PCM. */
    public static final byte[] magicSeq = "ORBVOICE2".getBytes(StandardCharsets.UTF_8);
    /** {@link #readHeader} results besides a sequence number (0..65535). */
    public static final int headerNotVoice = -2, headerLegacy = -1;
    public static final int sampleRate = 16000;
    public static final int frameBytes = 640; // 20 ms of mono PCM16 at 16 kHz
    public static final int frameMillis = 20;
    /** Settings keys of the pinned microphone: the platform id ("" = system default) and its readable name. */
    public static final String micKey = "voice-mic", micNameKey = "voice-mic-name";
    /** Frames played per second at most (50 is real time), so a flood cannot stall the render thread. */
    private static final int maxFramesPerSecond = 75;
    private static final String mutedKey = "orbital-voice-muted";
    /** While one friend is talking, frames from another one are dropped until this long after the last frame. */
    private static final long speakerHoldMillis = 400;
    /** The playback thread closes the audio output after this long without a frame. */
    private static final long playerIdleMillis = 2000;
    /** After the platform fails to open a stream, the per-frame fallback is used for this long before retrying. */
    private static final long streamRetryDelayMillis = 10000;

    /** Blocking PCM16 16 kHz mono output opened by the platform, see {@link orbital.core.Platform#voicePlayback()}. */
    public interface Playback{
        /** Queues the samples, blocking while the device buffer is full. */
        void write(byte[] pcm, int offset, int length);

        void close();
    }

    //fallback path: each slot is disposed when reused, 8 frames (160 ms) later, after it finished playing
    private static final Sound[] voices = new Sound[8];
    private static int chunkCounter;
    private static long windowStart;
    private static int windowFrames;

    private static final VoiceGate gate = new VoiceGate();
    private static final VoiceJitterBuffer jitter = new VoiceJitterBuffer();
    private static final Object playerLock = new Object();
    private static Thread playerThread;
    private static long streamRetryMillis;
    private static volatile float playbackVolume = 1f;
    private static String streamSpeaker = "";
    private static long streamSpeakerMillis;
    //starts anywhere so a restarted sender rarely lands just behind the receiver's playback position
    private static int sendSeq = new java.util.Random().nextInt(0x10000);
    private static int legacySeq;
    private static volatile boolean capturing;
    private static volatile String lastSpeaker = "";
    private static volatile long lastVoiceMillis;
    private static boolean micWarned;

    private VoiceChat(){}

    /** True while the local microphone is open for push-to-talk. */
    public static boolean capturing(){
        return capturing;
    }

    /** Called by the platform launchers when microphone capture really starts or stops. */
    public static void setCapturing(boolean value){
        if(value && !capturing) gate.reset();
        capturing = value;
    }

    /** PUID of the friend whose voice frame arrived last ("" when none yet); set even while muted. */
    public static String lastSpeakerPuid(){
        return lastSpeaker;
    }

    /** {@link System#currentTimeMillis()} of the last accepted voice frame from a friend, 0 when none yet. */
    public static long lastVoiceMillis(){
        return lastVoiceMillis;
    }

    /** Platform id of the pinned microphone, "" for the system default. */
    public static String micId(){
        return Core.settings == null ? "" : Core.settings.getString(micKey, "");
    }

    /** Readable name of the pinned microphone, kept so it can be shown while the device is unplugged. */
    public static String micName(){
        return Core.settings == null ? "" : Core.settings.getString(micNameKey, "");
    }

    /** Pins a microphone ({@code id} from {@link orbital.core.Platform#microphones()}), or the system default with "". */
    public static void setMic(String id, String name){
        Core.settings.put(micKey, id == null ? "" : id);
        Core.settings.put(micNameKey, id == null || id.isEmpty() || name == null ? "" : name);
        micWarned = false;
    }

    /** Launchers call this when the pinned microphone is missing and the default is used instead: warns once. */
    public static void micMissing(){
        if(micWarned) return;
        micWarned = true;
        notice(Core.bundle.format("voice.mic.missing", micName()));
    }

    /** Launchers call this when the pinned microphone was found, so a later disconnect warns again. */
    public static void micFound(){
        micWarned = false;
    }

    /**
     * Short text at the top of the screen, from any thread. The regular HUD toasts are suppressed on the
     * compact Android HUD, where the microphone feedback matters most, so this one draws its own.
     */
    public static void notice(String text){
        if(headless || text == null || Core.app == null) return;
        Core.app.post(() -> {
            try{
                arc.scene.ui.layout.Table table = new arc.scene.ui.layout.Table();
                table.touchable = arc.scene.event.Touchable.disabled;
                table.setFillParent(true);
                table.actions(arc.scene.actions.Actions.delay(3.5f), arc.scene.actions.Actions.fadeOut(0.5f, arc.math.Interp.fade), arc.scene.actions.Actions.remove());
                float width = Math.min(Core.graphics.getWidth() / arc.scene.ui.layout.Scl.scl() - 40f, 420f);
                table.top().table(orbital.ui.Styles.black6, t -> t.margin(6f).add(text).style(orbital.ui.Styles.outlineLabel)
                    .wrap().width(width).labelAlign(arc.util.Align.center)).padTop(64f);
                Core.scene.add(table);
            }catch(Throwable ignored){
                //feedback only: never worth a crash
            }
        });
    }

    /** Builds a current-format packet: magic, 16-bit big-endian sequence number, PCM. */
    public static byte[] packet(int seq, byte[] pcm){
        byte[] packet = new byte[magicSeq.length + 2 + pcm.length];
        System.arraycopy(magicSeq, 0, packet, 0, magicSeq.length);
        packet[magicSeq.length] = (byte)(seq >> 8);
        packet[magicSeq.length + 1] = (byte)seq;
        System.arraycopy(pcm, 0, packet, magicSeq.length + 2, pcm.length);
        return packet;
    }

    /**
     * Reads a voice header, leaving the buffer at the first PCM byte.
     * @return the sequence number (0..65535), {@link #headerLegacy} for a packet without one,
     * or {@link #headerNotVoice} (the buffer position is then undefined; pass a duplicate).
     */
    public static int readHeader(ByteBuffer buffer){
        if(buffer.remaining() < magic.length) return headerNotVoice;
        //both magics share every byte but the last one, the version digit
        for(int i = 0; i < magic.length - 1; i++){
            if(buffer.get() != magic[i]) return headerNotVoice;
        }
        byte version = buffer.get();
        if(version == magic[magic.length - 1]) return headerLegacy;
        if(version != magicSeq[magicSeq.length - 1] || buffer.remaining() < 2) return headerNotVoice;
        return ((buffer.get() & 0xFF) << 8) | (buffer.get() & 0xFF);
    }

    /**
     * Sends one captured PCM frame to a PUID; false when EOS is unavailable or the target is unknown.
     * Silent frames are not sent at all (see {@link VoiceGate}); they still count as handled.
     */
    public static boolean sendFrame(String puid, byte[] pcm){
        if(puid == null || puid.isEmpty() || pcm == null || pcm.length == 0 || !EosBridge.isAvailable()) return false;
        if(!gate.accept(pcm, pcm.length, System.currentTimeMillis())) return true;
        //the counter only advances on frames that are sent, so a pause does not look like packet loss
        byte[] packet = packet(sendSeq, pcm);
        sendSeq = (sendSeq + 1) & 0xFFFF;
        return EosBridge.nativeSendPacket(puid, socketName, packet, packet.length, false);
    }

    /** Incoming voice is silenced entirely while muted (persisted in the local settings). */
    public static boolean isMuted(){
        return Core.settings != null && Core.settings.getBool(mutedKey, false);
    }

    public static void setMuted(boolean muted){
        Core.settings.put(mutedKey, muted);
        if(muted) stopPlayback();
    }

    /** Stops and frees every playing voice frame, and drops whatever is still buffered. */
    public static void stopPlayback(){
        jitter.clear();
        for(int i = 0; i < voices.length; i++){
            if(voices[i] != null){
                try{
                    voices[i].dispose();
                }catch(Throwable ignored){}
                voices[i] = null;
            }
        }
    }

    /**
     * Peeks a received packet: voice magic means consume it; the buffer position only advances on a
     * match. It only plays when it comes from a friend, voice is not muted, the frame is a whole
     * PCM16 frame no bigger than one capture frame, and the per-second cap is not exceeded.
     */
    public static boolean tryReceive(String senderPuid, ByteBuffer buffer){
        ByteBuffer peek = buffer.duplicate();
        int seq = readHeader(peek);
        if(seq == headerNotVoice) return false;
        buffer.position(buffer.limit());
        int length = peek.remaining();
        if(length == 0 || length > frameBytes || (length & 1) != 0) return true;
        if(headless || !Friends.isFriendPuid(senderPuid) || !allowFrame()) return true;
        long now = System.currentTimeMillis();
        //the HUD shows who is talking even while their audio is muted
        lastSpeaker = senderPuid;
        lastVoiceMillis = now;
        if(isMuted()) return true;
        byte[] pcm = new byte[length];
        peek.get(pcm);
        //old senders have no sequence number: number their frames in arrival order
        if(seq == headerLegacy) seq = legacySeq++ & 0xFFFF;
        if(!stream(senderPuid, seq, pcm, now)) play(pcm);
        return true;
    }

    /**
     * Hands a frame to the streaming player (jitter buffer + platform audio stream). False when the
     * platform has no stream, so the caller falls back to one {@link Sound} per frame.
     */
    private static boolean stream(String puid, int seq, byte[] pcm, long now){
        if(!ensurePlayer(now)) return false;
        if(!puid.equals(streamSpeaker)){
            //one voice at a time: sequence numbers of two senders cannot share a buffer
            if(now - streamSpeakerMillis < speakerHoldMillis) return true;
            streamSpeaker = puid;
            jitter.clear();
        }
        streamSpeakerMillis = now;
        //voice follows the effects volume, like the per-frame sounds did
        playbackVolume = Core.settings == null ? 1f : Core.settings.getInt("sfxvol", 100) / 100f;
        jitter.push(seq, pcm, now);
        return true;
    }

    private static boolean ensurePlayer(long now){
        synchronized(playerLock){
            if(playerThread != null) return true;
            if(now < streamRetryMillis) return false;
            Playback sink = null;
            try{
                sink = platform == null ? null : platform.voicePlayback();
            }catch(Throwable ignored){
            }
            if(sink == null){
                streamRetryMillis = now + streamRetryDelayMillis;
                return false;
            }
            Playback out = sink;
            Thread thread = new Thread(() -> runPlayer(out), "Voice Playback");
            thread.setDaemon(true);
            playerThread = thread;
            thread.start();
            return true;
        }
    }

    /** Playback thread: pops one frame per 20 ms from the jitter buffer into the platform stream. */
    private static void runPlayer(Playback out){
        byte[] silence = new byte[frameBytes];
        byte[] scaled = new byte[frameBytes];
        long frameNanos = frameMillis * 1000000L;
        long due = System.nanoTime();
        long lastFrame = System.currentTimeMillis();
        boolean flowing = false;
        try{
            while(true){
                long now = System.currentTimeMillis();
                byte[] frame = jitter.pop(now);
                if(frame != null){
                    if(!flowing){
                        //40 ms of lead-in so this thread's sleep jitter cannot starve the device buffer
                        out.write(silence, 0, silence.length);
                        out.write(silence, 0, silence.length);
                        flowing = true;
                    }
                    out.write(scale(frame, scaled, playbackVolume), 0, frame.length);
                    lastFrame = now;
                }else{
                    flowing = false;
                    if(now - lastFrame > playerIdleMillis){
                        synchronized(playerLock){
                            if(jitter.buffered() == 0){
                                playerThread = null;
                                return;
                            }
                        }
                    }
                }
                due += frameNanos;
                long wait = due - System.nanoTime();
                if(wait > 0){
                    Thread.sleep(wait / 1000000L, (int)(wait % 1000000L));
                }else if(wait < -5 * frameNanos){
                    //fell far behind (blocked write, suspended app): do not burst to catch up
                    due = System.nanoTime();
                }
            }
        }catch(Throwable t){
            //the output died (device unplugged, interrupted): use the per-frame fallback for a while
            streamRetryMillis = System.currentTimeMillis() + streamRetryDelayMillis;
        }finally{
            synchronized(playerLock){
                if(playerThread == Thread.currentThread()) playerThread = null;
            }
            try{
                out.close();
            }catch(Throwable ignored){
            }
        }
    }

    /** Applies a 0..1 volume to PCM16 samples; returns the input untouched at full volume. */
    static byte[] scale(byte[] pcm, byte[] out, float volume){
        if(volume >= 0.999f || pcm.length > out.length) return pcm;
        float gain = Math.max(volume, 0f);
        for(int i = 0; i + 1 < pcm.length; i += 2){
            int sample = (int)((short)((pcm[i] & 0xFF) | (pcm[i + 1] << 8)) * gain);
            out[i] = (byte)sample;
            out[i + 1] = (byte)(sample >> 8);
        }
        return out;
    }

    private static boolean allowFrame(){
        long now = System.currentTimeMillis();
        if(now - windowStart >= 1000){
            windowStart = now;
            windowFrames = 0;
        }
        return ++windowFrames <= maxFramesPerSecond;
    }

    static void play(byte[] pcm){
        if(headless || pcm == null || pcm.length == 0) return;
        try{
            int slot = (chunkCounter++ & Integer.MAX_VALUE) % voices.length;
            if(voices[slot] != null) voices[slot].dispose();
            Sound sound = new Sound();
            sound.load(wav(pcm), false);
            voices[slot] = sound;
            sound.play();
        }catch(Throwable ignored){
            //voice is best-effort: a dropped chunk must never take the game down
        }
    }

    static byte[] wav(byte[] pcm){
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + pcm.length);
        writeAscii(out, "RIFF");
        writeIntLE(out, 36 + pcm.length);
        writeAscii(out, "WAVEfmt ");
        writeIntLE(out, 16);
        writeShortLE(out, 1); // PCM
        writeShortLE(out, 1); // mono
        writeIntLE(out, sampleRate);
        writeIntLE(out, sampleRate * 2);
        writeShortLE(out, 2);
        writeShortLE(out, 16);
        writeAscii(out, "data");
        writeIntLE(out, pcm.length);
        out.write(pcm, 0, pcm.length);
        return out.toByteArray();
    }

    private static void writeAscii(ByteArrayOutputStream out, String s){
        byte[] bytes = s.getBytes(StandardCharsets.US_ASCII);
        out.write(bytes, 0, bytes.length);
    }

    private static void writeIntLE(ByteArrayOutputStream out, int value){
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
        out.write((value >> 16) & 0xFF);
        out.write((value >> 24) & 0xFF);
    }

    private static void writeShortLE(ByteArrayOutputStream out, int value){
        out.write(value & 0xFF);
        out.write((value >> 8) & 0xFF);
    }
}

package orbital.net;

/**
 * Silence gate for outgoing voice: a frame passes while its RMS energy reaches the threshold, and for
 * a short hangover after the last loud frame so word endings are not clipped. Pure logic (the caller
 * supplies the clock), see {@link VoiceChat#sendFrame}.
 */
public final class VoiceGate{
    /** RMS of 16-bit samples below which a frame counts as silence (about -42 dBFS). */
    public static final int defaultThreshold = 260;
    /** How long frames keep passing after the last loud one. */
    public static final long defaultHangoverMillis = 300;

    private final double threshold;
    private final long hangoverMillis;
    private boolean heard;
    private long lastLoudMillis;

    public VoiceGate(){
        this(defaultThreshold, defaultHangoverMillis);
    }

    public VoiceGate(double threshold, long hangoverMillis){
        this.threshold = threshold;
        this.hangoverMillis = hangoverMillis;
    }

    /** Forgets the last loud frame, so a new capture starts closed. */
    public void reset(){
        heard = false;
        lastLoudMillis = 0;
    }

    /** @return whether this little-endian PCM16 frame should be sent. */
    public boolean accept(byte[] pcm, int length, long nowMillis){
        if(rms(pcm, length) >= threshold){
            heard = true;
            lastLoudMillis = nowMillis;
            return true;
        }
        return heard && nowMillis - lastLoudMillis <= hangoverMillis;
    }

    /** Root mean square of the little-endian PCM16 samples in the first {@code length} bytes. */
    public static double rms(byte[] pcm, int length){
        if(pcm == null) return 0;
        int samples = Math.min(length, pcm.length) / 2;
        if(samples <= 0) return 0;
        double sum = 0;
        for(int i = 0; i < samples; i++){
            int sample = (short)((pcm[i * 2] & 0xFF) | (pcm[i * 2 + 1] << 8));
            sum += (double)sample * sample;
        }
        return Math.sqrt(sum / samples);
    }
}

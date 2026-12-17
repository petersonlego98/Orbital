package orbital.audio;

import arc.util.*;

/**
 * What the game audio does about the platform's audio focus. Only Android has a platform; elsewhere
 * nothing is requested and the audio always plays.
 *
 * <p>Focus is held while the game wants music (music volume above zero) and the app is in front.
 * A notification that may duck lowers the volume and restores it; a short interruption (a call, the
 * voice assistant) pauses everything and resumes at the same position when focus comes back; a
 * permanent loss (another music player) pauses only the music until the app comes back to the front.
 * The callbacks arrive on the Android main thread while the game reads the state on its own thread.</p>
 */
public class AudioFocus{
    /** Values of android.media.AudioManager.AUDIOFOCUS_*. */
    public static final int gain = 1, loss = -1, lossTransient = -2, lossTransientCanDuck = -3;
    /** Values of android.media.AudioManager.AUDIOFOCUS_REQUEST_*. */
    public static final int requestFailed = 0, requestGranted = 1, requestDelayed = 2;
    /** Volume of the game audio while another app ducks it. */
    public static final float duckVolume = 0.3f;

    /** Requests and releases the focus on the platform. */
    public interface Platform{
        /** @return one of the request* results */
        int request();

        void abandon();
    }

    public volatile @Nullable Platform platform;

    private int focus = gain;
    private boolean held;
    /** The app is in the background: the game still draws a last frame there, which must not ask for the focus again. */
    private boolean background;

    /** Called every frame by the game: holds the focus while it wants to play music, and releases it otherwise. */
    public synchronized void update(boolean wanted){
        Platform p = platform;
        if(p == null) return;

        if(background) return;

        if(wanted && !held){
            held = true;
            int result = p.request();
            Log.info("[audio] Focus requested: @", result == requestGranted ? "granted" : result == requestDelayed ? "delayed" : "failed");
            //delayed: a call is going on, wait for the gain. failed: play anyway, never stay silent
            focus = result == requestDelayed ? lossTransient : gain;
        }else if(!wanted && held){
            release(p);
        }
    }

    /** The platform reported a focus change. */
    public synchronized void changed(int change){
        //any positive value is a gain (the listener only ever receives AUDIOFOCUS_GAIN)
        int next = change > 0 ? gain : change == loss || change == lossTransient || change == lossTransientCanDuck ? change : focus;
        if(next == focus) return;
        focus = next;
        Log.info("[audio] Focus changed: @", name(next));
    }

    /** The app went to the background: the voices are paused there anyway, so other apps get the focus back. */
    public synchronized void appPaused(){
        background = true;
        Platform p = platform;
        if(held && p != null){
            release(p);
        }
        //a stale loss must not keep the audio paused when the focus is not requested again
        focus = gain;
    }

    /** The app is in front again: the next frame may request the focus. */
    public synchronized void appResumed(){
        background = false;
    }

    private void release(Platform p){
        held = false;
        focus = gain;
        p.abandon();
    }

    /** Whether the music must stay paused (any loss that is not a duck). */
    public synchronized boolean musicPaused(){
        return focus == loss || focus == lossTransient;
    }

    /** Whether the sound effects must stay paused: only for a short interruption, as other music may play along with them. */
    public synchronized boolean effectsPaused(){
        return focus == lossTransient;
    }

    /** Volume multiplier for all the game audio. */
    public synchronized float volume(){
        return focus == lossTransientCanDuck ? duckVolume : 1f;
    }

    public synchronized boolean held(){
        return held;
    }

    static String name(int focus){
        switch(focus){
            case gain: return "gain";
            case loss: return "loss";
            case lossTransient: return "transient loss";
            case lossTransientCanDuck: return "duck";
            default: return String.valueOf(focus);
        }
    }
}

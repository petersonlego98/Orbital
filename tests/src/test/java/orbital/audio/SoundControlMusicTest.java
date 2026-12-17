package orbital.audio;

import arc.audio.*;
import arc.struct.*;
import arc.util.*;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Music decisions of SoundControl, run against fake tracks: the native calls go through the seams
 * that this subclass replaces, so no audio device is needed.
 */
class SoundControlMusicTest{
    FakeControl sound;
    Music a, b;

    @BeforeEach
    void setup(){
        Time.delta = 1f;
        sound = new FakeControl();
        a = new Music();
        b = new Music();
    }

    /** The reported cut: a track started once, while nothing had been faded out yet, was faded out by the in-game silence(). */
    @Test
    void trackStartedOncePlaysThroughInGame(){
        //what the menu leaves behind when its track was still decoding: nothing playing, not silenced
        sound.silenced = false;

        sound.playOnce(a);
        assertSame(a, sound.getCurrent());

        //the in-game branch of update() calls silence() every frame
        for(int i = 0; i < 600; i++){
            sound.checkFinished();
            sound.silence();
        }

        assertSame(a, sound.getCurrent(), "the track must not be faded out");
        assertTrue(sound.playing.contains(a));
        assertEquals(1f, sound.volume.get(a), 0.0001f);
    }

    @Test
    void menuStillCrossFadesFromAOnceTrack(){
        sound.playOnce(a);

        //the menu branch clears the flag and asks for its own track every frame
        for(int i = 0; i < 600; i++){
            sound.silenced = false;
            sound.play(b);
        }

        assertSame(b, sound.getCurrent());
        assertFalse(sound.playing.contains(a), "the old track is stopped once faded out");
        assertTrue(sound.playing.contains(b));
    }

    @Test
    void inGameFadesOutTheMenuTrack(){
        for(int i = 0; i < 10; i++){
            sound.silenced = false;
            sound.play(a);
        }
        assertSame(a, sound.getCurrent());

        for(int i = 0; i < 600; i++){
            sound.silence();
        }

        assertNull(sound.getCurrent());
        assertFalse(sound.playing.contains(a));
    }

    @Test
    void endedTrackIsForgottenButAPausedAppKeepsIt(){
        sound.playOnce(a);

        //Android: SoLoud pauses every voice in the background, which reads as "not playing"
        sound.playing.remove(a);
        sound.appPaused = true;
        sound.checkFinished();
        assertSame(a, sound.getCurrent(), "a track paused with the app is not over");

        sound.appPaused = false;
        sound.checkFinished();
        assertNull(sound.getCurrent(), "a track that really ended is forgotten");
    }

    static class FakeControl extends SoundControl{
        final Seq<Music> playing = new Seq<>();
        final ObjectMap<Music, Float> volume = new ObjectMap<>();

        FakeControl(){
            super(false);
        }

        @Override
        protected boolean shouldPlay(){
            return true;
        }

        @Override
        protected float volumeMultiplier(){
            return 1f;
        }

        @Override
        protected boolean trackPlaying(Music music){
            return playing.contains(music);
        }

        @Override
        protected void startTrack(Music music, boolean looping, float volume){
            if(!playing.contains(music)) playing.add(music);
            this.volume.put(music, volume);
        }

        @Override
        protected void stopTrack(Music music){
            playing.remove(music);
        }

        @Override
        protected void trackVolume(Music music, float volume){
            this.volume.put(music, volume);
        }
    }
}

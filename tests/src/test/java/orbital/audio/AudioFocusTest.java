package orbital.audio;

import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;
import static orbital.audio.AudioFocus.*;

class AudioFocusTest{
    AudioFocus focus;
    int requests, abandons, result;

    @BeforeEach
    void setup(){
        focus = new AudioFocus();
        requests = abandons = 0;
        result = requestGranted;
        focus.platform = new Platform(){
            @Override
            public int request(){
                requests++;
                return result;
            }

            @Override
            public void abandon(){
                abandons++;
            }
        };
    }

    void assertPlaying(){
        assertFalse(focus.musicPaused());
        assertFalse(focus.effectsPaused());
        assertEquals(1f, focus.volume());
    }

    @Test
    void noPlatformAlwaysPlays(){
        AudioFocus none = new AudioFocus();
        none.update(true);
        assertFalse(none.held());
        assertFalse(none.musicPaused());
        assertEquals(1f, none.volume());
    }

    @Test
    void requestsOnceWhileMusicIsWanted(){
        focus.update(true);
        focus.update(true);
        assertEquals(1, requests);
        assertTrue(focus.held());
        assertPlaying();

        //music volume set to zero: the focus goes back to the other apps
        focus.update(false);
        assertEquals(1, abandons);
        assertFalse(focus.held());
    }

    @Test
    void notificationDucksAndRestores(){
        focus.update(true);
        focus.changed(lossTransientCanDuck);
        assertEquals(duckVolume, focus.volume());
        assertFalse(focus.musicPaused(), "a duck only lowers the volume");
        assertFalse(focus.effectsPaused());

        focus.changed(gain);
        assertPlaying();
    }

    @Test
    void shortInterruptionPausesAndResumes(){
        focus.update(true);
        focus.changed(lossTransient);
        assertTrue(focus.musicPaused());
        assertTrue(focus.effectsPaused());

        focus.changed(gain);
        assertPlaying();
    }

    @Test
    void permanentLossPausesMusicUntilTheAppComesBack(){
        focus.update(true);
        focus.changed(loss);
        assertTrue(focus.musicPaused());
        assertFalse(focus.effectsPaused(), "effects may play along with another player's music");

        //still in front: the focus is not taken back from the other player every frame
        focus.update(true);
        assertEquals(1, requests);
        assertTrue(focus.musicPaused());

        //background and back: requested again, and the music resumes
        focus.appPaused();
        assertEquals(1, abandons);
        assertPlaying();
        //the last frame drawn after the pause must not take the focus back from the other app
        focus.update(true);
        assertEquals(1, requests);
        focus.appResumed();
        focus.update(true);
        assertEquals(2, requests);
        assertPlaying();
    }

    @Test
    void delayedRequestWaitsForTheGain(){
        result = requestDelayed;
        focus.update(true);
        assertTrue(focus.musicPaused());
        focus.changed(gain);
        assertPlaying();
    }

    @Test
    void failedRequestNeverSilences(){
        result = requestFailed;
        focus.update(true);
        assertPlaying();
    }

    @Test
    void staleLossIsClearedInTheBackground(){
        focus.update(true);
        focus.changed(lossTransient);
        focus.appPaused();
        //music volume is now zero, so the focus is not requested again: nothing may stay paused
        focus.update(false);
        assertPlaying();
    }
}

package orbital.audio;

import arc.audio.*;
import arc.struct.*;
import arc.util.*;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * State machine of the music player exclusive to the large logic display, run against fake tracks:
 * the native calls go through the seams that these subclasses replace, so no audio device is needed.
 */
class MonitorMusicTest{
    FakeMonitor player;
    FakeMusic first, second;

    @BeforeEach
    void setup(){
        player = new FakeMonitor();
        first = new FakeMusic();
        second = new FakeMusic();
        player.library.put(MonitorMusic.tracks.get(0), first);
        player.library.put(MonitorMusic.tracks.get(1), second);
    }

    @Test
    void playerStartsOffAndLeavesAutomaticMusicAlone(){
        assertFalse(player.active());
        assertFalse(player.playing());
        assertFalse(player.loading());
        assertEquals(-1, player.index());
        assertNull(player.trackName());

        player.update();
        assertFalse(first.playing, "nothing plays before a track is selected");
    }

    @Test
    void playStartsTheTrackLoopedAtTheConfiguredVolume(){
        player.volume = 0.5f;
        player.play(0);
        player.update();

        assertTrue(player.active());
        assertTrue(player.playing());
        assertTrue(first.playing);
        assertTrue(first.looping, "the monitor track loops until stopped");
        assertEquals(0.5f, first.volume, 0.0001f);
        assertEquals("Game 1", player.title());
    }

    @Test
    void togglePausesAndResumes(){
        player.play(0);
        player.update();

        player.toggle();
        assertTrue(first.paused);
        assertFalse(player.playing());
        assertTrue(player.active(), "a paused player still owns the music");

        player.toggle();
        assertFalse(first.paused);
        assertTrue(player.playing());
        assertTrue(first.playing);
    }

    @Test
    void toggleWithPlayerOffStartsTheFirstTrack(){
        player.toggle();
        player.update();
        assertEquals(0, player.index());
        assertTrue(first.playing);
    }

    @Test
    void stopTurnsThePlayerOff(){
        player.play(0);
        player.update();
        player.stop();

        assertFalse(player.active());
        assertFalse(player.playing());
        assertTrue(first.stopped);

        player.update();
        assertFalse(first.playing, "a stopped player must not restart the track");
    }

    @Test
    void nextAndPrevWrapAround(){
        int last = MonitorMusic.tracks.size - 1;
        player.library.put(MonitorMusic.tracks.get(last), second);

        player.next();
        assertEquals(0, player.index());
        player.prev();
        assertEquals(last, player.index());

        player.play(0);
        player.update();
        assertTrue(first.playing);

        player.next();
        player.update();
        assertEquals(1, player.index());
        assertTrue(second.playing);
        assertTrue(first.stopped, "switching tracks stops the old voice");

        player.play(0);
        player.prev();
        assertEquals(last, player.index());
    }

    @Test
    void waitsForTheBackgroundDecodeBeforeStarting(){
        player.decoding = true;
        player.play(0);
        player.update();

        assertTrue(player.loading());
        assertFalse(first.playing, "the track cannot start before the decode finishes");

        player.decoding = false;
        player.update();
        assertFalse(player.loading());
        assertTrue(first.playing);
    }

    @Test
    void missingTrackTurnsThePlayerOff(){
        player.play(5);
        player.update();
        assertFalse(player.active(), "a track that does not exist must not leave the player loading forever");
    }

    @Test
    void volumeChangesApplyWhilePlaying(){
        player.volume = 1f;
        player.play(0);
        player.update();
        assertEquals(1f, first.volume, 0.0001f);

        player.volume = 0.25f;
        player.update();
        assertEquals(0.25f, first.volume, 0.0001f);
    }

    @Test
    void progressFollowsTheVoicePosition(){
        first.length = 200f;
        first.position = 50f;
        player.play(0);
        player.update();
        assertEquals(0.25f, player.progress(), 0.0001f);

        first.position = 300f;
        assertEquals(1f, player.progress(), 0.0001f, "the progress is clamped to the end of the track");
    }

    @Test
    void displayNameSplitsWordsAndNumbers(){
        assertEquals("Game 3", MonitorMusic.displayName("game3"));
        assertEquals("Cold Iron Maw", MonitorMusic.displayName("coldIronMaw"));
        assertEquals("Krios Ember", MonitorMusic.displayName("kriosEmber"));
        assertEquals("Boss 1", MonitorMusic.displayName("boss1"));
        assertEquals("Broodmother", MonitorMusic.displayName("broodmother"));
        assertEquals("Fine", MonitorMusic.displayName("fine"));
    }

    @Test
    void importedTracksUseTheirFileNameAsTitle(){
        String key = MonitorMusic.externalPrefix + "My Song.ogg";
        assertTrue(MonitorMusic.isExternal(key));
        assertEquals("My Song", MonitorMusic.displayName(key));
        assertFalse(MonitorMusic.isExternal("game3"));
    }

    @Test
    void playUsesTheSelectedKeyAndCanTurnItselfOff(){
        player.play(2);
        assertEquals(MonitorMusic.tracks.get(2), player.trackName());
        assertEquals(2, player.index());

        player.stop();
        assertNull(player.trackName());
        assertEquals(-1, player.index());
        assertFalse(player.active());
    }

    static class FakeMonitor extends MonitorMusic{
        final ObjectMap<String, Music> library = new ObjectMap<>();
        float volume = 1f;
        boolean decoding;

        @Override
        protected @Nullable Music resolve(String name){
            return library.get(name);
        }

        @Override
        protected boolean requestDecode(Music music){
            return !decoding;
        }

        @Override
        protected boolean isDecoded(Music music){
            return !decoding;
        }

        @Override
        protected float volume(){
            return volume;
        }
    }

    static class FakeMusic extends Music{
        boolean playing, paused, looping, stopped;
        float volume = 1f, position, length = 120f;

        @Override
        public void play(){
            playing = true;
            paused = false;
        }

        @Override
        public void pause(boolean pause){
            paused = pause;
            playing = !pause;
        }

        @Override
        public void stop(){
            playing = false;
            stopped = true;
        }

        @Override
        public void setLooping(boolean looping){
            this.looping = looping;
        }

        @Override
        public void setVolume(float volume){
            this.volume = volume;
        }

        @Override
        public float getPosition(){
            return position;
        }

        @Override
        public float getLength(){
            return length;
        }
    }
}

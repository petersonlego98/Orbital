package orbital.audio;

import arc.*;
import arc.audio.*;
import arc.audio.Filters.*;
import arc.files.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import orbital.*;
import orbital.content.*;
import orbital.core.*;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.ui.dialogs.*;

import java.util.concurrent.*;

import static orbital.Vars.*;

/** Controls playback of multiple audio tracks.*/
public class SoundControl{
    public float finTime = 120f, foutTime = 120f, musicInterval = 3f * Time.toMinutes, musicChance = 0.8f, musicWaveChance = 0.46f;

    /** normal, ambient music, plays at any time */
    public Seq<Music> ambientMusic = Seq.with();
    /** darker music, used in times of conflict  */
    public Seq<Music> darkMusic = Seq.with();
    /** music used explicitly after boss spawns */
    public Seq<Music> bossMusic = Seq.with();

    public AudioBus uiBus = new AudioBus();
    /** Music player exclusive to the large logic display; while it owns a track, automatic music stays silent. */
    public MonitorMusic monitor;
    /** Platform audio focus (set up by the Android launcher), applied to the buses every frame. */
    public static final AudioFocus focus = new AudioFocus();

    protected Music lastRandomPlayed;
    protected Interval timer = new Interval(4);
    protected long lastPlayed;
    protected @Nullable Music current;
    /** Track that was requested while it was still being decoded. */
    protected @Nullable Music pendingOnce;
    protected float fade;
    protected boolean silenced, keepSilent;

    protected @Nullable AudioThread ambientThread;
    protected boolean launchingAmbientThread;
    protected Seq<SoundData> localData = new Seq<>();
    protected Seq<Sound> tmpSounds = new Seq<>();

    protected boolean wasPlaying;
    /** Set while the app is in the background: SoLoud then pauses every voice, so a paused track is not a finished one. */
    protected volatile boolean appPaused;
    /** Focus volume being faded towards, and the one last applied to the buses. */
    protected float focusVolume = 1f, appliedFocusVolume = 1f;
    protected AudioFilter filter;

    protected ObjectMap<Sound, SoundData> sounds = new ObjectMap<>();

    public SoundControl(){
        this(true);
    }

    /** @param hooks false only for headless tests: no events, no native filter, no bus setup. */
    protected SoundControl(boolean hooks){
        monitor = new MonitorMusic();

        if(!hooks) return;

        filter = new BiquadFilter(){{
            set(0, 500, 1);
        }};

        Events.on(ClientLoadEvent.class, e -> reload());

        //only run music 10 seconds after a wave spawns
        Events.on(WaveEvent.class, e -> Time.run(Mathf.random(8f, 15f) * 60f, () -> {
            if(state.rules.disableMusic || !state.isGame()) return;

            boolean boss = state.rules.spawns.contains(group -> group.getSpawned(state.wave - 2) > 0 && group.effect == StatusEffects.boss);

            if(boss){
                playOnce(getBossMusic().random(lastRandomPlayed));
            }else if(Mathf.chance(musicWaveChance)){
                playRandom();
            }
        }));

        setupFilters();

        if(Core.app != null){
            Core.app.addListener(new ApplicationListener(){
                @Override
                public void pause(){
                    //mirrors arc's Audio, which pauses every voice on mobile only
                    appPaused = Core.app.isMobile();
                }

                @Override
                public void resume(){
                    appPaused = false;
                }
            });
        }

        Events.on(ResetEvent.class, e -> {
            lastPlayed = Time.millis();
            //a track asked for in the previous game must not start in the next one
            pendingOnce = null;

            //the monitor's player belongs to the world that is being left
            monitor.stop();

            //stop all in-game voices
            stopEffects();

            launchingAmbientThread = false;
            if(ambientThread != null){
                ambientThread.running = false;
                ambientThread.interrupt();
                ambientThread = null;
            }
        });
    }

    protected void setupFilters(){
        Core.audio.soundBus.setFilter(0, filter);
        Core.audio.soundBus.setFilterParam(0, Filters.paramWet, 0f);
    }

    protected void reload(){
        current = null;
        fade = 0f;
        MonitorMusic.loadExternal();
        ambientMusic = Seq.with(Musics.game1, Musics.game3, Musics.game6, Musics.game8, Musics.game9, Musics.fine);
        darkMusic = Seq.with(Musics.game2, Musics.game5, Musics.game7, Musics.game4, Musics.coldIronMaw);
        bossMusic = Seq.with(Musics.boss1, Musics.boss2, Musics.broodmother, Musics.game2, Musics.game5);

        //setup UI bus for all sounds that are in the UI folder
        for(var sound : Core.assets.getAll(Sound.class, new Seq<>())){
            var file = Fi.get(Core.assets.getAssetFileName(sound));
            if(file.parent().name().equals("ui")){
                sound.setBus(uiBus);
            }
        }

        Events.fire(new MusicRegisterEvent());
    }

    public void stop(){
        silenced = true;
        if(current != null){
            stopTrack(current);
            current = null;
            fade = 0f;
        }
    }

    /** Update and play the right music track.*/
    public void update(){
        boolean monitorOwns = monitor.active();

        if(monitorOwns){
            //the large monitor's player owns the music: cut the automatic track at once and stay silent
            pendingOnce = null;
            if(current != null || !silenced) stop();
        }

        monitor.update();

        boolean paused = state.isGame() && Core.scene.hasDialog() && !SpaceBattleDialog.isOpen();
        boolean playing = state.isGame();

        //a track that was asked for while it was still decoding starts as soon as it is ready
        if(pendingOnce != null && MusicRegistry.isReady(pendingOnce)){
            Music pending = pendingOnce;
            pendingOnce = null;
            playOnce(pending);
        }

        checkFinished();
        ensureBuses();

        //fade the lowpass filter in/out, poll every 30 ticks just in case performance is an issue
        if(timer.get(1, 30f)){
            Core.audio.soundBus.fadeFilterParam(0, Filters.paramWet, paused ? 1f : 0f, 0.4f);
        }

        //play/stop ordinary effects
        if(playing != wasPlaying){
            wasPlaying = playing;

            if(playing){
                setupFilters();
            }else{
                pendingOnce = null;
                stopEffects();
            }
        }

        applyFocus();

        if(keepSilent){
            keepSilent = false;
            stop();
        }else if(monitorOwns){
            //the large monitor's player owns the music; monitor.update() already runs its track
        }else if(SpaceBattleDialog.isOpen()){
            silenced = false;
            play(SpaceBattleDialog.music());
        }else if(state.isMenu()){
            silenced = false;
            if(ui.planet.isShown()){
                play(ui.planet.state.planet.launchMusic);
            }else if(ui.editor.isShown()){
                play(Musics.editor);
            }else{
                play(Musics.menu);
            }
        }else if(state.rules.editor){
            silenced = false;
            play(Musics.editor);
        }else{
            //this just fades out the last track to make way for ingame music
            silence();

            if(!state.rules.disableMusic){
                if(alwaysPlayMusic()){
                    if(current == null){
                        playRandom();
                    }
                }else if(Time.timeSinceMillis(lastPlayed) > 1000 * musicInterval / 60f){
                    //chance to play it per interval
                    if(Mathf.chance(musicChance)){
                        lastPlayed = Time.millis();
                        playRandom();
                    }
                }
            }
        }

        updateLoops();
    }

    public void keepSilent(){
        keepSilent = true;
    }

    public void playMusic(@Nullable Music music, boolean interrupt){
        if(interrupt && current != null){
            stopTrack(current);
            current = null;
        }
        //the track may still be decoding in the background
        if(music != null && !MusicRegistry.request(music)){
            pendingOnce = music;
            return;
        }
        playOnce(music);
        if(current == music){
            silenced = true; //music played successfully, don't fade it out
        }
    }

    public boolean isPlaying(){
        return current != null && current.isPlaying();
    }

    public @Nullable Music getCurrent(){
        return current;
    }

    /** Plays a random track.*/
    public void playRandom(){
        if(state.boss() != null){
            playOnce(getBossMusic().random(lastRandomPlayed));
        }else if(isDark()){
            playOnce(getDarkMusic().random(lastRandomPlayed));
        }else{
            playOnce(getAmbientMusic().random(lastRandomPlayed));
        }
    }

    protected boolean alwaysPlayMusic(){
        return state.rules.alwaysPlayMusic || Core.settings.getBool("alwaysmusic") || (state.getPlanet() != null && state.getPlanet().alwaysPlayMusic);
    }

    protected Seq<Music> getBossMusic(){
        if(state.rules.darkMusic != null) return state.rules.darkMusic.map(MusicContainer::get).removeAll(m -> m == null);
        return state.getPlanet() != null && state.getPlanet().darkMusic != null ? state.getPlanet().darkMusic : bossMusic;
    }

    protected Seq<Music> getAmbientMusic(){
        if(state.rules.ambientMusic != null) return state.rules.ambientMusic.map(MusicContainer::get).removeAll(m -> m == null);
        return state.getPlanet() != null && state.getPlanet().ambientMusic != null ? state.getPlanet().ambientMusic : ambientMusic;
    }

    protected Seq<Music> getDarkMusic(){
        if(state.rules.darkMusic != null) return state.rules.darkMusic.map(MusicContainer::get).removeAll(m -> m == null);
        return state.getPlanet() != null && state.getPlanet().darkMusic != null ? state.getPlanet().darkMusic : darkMusic;
    }

    /** Whether to play dark music.*/
    protected boolean isDark(){
        if(player.team().data().hasCore() && player.team().data().core().healthf() < 0.85f){
            //core damaged -> dark
            return true;
        }

        //it may be dark based on wave
        if(Mathf.chance((float)(Math.log10((state.wave - 17f)/19f) + 1) / 4f)){
            return true;
        }

        //dark based on enemies
        return Mathf.chance(state.enemies / 70f + 0.1f);
    }

    protected float volumeMultiplier(){
        return Core.settings.getInt("musicvol") / 100f * Mathf.clamp(state.rules.musicVolume);
    }

    /** Plays and fades in a music track. This must be called every frame.
     * If something is already playing, fades out that track and fades in this new music.*/
    protected void play(@Nullable Music music){
        if(!shouldPlay()){
            if(current != null){
                trackVolume(current, 0);
            }

            fade = 0f;
            return;
        }

        //update volume of current track
        if(current != null){
            trackVolume(current, fade * volumeMultiplier());
        }

        //do not update once the track has faded out completely, just stop
        if(silenced){
            return;
        }

        if(current == null && music != null){
            //the track may still be decoding in the background: ask for it and start it on one of
            //the next frames, when the decode is done
            if(!MusicRegistry.request(music)) return;

            //begin playing in a new track
            current = music;
            startTrack(current, true, fade = 0f);
            silenced = false;
        }else if(current == music && music != null){
            //fade in the playing track
            fade = Mathf.clamp(fade + Time.delta /finTime);
        }else if(current != null){
            //fade out the current track
            fade = Mathf.clamp(fade - Time.delta /foutTime);

            if(fade <= 0.01f){
                //stop current track when it hits 0 volume
                stopTrack(current);
                current = null;
                silenced = true;
                if(music != null){
                    //play newly scheduled track
                    current = music;
                    startTrack(current, true, fade = 0f);
                    silenced = false;
                }
            }
        }
    }

    /** Plays a music track once and only once. If something is already playing, does nothing.*/
    protected void playOnce(Music music){
        if(current != null || music == null || !shouldPlay()) return; //do not interrupt already-playing tracks

        //the track may still be decoding: remember it and play it as soon as it is ready
        if(!MusicRegistry.request(music)){
            pendingOnce = music;
            return;
        }

        //save last random track played to prevent duplicates
        lastRandomPlayed = music;

        //set fade to 1 and play it, stopping the current when it's done
        fade = 1f;
        current = music;
        startTrack(current, false, volumeMultiplier());
        //it plays through to its end: the in-game silence() must not fade it out. If the menu, the
        //editor or a battle wants another track, they clear this every frame and cross-fade as usual.
        silenced = true;
    }

    /** Forgets the current track once it ended. A track paused with the whole app is not over. */
    protected void checkFinished(){
        if(current != null && !appPaused && !trackPlaying(current)){
            current = null;
            fade = 0f;
        }
    }

    /**
     * Stops the effect voices without stopping the sound bus. Stopping a SoLoud bus whose channel
     * handle was never looked up (no sound played on it since it was created) stops every top-level
     * voice, which takes the music and UI buses down with it: the music cut off at once and,
     * as the music bus was not always played again, everything after it played silently.
     */
    protected void stopEffects(){
        for(var sound : Core.assets.getAll(Sound.class, tmpSounds.clear())){
            if(sound.bus != uiBus){
                sound.stop();
            }
        }
        tmpSounds.clear();
    }

    /** Plays a bus again if its voice died, so nothing stays silent afterwards. */
    protected void ensureBuses(){
        if(!Core.audio.initialized()) return;

        if(!Core.audio.soundBus.playing()){
            Log.warn("[audio] Sound bus was stopped; playing it again.");
            Core.audio.soundBus.play();
            setupFilters();
            appliedFocusVolume = -1f;
        }
        if(!Core.audio.musicBus.playing()){
            Log.warn("[audio] Music bus was stopped; playing it again.");
            Core.audio.musicBus.play();
            appliedFocusVolume = -1f;
        }
        if(!uiBus.playing()){
            uiBus.play();
            if(uiBus.playing()) appliedFocusVolume = -1f;
        }
    }

    /** Pauses and ducks the buses for the platform audio focus, and pauses the effects with the game. */
    protected void applyFocus(){
        focus.update(shouldPlay());

        boolean interrupted = focus.effectsPaused();
        Core.audio.setPaused(Core.audio.soundBus.id, interrupted || (state.isPaused() && !SpaceBattleDialog.isOpen()));
        Core.audio.setPaused(Core.audio.musicBus.id, focus.musicPaused());
        Core.audio.setPaused(uiBus.id, interrupted);

        focusVolume = Mathf.approachDelta(focusVolume, focus.volume(), 0.03f);
        if(focusVolume != appliedFocusVolume){
            appliedFocusVolume = focusVolume;
            Core.audio.soundBus.setVolume(focusVolume);
            Core.audio.musicBus.setVolume(focusVolume);
            uiBus.setVolume(focusVolume);
        }
    }

    //seams over the native track calls, replaced in tests

    protected boolean trackPlaying(Music music){
        return music.isPlaying();
    }

    protected void startTrack(Music music, boolean looping, float volume){
        music.setLooping(looping);
        music.setVolume(volume);
        music.play();
    }

    protected void stopTrack(Music music){
        music.stop();
    }

    protected void trackVolume(Music music, float volume){
        music.setVolume(volume);
    }

    protected boolean shouldPlay(){
        return Core.settings.getInt("musicvol") > 0;
    }

    /** Fades out the current track, unless it has already been silenced. */
    protected void silence(){
        play(null);
    }

    public static @Nullable Music findMusic(String name){
        if(name == null) return null;
        Music cached = Core.assets.getOrNull(name, Music.class);
        if(cached == null) cached = Core.assets.getOrNull(name + ".ogg", Music.class);
        if(cached == null) cached = Core.assets.getOrNull(name + ".mp3", Music.class);
        if(cached == null) cached = Core.assets.getOrNull("music/" + name + ".ogg", Music.class);
        if(cached == null) cached = Core.assets.getOrNull("music/" + name + ".mp3", Music.class);
        if(cached == null && Vars.mods.orderedMods().any()){ //try loading a modded file
            String path = FileTree.getAudioPath("music/" + name);
            if(path == null) return null;
            return Vars.tree.loadMusic(name);
        }
        return cached;
    }

    //loop system

    public void loop(Sound sound, float volume){
        if(Vars.headless) return;

        loop(sound, Core.camera.position, volume);
    }

    public void loop(Sound sound, Position pos, float volume){
        loop(sound, pos, volume, 1f);
    }

    public void loop(Sound sound, Position pos, float volume, float pitch){
        if(Vars.headless || sound == Sounds.none || volume <= 0.00001f) return;

        loop(sounds.get(sound, SoundData::new), sound, pos, volume, pitch);
    }

    static void loop(SoundData data, Sound sound, Position pos, float volume, float pitch){
        float baseVol = sound.calcFalloff(pos.getX(), pos.getY());
        float vol = baseVol * volume;

        data.volume += vol;
        data.pitch += pitch * vol;
        data.volume = Mathf.clamp(data.volume, 0f, 1f);
        data.total += baseVol;
        data.totalVolume += vol;
        data.sumX += pos.getX() * baseVol;
        data.sumY += pos.getY() * baseVol;
    }

    public void addAmbientSource(AmbientSource source){
        if(headless) return;

        if(launchingAmbientThread && ambientThread != null){
            ambientThread.sources.add(source); //directly add to buffer while thread is launching; this prevents a million add calls to the queue during map load
        }else if(ambientThread != null){
            ambientThread.inputSources.add(source);
        }else{
            launchingAmbientThread = true;
            AudioThread thread = new AudioThread();
            thread.setDaemon(true);
            ambientThread = thread;

            //start thread with all the sources that were added during launch
            Core.app.post(() -> {
                //only start if this is still the active thread, and only ever once
                if(ambientThread == thread){
                    thread.start();
                    launchingAmbientThread = false;
                }
            });
        }
    }

    protected void updateLoops(){
        //clear loops when in menu
        if(!state.isGame()){
            sounds.clear();
            return;
        }

        if(state.isPaused()) return;

        float avol = Core.settings.getInt("ambientvol", 100) / 100f;

        sounds.each((sound, data) -> {
            data.curVolume = Mathf.lerpDelta(data.curVolume, data.volume * avol, 0.11f);

            boolean play = data.curVolume > 0.01f;
            float pan = Mathf.zero(data.total, 0.0001f) ? 0f : sound.calcPan(data.sumX / data.total, data.sumY / data.total);
            float pitch = Mathf.zero(data.totalVolume, 0.0001f) ? 1f : data.pitch / data.totalVolume;
            if(data.soundID <= 0 || !Core.audio.isPlaying(data.soundID)){
                if(play){
                    data.soundID = sound.loop(data.curVolume, pitch, pan);
                    Core.audio.protect(data.soundID, true);
                }
            }else{
                if(data.curVolume <= 0.001f){
                    sound.stop();
                    data.soundID = -1;
                    return;
                }
                Core.audio.set(data.soundID, pan, data.curVolume);
                if(!Mathf.equal(pitch, 1f, 0.001f)){
                    Core.audio.setPitch(data.soundID, pitch);
                }
            }

            data.pitch = 0f;
            data.volume = 0f;
            data.total = 0f;
            data.totalVolume = 0f;
            data.sumX = 0f;
            data.sumY = 0f;
        });

        //grab data from ambient thread
        if(ambientThread != null){
            synchronized(ambientThread.outputData){
                localData.set(ambientThread.outputData);
            }

            for(var data : localData){
                var target = sounds.get(data.sound, SoundData::new);

                target.pitch = data.pitch;
                target.volume = data.volume;
                target.total = data.total;
                target.totalVolume = data.totalVolume;
                target.sumX = data.sumX;
                target.sumY = data.sumY;
            }
        }
    }

    protected static class SoundData implements Cloneable{
        float volume, pitch;
        float total;
        float sumX, sumY;

        int soundID;
        float curVolume, totalVolume;
        Sound sound;

        @Override
        public SoundData clone(){
            try{
                return (SoundData)super.clone();
            }catch(CloneNotSupportedException e){
                throw new AssertionError("death");
            }
        }
    }

    static class AudioThread extends Thread{
        static final int targetFps = 20;
        static final long targetNanos = Time.millisToNanos(1000) / targetFps;

        volatile boolean running = true;
        Seq<AmbientSource> sources = new Seq<>(false, 16, AmbientSource.class);

        LinkedBlockingQueue<AmbientSource> inputSources = new LinkedBlockingQueue<>();
        ObjectMap<Sound, SoundData> sounds = new ObjectMap<>();

        //buffer that is built up on the audio thread
        final Seq<SoundData> localData = new Seq<>();
        //buffer for output sound data
        final Seq<SoundData> outputData = new Seq<>();

        void doLoop(){
            var items = sources.items;
            int size = sources.size;
            localData.size = 0;

            AmbientSource source;
            while((source = inputSources.poll()) != null){
                sources.add(source);
            }

            for(int i = 0; i < size; i++){
                var item = items[i];
                if(item.isValid()){
                    if(item.shouldAmbientSound()){
                        float volume = item.getAmbientVolume();
                        if(volume > 0.00001f){

                            Sound sound = item.getAmbientSound();
                            var data = sounds.get(sound, SoundData::new);
                            data.sound = sound;

                            boolean silent = data.volume == 0f;

                            loop(data, sound, item, volume, 1f);

                            if(silent && data.volume > 0f){
                                localData.add(data);
                            }
                        }
                    }
                }else{
                    sources.remove(i); //unordered swap
                    i --;
                    size --;
                }
            }

            //copy built-up data to output buffer
            synchronized(outputData){
                outputData.size = 0;
                for(var data : localData){

                    //this allocates, which is bad, but it only happens at 20fps with a few audio types at most
                    outputData.add(data.clone());
                }
            }

            //reset data for next iteration
            sounds.each((sound, data) -> {
                data.pitch = 0f;
                data.volume = 0f;
                data.total = 0f;
                data.totalVolume = 0f;
                data.sumX = 0f;
                data.sumY = 0f;
            });
        }

        @Override
        public void run(){
            try{
                while(running){
                    long nanos = Time.nanos();

                    if(state.isMenu()) break;
                    if(state.isPlaying()){
                        doLoop();
                    }

                    long elapsed = Time.timeSinceNanos(nanos);
                    if(elapsed < targetNanos){
                        long remaining = targetNanos - elapsed;
                        Thread.sleep(remaining / Time.nanosPerMilli, (int)(remaining % Time.nanosPerMilli));
                    }
                }
            }catch(InterruptedException e){
                //exit
            }
        }
    }
}

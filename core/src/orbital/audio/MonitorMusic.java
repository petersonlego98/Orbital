package orbital.audio;

import arc.*;
import arc.audio.*;
import arc.files.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import orbital.*;

import static orbital.Vars.*;

/**
 * Music player exclusive to the large logic display (see {@code LogicDisplay.musicPlayer}).
 *
 * <p>The player owns one track at a time: the monitor's panel selects it, {@link #update()} starts
 * it as soon as the background decode finishes, and while a track is selected the automatic music
 * of {@link SoundControl} stays silent. The track plays on the game's music bus, so the music
 * volume setting, the audio focus and the mobile pause apply to it like to any other track.</p>
 *
 * <p>Besides the game's tracks, the player can hold music imported from the device. Those files
 * are copied into {@code <dataDir>/monitor-music}: besides persisting the library, the native
 * decoder needs a real path, which the content URIs delivered by the Android file chooser lack.</p>
 */
public class MonitorMusic{
    /** Prefix of the keys of tracks imported from files outside the game. */
    public static final String externalPrefix = "file:";
    /** Built-in tracks, in display order. */
    public static final Seq<String> tracks = Seq.with(
        "game1", "game2", "game3", "game4", "game5", "game6", "game7", "game8", "game9",
        "boss1", "boss2", "broodmother", "coldIronMaw", "kriosEmber", "fine", "land", "launch", "menu", "editor"
    );

    private static final Seq<String> imported = new Seq<>();
    private static final ObjectMap<String, Music> externalMusic = new ObjectMap<>();

    /** Key of the selected track, or null when the player is off. */
    protected @Nullable String selected;
    /** Whether the selected track is meant to sound; false while paused. */
    protected boolean playing;
    protected @Nullable Music music;
    /** Decode requested, decode finished, voice started. */
    protected boolean requested, ready, started;

    /** True while a track is selected (playing or paused): the automatic music stays silent. */
    public boolean active(){
        return selected != null;
    }

    public boolean playing(){
        return active() && playing;
    }

    /** True while the selected track is still being decoded in the background. */
    public boolean loading(){
        return active() && !ready;
    }

    /** Built-in tracks followed by the ones imported from the device. */
    public static Seq<String> allTracks(){
        Seq<String> all = new Seq<>(tracks.size + imported.size);
        all.addAll(tracks);
        all.addAll(imported);
        return all;
    }

    /** Folder holding the imported files; a real path is needed by the native decoder. */
    protected static Fi externalDir(){
        return Vars.dataDirectory.child("monitor-music");
    }

    /** Loads the saved imports once, when the client is ready to use files. */
    public static void loadExternal(){
        if(headless || dataDirectory == null || !externalDir().exists()) return;

        for(Fi file : externalDir().list()){
            String ext = file.extension();
            if(!(ext.equalsIgnoreCase("ogg") || ext.equalsIgnoreCase("mp3") || ext.equalsIgnoreCase("wav"))) continue;

            String key = externalPrefix + file.name();
            if(imported.contains(key)) continue;

            Music music = new Music();
            MusicRegistry.register(music, file);
            externalMusic.put(key, music);
            imported.add(key);
        }
    }

    /** Copies device music into the data directory and adds it to the player.
     * @return number of tracks actually imported. */
    public static int importFiles(Fi[] files){
        if(headless || files == null || dataDirectory == null) return 0;

        Fi dir = externalDir();
        dir.mkdirs();

        int count = 0;
        for(Fi file : files){
            String ext = file.extension();
            if(!(ext.equalsIgnoreCase("ogg") || ext.equalsIgnoreCase("mp3") || ext.equalsIgnoreCase("wav"))) continue;

            try{
                String base = Strings.sanitizeFilename(file.nameWithoutExtension());
                if(base.isEmpty()) base = "music";
                String name = base + "." + ext.toLowerCase();
                int dup = 2;
                while(dir.child(name).exists()){
                    name = base + "-" + dup++ + "." + ext.toLowerCase();
                }

                Fi dest = dir.child(name);
                file.copyTo(dest);

                String key = externalPrefix + name;
                Music music = new Music();
                MusicRegistry.register(music, dest);
                externalMusic.put(key, music);
                imported.add(key);
                count++;
            }catch(Throwable e){
                Log.err("[monitor-music] Could not import @: @", file.name(), e.getMessage());
            }
        }
        return count;
    }

    /** Removes an imported track, deleting its saved copy, and stops it if it is playing. */
    public static void remove(String key){
        if(key == null || !key.startsWith(externalPrefix)) return;

        imported.remove(key);
        Music music = externalMusic.remove(key);
        if(music != null){
            music.stop();
            music.dispose();
        }
        if(dataDirectory != null){
            Fi file = externalDir().child(key.substring(externalPrefix.length()));
            if(file.exists()) file.delete();
        }

        if(control != null && control.sound != null && control.sound.monitor != null){
            MonitorMusic player = control.sound.monitor;
            if(key.equals(player.selected)) player.stop();
        }
    }

    /** True for a track imported from a file rather than from the game's assets. */
    public static boolean isExternal(String name){
        return name != null && name.startsWith(externalPrefix);
    }

    /** Index of the selected track, or -1 when the player is off. */
    public int index(){
        return selected == null ? -1 : allTracks().indexOf(selected);
    }

    public @Nullable String trackName(){
        return selected;
    }

    /** Title shown on the monitor: "game3" -> "Game 3", imported names keep their file name. */
    public String title(){
        String name = trackName();
        return name == null ? "" : displayName(name);
    }

    /** Position of the selected track, in seconds. */
    public float position(){
        return ready && music != null ? music.getPosition() : 0f;
    }

    /** Length of the selected track, in seconds. */
    public float length(){
        return ready && music != null ? music.getLength() : 0f;
    }

    public float progress(){
        float length = length();
        return length <= 0f ? 0f : Mathf.clamp(position() / length);
    }

    /** Selects a track and starts it from the beginning. */
    public void play(int index){
        Seq<String> all = allTracks();
        if(headless || index < 0 || index >= all.size) return;

        stopVoice();
        selected = all.get(index);
        music = null;
        requested = ready = started = false;
        playing = true;
    }

    /** Plays or pauses the selected track; with the player off, starts the first track. */
    public void toggle(){
        if(headless) return;

        if(selected == null){
            play(0);
            return;
        }

        playing = !playing;
        if(started && music != null){
            music.pause(!playing);
        }
    }

    /** Turns the player off and gives the music back to the automatic tracks. */
    public void stop(){
        stopVoice();
        selected = null;
        playing = false;
        music = null;
        requested = ready = started = false;
    }

    public void next(){
        int size = allTracks().size;
        play(index() < 0 ? 0 : (index() + 1) % size);
    }

    public void prev(){
        int size = allTracks().size;
        play(index() < 0 ? size - 1 : (index() - 1 + size) % size);
    }

    /** Advances the player: resolves and decodes the selected track, then starts or re-volumes it. */
    public void update(){
        if(headless || selected == null) return;

        if(music == null){
            music = resolve(selected);
            if(music == null){
                //not available in this installation: leave the player off instead of stuck loading
                stop();
                return;
            }
            requested = ready = started = false;
        }

        if(!ready){
            if(!requested){
                requested = true;
                ready = requestDecode(music);
            }else if(isDecoded(music)){
                ready = true;
            }
            if(!ready) return;
        }

        if(playing && !started){
            started = true;
            music.setLooping(true);
            music.setVolume(volume());
            music.play();
        }else if(started){
            //live volume: the music slider keeps working while the track plays
            music.setVolume(volume());
        }
    }

    protected void stopVoice(){
        if(started && music != null){
            music.stop();
        }
        started = false;
    }

    /** Track name as shown on the monitor: "game3" -> "Game 3", "coldIronMaw" -> "Cold Iron Maw". */
    public static String displayName(String name){
        if(isExternal(name)){
            String file = name.substring(externalPrefix.length());
            int dot = file.lastIndexOf('.');
            return dot > 0 ? file.substring(0, dot) : file;
        }

        StringBuilder out = new StringBuilder(name.length() + 4);
        for(int i = 0; i < name.length(); i++){
            char c = name.charAt(i);
            if(i > 0){
                char prev = name.charAt(i - 1);
                boolean wordStart = (Character.isUpperCase(c) && !Character.isUpperCase(prev))
                    || (Character.isDigit(c) != Character.isDigit(prev));
                if(wordStart) out.append(' ');
            }
            out.append(i == 0 ? Character.toUpperCase(c) : c);
        }
        return out.toString();
    }

    //seams over the native calls, replaced in tests

    /** Resolves a track key to its Music asset. */
    protected @Nullable Music resolve(String name){
        if(isExternal(name)) return externalMusic.get(name);
        return SoundControl.findMusic(name);
    }

    /** Starts the background decode of a track; true when it is already usable. */
    protected boolean requestDecode(Music music){
        return MusicRegistry.request(music);
    }

    /** Whether a requested decode finished. */
    protected boolean isDecoded(Music music){
        return MusicRegistry.isReady(music);
    }

    /** Volume applied to the track: the music setting and the map's music rule. */
    protected float volume(){
        return Core.settings.getInt("musicvol") / 100f * Mathf.clamp(state.rules.musicVolume);
    }
}

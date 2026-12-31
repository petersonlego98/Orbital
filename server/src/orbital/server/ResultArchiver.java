package orbital.server;

import arc.*;
import arc.util.*;
import arc.util.serialization.Jval;
import orbital.Vars;
import orbital.net.events.EventStore;
import orbital.net.online.OnlineHolder;

import java.io.IOException;
import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;

/**
 * Saves the result of each match on the SSD: the events recorded during the match (a standalone
 * event log) and a small JSON summary. The server itself runs from RAM (tmpfs working directory);
 * this is the only thing written to the SSD during a match, and only when the match ends.
 *
 * <p>The target directory comes from {@code -Dorbital.results.dir} (default:
 * {@code ./results} under the working directory, which is RAM in the service setup).</p>
 */
public final class ResultArchiver{
    private static final String TAG = "[results]";
    private static final DateTimeFormatter stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
        .withZone(ZoneId.systemDefault());

    private boolean inMatch;
    private long startSeq;
    private long startTime;
    private String map = "unknown", mode = "unknown";

    /** Target directory on the SSD. */
    public static Path resultsDir(){
        String custom = System.getProperty("orbital.results.dir");
        if(custom != null && !custom.isEmpty()) return Path.of(custom);
        return Path.of(Core.files.local("results").absolutePath());
    }

    /** Called every frame by {@link ServerControl}; detects the start and the end of a match. */
    public void update(){
        boolean playing = Vars.state != null && Vars.state.isGame();
        if(playing && !inMatch){
            begin();
        }else if(!playing && inMatch){
            archive("end");
        }
    }

    private void begin(){
        EventStore store = OnlineHolder.store();
        inMatch = true;
        startTime = System.currentTimeMillis();
        startSeq = store == null ? 0 : store.nextSeq();
        map = Vars.state.map == null ? "unknown" : Vars.state.map.plainName();
        mode = modeOf();
        Log.info("@ match started on @ (@); events from seq @", TAG, map, mode, startSeq);
    }

    private static String modeOf(){
        var rules = Vars.state.rules;
        if(rules.modeName != null && !rules.modeName.isEmpty()) return rules.modeName;
        if(rules.attackMode) return "attack";
        if(rules.pvp) return "pvp";
        if(rules.infiniteResources) return "sandbox";
        return "survival";
    }

    /** Archives the current match now; also called on shutdown so an open match is not lost. */
    public void archive(String reason){
        if(!inMatch) return;
        inMatch = false;
        EventStore store = OnlineHolder.store();
        if(store == null){
            Log.warn("@ no event store; match result not archived", TAG);
            return;
        }
        long endSeq = store.nextSeq();
        long endTime = System.currentTimeMillis();
        if(endSeq <= startSeq){
            Log.info("@ match '@' had no events; nothing archived", TAG, map);
            return;
        }
        Path dir = resultsDir().resolve(stamp.format(Instant.ofEpochMilli(startTime)) + "-" + safe(map) + "-" + safe(mode));
        try{
            java.nio.file.Files.createDirectories(dir);
            Path log = dir.resolve("events.log");
            int count = store.writeTo(startSeq, log);
            if(count <= 0){
                java.nio.file.Files.deleteIfExists(log);
                Log.info("@ no events since seq @; nothing archived", TAG, startSeq);
                return;
            }
            Jval json = Jval.newObject();
            json.put("instance", System.getProperty("orbital.instance", "a"));
            json.put("map", map);
            json.put("mode", mode);
            json.put("startedAt", Instant.ofEpochMilli(startTime).toString());
            json.put("endedAt", Instant.ofEpochMilli(endTime).toString());
            json.put("durationSeconds", (endTime - startTime) / 1000L);
            json.put("firstSeq", startSeq);
            json.put("lastSeq", endSeq - 1);
            json.put("events", count);
            json.put("logFile", "events.log");
            json.put("logBytes", java.nio.file.Files.size(log));
            json.put("reason", reason);
            java.nio.file.Files.writeString(dir.resolve("result.json"), json.toString());
            Log.info("@ archived @ events (@ KB) to @", TAG, count, java.nio.file.Files.size(log) / 1024, dir);
        }catch(IOException e){
            Log.err("@ could not archive match: @", TAG, e.getMessage());
        }
    }

    private static String safe(String text){
        return text == null ? "unknown" : text.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}

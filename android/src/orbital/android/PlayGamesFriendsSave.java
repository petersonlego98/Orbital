package orbital.android;

import android.app.Activity;
import arc.Core;
import arc.util.Log;
import arc.util.Time;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.games.GamesClientStatusCodes;
import com.google.android.gms.games.PlayGames;
import com.google.android.gms.games.SnapshotsClient;
import com.google.android.gms.games.SnapshotsClient.DataOrConflict;
import com.google.android.gms.games.SnapshotsClient.SnapshotConflict;
import com.google.android.gms.games.snapshot.Snapshot;
import com.google.android.gms.games.snapshot.SnapshotContents;
import com.google.android.gms.games.snapshot.SnapshotMetadataChange;
import orbital.ui.Friends;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Keeps a copy of the HUD friend list in Play Games Saved Games, in its own small snapshot.
 *
 * <p>It is a separate snapshot on purpose: {@link PlayGamesCloudSave} replaces the whole Novidades
 * file with whichever side is newer, while the friend list has to be <i>merged</i> (a friend added
 * on the phone and another on the tablet must both survive). The payload is the text produced by
 * {@link Friends#exportCloud()}: one short line per friend and per removal, capped at
 * {@link Friends#maxCloudBytes}.</p>
 *
 * <p>Kept cheap:</p>
 * <ul>
 *   <li>one read after sign-in, then at most one every {@link #RESYNC_INTERVAL} on resume;</li>
 *   <li>a write only when the player edited the list (persisted dirty flag), sent when the app
 *       pauses, and only when the merged list really differs from what the cloud already holds;</li>
 *   <li>the snapshot is not even created while there is nothing to send.</li>
 * </ul>
 *
 * <p>The round trip open -> merge -> commit runs on the Play Games callback thread with the pure
 * functions of {@link Friends}, because the game thread stops while the app is paused, which is
 * exactly when the upload happens. Only the last step, applying the cloud list to the local one
 * and clearing the dirty flag, is posted to the game thread. If the process dies before that, the
 * flag is still set and the same merge runs again next time; merging twice changes nothing.</p>
 */
public class PlayGamesFriendsSave{
    private static final String TAG = "[GPGS-Friends]";
    private static final String SNAPSHOT = "orbital-friends";
    private static final int MAX_CONFLICTS = 5;
    /** Minimum interval between two cloud reads of the same process. */
    private static final long RESYNC_INTERVAL = 15 * 60 * 1000L;

    private final Activity activity;
    /** One round trip at a time; set on the game thread, released wherever the round trip ends. */
    private final AtomicBoolean busy = new AtomicBoolean();
    //game thread only
    private boolean checked;
    private long lastCheck;

    public PlayGamesFriendsSave(Activity activity){
        this.activity = activity;
    }

    /**
     * Another Play Games account signed in on this device. The pending edits belong to the
     * previous account: they are not uploaded to this one. The local list is kept, receives this
     * account's cloud list, and is only sent after the player edits it again.
     */
    public static void accountChanged(){
        Friends.clearCloudDirty();
    }

    /** Lets the next {@link #syncIfDue()} read the cloud again, e.g. after a sign-out. */
    public void reset(){
        checked = false;
    }

    /** Sign-in and resume: reads the cloud list unless it was read recently. Game thread only. */
    public void syncIfDue(){
        if(checked && Time.timeSinceMillis(lastCheck) < RESYNC_INTERVAL) return;
        start();
    }

    /** App pause: sends the list when the player edited it since the last upload. Game thread only. */
    public void uploadIfDirty(){
        if(!Friends.cloudDirty()) return;
        start();
    }

    private void start(){
        if(!busy.compareAndSet(false, true)) return;
        try{
            final String local = Friends.exportCloud();
            final boolean upload = Friends.cloudDirty();
            final int generation = Friends.cloudGeneration();
            //create the snapshot only when there is something to send
            PlayGames.getSnapshotsClient(activity)
                .open(SNAPSHOT, upload, SnapshotsClient.RESOLUTION_POLICY_MANUAL)
                .addOnSuccessListener(result -> handle(result, 0, local, upload, generation))
                .addOnFailureListener(e -> {
                    if(isNotFound(e)){
                        //no cloud list yet and nothing to send
                        finish(null, false, generation);
                    }else{
                        fail(e);
                    }
                });
        }catch(Throwable e){
            fail(e);
        }
    }

    private void handle(DataOrConflict<Snapshot> result, int conflicts, String local, boolean upload, int generation){
        try{
            if(result.isConflict()){
                resolve(result.getConflict(), conflicts + 1, local, upload, generation);
                return;
            }
            Snapshot snapshot = result.getData();
            if(snapshot == null){
                fail(new IllegalStateException("snapshot has no data"));
                return;
            }
            process(snapshot, local, upload, generation);
        }catch(Throwable e){
            fail(e);
        }
    }

    /** Two devices wrote the snapshot: the resolution is the merge of both, never one of the two. */
    private void resolve(SnapshotConflict conflict, int conflicts, String local, boolean upload, int generation) throws IOException{
        Snapshot server = conflict == null ? null : conflict.getSnapshot();
        Snapshot other = conflict == null ? null : conflict.getConflictingSnapshot();
        if(conflicts > MAX_CONFLICTS || server == null){
            fail(new IllegalStateException("snapshot conflict could not be resolved"));
            return;
        }
        String serverText = read(server), otherText = read(other);
        if(Friends.newerFormat(serverText) || Friends.newerFormat(otherText)){
            fail(new IllegalStateException("cloud friend list was written by a newer build"));
            return;
        }
        SnapshotContents contents = conflict.getResolutionSnapshotContents();
        byte[] merged = Friends.mergeEncoded(serverText, otherText).getBytes(StandardCharsets.UTF_8);
        if(merged.length > Friends.maxCloudBytes || !contents.writeBytes(merged)){
            throw new IOException("Could not store merged friend list within the snapshot limit");
        }
        PlayGames.getSnapshotsClient(activity)
            .resolveConflict(conflict.getConflictId(), server.getMetadata().getSnapshotId(), SnapshotMetadataChange.EMPTY_CHANGE, contents)
            .addOnSuccessListener(next -> handle(next, conflicts, local, upload, generation))
            .addOnFailureListener(this::fail);
    }

    private void process(Snapshot snapshot, String local, boolean upload, int generation) throws IOException{
        String remote = read(snapshot);
        if(Friends.newerFormat(remote)){
            //never rewrite a list this build cannot fully read
            Log.warn("@ Cloud friend list was written by a newer build; leaving it alone", TAG);
            close(snapshot);
            finish(null, false, generation);
            return;
        }

        String merged = Friends.mergeEncoded(remote, local);
        byte[] data = merged.getBytes(StandardCharsets.UTF_8);
        boolean fits = data.length <= Friends.maxCloudBytes;
        if(upload && !fits) Log.warn("@ Friend list is too large for the cloud (@ bytes), keeping it local", TAG, data.length);

        if(!upload || !fits || Friends.sameStructure(merged, remote)){
            //nothing to write: either this was a read, or the cloud already holds every local edit
            close(snapshot);
            finish(remote, upload && fits, generation);
            return;
        }

        if(!snapshot.getSnapshotContents().writeBytes(data)){
            close(snapshot);
            throw new IOException("Could not write friend list snapshot");
        }
        SnapshotMetadataChange metadata = new SnapshotMetadataChange.Builder()
            .setDescription("Orbital - friends")
            .build();
        PlayGames.getSnapshotsClient(activity).commitAndClose(snapshot, metadata)
            .addOnSuccessListener(meta -> {
                Log.info("@ Uploaded @ bytes of friend list", TAG, data.length);
                finish(remote, true, generation);
            })
            .addOnFailureListener(this::fail);
    }

    /** @return the snapshot text; empty for a snapshot that was just created or is missing. */
    private static String read(Snapshot snapshot) throws IOException{
        if(snapshot == null) return "";
        byte[] data = snapshot.getSnapshotContents().readFully();
        return data == null ? "" : new String(data, StandardCharsets.UTF_8);
    }

    /**
     * Ends a round trip on the game thread: the cloud list is merged into the local one, and the
     * dirty flag is cleared when the cloud received the edits and no newer edit was made meanwhile.
     */
    private void finish(String remote, boolean sent, int generation){
        Core.app.post(() -> {
            try{
                if(remote != null && Friends.mergeCloud(remote)){
                    Log.info("@ Friend list updated from the cloud", TAG);
                }
                if(sent && Friends.cloudGeneration() == generation) Friends.clearCloudDirty();
                checked = true;
                lastCheck = Time.millis();
            }catch(Throwable e){
                Log.err("@ Could not apply the cloud friend list: @", TAG, e.getMessage());
            }finally{
                busy.set(false);
            }
        });
    }

    /** A failed round trip changes nothing: the dirty flag stays set and the next pause or sign-in tries again. */
    private void fail(Throwable e){
        busy.set(false);
        Log.warn("@ Friend list sync failed, will retry later: @", TAG, e == null ? "unknown" : e.getMessage());
    }

    private static boolean isNotFound(Throwable e){
        return e instanceof ApiException
            && ((ApiException)e).getStatusCode() == GamesClientStatusCodes.SNAPSHOT_NOT_FOUND;
    }

    private void close(Snapshot snapshot){
        try{
            PlayGames.getSnapshotsClient(activity).discardAndClose(snapshot);
        }catch(Throwable ignored){
        }
    }
}

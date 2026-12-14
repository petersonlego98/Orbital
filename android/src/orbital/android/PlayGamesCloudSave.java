package orbital.android;

import android.app.Activity;
import arc.Core;
import arc.func.Cons;
import arc.util.Log;
import arc.util.Time;
import arc.util.Timer;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.games.GamesClientStatusCodes;
import com.google.android.gms.games.PlayGames;
import com.google.android.gms.games.SnapshotsClient;
import com.google.android.gms.games.SnapshotsClient.DataOrConflict;
import com.google.android.gms.games.SnapshotsClient.SnapshotConflict;
import com.google.android.gms.games.snapshot.Snapshot;
import com.google.android.gms.games.snapshot.SnapshotMetadataChange;
import orbital.game.NovidadesSave;

/**
 * Play Games Saved Games (Snapshots) integration for the Android build.
 *
 * <p>This class handles Novidades. {@link PlayGamesCampaignSave} handles campaign snapshots
 * separately. The Novidades snapshot is a single JSON file written by {@link NovidadesSave}
 * outside the campaign save directory, so it never appears as a save slot and never mixes with a
 * campaign backup.</p>
 *
 * <p>The direction is decided by what changed since the last synchronization, not by file write
 * times: a download rewrites the local file, so its write time says nothing about who is newer.
 * The timestamp of the last snapshot this device synchronized is kept in {@link #KEY_SYNCED}, and
 * {@link #KEY_DIRTY} records a local change the cloud has not received yet. A cloud snapshot that
 * moved past the last synchronized one is downloaded when there is no local change; a local
 * change is uploaded when the cloud did not move. Only when both sides changed is the write time
 * of the local file compared with the snapshot.</p>
 *
 * <p>A Novidades session that is already running keeps its own configuration in memory: a restore
 * that arrives mid-session does not rebuild the hull under the player, and the session that ends
 * last is the one that reaches the cloud.</p>
 */
public class PlayGamesCloudSave{
    private static final String TAG = "[GPGS-Save]";
    private static final String SNAPSHOT = "orbital-novidades";
    /** Documented limit of the Play Games binary snapshot data. */
    private static final int FALLBACK_MAX_DATA = 3_000_000;
    private static final int MAX_RETRIES = 5;
    private static final float UPLOAD_COOLDOWN = 2f;
    private static final float MAX_RETRY_DELAY = 60f;
    private static final int MAX_UPLOAD_FAILURES = 6;
    /** Minimum interval between two cloud checks of the same process (e.g. on every resume). */
    private static final long RESYNC_INTERVAL = 5 * 60 * 1000L;

    /** Last-modified timestamp of the snapshot this device last downloaded or committed. */
    static final String KEY_SYNCED = "pgs-novidades-upload";
    /** A local change that has not reached the cloud yet. Survives a process kill. */
    static final String KEY_DIRTY = "pgs-novidades-dirty";
    /** The local file belongs to another Play Games account: it is never uploaded to this one. */
    static final String KEY_FOREIGN = "pgs-novidades-foreign";

    /** Bumped by every local save, so an upload only clears the flag of what it actually sent. */
    private static int saveGeneration;

    //All state below is touched only on the game thread: every Task callback is posted there.
    private final Activity activity;
    private boolean uploading;
    private boolean pending;
    private boolean retryScheduled;
    private boolean syncing;
    private boolean synced;
    private long lastSync;
    private int failures;
    private int maxData = FALLBACK_MAX_DATA;
    private long nextUpload;

    public PlayGamesCloudSave(Activity activity){
        this.activity = activity;
        //The SDK knows the limit configured for this game: ask it instead of trusting a number.
        try{
            PlayGames.getSnapshotsClient(activity).getMaxDataSize()
                .addOnSuccessListener(size -> Core.app.post(() -> {
                    if(size != null && size > 0) maxData = size;
                }))
                .addOnFailureListener(e -> Log.warn("@ Could not read the snapshot size limit: @", TAG, e.getMessage()));
        }catch(Throwable e){
            Log.warn("@ Could not read the snapshot size limit: @", TAG, e.getMessage());
        }
    }

    /** Records a local change that must reach the cloud. Called on the game thread by every local save. */
    public static void markDirty(){
        saveGeneration++;
        Core.settings.put(KEY_DIRTY, true);
        //a configuration the player saved is the player's own, whatever came before it
        Core.settings.put(KEY_FOREIGN, false);
    }

    /**
     * Forgets the synchronization state after the Play Games account changed. The local file
     * belongs to the previous account: it is replaced by this account's snapshot and never
     * uploaded to it.
     */
    public static void accountChanged(){
        Core.settings.put(KEY_SYNCED, "0");
        Core.settings.put(KEY_DIRTY, false);
        Core.settings.put(KEY_FOREIGN, true);
    }

    /** Lets the next {@link #syncIfDue()} check the cloud again, e.g. after a sign-out. */
    public void reset(){
        synced = false;
        pending = false;
    }

    private static long syncedTimestamp(){
        try{
            return Long.parseLong(Core.settings.getString(KEY_SYNCED, "0"));
        }catch(Throwable e){
            return 0L;
        }
    }

    /** @return whether the local configuration has a change the cloud has not received yet. */
    private static boolean localChanged(){
        if(Core.settings.getBool(KEY_FOREIGN, false)) return false;
        //a device that never synchronized treats an existing local file as its own change
        return Core.settings.getBool(KEY_DIRTY, false) || (syncedTimestamp() == 0L && NovidadesSave.exists());
    }

    /** Checks the cloud unless it was checked recently or a check is already running. */
    public void syncIfDue(){
        if(syncing) return;
        if(synced && Time.timeSinceMillis(lastSync) < RESYNC_INTERVAL) return;
        sync();
    }

    /**
     * Brings the cloud and the local configuration in sync: a snapshot that moved past the last
     * synchronized one is downloaded, and a local change is uploaded when the cloud did not move.
     */
    public void sync(){
        if(syncing) return;
        syncing = true;
        open(false, 0, snapshot -> {
            long remote = snapshot.getMetadata().getLastModifiedTimestamp();
            boolean changed = localChanged();
            //equality, not order: the timestamp comes from the clock of whichever device committed it
            if(remote == syncedTimestamp()){
                //the cloud did not move since this device last synchronized
                finishSync();
                if(changed){
                    Log.info("@ Cloud unchanged since the last sync, uploading the local change", TAG);
                    closeThen(snapshot, () -> upload(true));
                }else{
                    close(snapshot);
                    resumePending();
                }
                return;
            }
            if(changed && NovidadesSave.lastModified() > remote){
                //both sides changed since the last sync: keep the one written last
                Log.info("@ Cloud and local configuration both changed; the local one is newer", TAG);
                finishSync();
                closeThen(snapshot, () -> upload(true));
                return;
            }
            if(changed){
                Log.info("@ Cloud and local configuration both changed; the cloud one is newer (local kept as backup)", TAG);
            }

            byte[] data;
            try{
                data = snapshot.getSnapshotContents().readFully();
            }catch(Throwable e){
                Log.err("@ Could not read cloud snapshot: @", TAG, e.getMessage());
                close(snapshot);
                syncing = false;
                return;
            }
            close(snapshot);
            finishSync();
            if(data == null) return;

            if(!NovidadesSave.write(data)){
                Log.err("@ Cloud configuration was rejected, keeping the local one", TAG);
                return;
            }
            Core.settings.put(KEY_SYNCED, Long.toString(remote));
            Core.settings.put(KEY_DIRTY, false);
            Core.settings.put(KEY_FOREIGN, false);
            resumePending();
        }, e -> {
            if(!isNotFound(e)){
                //a transient failure says nothing about the cloud: never overwrite it blindly, and
                //leave the check undone so the next resume or sign-in tries again
                syncing = false;
                Log.warn("@ Could not check the cloud save, will retry later: @", TAG, e.getMessage());
                return;
            }
            finishSync();
            if(localChanged()){
                Log.info("@ No cloud save yet, uploading the local configuration", TAG);
                upload(true);
            }else{
                Log.info("@ No cloud save to restore", TAG);
            }
        });
    }

    private void finishSync(){
        syncing = false;
        synced = true;
        lastSync = Time.millis();
    }

    /** Sends a change that was saved while the cloud check was running. */
    private void resumePending(){
        if(pending){
            pending = false;
            upload();
        }
    }

    private static boolean isNotFound(Throwable e){
        return e instanceof ApiException
            && ((ApiException)e).getStatusCode() == GamesClientStatusCodes.SNAPSHOT_NOT_FOUND;
    }

    /** Uploads the current Novidades configuration when it has a local change. Debounced; game thread only. */
    public void upload(){
        upload(false);
    }

    /**
     * @param checked whether the caller already compared the cloud with the last synchronized
     * snapshot. Otherwise a cloud that moved since then is handed to {@link #sync()} instead of
     * being overwritten.
     */
    private void upload(boolean checked){
        if(!localChanged()){
            pending = false;
            return;
        }
        if(uploading || syncing){
            //remember the change, so the newest configuration is never dropped
            pending = true;
            return;
        }
        long wait = nextUpload - Time.millis();
        if(wait > 0){
            //the cooldown has not expired yet: retry when it does
            pending = true;
            scheduleRetry(wait / 1000f);
            return;
        }

        byte[] data = pack();
        if(data == null) return;

        int generation = saveGeneration;
        pending = false;
        uploading = true;
        nextUpload = Time.millis() + (long)(UPLOAD_COOLDOWN * 1000f);

        open(true, 0, snapshot -> {
            long last = syncedTimestamp();
            if(!checked && last != 0L && snapshot.getMetadata().getLastModifiedTimestamp() != last){
                //another device wrote since this one last synchronized: let sync() decide
                uploading = false;
                //nothing was sent: the cooldown armed above would push sync()'s upload(true) into an
                //unchecked retry that comes straight back here, forever
                nextUpload = 0;
                Log.info("@ Cloud changed since the last sync, checking it before uploading", TAG);
                closeThen(snapshot, this::sync);
                return;
            }
            try{
                snapshot.getSnapshotContents().writeBytes(data);
                SnapshotMetadataChange metadata = new SnapshotMetadataChange.Builder()
                    .setDescription("Orbital - Novidades v" + NovidadesSave.version)
                    .build();
                PlayGames.getSnapshotsClient(activity).commitAndClose(snapshot, metadata)
                    .addOnSuccessListener(meta -> Core.app.post(() -> {
                        uploading = false;
                        failures = 0;
                        Core.settings.put(KEY_SYNCED, Long.toString(meta.getLastModifiedTimestamp()));
                        //a save made while the upload ran is still unsent: keep its flag
                        if(generation == saveGeneration) Core.settings.put(KEY_DIRTY, false);
                        Log.info("@ Uploaded @ bytes of Novidades configuration", TAG, data.length);
                        if(pending) scheduleRetry(UPLOAD_COOLDOWN);
                    }))
                    .addOnFailureListener(e -> Core.app.post(() -> {
                        uploading = false;
                        Log.err("@ Upload failed: @", TAG, e.getMessage());
                        retryLater();
                    }));
            }catch(Throwable e){
                uploading = false;
                Log.err("@ Could not write snapshot: @", TAG, e.getMessage());
                close(snapshot);
                retryLater();
            }
        }, e -> {
            uploading = false;
            Log.err("@ Could not open snapshot for upload: @", TAG, e.getMessage());
            retryLater();
        });
    }

    /** Retries a failed upload with a growing delay; after that the dirty flag waits for the next sync. */
    private void retryLater(){
        failures++;
        if(failures > MAX_UPLOAD_FAILURES){
            Log.warn("@ Upload keeps failing; it will be sent on the next sync", TAG);
            failures = 0;
            pending = false;
            synced = false;
            return;
        }
        pending = true;
        scheduleRetry(Math.min(UPLOAD_COOLDOWN * (1 << failures), MAX_RETRY_DELAY));
    }

    /** Runs a pending upload later. Arc timers run their tasks on the game thread. */
    private void scheduleRetry(float delay){
        if(retryScheduled) return;
        retryScheduled = true;
        Timer.schedule(() -> {
            retryScheduled = false;
            if(pending) upload();
        }, delay);
    }

    /**
     * Opens the snapshot, resolving conflicts by the most recently modified version. The
     * callbacks always run on the game thread, where the rest of this class lives.
     */
    private void open(boolean create, int retries, Cons<Snapshot> onSuccess, Cons<Throwable> onError){
        SnapshotsClient client;
        try{
            client = PlayGames.getSnapshotsClient(activity);
        }catch(Throwable e){
            onError.get(e);
            return;
        }

        client.open(SNAPSHOT, create, SnapshotsClient.RESOLUTION_POLICY_MOST_RECENTLY_MODIFIED)
            .addOnFailureListener(e -> Core.app.post(() -> onError.get(e)))
            .addOnSuccessListener(result -> Core.app.post(() -> handle(result, retries, onSuccess, onError)));
    }

    private void handle(DataOrConflict<Snapshot> result, int retries, Cons<Snapshot> onSuccess, Cons<Throwable> onError){
        if(result.getData() != null){
            onSuccess.get(result.getData());
            return;
        }
        if(!result.isConflict()){
            onError.get(new IllegalStateException("snapshot has no data"));
            return;
        }
        resolve(result.getConflict(), retries + 1, onSuccess, onError);
    }

    private void resolve(SnapshotConflict conflict, int retries, Cons<Snapshot> onSuccess, Cons<Throwable> onError){
        if(retries >= MAX_RETRIES){
            onError.get(new IllegalStateException("snapshot conflict limit reached"));
            return;
        }
        Snapshot server = conflict.getSnapshot();
        Snapshot local = conflict.getConflictingSnapshot();
        long serverTime = server == null ? Long.MIN_VALUE : server.getMetadata().getLastModifiedTimestamp();
        long localTime = local == null ? Long.MIN_VALUE : local.getMetadata().getLastModifiedTimestamp();
        Snapshot newest = localTime > serverTime ? local : server;
        if(newest == null){
            onError.get(new IllegalStateException("both conflicting snapshots were empty"));
            return;
        }

        //resolveConflict already returns the resolved snapshot opened (or a newer conflict): use
        //it instead of opening the file again over a snapshot that would stay open
        PlayGames.getSnapshotsClient(activity).resolveConflict(conflict.getConflictId(), newest)
            .addOnFailureListener(e -> Core.app.post(() -> onError.get(e)))
            .addOnSuccessListener(result -> Core.app.post(() -> handle(result, retries, onSuccess, onError)));
    }

    private void close(Snapshot snapshot){
        try{
            PlayGames.getSnapshotsClient(activity).discardAndClose(snapshot);
        }catch(Throwable ignored){
        }
    }

    /** Closes the snapshot and only then runs the next step, so it never reopens a file still open. */
    private void closeThen(Snapshot snapshot, Runnable next){
        try{
            PlayGames.getSnapshotsClient(activity).discardAndClose(snapshot)
                .addOnCompleteListener(task -> Core.app.post(next));
        }catch(Throwable e){
            next.run();
        }
    }

    private byte[] pack(){
        //NovidadesSave.read() only returns a configuration this build understands: a file from a
        //newer build is refused instead of poisoning the cloud for the older devices.
        byte[] data = NovidadesSave.read();
        if(data == null) return null;
        if(data.length > maxData){
            Log.warn("@ Novidades configuration is too large (@ bytes), skipping upload", TAG, data.length);
            return null;
        }
        return data;
    }
}

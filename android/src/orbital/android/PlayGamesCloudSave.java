package orbital.android;

import android.app.Activity;
import arc.Core;
import arc.func.Cons;
import arc.util.Log;
import arc.util.Time;
import arc.util.Timer;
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
 * <p>Only the "Novidades" session configuration is synchronized. Campaign saves are deliberately
 * excluded: they stay local. The snapshot is a single JSON file written by {@link NovidadesSave}
 * outside the campaign save directory, so it never appears as a save slot and never mixes with a
 * campaign backup.</p>
 *
 * <p>The two directions follow the same rule, "the most recent version wins": the cloud snapshot
 * replaces the local file when the snapshot is newer, and the local file is uploaded when it is
 * newer. The comparison uses the write time of the local file against the last-modified timestamp
 * of the snapshot.</p>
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

    private final Activity activity;
    private boolean uploading;
    private boolean pending;
    private boolean retryScheduled;
    private int maxData = FALLBACK_MAX_DATA;
    private long nextUpload;

    public PlayGamesCloudSave(Activity activity){
        this.activity = activity;
        //The SDK knows the limit configured for this game: ask it instead of trusting a number.
        try{
            PlayGames.getSnapshotsClient(activity).getMaxDataSize()
                .addOnSuccessListener(size -> {
                    if(size != null && size > 0) maxData = size;
                })
                .addOnFailureListener(e -> Log.warn("@ Could not read the snapshot size limit: @", TAG, e.getMessage()));
        }catch(Throwable e){
            Log.warn("@ Could not read the snapshot size limit: @", TAG, e.getMessage());
        }
    }

    /**
     * Brings the cloud and the local configuration in sync. The newer side wins: a cloud snapshot
     * newer than the local file is written to disk, and a local file newer than the cloud is
     * uploaded.
     */
    public void sync(){
        long local = NovidadesSave.lastModified();
        open(false, 0, snapshot -> {
            long remote = snapshot.getMetadata().getLastModifiedTimestamp();
            if(remote <= local){
                //the local file is the most recent version: it is the one that must reach the cloud
                Log.info("@ Local configuration is the newest (@ bytes)", TAG, local);
                close(snapshot);
                upload();
                return;
            }

            byte[] data;
            try{
                data = snapshot.getSnapshotContents().readFully();
            }catch(Throwable e){
                Log.err("@ Could not read cloud snapshot: @", TAG, e.getMessage());
                close(snapshot);
                return;
            }
            close(snapshot);
            if(data == null) return;

            long timestamp = remote;
            Core.app.post(() -> {
                if(!NovidadesSave.write(data)){
                    Log.err("@ Cloud configuration was rejected, keeping the local one", TAG);
                    return;
                }
                Core.settings.put("pgs-novidades-upload", Long.toString(timestamp));
            });
        }, e -> {
            //there is no snapshot in the cloud yet: the local configuration is the only one
            Log.info("@ No cloud save to restore: @", TAG, e.getMessage());
            upload();
        });
    }

    /** Uploads the current Novidades configuration. Debounced and safe to call from any thread. */
    public void upload(){
        if(uploading || Time.millis() < nextUpload){
            //an upload is running or the cooldown has not expired yet: remember the change, so the
            //newest configuration is never dropped.
            pending = true;
            return;
        }

        byte[] data = pack();
        if(data == null) return;

        pending = false;
        uploading = true;
        nextUpload = Time.millis() + (long)(UPLOAD_COOLDOWN * 1000f);

        open(true, 0, snapshot -> {
            try{
                snapshot.getSnapshotContents().writeBytes(data);
                SnapshotMetadataChange metadata = new SnapshotMetadataChange.Builder()
                    .setDescription("Orbital - Novidades v" + NovidadesSave.version)
                    .build();
                PlayGames.getSnapshotsClient(activity).commitAndClose(snapshot, metadata)
                    .addOnSuccessListener(meta -> {
                        uploading = false;
                        Core.settings.put("pgs-novidades-upload", Long.toString(meta.getLastModifiedTimestamp()));
                        Log.info("@ Uploaded @ bytes of Novidades configuration", TAG, data.length);
                        schedulePending();
                    })
                    .addOnFailureListener(e -> {
                        uploading = false;
                        Log.err("@ Upload failed: @", TAG, e.getMessage());
                        schedulePending();
                    });
            }catch(Throwable e){
                uploading = false;
                Log.err("@ Could not write snapshot: @", TAG, e.getMessage());
                close(snapshot);
                schedulePending();
            }
        }, e -> {
            uploading = false;
            Log.err("@ Could not open snapshot for upload: @", TAG, e.getMessage());
            schedulePending();
        });
    }

    /** Retries a pending upload after the cooldown, so no configuration is silently lost. */
    private void schedulePending(){
        if(!pending || retryScheduled) return;
        pending = false;
        retryScheduled = true;
        Timer.schedule(() -> {
            retryScheduled = false;
            upload();
        }, UPLOAD_COOLDOWN);
    }

    /** Opens the snapshot, resolving conflicts by the most recently modified version. */
    private void open(boolean create, int retries, Cons<Snapshot> onSuccess, Cons<Throwable> onError){
        if(retries >= MAX_RETRIES){
            onError.get(new IllegalStateException("snapshot conflict limit reached"));
            return;
        }

        SnapshotsClient client;
        try{
            client = PlayGames.getSnapshotsClient(activity);
        }catch(Throwable e){
            onError.get(e);
            return;
        }

        int attempt = retries;
        client.open(SNAPSHOT, create, SnapshotsClient.RESOLUTION_POLICY_MOST_RECENTLY_MODIFIED)
            .addOnFailureListener(e -> onError.get(e))
            .addOnSuccessListener(result -> {
                if(result.getData() != null){
                    onSuccess.get(result.getData());
                    return;
                }
                if(!result.isConflict()){
                    onError.get(new IllegalStateException("snapshot has no data"));
                    return;
                }
                resolve(result.getConflict(), attempt + 1, onSuccess, onError);
            });
    }

    private void resolve(SnapshotConflict conflict, int retries, Cons<Snapshot> onSuccess, Cons<Throwable> onError){
        Snapshot server = conflict.getSnapshot();
        Snapshot local = conflict.getConflictingSnapshot();
        long serverTime = server == null ? Long.MIN_VALUE : server.getMetadata().getLastModifiedTimestamp();
        long localTime = local == null ? Long.MIN_VALUE : local.getMetadata().getLastModifiedTimestamp();
        Snapshot newest = localTime > serverTime ? local : server;
        if(newest == null){
            onError.get(new IllegalStateException("both conflicting snapshots were empty"));
            return;
        }

        PlayGames.getSnapshotsClient(activity).resolveConflict(conflict.getConflictId(), newest)
            .addOnFailureListener(e -> onError.get(e))
            .addOnSuccessListener(result -> open(false, retries, onSuccess, onError));
    }

    private void close(Snapshot snapshot){
        try{
            PlayGames.getSnapshotsClient(activity).discardAndClose(snapshot);
        }catch(Throwable ignored){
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

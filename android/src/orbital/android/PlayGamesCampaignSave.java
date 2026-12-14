package orbital.android;

import android.app.Activity;
import arc.Core;
import arc.util.Log;
import com.google.android.gms.games.PlayGames;
import com.google.android.gms.games.SnapshotsClient;
import com.google.android.gms.tasks.*;
import orbital.game.cloud.*;
import java.util.*;
import java.util.concurrent.*;

import static orbital.Vars.*;

/** One serialized worker per verified account. Network waits never block the render or Android UI thread. */
final class PlayGamesCampaignSave{
    private static final String owner = "pgs-campaign-owner";
    private final Activity activity;
    private final String playerId;
    final Set<String> skipped = new HashSet<>();
    private volatile boolean active = true;
    private boolean running, pending, pendingFull;
    private long lastRead;
    private SnapshotsClient snapshots;
    private int maxBytes;

    PlayGamesCampaignSave(Activity activity, String playerId){
        this.activity = activity;
        this.playerId = playerId;
    }

    static void rememberOwner(String previous){
        if(!previous.isEmpty() && !Core.settings.has(owner)) Core.settings.put(owner, previous);
    }

    boolean matches(String id){
        return active && playerId.equals(id);
    }

    void stop(){
        active = false;
    }

    //Called only on the game thread. Never associate an existing campaign with a different account.
    void request(boolean full){
        if(!active || control == null || control.saves == null || net.client()) return;
        String bound = Core.settings.getString(owner, "");
        if(!bound.isEmpty() && !bound.equals(playerId)){
            active = false;
            Log.warn("[GPGS-Campaign] Local campaign belongs to a different account");
            if(ui != null) ui.showInfo(Core.bundle.get("campaign.cloud.account"));
            return;
        }
        if(running){
            pending = true;
            pendingFull |= full;
            return;
        }
        running = true;
        Thread worker = new Thread(() -> run(full), "Play Games campaign");
        worker.setDaemon(true);
        worker.start();
    }

    void resume(){
        request(System.currentTimeMillis() - lastRead > 60000L);
    }

    void check(){
        if(!active || activity.isFinishing() || activity.isDestroyed()) throw new CancellationException();
    }

    <T> T game(Callable<T> job) throws Exception{
        check();
        FutureTask<T> result = new FutureTask<>(() -> {
            check();
            if(net.client()) throw new CancellationException();
            return job.call();
        });
        Core.app.post(result);
        try{
            return result.get(45, TimeUnit.SECONDS);
        }finally{
            result.cancel(false);
        }
    }

    <T> T await(Task<T> task) throws Exception{
        T result = Tasks.await(task, 45, TimeUnit.SECONDS);
        check();
        return result;
    }

    void verify() throws Exception{
        check();
        if(!playerId.equals(await(PlayGames.getPlayersClient(activity).getCurrentPlayerId()))){
            active = false;
            throw new CancellationException();
        }
    }

    private void run(boolean full){
        boolean read = false;
        try{
            verify();
            game(() -> {
                if(!Core.settings.has(owner)){
                    Core.settings.put(owner, playerId);
                    Core.settings.forceSave();
                }
                return null;
            });
            snapshots = PlayGames.getSnapshotsClient(activity);
            Set<String> names = new HashSet<>();
            if(full){
                var metadata = await(snapshots.load(true)).get();
                if(metadata == null) throw new IllegalStateException("Missing campaign index");
                try{
                    for(int i = 0; i < metadata.getCount(); i++) names.add(metadata.get(i).getUniqueName());
                }finally{
                    metadata.release();
                }
                read = true;
            }
            var slots = game(() -> CampaignStore.slots(names, full ? null : state.rules.sector));
            for(var slot : slots){
                check();
                try{
                    var local = game(slot::capture);
                    if(!full && (local == null || local.hash.equals(game(slot::base)))) continue;
                    if(local == null && !names.contains(slot.key)) continue;
                    if(maxBytes <= 0) maxBytes = Math.min(CampaignPacket.limit, await(snapshots.getMaxDataSize()));
                    new CampaignSync(this, snapshots, slot, maxBytes).sync(local);
                }catch(CancellationException e){
                    throw e;
                }catch(Exception e){
                    read = false;
                    Log.warn("[GPGS-Campaign] Deferred @: @", slot.key, e.toString());
                }
            }
        }catch(CancellationException ignored){
        }catch(Exception e){
            Log.warn("[GPGS-Campaign] Sync deferred: @", e.toString());
        }finally{
            boolean completed = read;
            Core.app.post(() -> {
                running = false;
                if(completed) lastRead = System.currentTimeMillis();
                if(active && pending){
                    boolean next = pendingFull;
                    pending = pendingFull = false;
                    request(next);
                }
            });
        }
    }
}

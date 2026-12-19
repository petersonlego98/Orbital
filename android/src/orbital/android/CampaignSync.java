package orbital.android;

import arc.Core;
import arc.util.Log;
import com.google.android.gms.games.SnapshotsClient;
import com.google.android.gms.games.snapshot.*;
import orbital.game.cloud.*;
import java.io.*;
import java.util.Objects;

import static orbital.Vars.*;
import static orbital.game.cloud.CampaignPacket.Action.*;

/** Reconcile one snapshot. Never infer progress from the clock or add two inventories. */
final class CampaignSync{
    private final PlayGamesCampaignSave session;
    private final SnapshotsClient client;
    private final CampaignStore slot;
    private final int limit;

    CampaignSync(PlayGamesCampaignSave session, SnapshotsClient client, CampaignStore slot, int limit){
        this.session = session;
        this.client = client;
        this.slot = slot;
        this.limit = limit;
    }

    private static String hash(CampaignPacket packet){
        return packet == null ? null : packet.hash;
    }

    private boolean menu() throws Exception{
        return session.game(() -> state.isMenu() && !net.active());
    }

    private byte[] checked(CampaignPacket packet) throws Exception{
        session.game(() -> slot.validate(packet));
        byte[] data = packet.encode();
        if(data.length > limit) throw new IOException("Snapshot exceeds Play Games limit: " + data.length);
        return data;
    }

    private CampaignPacket read(Snapshot snapshot) throws Exception{
        if(snapshot == null) throw new IOException("Missing snapshot");
        byte[] bytes = snapshot.getSnapshotContents().readFully();
        if(bytes == null || bytes.length == 0) return null;
        CampaignPacket packet = CampaignPacket.decode(slot.key, bytes);
        session.game(() -> slot.validate(packet));
        return packet;
    }

    void sync(CampaignPacket local) throws Exception{
        String selectedHash = null;
        var result = session.await(client.open(slot.key, local != null, SnapshotsClient.RESOLUTION_POLICY_MANUAL));
        for(int retries = 0; result.isConflict(); retries++){
            var conflict = result.getConflict();
            Snapshot a = conflict.getSnapshot(), b = conflict.getConflictingSnapshot();
            boolean resolved = false;
            try{
                if(retries >= 4 || !menu()) return;
                CampaignPacket left = read(a), right = read(b);
                if(left == null || right == null) throw new IOException("Empty conflict version");
                CampaignBackup.keep(left);
                CampaignBackup.keep(right);
                CampaignPacket winner;
                String base = session.game(slot::base);
                if(slot.key.equals(CampaignProfile.unlocks)) winner = session.game(() -> CampaignProfile.union(left, right));
                else if(left.hash.equals(right.hash) || right.hash.equals(base)) winner = left;
                else if(left.hash.equals(base)) winner = right;
                else{
                    winner = CampaignChoice.chooseSecond(session, slot, left, right, true) ? right : left;
                    CampaignPacket rejected = winner == left ? right : left;
                    if(selectedHash != null || rejected.hash.equals(hash(local))) selectedHash = winner.hash;
                }
                session.verify();
                var contents = conflict.getResolutionSnapshotContents();
                if(!contents.writeBytes(checked(winner))) throw new IOException("Failed to write resolution");
                result = session.await(client.resolveConflict(conflict.getConflictId(), a.getMetadata().getSnapshotId(),
                    SnapshotMetadataChange.EMPTY_CHANGE, contents));
                resolved = true;
            }finally{
                if(!resolved){
                    close(a);
                    close(b);
                }
            }
        }

        Snapshot snapshot = result.getData();
        boolean committed = false;
        try{
            CampaignPacket remote = read(snapshot);
            String base = session.game(slot::base);
            var action = CampaignPacket.decide(base, hash(local), hash(remote), session.game(slot::deleted));
            // A retry may have introduced a third version. Do not silently accept
            // a different balance than the one the player actually selected.
            if(selectedHash != null && remote != null && action != nothing){
                action = remote.hash.equals(selectedHash) ? restore : conflict;
            }
            if(action == nothing){
                if(local != null && !local.hash.equals(base)) mark(local);
                return;
            }

            CampaignPacket outgoing = local;
            if(slot.key.equals(CampaignProfile.unlocks) && remote != null && local != null){
                if(!menu()) return;
                CampaignPacket merged = session.game(() -> CampaignProfile.union(local, remote));
                if(!merged.hash.equals(local.hash)) apply(local, merged);
                if(merged.hash.equals(remote.hash)){
                    mark(merged);
                    return;
                }
                outgoing = merged;
            }else if(action != upload){
                if(!menu()) return;
                if(action == askRestore){
                    if(session.skipped.contains(remote.hash)) return;
                    if(!CampaignChoice.chooseSecond(session, slot, null, remote, false)){
                        session.skipped.add(remote.hash);
                        return;
                    }
                    action = restore;
                }else if(action == conflict){
                    action = CampaignChoice.chooseSecond(session, slot, local, remote, false) ? restore : upload;
                }
                if(action == restore){
                    apply(local, remote);
                    mark(remote);
                    Log.info("[GPGS-Campaign] Restored @", slot.key);
                    return;
                }
            }

            //Retain a recoverable copy of the losing cloud version on a divergent edit.
            if(remote != null && !remote.hash.equals(base)) CampaignBackup.keep(remote);
            byte[] data = checked(outgoing);
            session.verify();
            if(!Objects.equals(hash(outgoing), session.game(() -> hash(slot.capture())))) return;
            if(!snapshot.getSnapshotContents().writeBytes(data)) throw new IOException("Snapshot write failed");
            var metadata = new SnapshotMetadataChange.Builder().setDescription("Orbital - " + slot.key).build();
            session.await(client.commitAndClose(snapshot, metadata));
            committed = true;
            mark(outgoing);
            Log.info("[GPGS-Campaign] Uploaded @ (@ bytes)", slot.key, data.length);
        }finally{
            if(!committed) close(snapshot);
        }
    }

    private void apply(CampaignPacket original, CampaignPacket remote) throws Exception{
        CampaignBackup.keep(original);
        session.verify();
        session.game(() -> {
            if(!Objects.equals(hash(original), hash(slot.capture()))) throw new IOException("Local data changed");
            slot.restore(remote);
            return null;
        });
    }

    private void mark(CampaignPacket packet) throws Exception{
        session.game(() -> {
            slot.synced(packet.hash);
            Core.settings.manualSave();
            return null;
        });
    }

    private void close(Snapshot snapshot){
        if(snapshot != null) client.discardAndClose(snapshot);
    }
}

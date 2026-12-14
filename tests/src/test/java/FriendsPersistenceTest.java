import arc.files.Fi;
import orbital.service.CloudSyncService;
import orbital.ui.Friends;
import orbital.ui.Friends.Friend;
import orbital.ui.Friends.State;
import org.junit.jupiter.api.*;

import java.io.File;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The friend list merge (local file <-> Play Games copy) and the local file round trip. These are
 * the pure parts of {@link Friends}: no application, settings or network is needed.
 */
public class FriendsPersistenceTest{

    private static Friend friend(String name, String puid, long addedAt){
        Friend result = new Friend(puid, name);
        result.addedAt = addedAt;
        return result;
    }

    private static State state(Friend... friends){
        State result = new State();
        for(Friend friend : friends) result.friends.add(friend);
        return result;
    }

    private static Friend byName(State state, String name){
        return state.friends.find(f -> f.name.equalsIgnoreCase(name));
    }

    /** Canonical text with last-seen times: equal text means equal state. */
    private static String text(State state){
        return Friends.encode(state, true, true);
    }

    @Test
    void mergeUnitesBothListsByPuidAndByName(){
        Friend ana = friend("Ana", "", 100);
        ana.lastSeenMillis = 5;
        State phone = state(ana, friend("Bruno", "puid-bruno", 100));

        Friend anaLinked = friend("ana", "puid-ana", 100);
        anaLinked.lastSeenMillis = 9;
        //same PUID under another name is still the same person
        State tablet = state(anaLinked, friend("Bruninho", "puid-bruno", 100), friend("Carla", "", 200));

        State merged = Friends.merge(phone, tablet);

        assertEquals(3, merged.friends.size, "Ana, Bruno and Carla, each once");
        Friend mergedAna = byName(merged, "ana");
        assertNotNull(mergedAna);
        assertEquals("puid-ana", mergedAna.puid, "the PUID learned on the other device is kept");
        assertEquals(9, mergedAna.lastSeenMillis, "the freshest last-seen wins");
        assertEquals(1, merged.friends.count(f -> f.puid.equals("puid-bruno")));
        assertNotNull(byName(merged, "Carla"));
        //inputs are never modified
        assertEquals("", ana.puid);
        assertEquals(2, phone.friends.size);
    }

    @Test
    void mergeIsTheSameWhicheverSideComesFirst(){
        Friend a = friend("Ana", "", 100);
        a.favorite = true;
        a.favoriteAt = 300;
        a.lastSeenMillis = 7;
        State left = state(a, friend("Bruno", "p1", 50));
        left.removed.put("n:dora", 400L);

        Friend b = friend("ANA", "p9", 120);
        b.favoriteAt = 350;
        b.lastSeenMillis = 7;
        State right = state(b, friend("Carla", "", 10), friend("Dora", "", 90));
        right.removed.put("p:p1", 20L);

        assertEquals(text(Friends.merge(left, right)), text(Friends.merge(right, left)));
    }

    @Test
    void removedFriendDoesNotComeBackFromTheOtherDevice(){
        //the tablet removed Bruno at t=500; the phone still has the copy added at t=100
        State phone = state(friend("Ana", "", 100), friend("Bruno", "puid-bruno", 100));
        State tablet = state(friend("Ana", "", 100));
        tablet.removed.put("n:bruno", 500L);
        tablet.removed.put("p:puid-bruno", 500L);

        State merged = Friends.merge(phone, tablet);
        assertNull(byName(merged, "Bruno"), "a tombstone newer than the add time removes the friend");
        assertNotNull(byName(merged, "Ana"));
        assertEquals(Long.valueOf(500L), merged.removed.get("n:bruno"), "the tombstone travels on, for the next device");

        //a copy that only knows the name (no PUID yet, legacy add time 0) is removed too
        State old = state(friend("bruno", "", 0));
        assertNull(byName(Friends.merge(old, merged), "bruno"));
    }

    @Test
    void addingTheFriendAgainAfterTheRemovalWins(){
        State removedAt500 = state();
        removedAt500.removed.put("n:bruno", 500L);
        State addedAgainAt900 = state(friend("Bruno", "", 900));

        assertNotNull(byName(Friends.merge(removedAt500, addedAgainAt900), "Bruno"));
        assertNotNull(byName(Friends.merge(addedAgainAt900, removedAt500), "Bruno"));
    }

    @Test
    void newestFavoriteToggleWins(){
        Friend starred = friend("Ana", "", 100);
        starred.favorite = true;
        starred.favoriteAt = 200;
        Friend unstarredLater = friend("Ana", "", 100);
        unstarredLater.favorite = false;
        unstarredLater.favoriteAt = 300;

        assertFalse(byName(Friends.merge(state(starred), state(unstarredLater)), "Ana").favorite);
        assertFalse(byName(Friends.merge(state(unstarredLater), state(starred)), "Ana").favorite);

        Friend starredLater = friend("Ana", "", 100);
        starredLater.favorite = true;
        starredLater.favoriteAt = 400;
        Friend mergedAna = byName(Friends.merge(state(unstarredLater), state(starredLater)), "Ana");
        assertTrue(mergedAna.favorite);
        assertEquals(400, mergedAna.favoriteAt);

        //lists saved before the toggle time existed: a star on either side is kept
        Friend legacyStar = friend("Ana", "", 0);
        legacyStar.favorite = true;
        assertTrue(byName(Friends.merge(state(friend("Ana", "", 0)), state(legacyStar)), "Ana").favorite);
    }

    @Test
    void mergingTheSameCopyAgainChangesNothing(){
        Friend ana = friend("Ana", "puid-ana", 100);
        ana.favorite = true;
        ana.favoriteAt = 150;
        ana.lastSeenMillis = 42;
        State local = state(ana, friend("Bruno", "", 110));
        local.removed.put("n:zeca", 90L);
        State remote = state(friend("Carla", "", 120), friend("ana", "", 100));
        remote.removed.put("n:bruno", 105L);

        State once = Friends.merge(local, remote);
        assertEquals(text(once), text(Friends.merge(once, remote)), "merging the same remote twice is a no-op");
        assertEquals(text(once), text(Friends.merge(once, once)));
        assertEquals(text(local), text(Friends.merge(local, local)));
        assertEquals(text(local), text(Friends.merge(local, new State())));

        //the same through the payload functions the Play Games code uses
        String payload = Friends.mergeEncoded(Friends.encodeCloud(local), Friends.encodeCloud(remote));
        assertEquals(payload, Friends.mergeEncoded(payload, Friends.encodeCloud(remote)));
        assertTrue(Friends.sameStructure(payload, Friends.mergeEncoded(Friends.encodeCloud(remote), Friends.encodeCloud(local))));
    }

    @Test
    void lastSeenAloneIsNotAStructuralChange(){
        Friend ana = friend("Ana", "", 100);
        Friend anaSeen = friend("Ana", "", 100);
        anaSeen.lastSeenMillis = 123456;
        assertTrue(Friends.sameStructure(Friends.encodeCloud(state(ana)), Friends.encodeCloud(state(anaSeen))),
            "a presence refresh must not cause an upload");

        Friend anaStar = friend("Ana", "", 100);
        anaStar.favorite = true;
        anaStar.favoriteAt = 200;
        assertFalse(Friends.sameStructure(Friends.encodeCloud(state(ana)), Friends.encodeCloud(state(anaStar))));
    }

    @Test
    void corruptedInputNeverThrowsAndNeverDestroysTheLocalList(){
        State local = state(friend("Ana", "puid-ana", 100));
        String localPayload = Friends.encodeCloud(local);

        String[] garbage = {
            null, "", "\u0000\u0001\u0002 not a list", "{\"friends\":[1,2,3]}",
            "#orbital-friends\t1\nF\nF\t\nR\tsemprefixo\t12\nR\tn:x\tabc\nF\t\t\t\t\t\t\n#end\tx\ty",
            "F\tSolto\tpuid\tNaN\t1\t-5\t-9"
        };
        for(String text : garbage){
            assertNotNull(Friends.decode(text));
            String merged = Friends.mergeEncoded(text, localPayload);
            assertNotNull(byName(Friends.decode(merged), "Ana"), "the local friend survives a broken remote copy");
            assertNull(Friends.decodeStrict(text), "a broken text is never accepted as the local file");
        }

        //the readable line of a damaged payload is still used, with its bad numbers read as 0
        Friend loose = byName(Friends.decode(garbage[5]), "Solto");
        assertNotNull(loose);
        assertEquals(0, loose.lastSeenMillis);
        assertEquals(0, loose.addedAt);
        assertTrue(loose.favorite);

        //separators inside a name cannot forge extra lines
        State hostile = state(friend("Ana\nR\tn:bruno\t999", "", 100));
        State back = Friends.decodeStrict(Friends.encode(hostile, false, true));
        assertNotNull(back);
        assertEquals(1, back.friends.size);
        assertTrue(back.removed.isEmpty());
    }

    @Test
    void newerFormatIsRecognised(){
        assertFalse(Friends.newerFormat(Friends.encodeCloud(state(friend("Ana", "", 1)))));
        assertTrue(Friends.newerFormat(Friends.header + "\t" + (Friends.formatVersion + 1) + "\nF\tAna\n"));
        assertFalse(Friends.newerFormat("garbage"));
        assertFalse(Friends.newerFormat(null));
    }

    @Test
    void mergeRespectsTheCeilings(){
        State big = new State();
        for(int i = 0; i < Friends.maxFriends + 50; i++) big.friends.add(friend("amigo" + i, "", i + 1));
        for(int i = 0; i < Friends.maxTombstones + 50; i++) big.removed.put("n:velho" + i, (long)(i + 1));

        State merged = Friends.merge(big, new State());
        assertEquals(Friends.maxFriends, merged.friends.size);
        assertNull(byName(merged, "amigo0"), "the oldest entries are the ones dropped");
        assertNotNull(byName(merged, "amigo" + (Friends.maxFriends + 49)));
        assertEquals(Friends.maxTombstones, merged.removed.size());
        assertFalse(merged.removed.containsKey("n:velho0"));

        byte[] payload = Friends.encodeCloud(merged).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(payload.length <= Friends.maxCloudBytes, "payload stays under the cloud ceiling: " + payload.length);
    }

    @Test
    void localFileRoundTripIsAtomicAndRejectsDamage() throws Exception{
        File dir = Files.createTempDirectory("orbital-friends-test").toFile();
        try{
            Fi file = new Fi(new File(dir, Friends.fileName));
            assertNull(Friends.readFile(file), "no file yet");

            Friend ana = friend("Ana Maria", "puid-ana", 100);
            ana.favorite = true;
            ana.favoriteAt = 150;
            ana.lastSeenMillis = 4242;
            State written = state(ana, friend("Bruno 😀", "", 110));
            written.removed.put("n:zeca", 90L);

            assertTrue(Friends.writeFile(file, written));
            assertFalse(file.sibling(Friends.fileName + ".tmp").exists(), "the temp file is renamed over the real one");

            State read = Friends.readFile(file);
            assertNotNull(read);
            assertEquals(Friends.encode(written, false, true), Friends.encode(read, false, true), "order and every field survive");
            assertEquals("Bruno 😀", read.friends.get(1).name);

            //overwriting an existing file works too (a plain rename does not replace on Windows)
            written.friends.remove(1);
            assertTrue(Friends.writeFile(file, written));
            assertEquals(1, Friends.readFile(file).friends.size);

            //a truncated file is refused instead of being read as a shorter list
            String full = file.readString("UTF-8");
            file.writeString(full.substring(0, full.length() / 2), false, "UTF-8");
            assertNull(Friends.readFile(file));

            //...and the complete temp file of an interrupted save is used in its place
            file.sibling(Friends.fileName + ".tmp").writeString(full, false, "UTF-8");
            State recovered = Friends.readFile(file);
            assertNotNull(recovered);
            assertEquals(1, recovered.friends.size);
            assertEquals(Long.valueOf(90L), recovered.removed.get("n:zeca"));
        }finally{
            File[] left = dir.listFiles();
            if(left != null) for(File f : left) f.delete();
            dir.delete();
        }
    }

    @Test
    void cloudSyncIsOnAndOnlyAcceptsAnExplicitOk(){
        //On by default; requests still need a backend URL from the opt-in service build flags.
        assertTrue(CloudSyncService.enabled, "Cloudflare/Supabase profile sync is switched on by default");

        assertTrue(CloudSyncService.syncAccepted("{\"ok\":true}"));
        assertFalse(CloudSyncService.syncAccepted("{\"ok\":false}"));
        assertFalse(CloudSyncService.syncAccepted("{}"));
        assertFalse(CloudSyncService.syncAccepted("[true]"));
        assertFalse(CloudSyncService.syncAccepted("<html>502</html>"));
        assertFalse(CloudSyncService.syncAccepted(""));
        assertFalse(CloudSyncService.syncAccepted(null));
    }
}

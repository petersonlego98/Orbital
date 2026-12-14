package orbital.ui;

import arc.Core;
import arc.files.Fi;
import arc.struct.Seq;
import arc.util.Strings;
import orbital.gen.Groups;
import orbital.gen.Player;
import arc.struct.ObjectMap;
import orbital.net.EosBridge;
import orbital.net.EosLobbyRoster;
import orbital.net.FriendsChat;

/**
 * Friend list of the HUD friends button (see docs/AMIGOS_HUD.md and docs/EOS_CONTACT_CHAT.md):
 * the list persisted in the app's own file ({@code friends.txt}, mirrored in the settings) with a
 * deterministic merge for the cloud copy, online state matched against the currently connected
 * players, EOS lobby members and captured PUIDs, and a slot cap of two friends per level of the strongest
 * micro-processor of the player's team. Parsing and connection scans are cached so the
 * HUD reads them at most twice a second instead of every frame.
 */
public final class Friends{
    public static final String settingsKey = "orbital-friends";
    /** Removal tombstones mirrored in the settings; the primary copy lives in {@link #fileName}. */
    public static final String tombstonesKey = "orbital-friends-removed";
    /** Persisted flag: the list was edited (add/remove/favorite/link) since the last cloud upload. */
    public static final String cloudDirtyKey = "orbital-friends-cloud-dirty";
    /** The app's own offline copy, in the data directory next to friends-chat.txt. */
    public static final String fileName = "friends.txt";
    /** First line of the file and of the cloud payload, followed by the format version. */
    public static final String header = "#orbital-friends";
    public static final String endMarker = "#end";
    public static final int formatVersion = 1;
    /** Ceilings applied by {@link #merge}: a hostile or broken remote copy cannot grow the list without bound. */
    public static final int maxFriends = 200, maxTombstones = 200, maxNameLength = 48, maxPuidLength = 64;
    /** Ceiling of the cloud payload; tombstones are dropped oldest first to stay under it. */
    public static final int maxCloudBytes = 64 * 1024;

    private static String cachedRaw;
    private static Seq<Friend> cached;
    /** Removal tombstones of the current list: identity key -> removal time. Game thread only. */
    private static final java.util.TreeMap<String, Long> removed = new java.util.TreeMap<>();
    /** Independent copy of what was last persisted, so {@link #save} can tell what the player changed. */
    private static State saved = new State();
    private static boolean fileChecked;
    /** Bumped by every edit, so an upload only clears the dirty flag of the state it actually sent. */
    private static int cloudGeneration;
    private static Seq<String> cachedConnected;
    private static long lastConnectedAt;
    private static String[] cachedLobby;
    private static long lastLobbyAt;

    private Friends(){}

    /** One friend: EOS ProductUserId once known ("" until captured), the display name, and when they were last seen online. */
    public static final class Friend{
        public String puid = "";
        public String name;
        public long lastSeenMillis;
        /** Starred favorite: pinned to the top of the list with a blinking gold star. */
        public boolean favorite;
        /** When {@link #favorite} was last toggled; the newest toggle wins a merge. 0 for lists older than this field. */
        public long favoriteAt;
        /** When the friend was (re-)added; a removal tombstone at or after this time wins a merge. */
        public long addedAt;

        public Friend(String name){
            this.name = name;
        }

        public Friend(String puid, String name){
            this.puid = puid == null ? "" : puid;
            this.name = name;
        }
    }

    /** A friend list with its removal tombstones: what the local file and the cloud payload hold. */
    public static final class State{
        public final Seq<Friend> friends = new Seq<>();
        /** Identity key ({@code p:<puid>} or {@code n:<lowercase name>}) -> removal time in millis. */
        public final java.util.TreeMap<String, Long> removed = new java.util.TreeMap<>();
    }

    /** Slots everyone has before building any micro-processor, so the list is usable from the first minute. */
    public static final int baseSlots = 2;

    /** Only the highest completed micro-processor level determines the limit. */
    public static int slotsFor(int level){
        return Math.max(baseSlots, Math.min(maxFriends / 2, level) * 2);
    }

    public static Seq<Friend> load(){
        String raw = Core.settings.getString(settingsKey, "");
        if(raw == null) raw = "";
        if(cached != null && raw.equals(cachedRaw)) return cached;

        if(!fileChecked){
            //first read of this run: the app's own file is the primary copy, the settings entry a mirror
            fileChecked = true;
            Fi file = file();
            State stored = readFile(file);
            if(stored == null){
                //no usable file (first run of this build, or it was lost/corrupted): migrate from the settings
                stored = new State();
                stored.friends.addAll(parseSettings(raw));
                decodeTombstones(Core.settings.getString(tombstonesKey, ""), stored.removed);
                if(stored.friends.size > 0 || !stored.removed.isEmpty()) writeFile(file, stored);
            }
            adopt(stored, settingsLines(stored.friends));
            if(!cachedRaw.equals(raw)) Core.settings.put(settingsKey, cachedRaw);
            //a list that predates the cloud copy counts as a change the cloud has not received yet
            if(!Core.settings.has(cloudDirtyKey)) Core.settings.put(cloudDirtyKey, cached.size > 0);
            return cached;
        }

        //the settings entry was replaced from outside this class: it wins for the list itself
        State external = new State();
        external.friends.addAll(parseSettings(raw));
        external.removed.putAll(removed);
        adopt(external, raw);
        writeFile(file(), external);
        return cached;
    }

    /** Parses the settings mirror of the list (one friend per line), tolerating every older layout. */
    static Seq<Friend> parseSettings(String raw){
        Seq<Friend> result = new Seq<>();
        if(raw != null && !raw.isEmpty()){
            for(String line : raw.split("\n")){
                String trimmed = line.trim();
                if(trimmed.isEmpty()) continue;
                //v2 format: name<TAB>puid<TAB>lastSeenMillis (name first survives trimming);
                //legacy lines are a bare name, the previous intermediate was puid<TAB>name
                String[] parts = trimmed.split("\t", -1);
                Friend friend;
                if(parts.length >= 3){
                    friend = new Friend(parts[1].trim(), parts[0].trim());
                    friend.lastSeenMillis = parseLong(parts[2]);
                    if(parts.length >= 4) friend.favorite = parts[3].trim().equals("1");
                    //merge timestamps, appended so an older build still reads the first four columns
                    if(parts.length >= 6){
                        friend.favoriteAt = parseLong(parts[4]);
                        friend.addedAt = parseLong(parts[5]);
                    }
                }else if(parts.length == 2 && !parts[0].isEmpty()){
                    //intermediate format puid<TAB>name, written before lastSeen existed
                    friend = new Friend(parts[0].trim(), parts[1].trim());
                }else{
                    friend = new Friend(parts[0].trim());
                }
                if(!friend.name.isEmpty() && !containsIgnoreCase(result, friend.name)) result.add(friend);
            }
        }
        return result;
    }

    /** The settings mirror of a list: name, PUID, last seen, favorite, then the merge timestamps. */
    static String settingsLines(Seq<Friend> friends){
        StringBuilder sb = new StringBuilder();
        for(Friend friend : friends){
            if(sb.length() > 0) sb.append('\n');
            sb.append(friend.name).append('\t')
                .append(friend.puid == null ? "" : friend.puid).append('\t')
                .append(friend.lastSeenMillis).append('\t')
                .append(friend.favorite ? 1 : 0).append('\t')
                .append(friend.favoriteAt).append('\t')
                .append(friend.addedAt);
        }
        return sb.toString();
    }

    /**
     * Saves a list the player edited. What changed against the last persisted list is stamped here,
     * so callers keep handing over a plain list: a new friend gets its add time, a toggled favorite
     * its toggle time, and a friend that is gone leaves a removal tombstone (see {@link #merge}).
     * Only those edits mark the cloud copy dirty; a last-seen refresh is saved locally and rides
     * along with the next real change.
     */
    public static void save(Seq<Friend> friends){
        load(); //the persisted list and its tombstones must be known before comparing
        long now = System.currentTimeMillis();
        boolean edited = false;
        for(Friend friend : friends){
            if(friend.puid == null) friend.puid = "";
            Friend before = find(saved.friends, friend);
            if(before == null){
                //added now; a friend removed earlier comes back with a time past its tombstone
                long gone = removalTime(friend, removed);
                friend.addedAt = Math.max(now, gone + 1);
                edited = true;
            }else{
                if(before.favorite != friend.favorite){
                    friend.favoriteAt = Math.max(now, before.favoriteAt + 1);
                    edited = true;
                }
                if(!before.puid.equals(friend.puid) || !before.name.equals(friend.name)) edited = true;
            }
        }
        for(Friend before : saved.friends){
            if(find(friends, before) != null) continue;
            removed.put(nameKey(before.name), now);
            if(!before.puid.isEmpty()) removed.put(puidKey(before.puid), now);
            edited = true;
        }
        persist(friends, edited);
    }

    /** Writes the list to the settings mirror and to the app's own file. Game thread only. */
    private static void persist(Seq<Friend> friends, boolean edited){
        trimTombstones(removed);
        State state = new State();
        state.friends.addAll(friends);
        state.removed.putAll(removed);

        String raw = settingsLines(friends);
        Core.settings.put(settingsKey, raw);
        Core.settings.put(tombstonesKey, encodeTombstones(removed));
        cachedRaw = raw;
        cached = new Seq<>(friends);
        saved = copy(state);
        writeFile(file(), state);

        if(edited){
            cloudGeneration++;
            Core.settings.put(cloudDirtyKey, true);
        }
    }

    private static void adopt(State state, String raw){
        cached = state.friends;
        cachedRaw = raw;
        if(state.removed != removed){
            removed.clear();
            removed.putAll(state.removed);
        }
        saved = copy(state);
    }

    /** Forgets the friend list everywhere on this device: settings, tombstones and the local file. */
    public static void clear(){
        Core.settings.remove(settingsKey);
        Core.settings.remove(tombstonesKey);
        Core.settings.remove(cloudDirtyKey);
        Fi file = file();
        if(file != null){
            file.delete();
            file.sibling(file.name() + ".tmp").delete();
        }
        removed.clear();
        saved = new State();
        cached = new Seq<>();
        cachedRaw = "";
        fileChecked = true;
    }

    private static Fi file(){
        return orbital.Vars.dataDirectory == null ? null : orbital.Vars.dataDirectory.child(fileName);
    }

    // ── local file ──────────────────────────────────────────────────────────

    /** Writes the state with a temp file and a rename, so a crash mid-write never leaves half a list. */
    public static boolean writeFile(Fi file, State state){
        if(file == null) return false;
        try{
            Fi temp = file.sibling(file.name() + ".tmp");
            temp.writeString(encode(state, false, true), false, "UTF-8");
            replaceWith(temp, file);
            return true;
        }catch(Throwable e){
            arc.util.Log.err("[Friends] could not write the friend list file", e);
            return false;
        }
    }

    /**
     * @return the state stored in the file, or null when it is missing, truncated or not a friend
     * list at all. A save interrupted between the write and the rename leaves only the complete
     * temp file, which is read when the file itself is unusable.
     */
    public static State readFile(Fi file){
        if(file == null) return null;
        State state = readStrict(file);
        return state != null ? state : readStrict(file.sibling(file.name() + ".tmp"));
    }

    private static State readStrict(Fi file){
        try{
            return file.exists() ? decodeStrict(file.readString("UTF-8")) : null;
        }catch(Throwable e){
            arc.util.Log.err("[Friends] could not read the friend list file", e);
            return null;
        }
    }

    /** Same replace as FriendsChat: a plain rename where it replaces, java.nio where it does not (Windows). */
    private static void replaceWith(Fi temp, Fi file) throws java.io.IOException{
        if(temp.file().renameTo(file.file())) return;
        java.nio.file.Path from = temp.file().toPath(), to = file.file().toPath();
        try{
            java.nio.file.Files.move(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        }catch(java.nio.file.AtomicMoveNotSupportedException e){
            java.nio.file.Files.move(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    // ── text format (local file and cloud payload) ──────────────────────────

    /**
     * Serializes a state: a header line with the format version, one {@code F} line per friend
     * (name, PUID, last seen, favorite, favorite time, add time), one {@code R} line per removal
     * tombstone (key, time) and an end line with both counts, which exposes a truncated copy.
     *
     * @param canonical sort friends by identity, so two equal states give the same text
     * @param withLastSeen false writes 0 instead, to compare states ignoring presence refreshes
     */
    public static String encode(State state, boolean canonical, boolean withLastSeen){
        Seq<Friend> list = state.friends;
        if(canonical){
            list = new Seq<>(state.friends);
            list.sort((a, b) -> identity(a).compareTo(identity(b)));
        }
        StringBuilder sb = new StringBuilder();
        sb.append(header).append('\t').append(formatVersion).append('\n');
        int friends = 0, tombstones = 0;
        for(Friend friend : list){
            String name = clean(friend.name, maxNameLength);
            if(name.isEmpty()) continue;
            sb.append("F\t").append(name).append('\t')
                .append(clean(friend.puid, maxPuidLength)).append('\t')
                .append(withLastSeen ? friend.lastSeenMillis : 0L).append('\t')
                .append(friend.favorite ? 1 : 0).append('\t')
                .append(friend.favoriteAt).append('\t')
                .append(friend.addedAt).append('\n');
            friends++;
        }
        for(java.util.Map.Entry<String, Long> entry : state.removed.entrySet()){
            String key = clean(entry.getKey(), maxNameLength + maxPuidLength);
            if(key.isEmpty()) continue;
            sb.append("R\t").append(key).append('\t').append(entry.getValue()).append('\n');
            tombstones++;
        }
        sb.append(endMarker).append('\t').append(friends).append('\t').append(tombstones).append('\n');
        return sb.toString();
    }

    /**
     * Lenient parse for data that came from somewhere else: lines that make no sense are skipped
     * and anything unreadable gives an empty state, never an exception.
     */
    public static State decode(String text){
        State state = new State();
        parse(text, state);
        return state;
    }

    /** Strict parse for the local file: null unless the header is there and the end line matches what was read. */
    public static State decodeStrict(String text){
        if(text == null || !text.startsWith(header + "\t")) return null;
        State state = new State();
        return parse(text, state) ? state : null;
    }

    /** @return whether the text was written by a build with a newer format than this one understands. */
    public static boolean newerFormat(String text){
        if(text == null || !text.startsWith(header + "\t")) return false;
        int end = text.indexOf('\n');
        String version = text.substring(header.length() + 1, end < 0 ? text.length() : end).trim();
        return parseLong(version) > formatVersion;
    }

    /** @return whether the end line was found and its counts match the lines that were accepted. */
    private static boolean parse(String text, State state){
        if(text == null || text.isEmpty()) return false;
        boolean complete = false;
        int lines = 0;
        for(String line : text.split("\n")){
            //bounded work even for a payload that is not ours
            if(++lines > (maxFriends + maxTombstones) * 4) break;
            if(line.endsWith("\r")) line = line.substring(0, line.length() - 1);
            String[] parts = line.split("\t", -1);
            if(parts[0].equals("F") && parts.length >= 2){
                String name = clean(parts[1], maxNameLength);
                if(name.isEmpty() || containsIgnoreCase(state.friends, name)) continue;
                Friend friend = new Friend(parts.length > 2 ? clean(parts[2], maxPuidLength) : "", name);
                if(parts.length > 3) friend.lastSeenMillis = Math.max(0L, parseLong(parts[3]));
                if(parts.length > 4) friend.favorite = parts[4].trim().equals("1");
                if(parts.length > 5) friend.favoriteAt = Math.max(0L, parseLong(parts[5]));
                if(parts.length > 6) friend.addedAt = Math.max(0L, parseLong(parts[6]));
                state.friends.add(friend);
            }else if(parts[0].equals("R") && parts.length >= 3){
                String key = clean(parts[1], maxNameLength + maxPuidLength);
                long time = parseLong(parts[2]);
                if(key.length() > 2 && time > 0 && (key.startsWith("p:") || key.startsWith("n:"))) putNewest(state.removed, key, time);
            }else if(parts[0].equals(endMarker) && parts.length >= 3){
                complete = count(parts[1]) == state.friends.size && count(parts[2]) == state.removed.size();
            }
        }
        return complete;
    }

    /** A count of the end line; -1 when it is not a number, so garbage never matches an empty list. */
    private static int count(String text){
        try{
            return Integer.parseInt(text.trim());
        }catch(Throwable e){
            return -1;
        }
    }

    private static String encodeTombstones(java.util.TreeMap<String, Long> tombstones){
        StringBuilder sb = new StringBuilder();
        for(java.util.Map.Entry<String, Long> entry : tombstones.entrySet()){
            if(sb.length() > 0) sb.append('\n');
            sb.append(entry.getKey()).append('\t').append(entry.getValue());
        }
        return sb.toString();
    }

    private static void decodeTombstones(String raw, java.util.TreeMap<String, Long> into){
        if(raw == null || raw.isEmpty()) return;
        for(String line : raw.split("\n")){
            String[] parts = line.split("\t", -1);
            if(parts.length < 2) continue;
            long time = parseLong(parts[1]);
            if(time > 0 && (parts[0].startsWith("p:") || parts[0].startsWith("n:"))) putNewest(into, parts[0], time);
        }
    }

    /** Single line, no separators, bounded length. */
    private static String clean(String text, int max){
        if(text == null) return "";
        String result = text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
        if(result.length() > max){
            //never cut a surrogate pair in half
            int end = Character.isHighSurrogate(result.charAt(max - 1)) ? max - 1 : max;
            result = result.substring(0, end).trim();
        }
        return result;
    }

    // ── merge ───────────────────────────────────────────────────────────────

    static String puidKey(String puid){
        return "p:" + puid;
    }

    static String nameKey(String name){
        return "n:" + name.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** What identifies a friend across devices: the PUID once known, otherwise the name. */
    static String identity(Friend friend){
        return friend.puid != null && !friend.puid.isEmpty() ? puidKey(friend.puid) : nameKey(friend.name);
    }

    private static void putNewest(java.util.TreeMap<String, Long> map, String key, long time){
        Long current = map.get(key);
        if(current == null || time > current) map.put(key, time);
    }

    /** @return when this friend was removed (by PUID or by name), or -1 when there is no tombstone. */
    private static long removalTime(Friend friend, java.util.TreeMap<String, Long> tombstones){
        long time = -1;
        Long byName = tombstones.get(nameKey(friend.name));
        if(byName != null) time = byName;
        if(friend.puid != null && !friend.puid.isEmpty()){
            Long byPuid = tombstones.get(puidKey(friend.puid));
            if(byPuid != null && byPuid > time) time = byPuid;
        }
        return time;
    }

    /** Same person: same PUID when both sides know it, otherwise the same name ignoring case. */
    private static Friend find(Seq<Friend> friends, Friend wanted){
        if(wanted.puid != null && !wanted.puid.isEmpty()){
            for(Friend other : friends){
                if(wanted.puid.equals(other.puid)) return other;
            }
        }
        for(Friend other : friends){
            if(other.name.equalsIgnoreCase(wanted.name)) return other;
        }
        return null;
    }

    private static Friend copy(Friend friend){
        Friend result = new Friend(friend.puid, friend.name);
        result.lastSeenMillis = friend.lastSeenMillis;
        result.favorite = friend.favorite;
        result.favoriteAt = friend.favoriteAt;
        result.addedAt = friend.addedAt;
        return result;
    }

    private static State copy(State state){
        State result = new State();
        for(Friend friend : state.friends) result.friends.add(copy(friend));
        result.removed.putAll(state.removed);
        return result;
    }

    /** Folds {@code from} into {@code into}; every rule is symmetric, so the side order does not matter. */
    private static void combine(Friend into, Friend from){
        //the name of whoever was seen last; the tie-break only exists to be order independent
        if(from.lastSeenMillis > into.lastSeenMillis
            || (from.lastSeenMillis == into.lastSeenMillis && from.name.compareTo(into.name) < 0)){
            into.name = from.name;
        }
        if(into.puid.isEmpty()){
            into.puid = from.puid;
        }else if(!from.puid.isEmpty() && !from.puid.equals(into.puid)){
            //same name linked to two ids: the entry added last is the one the player meant
            if(from.addedAt > into.addedAt || (from.addedAt == into.addedAt && from.puid.compareTo(into.puid) < 0)){
                into.puid = from.puid;
            }
        }
        //the newest toggle wins; lists from before the timestamp existed keep a star set on either side
        if(from.favoriteAt > into.favoriteAt){
            into.favorite = from.favorite;
        }else if(from.favoriteAt == into.favoriteAt){
            into.favorite |= from.favorite;
        }
        into.favoriteAt = Math.max(into.favoriteAt, from.favoriteAt);
        into.lastSeenMillis = Math.max(into.lastSeenMillis, from.lastSeenMillis);
        into.addedAt = Math.max(into.addedAt, from.addedAt);
    }

    /**
     * Deterministic merge of two copies of the list; neither argument is modified and nothing is
     * read from or written to the device, so any thread may call it.
     * <ul>
     *   <li>friends are united by PUID, or by name (ignoring case) while a side has no PUID;</li>
     *   <li>a removal tombstone at or after a friend's add time removes it, so a friend removed on
     *       one device does not come back from another; adding the friend again later wins;</li>
     *   <li>the newest favorite toggle wins, the freshest last-seen is kept;</li>
     *   <li>merging the same copy again changes nothing.</li>
     * </ul>
     * The order of {@code a} is kept and friends only {@code b} has are appended.
     */
    public static State merge(State a, State b){
        State out = new State();
        for(State side : new State[]{a, b}){
            if(side == null) continue;
            for(java.util.Map.Entry<String, Long> entry : side.removed.entrySet()){
                putNewest(out.removed, entry.getKey(), entry.getValue());
            }
            for(Friend friend : side.friends){
                if(friend.name == null || friend.name.trim().isEmpty()) continue;
                Friend incoming = copy(friend);
                Friend match = find(out.friends, incoming);
                if(match == null) out.friends.add(incoming);
                else combine(match, incoming);
            }
        }
        //a PUID learned for one entry can make it the same person as another: names stay unique
        for(int i = 0; i < out.friends.size; i++){
            Friend keep = out.friends.get(i);
            for(int j = out.friends.size - 1; j > i; j--){
                Friend other = out.friends.get(j);
                if(other.name.equalsIgnoreCase(keep.name) || (!keep.puid.isEmpty() && keep.puid.equals(other.puid))){
                    combine(keep, other);
                    out.friends.remove(j);
                }
            }
        }
        out.friends.removeAll(friend -> removalTime(friend, out.removed) >= friend.addedAt);

        if(out.friends.size > maxFriends){
            //over the ceiling: the entries added or seen longest ago go first
            Seq<Friend> oldestFirst = new Seq<>(out.friends);
            oldestFirst.sort((x, y) -> {
                int byTime = Long.compare(Math.max(x.addedAt, x.lastSeenMillis), Math.max(y.addedAt, y.lastSeenMillis));
                return byTime != 0 ? byTime : identity(y).compareTo(identity(x));
            });
            for(int i = 0; i < oldestFirst.size - maxFriends; i++) out.friends.remove(oldestFirst.get(i), true);
        }
        trimTombstones(out.removed);
        return out;
    }

    /** Keeps the newest {@link #maxTombstones} removals. */
    private static void trimTombstones(java.util.TreeMap<String, Long> tombstones){
        dropOldest(tombstones, tombstones.size() - maxTombstones);
    }

    private static void dropOldest(java.util.TreeMap<String, Long> tombstones, int count){
        if(count <= 0) return;
        java.util.ArrayList<java.util.Map.Entry<String, Long>> oldestFirst = new java.util.ArrayList<>(tombstones.entrySet());
        oldestFirst.sort((x, y) -> {
            int byTime = Long.compare(x.getValue(), y.getValue());
            return byTime != 0 ? byTime : x.getKey().compareTo(y.getKey());
        });
        for(int i = 0; i < count && i < oldestFirst.size(); i++) tombstones.remove(oldestFirst.get(i).getKey());
    }

    // ── cloud copy (Play Games Saved Games on Android; see docs/AMIGOS_HUD.md) ──

    /** The payload of a state: canonical text, shedding the oldest tombstones to stay under {@link #maxCloudBytes}. */
    public static String encodeCloud(State state){
        String text = encode(state, true, true);
        if(utf8Length(text) <= maxCloudBytes || state.removed.isEmpty()) return text;
        State smaller = copy(state);
        while(!smaller.removed.isEmpty()){
            dropOldest(smaller.removed, Math.max(1, smaller.removed.size() / 2));
            text = encode(smaller, true, true);
            if(utf8Length(text) <= maxCloudBytes) break;
        }
        return text;
    }

    private static int utf8Length(String text){
        return text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }

    /** Pure merge of two payloads into a payload; a payload that cannot be read counts as empty. Any thread. */
    public static String mergeEncoded(String a, String b){
        return encodeCloud(merge(decode(a), decode(b)));
    }

    /** @return whether two payloads hold the same friends, favorites and removals, ignoring last-seen times. Any thread. */
    public static boolean sameStructure(String a, String b){
        return encode(decode(a), true, false).equals(encode(decode(b), true, false));
    }

    /** The current list as a cloud payload. Game thread only. */
    public static String exportCloud(){
        return encodeCloud(current());
    }

    /**
     * Merges a cloud payload into the local list and saves the result locally when it differs.
     * Game thread only.
     * @return whether the local list changed
     */
    public static boolean mergeCloud(String payload){
        if(newerFormat(payload)) return false;
        return apply(decode(payload));
    }

    /** @return whether the list was edited since the last successful cloud upload. Survives a process kill. */
    public static boolean cloudDirty(){
        load();
        return Core.settings.getBool(cloudDirtyKey, false);
    }

    public static int cloudGeneration(){
        return cloudGeneration;
    }

    public static void clearCloudDirty(){
        Core.settings.put(cloudDirtyKey, false);
    }

    private static State current(){
        State state = new State();
        for(Friend friend : load()) state.friends.add(copy(friend));
        state.removed.putAll(removed);
        return state;
    }

    /** Merges a remote state into the local one. A merge is not an edit of the player: the dirty flag is untouched. */
    private static boolean apply(State remote){
        State mine = current();
        State merged = merge(mine, remote);
        if(encode(merged, false, true).equals(encode(mine, false, true))) return false;

        //a conversation queued under the name follows the PUID learned from the other copy
        for(Friend before : mine.friends){
            if(!before.puid.isEmpty()) continue;
            for(Friend after : merged.friends){
                if(after.name.equalsIgnoreCase(before.name) && !after.puid.isEmpty()){
                    FriendsChat.rekey(convKey(before), after.puid);
                    break;
                }
            }
        }
        removed.clear();
        removed.putAll(merged.removed);
        persist(merged.friends, false);
        return true;
    }

    private static long parseLong(String text){
        try{
            return Long.parseLong(text.trim());
        }catch(Throwable e){
            return 0;
        }
    }

    /** Merges a remote friend list (cloud sync) into the local one: union by name/PUID, freshest last-seen wins. */
    public static void mergeRemote(Seq<Friend> remote){
        //a plain list carries no tombstones: the local ones still keep a removed friend from coming back
        State state = new State();
        for(Friend friend : remote){
            if(friend == null || friend.name == null) continue;
            if(friend.puid == null) friend.puid = "";
            state.friends.add(friend);
        }
        apply(state);
    }

    public static boolean containsIgnoreCase(Seq<Friend> friends, String name){
        for(Friend other : friends){
            if(other.name.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    public static boolean canAdd(Seq<Friend> friends, int slots){
        return friends.size < slots;
    }

    /** Conversation key for a friend: their PUID once known, otherwise a name-derived key for offline queueing. */
    public static String convKey(Friend friend){
        return friend.puid != null && !friend.puid.isEmpty() ? friend.puid : "name:" + friend.name.trim().toLowerCase();
    }

    /** The most typed Gboard emoji by shortcode, for labels whose bitmap font has no emoji glyphs. */
    private static final java.util.Map<Integer, String> emojiShortcodes = new java.util.HashMap<>();
    static{
        Object[][] table = {
            {0x1F600, ":grinning:"}, {0x1F601, ":beaming:"}, {0x1F602, ":joy:"}, {0x1F923, ":rofl:"},
            {0x1F60A, ":blush:"}, {0x1F60D, ":heart_eyes:"}, {0x1F60E, ":sunglasses:"}, {0x1F914, ":thinking:"},
            {0x1F60C, ":relieved:"}, {0x1F634, ":sleeping:"}, {0x1F62D, ":cry:"}, {0x1F622, ":tear:"},
            {0x1F970, ":pleading:"}, {0x1F621, ":rage:"}, {0x1F631, ":scream:"}, {0x1F60D, ":heart_eyes:"},
            {0x2764, ":heart:"}, {0x1F494, ":broken_heart:"}, {0x1F525, ":fire:"}, {0x26A1, ":zap:"},
            {0x2B50, ":star:"}, {0x1F31F, ":star2:"}, {0x1F600, ":grinning:"}, {0x1F44D, ":+1:"},
            {0x1F44E, ":-1:"}, {0x1F44F, ":clap:"}, {0x1F64F, ":pray:"}, {0x1F4AA, ":muscle:"},
            {0x1F3AE, ":gamepad:"}, {0x1F680, ":rocket:"}, {0x1F3C6, ":trophy:"}, {0x1F3AF, ":target:"},
            {0x1F4AF, ":100:"}, {0x1F441, ":eye:"}, {0x1F480, ":skull:"}, {0x1F408, ":cat:"},
            {0x1F436, ":dog:"}, {0x1F319, ":moon:"}, {0x2600, ":sun:"}, {0x2705, ":check:"},
            {0x274C, ":x:"}, {0x1F389, ":party:"}, {0x1F44B, ":wave:"}, {0x1F91D, ":handshake:"},
            {0x1F923, ":rofl:"}, {0x1F970, ":pleading:"}, {0x2764, ":heart:"}
        };
        for(Object[] row : table) emojiShortcodes.put((Integer)row[0], (String)row[1]);
    }

    /** Codepoints of the emoji picker, in table order without the duplicates. */
    private static final int[] pickerCodePoints = {
        0x1F600, 0x1F601, 0x1F602, 0x1F923, 0x1F60A, 0x1F60D, 0x1F60E, 0x1F914,
        0x1F60C, 0x1F634, 0x1F62D, 0x1F622, 0x1F970, 0x1F621, 0x1F631, 0x2764,
        0x1F494, 0x1F525, 0x26A1, 0x2B50, 0x1F31F, 0x1F44D, 0x1F44E, 0x1F44F,
        0x1F64F, 0x1F4AA, 0x1F3AE, 0x1F680, 0x1F3C6, 0x1F3AF, 0x1F4AF, 0x1F441,
        0x1F480, 0x1F408, 0x1F436, 0x1F319, 0x2600, 0x2705, 0x274C, 0x1F389,
        0x1F44B, 0x1F91D
    };

    /** The emoji offered by the chat emoji picker (each one has a shortcode). */
    public static int[] emojiCodePoints(){
        return pickerCodePoints.clone();
    }

    /** @return the :shortcode: of an emoji codepoint, or null when it has none. */
    public static String shortcode(int codePoint){
        return emojiShortcodes.get(codePoint);
    }

    /**
     * Text stand-in for an emoji the atlas cannot draw: its shortcode, or a :uHEX: tag so the
     * character never silently disappears from a message.
     */
    public static String emojiFallback(int codePoint){
        String shortcode = emojiShortcodes.get(codePoint);
        return shortcode != null ? shortcode : ":u" + Integer.toHexString(codePoint) + ":";
    }

    /**
     * Display-safe version of user text: emoji codepoints with a shortcode become :name: text the
     * bitmap font can draw; everything else (including the raw string stored/sent) is untouched.
     */
    public static String displayText(String text){
        if(text == null) return "";
        StringBuilder sb = new StringBuilder();
        text.codePoints().forEach(cp -> {
            if(cp == 0xFE0F) return; //variation selector: part of the previous emoji, never shown alone
            String shortcode = emojiShortcodes.get(cp);
            if(shortcode != null) sb.append(shortcode);
            else sb.appendCodePoint(cp);
        });
        return sb.toString();
    }

    /**
     * Names of everyone else currently connected, colour codes stripped, in join order (cached 500 ms).
     * The local player is left out: a friend who shares your name must not show as online because of you.
     */
    public static Seq<String> connectedNames(){
        long now = System.currentTimeMillis();
        if(cachedConnected != null && now - lastConnectedAt < 500) return cachedConnected;
        lastConnectedAt = now;
        cachedConnected = new Seq<>();
        for(Player player : Groups.player){
            if(player == orbital.Vars.player) continue;
            cachedConnected.add(Strings.stripColors(player.name()));
        }
        return cachedConnected;
    }

    /** PUIDs of the EOS lobby we are currently in; empty when EOS/lobby is unavailable (cached 1 s). */
    public static String[] lobbyPuids(){
        long now = System.currentTimeMillis();
        if(cachedLobby != null && now - lastLobbyAt < 1000) return cachedLobby;
        lastLobbyAt = now;
        cachedLobby = new String[0];
        try{
            if(EosBridge.isAvailable()){
                String[] members = EosBridge.nativeLobbyMembers();
                if(members != null) cachedLobby = members;
            }
        }catch(Throwable ignored){}
        return cachedLobby;
    }

    /** True when the PUID belongs to a saved friend; chat and voice packets from anyone else are dropped. */
    public static boolean isFriendPuid(String puid){
        if(puid == null || puid.isEmpty()) return false;
        for(Friend friend : load()){
            if(puid.equals(friend.puid)) return true;
        }
        return false;
    }

    /** PUID observed for a friend without one yet, to offer as a link the user confirms; "" when none. */
    public static String candidatePuid(Friend friend){
        if(friend.puid != null && !friend.puid.isEmpty()) return "";
        String wanted = Strings.stripColors(friend.name.trim());
        Player match = null;
        for(Player player : Groups.player){
            if(!Strings.stripColors(player.name()).equalsIgnoreCase(wanted)) continue;
            if(match != null) return "";
            match = player;
        }
        return match == null ? "" : EosLobbyRoster.puid(match);
    }

    /**
     * Links a PUID to a friend after the user confirmed it. Names are neither unique nor
     * authenticated, so this never happens automatically, never overwrites a known PUID and
     * refuses a PUID already linked to another friend. The name-keyed conversation follows.
     */
    public static boolean confirmPuid(Friend friend, String puid){
        if(puid == null || puid.isEmpty() || !puid.equals(candidatePuid(friend))) return false;
        Seq<Friend> friends = new Seq<>(load());
        Friend target = null;
        for(Friend other : friends){
            if(puid.equals(other.puid)) return false;
            if(other == friend || other.name.equalsIgnoreCase(friend.name)) target = other;
        }
        if(target == null || target.puid != null && !target.puid.isEmpty()) return false;
        String oldKey = convKey(target);
        target.puid = puid;
        if(target != friend) friend.puid = puid;
        save(friends);
        FriendsChat.rekey(oldKey, puid);
        return true;
    }

    /** Persists when a friend was last seen, at most once per minute. */
    public static void updateLastSeen(Seq<Friend> friends){
        boolean changed = false;
        long now = System.currentTimeMillis();
        Seq<String> connected = connectedNames();
        String[] lobby = lobbyPuids();
        for(Friend friend : friends){
            if(isOnline(friend, connected, lobby) && now - friend.lastSeenMillis > 60_000L){
                friend.lastSeenMillis = now;
                changed = true;
            }
        }
        if(changed) save(friends);
    }

    public static boolean isOnline(String name, Seq<String> connectedNames){
        String wanted = Strings.stripColors(name.trim());
        for(String connected : connectedNames){
            if(connected.equalsIgnoreCase(wanted)) return true;
        }
        return false;
    }

    /**
     * Online by the linked PUID in the current lobby; only a friend without a PUID yet falls back to
     * the name match in the current match. Names are neither unique nor authenticated, so once a
     * PUID is linked a namesake must not light the friend up.
     */
    public static boolean isOnline(Friend friend, Seq<String> connectedNames, String[] lobbyPuids){
        if(friend.puid != null && !friend.puid.isEmpty()){
            for(String puid : lobbyPuids){
                if(puid != null && puid.equals(friend.puid)) return true;
            }
            return false;
        }
        return isOnline(friend.name, connectedNames);
    }

    public static int onlineCount(Seq<String> friends, Seq<String> connectedNames){
        int count = 0;
        for(String friend : friends){
            if(isOnline(friend, connectedNames)) count++;
        }
        return count;
    }

    public static int onlineCount(Seq<Friend> friends, Seq<String> connectedNames, String[] lobbyPuids){
        int count = 0;
        for(Friend friend : friends){
            if(isOnline(friend, connectedNames, lobbyPuids)) count++;
        }
        return count;
    }
}

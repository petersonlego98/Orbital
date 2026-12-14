package orbital.net;

import arc.Core;
import arc.files.Fi;
import arc.struct.ObjectMap;
import arc.struct.Seq;
import orbital.Vars;
import orbital.ui.Friends;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Direct friend-to-friend text chat over EOS P2P (see docs/EOS_CONTACT_CHAT.md).
 * Packets carry an "ORBCHAT1" magic prefix on their own socket name so the game
 * packet loop in {@link EosNetProvider} can peel them off before deserializing.
 * Wire format v2: type byte 2 = text (8-byte id, 8-byte replyTo, UTF-8 body),
 * type byte 3 = reaction (8-byte target id, 1-byte emoji index, 1-byte on/off),
 * type byte 4 = delivery ACK (8-byte id of the received text).
 * Legacy plain-text packets (no type byte) still parse as unreplied text.
 * Only packets from PUIDs on the friend list are accepted. History is a small ring
 * per friend (50 messages, bounded text) persisted locally in its own file - never
 * uploaded; emoji ride along as UTF-8 untouched.
 */
public final class FriendsChat{
    public static final String socketName = "orbital-chat";
    public static final byte[] magic = "ORBCHAT1".getBytes(StandardCharsets.UTF_8);
    public static final int maxHistory = 50;
    public static final int maxFriendsStored = 64;
    /** Longest message body, in chars, accepted on send and on receive. */
    public static final int maxMessageChars = 500;
    /** UTF-8 body cap: one EOS P2P packet is at most 1170 bytes and the v2 header takes 25. */
    private static final int maxBodyBytes = 1000;
    /** Upper bound for all stored message text together; the oldest lines go first past it. */
    public static final int maxStoredChars = 120_000;
    /** The four reaction emoji offered under every message, by index. */
    public static final int[] reactionCodePoints = {0x1F525, 0x2764, 0x1F602, 0x1F44D};

    private static final byte typeText = 2, typeReaction = 3, typeAck = 4;
    /** Unacknowledged messages are re-sent at most this often, and given up on (left "sent") after maxSendAttempts. */
    private static final long resendMillis = 30_000L;
    private static final int maxSendAttempts = 10;

    /** One chat message with its reply link and reaction tallies. */
    public static class Message{
        public long id;
        public boolean mine;
        public String text = "";
        public long replyTo;
        /** Mine and not yet acknowledged by the friend; the outbox flush (re)sends it. */
        public boolean pending;
        /** Pending but already handed to EOS at least once (shown as "sent", not "pending"). */
        public boolean sent;
        public final int[] reactionCounts = new int[reactionCodePoints.length];
        public int myMask;
        transient long lastAttemptAt;
        transient int attempts;
    }

    private static final ObjectMap<String, Seq<Message>> history = new ObjectMap<>();
    private static final Seq<String> keyOrder = new Seq<>();
    /** Per-sender reaction state ("puid#msgId" -> emoji bitmask), so counts survive duplicates/reorders. */
    private static final ObjectMap<String, Integer> senderReactions = new ObjectMap<>();
    /** Monotonic counter bumped on every send/receive/reaction, so UI signatures notice changes. */
    public static int messageCount;
    /** Unread incoming messages per sender PUID (chat history itself is the only store). */
    public static final ObjectMap<String, Integer> unread = new ObjectMap<>();
    public static String lastSenderPuid = "";

    //local-only persistence: history never leaves the device (not in the cloud payload, see docs/EOS_CONTACT_CHAT.md).
    //It lives in its own file: Arc writes settings strings with writeUTF (64 KB cap), and a failed
    //settings save deletes settings.bin, so a big history must never ride in Core.settings.
    private static final String historyFileName = "friends-chat.txt";
    /** Where older builds kept the history; migrated to the file and removed on first load. */
    private static final String legacySettingsKey = "orbital-chathistory";
    private static boolean loaded;
    private static boolean dirty;
    private static long lastSaveAt;

    private FriendsChat(){}

    /** Sends text to a PUID over EOS P2P and echoes it into the local history. */
    public static boolean send(String puid, String text){
        return send(puid, text, 0);
    }

    /**
     * Sends text, optionally as a reply to a message id in the same conversation. The echo stays
     * pending ("sent") until the friend's ACK arrives; EOS accepting the packet is not delivery.
     */
    public static boolean send(String puid, String text, long replyTo){
        if(puid == null || puid.isEmpty() || text == null || text.isEmpty() || !EosBridge.isAvailable()) return false;
        ensureLoaded();
        String body = clampText(text);
        long id = newId();
        byte[] packet = textPacket(id, replyTo, body);
        boolean sent = EosBridge.nativeSendPacket(puid, socketName, packet, packet.length, true);
        if(sent){
            Message message = new Message();
            message.id = id;
            message.mine = true;
            message.text = body;
            message.replyTo = replyTo;
            message.pending = true;
            message.sent = true;
            message.lastAttemptAt = System.currentTimeMillis();
            message.attempts = 1;
            append(message, puid);
        }
        return sent;
    }

    /** Random positive id: unique per conversation without coordinating counters between peers. */
    private static long newId(){
        long id;
        do{
            id = ThreadLocalRandom.current().nextLong() & Long.MAX_VALUE;
        }while(id == 0);
        return id;
    }

    /** Cuts text to {@link #maxMessageChars} chars and {@link #maxBodyBytes} UTF-8 bytes, never splitting a code point. */
    public static String clampText(String text){
        if(text == null) return "";
        int chars = 0, bytes = 0, i = 0;
        while(i < text.length()){
            int cp = text.codePointAt(i);
            int n = Character.charCount(cp);
            int b = cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
            if(chars + n > maxMessageChars || bytes + b > maxBodyBytes) break;
            chars += n;
            bytes += b;
            i += n;
        }
        return i == text.length() ? text : text.substring(0, i);
    }

    /**
     * Toggles (or sets) my reaction on a message of a conversation (PUID or "name:" key) and notifies
     * the friend over EOS P2P when the key is a PUID.
     */
    public static void react(String puid, long messageId, int emojiIndex, boolean on){
        applyReaction(selfKey, puid, messageId, emojiIndex, on);
        if(puid != null && !puid.isEmpty() && !puid.startsWith("name:") && EosBridge.isAvailable()){
            byte[] packet = reactionPacket(messageId, emojiIndex, on);
            EosBridge.nativeSendPacket(puid, socketName, packet, packet.length, true);
        }
        dirty = true;
    }

    /**
     * Applies one sender's explicit reaction state to a message and retallies its counts.
     * Re-applying the same state is a no-op, so duplicate packets cannot inflate counts.
     */
    public static void applyReaction(String senderPuid, String conversationPuid, long messageId, int emojiIndex, boolean on){
        if(emojiIndex < 0 || emojiIndex >= reactionCodePoints.length) return;
        ensureLoaded();
        Seq<Message> lines = history.get(conversationPuid);
        if(lines == null) return;
        Message target = null;
        for(Message message : lines) if(message.id == messageId) target = message;
        if(target == null) return;

        String key = senderPuid + "#" + messageId;
        int mask = senderReactions.get(key, 0);
        int bit = 1 << emojiIndex;
        int newMask = on ? (mask | bit) : (mask & ~bit);
        if(newMask == mask) return;
        if(newMask == 0) senderReactions.remove(key);
        else senderReactions.put(key, newMask);

        //retally: mine comes from myMask, everyone else from their per-sender masks
        String mine = selfKey;
        if(senderPuid.equals(mine)){
            target.myMask = on ? (target.myMask | bit) : (target.myMask & ~bit);
        }
        java.util.Arrays.fill(target.reactionCounts, 0);
        for(int i = 0; i < reactionCodePoints.length; i++){
            int b = 1 << i;
            if((target.myMask & b) != 0) target.reactionCounts[i]++;
            for(var entry : senderReactions.entries()){
                if(entry.key.endsWith("#" + messageId) && !entry.key.startsWith(mine + "#") && (entry.value & b) != 0) target.reactionCounts[i]++;
            }
        }
        messageCount++;
        dirty = true;
    }

    /**
     * Key of my own reactions in {@link #senderReactions}. Not the local PUID: it is empty before
     * the EOS login and may change with the account, which would orphan the entries loaded earlier.
     */
    private static final String selfKey = "me";

    public static byte[] textPacket(long id, long replyTo, String text){
        byte[] body = clampText(text).getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = ByteBuffer.allocate(magic.length + 1 + 16 + body.length);
        buffer.put(magic);
        buffer.put(typeText);
        buffer.putLong(id);
        buffer.putLong(replyTo);
        buffer.put(body);
        return buffer.array();
    }

    public static byte[] reactionPacket(long messageId, int emojiIndex, boolean on){
        ByteBuffer buffer = ByteBuffer.allocate(magic.length + 1 + 8 + 2);
        buffer.put(magic);
        buffer.put(typeReaction);
        buffer.putLong(messageId);
        buffer.put((byte)emojiIndex);
        buffer.put((byte)(on ? 1 : 0));
        return buffer.array();
    }

    public static byte[] ackPacket(long messageId){
        ByteBuffer buffer = ByteBuffer.allocate(magic.length + 1 + 8);
        buffer.put(magic);
        buffer.put(typeAck);
        buffer.putLong(messageId);
        return buffer.array();
    }

    private static void sendAck(String puid, long messageId){
        try{
            if(!EosBridge.isAvailable()) return;
            byte[] packet = ackPacket(messageId);
            EosBridge.nativeSendPacket(puid, socketName, packet, packet.length, true);
        }catch(Throwable ignored){
            //an ACK is best-effort: the sender re-sends and we dedupe by id
        }
    }

    /**
     * Peeks a received packet: chat magic means consume it here (text, reaction or ACK),
     * anything else is left untouched for gameplay parsing. The buffer position only
     * advances on a match. Packets from PUIDs that are not confirmed friends are consumed
     * and dropped.
     */
    public static boolean tryReceive(String senderPuid, ByteBuffer buffer){
        if(buffer.remaining() < magic.length) return false;
        ByteBuffer peek = buffer.duplicate();
        for(byte expected : magic){
            if(peek.get() != expected) return false;
        }
        buffer.position(buffer.limit());
        if(!Friends.isFriendPuid(senderPuid)) return true;
        ensureLoaded();

        if(peek.remaining() >= 1){
            byte type = peek.get();
            if(type == typeText && peek.remaining() >= 16){
                long id = peek.getLong();
                long replyTo = peek.getLong();
                Message message = new Message();
                message.id = id;
                message.replyTo = replyTo;
                message.text = readBody(peek);
                if(append(message, senderPuid)) markUnread(senderPuid);
                //ACK duplicates too: the first ACK may have been lost
                sendAck(senderPuid, id);
                return true;
            }else if(type == typeReaction && peek.remaining() >= 10){
                long targetId = peek.getLong();
                int emojiIndex = peek.get();
                boolean on = peek.get() != 0;
                applyReaction(senderPuid, senderPuid, targetId, emojiIndex, on);
                return true;
            }else if(type == typeAck && peek.remaining() >= 8){
                long targetId = peek.getLong();
                Seq<Message> lines = history.get(senderPuid);
                if(lines != null){
                    for(Message message : lines){
                        if(message.mine && message.pending && message.id == targetId){
                            message.pending = false;
                            message.sent = false;
                            messageCount++;
                            dirty = true;
                        }
                    }
                }
                return true;
            }
            //a control byte is a typed packet (from a newer version, or truncated): never show it as text
            if((type & 0xff) < 0x20) return true;
            //otherwise it is a legacy packet whose text starts right after the magic
            peek.rewind();
            peek.position(magic.length);
        }

        Message legacy = new Message();
        legacy.id = newId();
        legacy.text = readBody(peek);
        if(append(legacy, senderPuid)) markUnread(senderPuid);
        return true;
    }

    private static String readBody(ByteBuffer peek){
        byte[] body = new byte[Math.min(peek.remaining(), maxBodyBytes)];
        peek.get(body);
        return clampText(new String(body, StandardCharsets.UTF_8));
    }

    private static void markUnread(String senderPuid){
        unread.put(senderPuid, unread.get(senderPuid, 0) + 1);
        lastSenderPuid = senderPuid;
    }

    /** @return false when the message was a duplicate (already in the ring) and nothing changed. */
    private static boolean append(Message message, String puid){
        ensureLoaded();
        Seq<Message> lines = history.get(puid);
        if(lines == null){
            lines = new Seq<>();
            history.put(puid, lines);
            keyOrder.add(puid);
            while(keyOrder.size > maxFriendsStored){
                String evicted = keyOrder.remove(0);
                history.remove(evicted);
            }
        }else if(!puid.equals(keyOrder.peek())){
            //most recently active conversation last, so eviction drops the stalest
            keyOrder.remove(puid);
            keyOrder.add(puid);
        }
        //re-delivered packets (reliable transport retries) must not duplicate the line
        for(Message existing : lines){
            if(existing.id != 0 && existing.id == message.id && existing.mine == message.mine) return false;
        }
        lines.add(message);
        while(lines.size > maxHistory) lines.remove(0);
        trimToBudget(puid);
        messageCount++;
        dirty = true;
        long now = System.currentTimeMillis();
        if(now - lastSaveAt > 5000) saveNow();
        return true;
    }

    /** Drops the oldest lines of the stalest conversations until all stored text fits {@link #maxStoredChars}. */
    private static void trimToBudget(String keep){
        int total = 0;
        for(Seq<Message> lines : history.values()){
            for(Message message : lines) total += message.text.length();
        }
        while(total > maxStoredChars && !keyOrder.isEmpty()){
            String victim = keyOrder.first();
            if(victim.equals(keep) && keyOrder.size > 1) victim = keyOrder.get(1);
            Seq<Message> lines = history.get(victim);
            if(lines == null || lines.isEmpty()){
                keyOrder.remove(victim);
                history.remove(victim);
                continue;
            }
            total -= lines.remove(0).text.length();
        }
    }

    /**
     * Moves a conversation to a new key, merging into any existing one (older lines first):
     * used when a friend's PUID gets confirmed, so the "name:<nome>" thread follows the PUID.
     */
    public static void rekey(String from, String to){
        if(from == null || to == null || to.isEmpty() || from.equals(to)) return;
        ensureLoaded();
        Seq<Message> old = history.remove(from);
        keyOrder.remove(from);
        if(old == null || old.isEmpty()) return;
        Seq<Message> lines = history.get(to);
        if(lines == null){
            history.put(to, old);
            keyOrder.add(to);
        }else{
            Seq<Message> merged = new Seq<>(old);
            merged.addAll(lines);
            lines.clear();
            lines.addAll(merged);
            while(lines.size > maxHistory) lines.remove(0);
        }
        int movedUnread = unread.get(from, 0);
        unread.remove(from);
        if(movedUnread > 0) unread.put(to, unread.get(to, 0) + movedUnread);
        messageCount++;
        dirty = true;
        saveNow();
    }

    /** Appends a locally composed message to a conversation (echo), optionally marked pending delivery. */
    public static Message addLocalEcho(String convKey, String text, long replyTo, boolean pending){
        ensureLoaded();
        Message message = new Message();
        message.id = newId();
        message.mine = true;
        message.replyTo = replyTo;
        message.text = clampText(text);
        message.pending = pending;
        append(message, convKey);
        return message;
    }

    /** Queues a message for a friend who is not reachable right now; the outbox flush delivers it later. */
    public static Message queueMessage(String convKey, String text, long replyTo){
        return addLocalEcho(convKey, text, replyTo, true);
    }

    public static int pendingCount(){
        int total = 0;
        for(Seq<Message> lines : history.values()){
            for(Message message : lines) if(message.pending && message.mine) total++;
        }
        return total;
    }

    private static long lastFlushAt;

    /**
     * Store-and-forward: (re)sends unacknowledged messages in order per conversation, throttled
     * to once every 5s, only over EOS P2P to a confirmed friend PUID. Private text never falls
     * back to the public server chat: without a PUID it simply stays pending. Stops per
     * conversation at the first message EOS refuses so ordering survives.
     */
    public static void flushOutbox(){
        long now = System.currentTimeMillis();
        if(now - lastFlushAt < 5000) return;
        lastFlushAt = now;
        ensureLoaded();
        if(!EosBridge.isAvailable()){
            //queued messages and reactions still have to reach the disk while offline
            if(dirty) saveNow();
            return;
        }

        for(String convKey : new Seq<>(keyOrder)){
            String puid = convKey;
            if(convKey.startsWith("name:")){
                //queued before the friend's PUID was confirmed: move the thread under the PUID first
                String linked = puidForConvName(convKey.substring(5));
                if(linked.isEmpty()) continue;
                rekey(convKey, linked);
                puid = linked;
            }
            Seq<Message> lines = history.get(puid);
            if(lines == null || !Friends.isFriendPuid(puid)) continue;
            int sentNow = 0;
            for(Message message : lines){
                if(!message.pending || !message.mine) continue;
                if(message.sent && (message.attempts >= maxSendAttempts || now - message.lastAttemptAt < resendMillis)) continue;
                byte[] packet = textPacket(message.id, message.replyTo, message.text);
                if(!EosBridge.nativeSendPacket(puid, socketName, packet, packet.length, true)) break; //keep the rest queued behind this one, in order
                message.sent = true;
                message.lastAttemptAt = now;
                message.attempts++;
                messageCount++;
                dirty = true;
                if(++sentNow >= 10) break;
            }
        }
        if(dirty) saveNow();
    }

    /** PUID of the friend whose conversation key is "name:" + {@code key}, or "" while none is confirmed. */
    private static String puidForConvName(String key){
        for(Friends.Friend friend : Friends.load()){
            if(friend.puid != null && !friend.puid.isEmpty() && friend.name.trim().toLowerCase().equals(key)) return friend.puid;
        }
        return "";
    }

    /** Legacy text-only append used by tests/tools. */
    public static void addHistory(String puid, String line){
        ensureLoaded();
        Message message = new Message();
        message.id = newId();
        message.text = clampText(line);
        append(message, puid);
    }

    public static Seq<Message> history(String puid){
        ensureLoaded();
        Seq<Message> lines = puid == null ? null : history.get(puid);
        return lines == null ? new Seq<>() : lines;
    }

    /** Clears the unread badge for one conversation (opening it counts as reading). */
    public static void markRead(String puid){
        if(puid != null && !puid.isEmpty()) unread.remove(puid);
    }

    public static int totalUnread(){
        int total = 0;
        for(int count : unread.values()) total += count;
        return total;
    }

    /** Writes the local history file (throttled callers: add/send/receive paths). */
    public static void saveNow(){
        Fi file = historyFile();
        if(file == null) return;
        StringBuilder sb = new StringBuilder();
        for(String puid : keyOrder){
            Seq<Message> lines = history.get(puid);
            if(lines == null) continue;
            for(Message message : lines){
                if(sb.length() > 0) sb.append('\n');
                sb.append(puid).append('\t')
                    .append(message.id).append('\t')
                    .append(message.replyTo).append('\t')
                    .append(message.mine ? 1 : 0).append('\t')
                    .append(message.myMask).append('\t')
                    .append(escape(message.text)).append('\t')
                    .append(!message.pending ? 0 : message.sent ? 2 : 1);
            }
        }
        lastSaveAt = System.currentTimeMillis();
        try{
            //write-then-move so a crash mid-write never leaves a truncated history
            Fi temp = file.sibling(historyFileName + ".tmp");
            temp.writeString(sb.toString(), false, "UTF-8");
            replaceWith(temp, file);
            dirty = false;
            if(Core.settings.has(legacySettingsKey)) Core.settings.remove(legacySettingsKey);
        }catch(Throwable e){
            arc.util.Log.err("[FriendsChat] could not save history", e);
        }
    }

    /**
     * Moves {@code temp} over {@code file} without a window where only half of it exists.
     * Fi.moveTo falls back to copy+delete when renameTo fails, which on Windows is every time the
     * destination exists; java.nio.file is missing on Android 7 (minSdk 24), where renameTo already replaces.
     */
    private static void replaceWith(Fi temp, Fi file) throws java.io.IOException{
        if(temp.file().renameTo(file.file())) return;
        java.nio.file.Path from = temp.file().toPath(), to = file.file().toPath();
        try{
            java.nio.file.Files.move(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        }catch(java.nio.file.AtomicMoveNotSupportedException e){
            java.nio.file.Files.move(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Fi historyFile(){
        return Vars.dataDirectory == null ? null : Vars.dataDirectory.child(historyFileName);
    }

    /** Flushes pending history writes, if any. */
    public static void flush(){
        if(dirty) saveNow();
    }

    /** Exports one friend's conversation to a plain text file in the game data dir; @return the file, or null on failure. */
    public static Fi export(String puid, String displayName){
        try{
            ensureLoaded();
            Seq<Message> lines = history.get(puid);
            String safe = (displayName == null ? "friend" : displayName).replaceAll("[^A-Za-z0-9_-]", "_");
            Fi file = Vars.dataDirectory.child("chat-export-" + safe + ".txt");
            StringBuilder sb = new StringBuilder();
            sb.append("Orbital chat export - ").append(displayName == null ? puid : displayName).append('\n');
            if(lines != null){
                for(Message line : lines){
                    if(line.replyTo != 0) sb.append("[reply to #").append(line.replyTo).append("] ");
                    sb.append(line.mine ? "me: " : "them: ").append(line.text);
                    StringBuilder reactions = new StringBuilder();
                    for(int i = 0; i < reactionCodePoints.length; i++){
                        if(line.reactionCounts[i] > 0) reactions.append(' ').appendCodePoint(reactionCodePoints[i]).append('x').append(line.reactionCounts[i]);
                    }
                    if(reactions.length() > 0) sb.append("  [reactions:").append(reactions).append(" ]");
                    sb.append('\n');
                }
            }
            file.writeString(sb.toString(), false);
            return file;
        }catch(Throwable e){
            arc.util.Log.err("[FriendsChat] export failed", e);
            return null;
        }
    }

    /** Clears the in-memory cache only (next access reloads from local settings). */
    public static void clearMemory(){
        history.clear();
        keyOrder.clear();
        senderReactions.clear();
        unread.clear();
        loaded = false;
    }

    /** Clears memory and the persisted local history. Chat has no online copy to clear. */
    public static void clear(){
        clearMemory();
        Core.settings.remove(legacySettingsKey);
        Fi file = historyFile();
        if(file != null) file.delete();
        dirty = false;
    }

    private static void ensureLoaded(){
        if(loaded) return;
        loaded = true;
        Fi file = historyFile();
        String raw = null;
        try{
            if(file != null && file.exists()) raw = file.readString("UTF-8");
            //a save interrupted between the write and the move leaves only the complete temp file
            Fi temp = file == null ? null : file.sibling(historyFileName + ".tmp");
            if((raw == null || raw.isEmpty()) && temp != null && temp.exists()) raw = temp.readString("UTF-8");
        }catch(Throwable e){
            arc.util.Log.err("[FriendsChat] could not read history", e);
        }
        //one-time migration from the old settings blob
        boolean legacy = false;
        if(raw == null){
            raw = Core.settings.getString(legacySettingsKey, "");
            legacy = raw != null && !raw.isEmpty();
        }
        if(raw == null || raw.isEmpty()) return;
        for(String row : raw.split("\n")){
            int tab = row.indexOf('\t');
            if(tab <= 0) continue;
            String puid = row.substring(0, tab);
            String rest = row.substring(tab + 1);
            Message message = new Message();
            String[] fields = rest.split("\t", -1);
            if(fields.length >= 5 && isLong(fields[0])){
                //v2 row: id, replyTo, mine, myMask, escaped text[, state 0 delivered / 1 pending / 2 sent] (tabs inside text are escaped, so this is exact)
                message.id = parseLong(fields[0]);
                message.replyTo = parseLong(fields[1]);
                message.mine = fields[2].equals("1");
                message.myMask = (int)parseLong(fields[3]);
                String state = fields[fields.length - 1];
                boolean hasPending = fields.length >= 6 && (state.equals("0") || state.equals("1") || state.equals("2"));
                message.pending = hasPending && !state.equals("0");
                message.sent = hasPending && state.equals("2");
                message.text = clampText(unescape(joinFrom(fields, 4, hasPending ? fields.length - 1 : fields.length)));
                if(message.myMask != 0){
                    senderReactions.put(selfKey + "#" + message.id, message.myMask);
                    for(int i = 0; i < reactionCodePoints.length; i++){
                        if((message.myMask & (1 << i)) != 0) message.reactionCounts[i]++;
                    }
                }
            }else{
                //legacy row: puid<TAB>text
                message.id = newId();
                message.text = clampText(unescape(rest));
            }
            Seq<Message> lines = history.get(puid);
            if(lines == null){
                lines = new Seq<>();
                history.put(puid, lines);
                keyOrder.add(puid);
            }
            lines.add(message);
            while(lines.size > maxHistory) lines.remove(0);
        }
        while(keyOrder.size > maxFriendsStored){
            history.remove(keyOrder.remove(0));
        }
        trimToBudget(null);
        if(legacy){
            dirty = true;
            saveNow();
        }
    }

    private static String joinFrom(String[] fields, int from){
        return joinFrom(fields, from, fields.length);
    }

    private static String joinFrom(String[] fields, int from, int toExclusive){
        StringBuilder sb = new StringBuilder();
        for(int i = from; i < toExclusive; i++){
            if(sb.length() > 0) sb.append('\t');
            sb.append(fields[i]);
        }
        return sb.toString();
    }

    private static boolean isLong(String text){
        try{
            Long.parseLong(text.trim());
            return true;
        }catch(Throwable e){
            return false;
        }
    }

    private static long parseLong(String text){
        try{
            return Long.parseLong(text.trim());
        }catch(Throwable e){
            return 0;
        }
    }

    private static String escape(String line){
        return line.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t");
    }

    private static String unescape(String line){
        StringBuilder sb = new StringBuilder();
        for(int i = 0; i < line.length(); i++){
            char c = line.charAt(i);
            if(c == '\\' && i + 1 < line.length()){
                char next = line.charAt(++i);
                sb.append(next == 'n' ? '\n' : next == 't' ? '\t' : next);
            }else{
                sb.append(c);
            }
        }
        return sb.toString();
    }
}

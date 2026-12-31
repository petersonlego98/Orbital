package orbital.net.events;

import arc.*;
import arc.struct.*;
import arc.util.*;
import orbital.game.EventType.*;
import orbital.gen.*;

import java.io.*;

/**
 * Bridge between the in-process {@code Events.fire(...)} stream and the authoritative append-only
 * {@link EventStore}. Installed by the server (never by a client): the server is the only writer,
 * so every logged event has exactly one sequence number assigned in commit order.
 *
 * <p>Payloads are intentionally tiny. Entities and tiles are identified by their integer id/pos;
 * anything the client already knows is not repeated. This is the whole point of the format: the
 * wire carries "what happened", not "what the world looks like now".</p>
 *
 * <p>Besides the discrete hooks, {@link #sampleUnits()} emits position, health and attribute
 * changes at a fixed interval (see {@code orbital.positionInterval}, default 100 ms). The
 * replicator calls it before flushing, so moving units reach the clients even though the
 * authoritative mode does not send full entity snapshots anymore.</p>
 */
public final class EventRecorder{
    private final EventStore store;

    /** True while the recorder is installed; guarded so a second install cannot duplicate events. */
    private static boolean installed;

    /** Sampling interval in milliseconds; {@code -Dorbital.positionInterval=...}. */
    private static final long positionIntervalMs = parseInterval(System.getProperty("orbital.positionInterval"));
    /** Below these deltas an entity is considered unchanged and costs no event. */
    private static final float positionEpsilon = 0.5f, rotationEpsilon = 0.01f, elevationEpsilon = 0.02f;

    private final IntMap<UnitSample> samples = new IntMap<>();
    private long lastSampleTime = -1;

    public EventRecorder(EventStore store){
        this.store = store;
    }

    /** Last sampled state of one unit, used to suppress unchanged samples. */
    private static final class UnitSample{
        float x, y, rotation, health, elevation;
        int team;

        UnitSample(float x, float y, float rotation, float health, int team, float elevation){
            this.x = x;
            this.y = y;
            this.rotation = rotation;
            this.health = health;
            this.team = team;
            this.elevation = elevation;
        }
    }

    /** Registers the listeners once. Call on the server before the world starts. */
    public void install(){
        if(installed) return;
        installed = true;

        Events.on(TileChangeEvent.class, e -> {
            if(e.tile != null) record(EventTypeIds.TILE_CHANGE,
                varint(e.tile.pos()), varint(e.tile.block().id), varint(e.tile.build == null ? -1 : e.tile.build.team.id));
        });
        Events.on(TileFloorChangeEvent.class, e -> {
            if(e.tile != null) record(EventTypeIds.TILE_FLOOR_CHANGE,
                varint(e.tile.pos()), varint(e.floor.id));
        });
        Events.on(TileOverlayChangeEvent.class, e -> {
            if(e.tile != null) record(EventTypeIds.TILE_OVERLAY_CHANGE,
                varint(e.tile.pos()), varint(e.overlay.id));
        });

        Events.on(BlockBuildBeginEvent.class, e -> record(EventTypeIds.BUILD_BEGIN,
            varint(e.tile.pos()), varint(e.team.id), bool(e.breaking)));
        Events.on(BlockBuildEndEvent.class, e -> record(EventTypeIds.BUILD_END,
            varint(e.tile.pos()), varint(e.team.id), bool(e.breaking)));

        Events.on(BlockDestroyEvent.class, e -> record(EventTypeIds.BUILD_DESTROYED, varint(e.tile.pos())));
        Events.on(BuildTeamChangeEvent.class, e -> {
            if(e.build != null) record(EventTypeIds.BUILD_TEAM_CHANGE,
                varint(e.build.pos()), varint(e.build.team.id), varint(e.previous.id));
        });
        Events.on(ConfigEvent.class, e -> {
            if(e.tile != null) record(EventTypeIds.CONFIG, varint(e.tile.pos()), string(String.valueOf(e.value)));
        });

        Events.on(UnitCreateEvent.class, e -> {
            if(e.unit == null) return;
            Unit u = e.unit;
            //Full spawn state: id, type, team, position and rotation. The client creates the unit
            //with the server-assigned id, so later position/health events find the same entity.
            record(EventTypeIds.UNIT_SPAWN, varint(u.id), varint(u.type.id), varint(u.team.id),
                floatField(u.x), floatField(u.y), floatField(u.rotation));
        });
        Events.on(UnitDestroyEvent.class, e -> {
            if(e.unit != null) record(EventTypeIds.UNIT_DESTROY, varint(e.unit.id));
        });
        Events.on(UnitDamageEvent.class, e -> {
            //Fired after the damage was applied (Damage.java), so health is already the new value.
            if(e.unit != null) record(EventTypeIds.UNIT_HEALTH, varint(e.unit.id), floatField(e.unit.health));
        });
        Events.on(BuildDamageEvent.class, e -> {
            //Fired after the building took the damage (BuildingComp.damage), same reasoning.
            if(e.build != null) record(EventTypeIds.BUILD_HEALTH, varint(e.build.pos()), floatField(e.build.health));
        });
        Events.on(BulletCreateEvent.class, e -> {
            if(e.bullet != null) record(EventTypeIds.BULLET_CREATE, varint(e.bullet.id()));
        });

        Events.on(WithdrawEvent.class, e -> record(EventTypeIds.ITEM_WITHDRAW,
            varint(e.tile.pos()), varint(e.item.id), varint(e.amount)));
        Events.on(DepositEvent.class, e -> record(EventTypeIds.ITEM_DEPOSIT,
            varint(e.tile.pos()), varint(e.item.id), varint(e.amount)));

        Events.on(WaveEvent.class, e -> record(EventTypeIds.WAVE,
            varint(orbital.Vars.state == null ? 0 : orbital.Vars.state.wave)));
        Events.on(GameOverEvent.class, e -> record(EventTypeIds.GAME_OVER, bool(e.winner != null)));
        Events.on(PlayerChatEvent.class, e -> record(EventTypeIds.CHAT,
            varint(e.player == null ? -1 : e.player.id), string(e.message)));
    }

    /** Records one event with the current authoritative tick and a server source id. */
    public long record(int typeId, byte[]... fields){
        return recordFrom(EventRecord.SERVER_SOURCE, typeId, fields);
    }

    /**
     * Emits position, health and attribute changes for the live units. Called by the replicator
     * before each flush, at most once per {@code orbital.positionInterval} milliseconds. Unchanged
     * units cost nothing; a unit seen for the first time gets a full initial sample.
     */
    public void sampleUnits(){
        if(!installed || positionIntervalMs <= 0) return;
        long now = System.currentTimeMillis();
        if(lastSampleTime >= 0 && now - lastSampleTime < positionIntervalMs) return;
        lastSampleTime = now;

        IntSet seen = new IntSet();
        for(Unit unit : Groups.unit){
            if(unit == null) continue;
            seen.add(unit.id);
            UnitSample previous = samples.get(unit.id);
            if(previous == null){
                //unit that existed before the recorder (a loaded save, for example): full state
                record(EventTypeIds.UNIT_POSITION, varint(unit.id), floatField(unit.x), floatField(unit.y),
                    floatField(unit.rotation));
                record(EventTypeIds.UNIT_HEALTH, varint(unit.id), floatField(unit.health));
                record(EventTypeIds.UNIT_ATTRIBUTE, varint(unit.id), string("team"), zigzag(unit.team.id));
                samples.put(unit.id, new UnitSample(unit.x, unit.y, unit.rotation, unit.health,
                    unit.team.id, unit.elevation));
                continue;
            }
            if(Math.abs(unit.x - previous.x) > positionEpsilon || Math.abs(unit.y - previous.y) > positionEpsilon
                || Math.abs(unit.rotation - previous.rotation) > rotationEpsilon){
                record(EventTypeIds.UNIT_POSITION, varint(unit.id), floatField(unit.x), floatField(unit.y),
                    floatField(unit.rotation));
                previous.x = unit.x;
                previous.y = unit.y;
                previous.rotation = unit.rotation;
            }
            if(Math.abs(unit.health - previous.health) > 0.005f){
                record(EventTypeIds.UNIT_HEALTH, varint(unit.id), floatField(unit.health));
                previous.health = unit.health;
            }
            if(unit.team.id != previous.team){
                record(EventTypeIds.UNIT_ATTRIBUTE, varint(unit.id), string("team"), zigzag(unit.team.id));
                previous.team = unit.team.id;
            }
            if(Math.abs(unit.elevation - previous.elevation) > elevationEpsilon){
                record(EventTypeIds.UNIT_ATTRIBUTE, varint(unit.id), string("elevation"),
                    zigzag(Math.round(unit.elevation * 100f)));
                previous.elevation = unit.elevation;
            }
        }

        //Forget units that no longer exist so a recycled id starts from a full sample again.
        IntSeq stale = new IntSeq();
        for(IntMap.Entry<UnitSample> entry : samples.entries()){
            if(!seen.contains(entry.key)) stale.add(entry.key);
        }
        for(int i = 0; i < stale.size; i++) samples.remove(stale.get(i));
    }

    /** Records a player-originated event (input, chat command, build order). */
    public long recordFrom(int playerId, int typeId, byte[]... fields){
        try{
            return store.append(currentTick(), playerId, typeId, join(fields));
        }catch(IOException e){
            Log.err("[eventstore] failed to record @ from player @: @",
                EventTypeIds.name(typeId), playerId, e.getMessage());
            return -1;
        }
    }

    public EventStore store(){
        return store;
    }

    private static long currentTick(){
        return orbital.Vars.state == null ? 0 : (long)orbital.Vars.state.tick;
    }

    //region compact payload helpers

    /** Unsigned LEB128 varint, written straight into a small array (no stream allocation). */
    public static byte[] varint(long value){
        byte[] buf = new byte[10];
        int n = 0;
        long v = value;
        while((v & ~0x7FL) != 0){
            buf[n++] = (byte)((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        buf[n++] = (byte)v;
        return n == buf.length ? buf : java.util.Arrays.copyOf(buf, n);
    }

    public static byte[] bool(boolean value){
        return new byte[]{(byte)(value ? 1 : 0)};
    }

    /** Signed value with zigzag encoding; small magnitudes cost one byte. */
    public static byte[] zigzag(long value){
        return varint((value << 1) ^ (value >> 63));
    }

    /** Float quantized to hundredths (0.01 resolution) as a zigzag varint. */
    public static byte[] floatField(float value){
        return zigzag(Math.round(value * 100f));
    }

    private static long parseInterval(String value){
        if(value == null) return 100L;
        try{
            long parsed = Long.parseLong(value);
            return parsed >= 0 ? parsed : 100L;
        }catch(NumberFormatException invalid){
            return 100L;
        }
    }

    public static byte[] string(String value){
        if(value == null) return new byte[0];
        byte[] utf8 = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] len = varint(utf8.length);
        byte[] out = new byte[len.length + utf8.length];
        System.arraycopy(len, 0, out, 0, len.length);
        System.arraycopy(utf8, 0, out, len.length, utf8.length);
        return out;
    }

    /** Concatenates already-encoded fields into one payload. */
    public static byte[] join(byte[]... parts){
        int length = 0;
        for(byte[] part : parts) length += part.length;
        byte[] result = new byte[length];
        int offset = 0;
        for(byte[] part : parts){
            System.arraycopy(part, 0, result, offset, part.length);
            offset += part.length;
        }
        return result;
    }

    //endregion
}

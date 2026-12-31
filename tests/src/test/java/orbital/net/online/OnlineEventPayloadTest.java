package orbital.net.online;

import orbital.net.events.*;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Payloads for the online events added for position, damage, items and attributes. */
class OnlineEventPayloadTest{
    private static DataInput input(byte[] data){
        return new DataInputStream(new ByteArrayInputStream(data));
    }

    @Test void floatFieldRoundTripsAtCentimeterPrecision() throws IOException{
        float[] values = {0f, 1.25f, -3.5f, 1234.56f, -0.01f};
        for(float value : values){
            byte[] field = EventRecorder.floatField(value);
            float decoded = EventCodec.readZigZag(input(field)) / 100f;
            assertEquals(Math.round(value * 100f) / 100f, decoded, 0.0001f, "value " + value);
        }
    }

    @Test void newTypeIdsHaveNames(){
        assertEquals("unit.position", EventTypeIds.name(EventTypeIds.UNIT_POSITION));
        assertEquals("unit.health", EventTypeIds.name(EventTypeIds.UNIT_HEALTH));
        assertEquals("unit.attribute", EventTypeIds.name(EventTypeIds.UNIT_ATTRIBUTE));
        assertEquals("unit.spawn", EventTypeIds.name(EventTypeIds.UNIT_SPAWN));
    }

    @Test void positionPayloadDecodes() throws IOException{
        //id=42, x=320.25, y=-64.5, rotation=90
        byte[] payload = EventRecorder.join(
            EventRecorder.varint(42),
            EventRecorder.floatField(320.25f),
            EventRecorder.floatField(-64.5f),
            EventRecorder.floatField(90f));

        DataInput in = input(payload);
        assertEquals(42, EventCodec.readVarInt(in));
        assertEquals(320.25f, EventCodec.readZigZag(in) / 100f, 0.0001f);
        assertEquals(-64.5f, EventCodec.readZigZag(in) / 100f, 0.0001f);
        assertEquals(90f, EventCodec.readZigZag(in) / 100f, 0.0001f);
    }

    @Test void spawnPayloadDecodesWithTeamAndType() throws IOException{
        //id=7, type=12, team=3, x=16, y=32, rotation=180
        byte[] payload = EventRecorder.join(
            EventRecorder.varint(7),
            EventRecorder.varint(12),
            EventRecorder.varint(3),
            EventRecorder.floatField(16f),
            EventRecorder.floatField(32f),
            EventRecorder.floatField(180f));

        DataInput in = input(payload);
        assertEquals(7, EventCodec.readVarInt(in));
        assertEquals(12, EventCodec.readVarInt(in));
        assertEquals(3, EventCodec.readVarInt(in));
        assertEquals(16f, EventCodec.readZigZag(in) / 100f, 0.0001f);
        assertEquals(32f, EventCodec.readZigZag(in) / 100f, 0.0001f);
        assertEquals(180f, EventCodec.readZigZag(in) / 100f, 0.0001f);
    }

    @Test void itemAndAttributePayloadsSurviveTheBatch() throws IOException{
        byte[] deposit = EventRecorder.join(EventRecorder.varint(100), EventRecorder.varint(3), EventRecorder.varint(25));
        byte[] withdraw = EventRecorder.join(EventRecorder.varint(100), EventRecorder.varint(3), EventRecorder.varint(10));
        byte[] attribute = EventRecorder.join(EventRecorder.varint(7), EventRecorder.string("team"), EventRecorder.zigzag(2));

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutput out = new DataOutputStream(bytes);
        try{
            EventCodec.write(out, new EventRecord(0, 1, -1, EventTypeIds.ITEM_DEPOSIT, deposit));
            EventCodec.write(out, new EventRecord(1, 2, -1, EventTypeIds.ITEM_WITHDRAW, withdraw));
            EventCodec.write(out, new EventRecord(2, 3, -1, EventTypeIds.UNIT_ATTRIBUTE, attribute));
        }catch(IOException e){
            throw new AssertionError(e);
        }

        List<int[]> seen = new ArrayList<>();
        List<byte[]> payloads = new ArrayList<>();
        EventApplier applier = new EventApplier((type, payload) -> {
            seen.add(new int[]{type});
            payloads.add(payload);
        });
        assertEquals(3, applier.apply(bytes.toByteArray()));

        assertEquals(EventTypeIds.ITEM_DEPOSIT, seen.get(0)[0]);
        assertEquals(EventTypeIds.ITEM_WITHDRAW, seen.get(1)[0]);
        assertEquals(EventTypeIds.UNIT_ATTRIBUTE, seen.get(2)[0]);

        DataInput in = input(payloads.get(2));
        assertEquals(7, EventCodec.readVarInt(in));
        int length = (int)EventCodec.readVarInt(in);
        byte[] utf8 = new byte[length];
        try{
            in.readFully(utf8);
        }catch(IOException e){
            throw new AssertionError(e);
        }
        assertEquals("team", new String(utf8, java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(2, EventCodec.readZigZag(in));
    }
}

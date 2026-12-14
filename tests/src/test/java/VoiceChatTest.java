import orbital.net.VoiceChat;
import orbital.net.VoiceGate;
import orbital.net.VoiceJitterBuffer;
import org.junit.jupiter.api.*;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.*;

/** Pure logic of the push-to-talk voice path: packet header, jitter buffer ordering and the silence gate. No audio device involved. */
public class VoiceChatTest{

    private static byte[] frame(int marker){
        byte[] pcm = new byte[VoiceChat.frameBytes];
        pcm[0] = (byte)marker;
        return pcm;
    }

    /** A frame where every sample has the given amplitude (little-endian PCM16). */
    private static byte[] tone(int amplitude){
        byte[] pcm = new byte[VoiceChat.frameBytes];
        for(int i = 0; i < pcm.length; i += 2){
            int sample = (i / 2) % 2 == 0 ? amplitude : -amplitude;
            pcm[i] = (byte)sample;
            pcm[i + 1] = (byte)(sample >> 8);
        }
        return pcm;
    }

    private static byte[] concat(byte[] a, byte[] b){
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    @Test
    void packetCarriesTheSequenceNumberAfterTheNewMagic(){
        byte[] pcm = {10, 20, 30, 40};
        byte[] packet = VoiceChat.packet(0xABCD, pcm);
        assertEquals(VoiceChat.magicSeq.length + 2 + pcm.length, packet.length);

        ByteBuffer buffer = ByteBuffer.wrap(packet);
        assertEquals(0xABCD, VoiceChat.readHeader(buffer));
        assertEquals(pcm.length, buffer.remaining(), "the header must leave the buffer at the first PCM byte");
        assertEquals(10, buffer.get());
    }

    @Test
    void sequenceNumberIsSixteenBitsWide(){
        assertEquals(0, VoiceChat.readHeader(ByteBuffer.wrap(VoiceChat.packet(0, new byte[2]))));
        assertEquals(0xFFFF, VoiceChat.readHeader(ByteBuffer.wrap(VoiceChat.packet(0xFFFF, new byte[2]))));
        assertEquals(1, VoiceChat.readHeader(ByteBuffer.wrap(VoiceChat.packet(0x10001, new byte[2]))), "higher bits are cut off");
    }

    @Test
    void legacyPacketsWithoutSequenceAreStillRecognised(){
        byte[] pcm = {1, 2, 3, 4};
        ByteBuffer buffer = ByteBuffer.wrap(concat(VoiceChat.magic, pcm));
        assertEquals(VoiceChat.headerLegacy, VoiceChat.readHeader(buffer));
        assertEquals(pcm.length, buffer.remaining(), "a legacy packet has no sequence bytes to skip");
    }

    @Test
    void otherPacketsAreNotVoice(){
        assertEquals(VoiceChat.headerNotVoice, VoiceChat.readHeader(ByteBuffer.wrap(new byte[]{9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9})));
        assertEquals(VoiceChat.headerNotVoice, VoiceChat.readHeader(ByteBuffer.wrap(new byte[]{1, 2})));
        assertEquals(VoiceChat.headerNotVoice, VoiceChat.readHeader(ByteBuffer.wrap("ORBVOICE9xxxx".getBytes(java.nio.charset.StandardCharsets.UTF_8))));

        //tryReceive leaves a packet that is not voice untouched for the gameplay parser
        ByteBuffer game = ByteBuffer.wrap(new byte[]{9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9, 9});
        assertFalse(VoiceChat.tryReceive("puid-x", game));
        assertEquals(0, game.position());
    }

    @Test
    void bothVoiceFormatsAreConsumedEvenWhenTheFrameIsRejected(){
        //odd-sized payloads are dropped before any friend or audio check, but the packet is still voice
        ByteBuffer current = ByteBuffer.wrap(VoiceChat.packet(7, new byte[]{1, 2, 3}));
        assertTrue(VoiceChat.tryReceive("puid-x", current));
        assertEquals(current.limit(), current.position());

        ByteBuffer legacy = ByteBuffer.wrap(concat(VoiceChat.magic, new byte[]{1, 2, 3}));
        assertTrue(VoiceChat.tryReceive("puid-x", legacy));
        assertEquals(legacy.limit(), legacy.position());
    }

    @Test
    void jitterBufferWaitsForTheCushionThenPlaysInOrder(){
        VoiceJitterBuffer buffer = new VoiceJitterBuffer();
        for(int i = 0; i < VoiceJitterBuffer.targetFrames - 1; i++){
            assertTrue(buffer.push(100 + i, frame(i), i * 20));
            assertNull(buffer.pop(i * 20), "playback must not start before the cushion is full");
        }
        assertTrue(buffer.push(103, frame(3), 60));
        for(int i = 0; i < 4; i++){
            assertEquals(i, buffer.pop(60 + i * 20)[0]);
        }
        assertNull(buffer.pop(140));
    }

    @Test
    void jitterBufferReordersFramesThatArriveOutOfOrder(){
        VoiceJitterBuffer buffer = new VoiceJitterBuffer();
        int[] arrival = {2, 0, 3, 1, 5, 4};
        for(int seq : arrival){
            assertTrue(buffer.push(seq, frame(seq), 0));
        }
        for(int expected = 0; expected < arrival.length; expected++){
            assertEquals(expected, buffer.pop(0)[0]);
        }
    }

    @Test
    void jitterBufferSkipsLostFramesAndDropsLateAndDuplicateOnes(){
        VoiceJitterBuffer buffer = new VoiceJitterBuffer();
        for(int seq : new int[]{0, 1, 3, 4}){
            assertTrue(buffer.push(seq, frame(seq), 0));
        }
        assertFalse(buffer.push(3, frame(99), 0), "a duplicate must not replace the buffered frame");
        assertEquals(0, buffer.pop(0)[0]);
        assertEquals(1, buffer.pop(0)[0]);
        assertEquals(3, buffer.pop(0)[0], "frame 2 never arrived and is skipped");
        assertEquals(1, buffer.lost());
        assertFalse(buffer.push(2, frame(2), 0), "frame 2 arriving after its turn is late");
        assertEquals(4, buffer.pop(0)[0]);
    }

    @Test
    void jitterBufferFollowsTheSequenceAcrossTheSixteenBitWrap(){
        VoiceJitterBuffer buffer = new VoiceJitterBuffer();
        int[] sequence = {65534, 65535, 0, 1, 2};
        //arrive shuffled across the wrap
        for(int index : new int[]{1, 0, 3, 2, 4}){
            assertTrue(buffer.push(sequence[index], frame(index), 0));
        }
        for(int expected = 0; expected < sequence.length; expected++){
            assertEquals(expected, buffer.pop(0)[0]);
        }
    }

    @Test
    void jitterBufferRebuildsTheCushionAfterAnUnderrun(){
        VoiceJitterBuffer buffer = new VoiceJitterBuffer();
        for(int seq = 0; seq < 4; seq++) buffer.push(seq, frame(seq), 0);
        for(int seq = 0; seq < 4; seq++) assertNotNull(buffer.pop(0));
        assertNull(buffer.pop(20), "empty: underrun");
        assertFalse(buffer.push(3, frame(3), 30), "do not replay a late duplicate after an underrun");

        buffer.push(4, frame(4), 40);
        assertNull(buffer.pop(40), "one frame is not a cushion yet");
        buffer.push(5, frame(5), 60);
        buffer.push(6, frame(6), 80);
        buffer.push(7, frame(7), 100);
        assertEquals(4, buffer.pop(100)[0]);
    }

    @Test
    void jitterBufferFlushesAShortBurstThatNeverFillsTheCushion(){
        VoiceJitterBuffer buffer = new VoiceJitterBuffer();
        buffer.push(10, frame(1), 0);
        buffer.push(11, frame(2), 20);
        assertNull(buffer.pop(100));
        assertEquals(1, buffer.pop(VoiceJitterBuffer.flushMillis)[0]);
        assertEquals(2, buffer.pop(VoiceJitterBuffer.flushMillis + 20)[0]);
    }

    @Test
    void jitterBufferStartsOverWhenTheSenderJumpsOrGoesQuiet(){
        VoiceJitterBuffer buffer = new VoiceJitterBuffer();
        for(int seq = 0; seq < 4; seq++) buffer.push(seq, frame(seq), 0);
        assertNotNull(buffer.pop(0));

        //a jump far beyond the buffer is a new stream: the old frames are dropped
        for(int seq = 0; seq < 4; seq++) assertTrue(buffer.push(5000 + seq, frame(50 + seq), 20));
        assertEquals(4, buffer.buffered());
        assertEquals(50, buffer.pop(20)[0]);

        //after a long pause even a sequence number just behind the playback position is accepted
        while(buffer.pop(40) != null);
        long later = 40 + VoiceJitterBuffer.idleResetMillis + 1;
        assertTrue(buffer.push(4990, frame(77), later));
        assertEquals(77, buffer.pop(later + VoiceJitterBuffer.flushMillis)[0]);
    }

    @Test
    void silenceGateBlocksQuietFramesAndPassesLoudOnes(){
        VoiceGate gate = new VoiceGate();
        assertFalse(gate.accept(tone(0), VoiceChat.frameBytes, 0), "digital silence is never sent");
        assertFalse(gate.accept(tone(40), VoiceChat.frameBytes, 20), "room noise stays below the threshold");
        assertTrue(gate.accept(tone(4000), VoiceChat.frameBytes, 40));
        assertEquals(4000, VoiceGate.rms(tone(4000), VoiceChat.frameBytes), 0.5);
        assertEquals(0, VoiceGate.rms(new byte[0], 0), 0.0);
    }

    @Test
    void silenceGateKeepsSendingDuringTheHangover(){
        VoiceGate gate = new VoiceGate(260, 300);
        assertTrue(gate.accept(tone(3000), VoiceChat.frameBytes, 1000));
        assertTrue(gate.accept(tone(0), VoiceChat.frameBytes, 1020), "word endings must not be clipped");
        assertTrue(gate.accept(tone(0), VoiceChat.frameBytes, 1300));
        assertFalse(gate.accept(tone(0), VoiceChat.frameBytes, 1301), "the hangover is over");
        assertTrue(gate.accept(tone(3000), VoiceChat.frameBytes, 1400), "speech reopens the gate at once");

        gate.reset();
        assertFalse(gate.accept(tone(0), VoiceChat.frameBytes, 1410), "a new capture starts closed");
    }

    @Test
    void captureFlagFollowsTheLaunchers(){
        VoiceChat.setCapturing(true);
        assertTrue(VoiceChat.capturing());
        VoiceChat.setCapturing(false);
        assertFalse(VoiceChat.capturing());
        assertNotNull(VoiceChat.lastSpeakerPuid());
        assertTrue(VoiceChat.lastVoiceMillis() >= 0);
    }
}

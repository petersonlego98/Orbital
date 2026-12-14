import arc.struct.IntMap;
import orbital.ui.EmojiAtlas;
import orbital.ui.Friends;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The emoji atlas manifest parser is pure (no GL, no files), so its header/rect/UV rules are pinned here. */
public class EmojiAtlasManifestTest{

    @Test
    void headerLineIsReadBeforeTheRects(){
        //CRLF line ends, as the shipped manifest has them
        EmojiAtlas.Manifest manifest = EmojiAtlas.parseManifest("3072 2752\r\n169 6 3 52 58\r\n128293 1097 1669 45 54\r\n");
        assertEquals(3072, manifest.width);
        assertEquals(2752, manifest.height);
        assertTrue(manifest.valid(), "a manifest with a header and rects must not be marked as failed");
        assertEquals(2, manifest.rects.size);
        assertArrayEquals(new int[]{1097, 1669, 45, 54}, manifest.rects.get(0x1F525));
    }

    @Test
    void uvsStayInsideTheAtlas(){
        EmojiAtlas.Manifest manifest = EmojiAtlas.parseManifest("3072 2752\n128293 1097 1669 45 54\n10084 3014 772 52 56\n");
        for(IntMap.Entry<int[]> entry : manifest.rects){
            float[] uv = EmojiAtlas.uv(entry.value, manifest.width, manifest.height);
            for(float value : uv) assertTrue(value >= 0f && value <= 1f, "UV outside 0..1: " + value);
            assertTrue(uv[2] > uv[0] && uv[3] > uv[1], "u2/v2 are the far corner, not a size");
        }
        float[] fire = EmojiAtlas.uv(manifest.rects.get(0x1F525), manifest.width, manifest.height);
        assertEquals(1097f / 3072f, fire[0], 1e-6f);
        assertEquals((1097f + 45f) / 3072f, fire[2], 1e-6f);
        assertEquals((1669f + 54f) / 2752f, fire[3], 1e-6f);
    }

    @Test
    void brokenInputNeverYieldsAUsableAtlas(){
        assertFalse(EmojiAtlas.parseManifest(null).valid());
        assertFalse(EmojiAtlas.parseManifest("").valid());
        //no header: rects alone cannot be mapped to UVs
        assertFalse(EmojiAtlas.parseManifest("128293 1097 1669 45 54\n").valid());
        //garbage, out-of-bounds and empty rects are skipped without taking the good line down
        EmojiAtlas.Manifest manifest = EmojiAtlas.parseManifest("100 100\nabc 1 2 3 4\n1 90 90 20 20\n2 0 0 0 10\n\n3 10 10 20 20\n");
        assertTrue(manifest.valid());
        assertEquals(1, manifest.rects.size);
        assertNotNull(manifest.rects.get(3));
    }

    @Test
    void shippedManifestParsesAndCoversTheChatEmoji() throws Exception{
        File file = source("core/assets/emoji-atlas.txt");
        assumeTrue(file != null, "atlas manifest not reachable from this working directory");
        EmojiAtlas.Manifest manifest = EmojiAtlas.parseManifest(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        assertTrue(manifest.valid(), "the shipped manifest must load");
        for(IntMap.Entry<int[]> entry : manifest.rects){
            float[] uv = EmojiAtlas.uv(entry.value, manifest.width, manifest.height);
            for(float value : uv) assertTrue(value >= 0f && value <= 1f, "UV outside 0..1 for codepoint " + entry.key);
        }
        //the four reactions and every picker emoji must have a picture
        for(int cp : orbital.net.FriendsChat.reactionCodePoints) assertNotNull(manifest.rects.get(cp), "reaction missing: " + Integer.toHexString(cp));
        for(int cp : Friends.emojiCodePoints()){
            assertNotNull(manifest.rects.get(cp), "picker emoji missing: " + Integer.toHexString(cp));
            assertNotNull(Friends.shortcode(cp), "picker emoji without a shortcode fallback: " + Integer.toHexString(cp));
        }
    }

    @Test
    void emojiWithoutPictureFallsBackToText(){
        assertEquals(":fire:", Friends.emojiFallback(0x1F525));
        //no shortcode either: a visible tag instead of a character the bitmap font cannot draw
        assertEquals(":u1f9ff:", Friends.emojiFallback(0x1F9FF));
    }

    private static File source(String relative){
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for(int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()){
            File file = new File(dir, relative);
            if(file.isFile()) return file;
        }
        return null;
    }
}

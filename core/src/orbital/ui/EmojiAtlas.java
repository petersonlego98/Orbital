package orbital.ui;

import arc.Core;
import arc.files.Fi;
import arc.graphics.Texture;
import arc.graphics.g2d.TextureRegion;
import arc.struct.IntMap;
import arc.util.Log;

/**
 * Pictographic emoji atlas (see docs/EOS_CONTACT_CHAT.md): the arc bitmap fonts cannot carry
 * supplementary-plane emoji, so the friends/chat UI draws emoji codepoints as atlas images
 * interleaved with normal text segments. The manifest (assets/emoji-atlas.txt) is parsed on
 * first use without touching GL; the texture itself is created lazily on the render thread.
 */
public final class EmojiAtlas{
    private static boolean manifestLoaded, failed;
    private static int atlasW, atlasH;
    private static final IntMap<int[]> rects = new IntMap<>();
    private static final IntMap<TextureRegion> regions = new IntMap<>();
    private static Texture texture;

    private EmojiAtlas(){}

    /** Parsed emoji-atlas.txt: the atlas size in pixels and one {x, y, w, h} pixel rect (y from the top) per codepoint. */
    public static final class Manifest{
        public int width, height;
        public final IntMap<int[]> rects = new IntMap<>();

        /** A usable manifest has a size header and at least one rect. */
        public boolean valid(){
            return width > 0 && height > 0 && rects.size > 0;
        }
    }

    /**
     * Pure manifest parser (no GL, no files): the first non-blank line is the "width height" header,
     * every other line is "codepoint x y w h". Malformed lines and rects outside the atlas are skipped.
     */
    public static Manifest parseManifest(String text){
        Manifest manifest = new Manifest();
        if(text == null) return manifest;
        boolean header = false;
        for(String line : text.split("\n")){
            String trimmed = line.trim();
            if(trimmed.isEmpty()) continue;
            String[] parts = trimmed.split("\\s+");
            try{
                if(!header && parts.length == 2){
                    manifest.width = Integer.parseInt(parts[0]);
                    manifest.height = Integer.parseInt(parts[1]);
                    header = true;
                    continue;
                }
                if(parts.length < 5) continue;
                int cp = Integer.parseInt(parts[0]);
                int x = Integer.parseInt(parts[1]), y = Integer.parseInt(parts[2]);
                int w = Integer.parseInt(parts[3]), h = Integer.parseInt(parts[4]);
                if(x < 0 || y < 0 || w <= 0 || h <= 0) continue;
                //without a header the bounds are unknown and the manifest is invalid anyway
                if(header && (x + w > manifest.width || y + h > manifest.height)) continue;
                manifest.rects.put(cp, new int[]{x, y, w, h});
            }catch(NumberFormatException ignored){
                //one bad line must not take the whole atlas down
            }
        }
        return manifest;
    }

    /** @return {u, v, u2, v2} of a pixel rect in an atlas of the given size, all within 0..1. */
    public static float[] uv(int[] rect, int atlasWidth, int atlasHeight){
        return new float[]{
            rect[0] / (float)atlasWidth, rect[1] / (float)atlasHeight,
            (rect[0] + rect[2]) / (float)atlasWidth, (rect[1] + rect[3]) / (float)atlasHeight};
    }

    /** @return the manifest pixel rect {x, y, w, h} of a codepoint, or null when the atlas does not carry it. */
    public static int[] rect(int codePoint){
        loadManifest();
        return rects.get(codePoint);
    }

    /** False when the manifest or the texture could not be loaded: callers fall back to shortcode text. */
    public static boolean available(){
        loadManifest();
        return !failed;
    }

    private static void loadManifest(){
        if(manifestLoaded || failed) return;
        manifestLoaded = true;
        try{
            Fi txt = Core.files.internal("emoji-atlas.txt");
            if(!txt.exists()){
                failed = true;
                return;
            }
            Manifest manifest = parseManifest(txt.readString());
            atlasW = manifest.width;
            atlasH = manifest.height;
            for(IntMap.Entry<int[]> entry : manifest.rects) rects.put(entry.key, entry.value);
            if(!manifest.valid()) failed = true;
        }catch(Throwable e){
            Log.warn("[emoji] atlas manifest failed: @", e.getMessage());
            failed = true;
        }
    }

    public static boolean has(int codePoint){
        loadManifest();
        return rects.containsKey(codePoint);
    }

    /** @return the atlas region for an emoji codepoint, creating the GL texture on first use. */
    public static TextureRegion region(int codePoint){
        loadManifest();
        TextureRegion cached = regions.get(codePoint);
        if(cached != null) return cached;
        int[] rect = rects.get(codePoint);
        if(rect == null || failed) return null;
        try{
            if(texture == null){
                texture = new Texture(Core.files.internal("emoji-atlas.png"));
                //pictograms are drawn far below their source size: linear keeps them readable
                texture.setFilter(Texture.TextureFilter.linear);
            }
            //the int constructor takes pixels (x, y from the top, width, height); the float one expects
            //(u, v, u2, v2), which is what made every region span the wrong part of the atlas before
            TextureRegion region = new TextureRegion(texture, rect[0], rect[1], rect[2], rect[3]);
            regions.put(codePoint, region);
            return region;
        }catch(Throwable e){
            Log.warn("[emoji] atlas texture failed: @", e.getMessage());
            failed = true;
            return null;
        }
    }

    /**
     * Splits text into alternating String runs and Integer emoji codepoints (only those present
     * in the atlas). Variation selectors are dropped so the base pictogram draws cleanly.
     */
    public static arc.struct.Seq<Object> segment(String text){
        loadManifest();
        arc.struct.Seq<Object> out = new arc.struct.Seq<>();
        if(text == null || text.isEmpty()) return out;
        StringBuilder current = new StringBuilder();
        text.codePoints().forEach(cp -> {
            if(cp == 0xFE0F) return;
            if(rects.containsKey(cp)){
                if(current.length() > 0){
                    out.add(current.toString());
                    current.setLength(0);
                }
                out.add(cp);
            }else{
                current.appendCodePoint(cp);
            }
        });
        if(current.length() > 0) out.add(current.toString());
        return out;
    }
}

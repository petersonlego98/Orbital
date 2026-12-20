package orbital.game.multiplayer;

import java.util.Arrays;

/** Host-side exclusive dominant colour assignment. Curated palette first, deterministic golden-angle HSL afterwards. */
public final class PlayerColors{
    /** High contrast colours readable on the deep-space background and tintable onto the Oct hull. */
    public static final int[] palette = {
        0x4ADE80, // green
        0xF87171, // red
        0x60A5FA, // blue
        0xFBBF24, // amber
        0xC084FC, // violet
        0x2DD4BF, // teal
        0xFB7185, // rose
        0xFACC15, // yellow
        0x38BDF8, // sky
        0xF97316, // orange
        0xA3E635, // lime
        0xE879F9, // fuchsia
        0x22D3EE, // cyan
        0xE11D48, // crimson
        0x818CF8, // indigo
        0x34D399, // emerald
        0xFF6B9D, // pink
        0xFDBA74, // peach
        0x93C5FD, // light blue
        0xBEF264  // pale lime
    };

    private PlayerColors(){}

    public static int colorForIndex(int index){
        if(index < 0) index = 0;
        if(index < palette.length) return palette[index];
        int extra = index - palette.length;
        //golden angle spreads hues far apart; lightness alternates slightly to separate equal-angle neighbours.
        float hue = (23f + index * 137.507764f) % 360f;
        float saturation = 0.72f + 0.06f * (extra % 3);
        float lightness = 0.56f + 0.07f * (extra % 2) + 0.025f * ((extra / 2) % 3);
        int color = hslToRgb(hue, Math.min(0.88f, saturation), Math.min(0.72f, lightness));
        int guard = 0;
        while(contains(0, index, color) && guard++ < 360){
            hue = (hue + 137.507764f) % 360f;
            color = hslToRgb(hue, saturation, lightness);
        }
        return color;
    }

    private static boolean contains(int from, int toExclusive, int color){
        for(int i = from; i < toExclusive; i++){
            if(colorForIndexRaw(i) == color) return true;
        }
        return false;
    }

    private static int colorForIndexRaw(int index){
        if(index < palette.length) return palette[index];
        int extra = index - palette.length;
        float hue = (23f + index * 137.507764f) % 360f;
        float saturation = 0.72f + 0.06f * (extra % 3);
        float lightness = 0.56f + 0.07f * (extra % 2) + 0.025f * ((extra / 2) % 3);
        return hslToRgb(hue, Math.min(0.88f, saturation), Math.min(0.72f, lightness));
    }

    public static int hslToRgb(float hue, float saturation, float lightness){
        float h = ((hue % 360f) + 360f) % 360f / 360f;
        float c = (1f - Math.abs(2f * lightness - 1f)) * saturation;
        float x = c * (1f - Math.abs((h * 6f) % 2f - 1f));
        float m = lightness - c / 2f;
        float r, g, b;
        int sector = (int)(h * 6f) % 6;
        switch(sector){
            case 0 -> {r = c; g = x; b = 0f;}
            case 1 -> {r = x; g = c; b = 0f;}
            case 2 -> {r = 0f; g = c; b = x;}
            case 3 -> {r = 0f; g = x; b = c;}
            case 4 -> {r = x; g = 0f; b = c;}
            default -> {r = c; g = 0f; b = x;}
        }
        int ri = Math.round((r + m) * 255f), gi = Math.round((g + m) * 255f), bi = Math.round((b + m) * 255f);
        return ((ri & 0xff) << 16) | ((gi & 0xff) << 8) | (bi & 0xff);
    }

    public static String hex(int rgb){
        return String.format("%06X", rgb & 0xFFFFFF);
    }

    public static float red(int rgb){
        return ((rgb >> 16) & 0xff) / 255f;
    }

    public static float green(int rgb){
        return ((rgb >> 8) & 0xff) / 255f;
    }

    public static float blue(int rgb){
        return (rgb & 0xff) / 255f;
    }

    static{
        //keep the palette free of accidental duplicates if it is edited later
        int[] unique = Arrays.stream(palette).distinct().toArray();
        if(unique.length != palette.length) throw new IllegalStateException("PlayerColors palette contains duplicates");
    }
}

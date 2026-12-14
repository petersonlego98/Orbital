package orbital.ui;

import arc.graphics.g2d.Font;

import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression guard for the system emoji fallback.
 *
 * <p>The emoji font only ships a fixed pixel strike. Arc copies fallback glyphs into the target
 * font by reference without rescaling them, so handing out the source glyph directly made the
 * space ~128px wide and broke every menu. The fallback must stay enabled, but its glyphs must be
 * scaled copies.</p>
 */
class FontsEmojiFallbackTest{
    @Test
    void glyphsAreScaledCopiesAndTheSourceIsUntouched(){
        Font.FontData source = new Font.FontData();
        Font.Glyph space = new Font.Glyph();
        space.xadvance = 128;
        space.width = 128;
        space.height = 128;
        source.setGlyph(' ', space);

        Fonts.ScaledEmojiFallback fallback = new Fonts.ScaledEmojiFallback(source, 0.25f);
        Font.Glyph copy = fallback.getGlyph(' ');

        assertNotSame(space, copy, "the source glyph must not be handed to the target font");
        assertEquals(32, copy.xadvance);
        assertEquals(32, copy.width);
        assertEquals(32, copy.height);
        assertEquals(128, source.getGlyph(' ').xadvance, "scaling must not mutate the source font");
    }

    @Test
    void missingGlyphsAreStillReportedAsMissing(){
        Font.FontData source = new Font.FontData();
        Font.Glyph missing = new Font.Glyph();
        source.missingGlyph = missing;

        Fonts.ScaledEmojiFallback fallback = new Fonts.ScaledEmojiFallback(source, 0.25f);

        assertSame(missing, fallback.getGlyph('Z'), "Arc must see its missingGlyph and skip this fallback");
    }
}

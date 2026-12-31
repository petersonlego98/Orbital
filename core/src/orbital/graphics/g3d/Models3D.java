package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.struct.*;
import orbital.graphics.g3d.Model3D.*;

/** The baked 3D models, loaded the first time each one is drawn. Graphics thread only. */
public class Models3D{
    private static final ObjectMap<String, Model3D> loaded = new ObjectMap<>();

    /** A model whose texture is its own game sprite, drawn with hard pixel edges. */
    public static Model3D sprite(String name){
        return loaded.get(name, () -> new Model3D(name, name, true));
    }

    /**
     * Faithful ground-unit part baked from a 2D sprite: same texture, hard pixel edges and an
     * unlit shader, so the original palette is shown without the scene lights.
     */
    public static Model3D unit(String name){
        return loaded.get(name, () -> {
            Model3D model = new Model3D(name, name, true);
            model.unlit = true;
            return model;
        });
    }

    /**
     * Whole-unit model improved in Tripo 3D ({@code unit3d-<nome>}): one mesh with the restored
     * palette texture, unlit and with smooth texture filtering (the texture is a baked map, not
     * the pixel-art sprite of {@link #unit}).
     */
    public static Model3D unit3d(String name){
        return loaded.get(name, () -> {
            Model3D model = new Model3D(name, name, false);
            model.unlit = true;
            return model;
        });
    }

    /**
     * Outline hull of {@link #unit3d}: the inverted shell ({@code unit3d-<nome>-contorno}), no
     * texture. Draw it with a black tint and backface culling so only the rim past the body shows.
     */
    public static Model3D unit3dOutline(String name){
        return loaded.get(name, () -> {
            Model3D model = new Model3D(name, null, false);
            model.unlit = true;
            return model;
        });
    }

    /** The same hull painted with another sprite of identical silhouette. */
    public static Model3D variant(String name, String texture){
        return loaded.get(texture, () -> new Model3D(name, texture, true));
    }

    static boolean portalReady(){
        return loaded.containsKey("portal");
    }

    static void preparePortal(ModelGeometry geometry, arc.graphics.Pixmap pixels){
        if(!portalReady()) loaded.put("portal", with(new Model3D("portal", "portal", false, geometry, pixels), Surface.relic));
    }

    public static Model3D portal(){
        return loaded.get("portal", () -> with(new Model3D("portal", "portal", false), Surface.relic));
    }

    /** Ship and buildings of the cargo trips; they share one palette whose saturated cells are lamps. */
    public static Model3D voyage(String name){
        return loaded.get(name, () -> with(new Model3D(name, "voyage", false), Surface.hull));
    }

    /**
     * The cargo ship repainted: its yellow and orange parts become blue, the rest of the hull becomes
     * silver. Keeps the shape and shading of {@link #voyage(String)}; the lamps glow blue.
     */
    public static Model3D voyageBlue(){
        return loaded.get("cargo-blue", () -> {
            Pixmap source = new Pixmap(Core.files.internal("models/voyage.png"));
            Pixmap pixels = repaint(source);
            source.dispose();
            Model3D model = new Model3D("cargo", "voyage", false, null, pixels);
            pixels.dispose();
            model.surface = Surface.hull;
            return model;
        });
    }

    private static Pixmap repaint(Pixmap source){
        Pixmap pixels = new Pixmap(source.width, source.height);
        for(int y = 0; y < source.height; y++){
            for(int x = 0; x < source.width; x++){
                int color = source.get(x, y);
                int r = (color >>> 24) & 0xff, g = (color >>> 16) & 0xff, b = (color >>> 8) & 0xff, a = color & 0xff;
                float rf = r / 255f, gf = g / 255f, bf = b / 255f;
                float max = Math.max(rf, Math.max(gf, bf)), min = Math.min(rf, Math.min(gf, bf)), delta = max - min;
                float sat = max <= 0f ? 0f : delta / max;
                float hue = 0f;
                if(delta > 0f){
                    if(max == rf) hue = 60f * (((gf - bf) / delta) % 6f);
                    else if(max == gf) hue = 60f * ((bf - rf) / delta + 2f);
                    else hue = 60f * ((rf - gf) / delta + 4f);
                    if(hue < 0f) hue += 360f;
                }
                int out;
                if(sat > 0.12f && hue >= 8f && hue <= 75f){
                    //yellow and orange paint turns blue, keeping its brightness
                    float h = 214f / 60f, c = max * sat, m = max - c;
                    float other = c * (1f - Math.abs(h % 2f - 1f));
                    out = (level(m * 255f) << 24) | (level((m + other) * 255f) << 16) | (level((m + c) * 255f) << 8) | a;
                }else{
                    //the rest of the hull becomes silver: grey with a slight bright tint
                    float lum = 0.299f * r + 0.587f * g + 0.114f * b;
                    out = (level(lum * 1.06f) << 24) | (level(lum * 1.08f) << 16) | (level(lum * 1.11f) << 8) | a;
                }
                pixels.set(x, y, out);
            }
        }
        return pixels;
    }

    private static int level(float value){
        return Math.min(255, Math.round(value));
    }

    /** A model that came without texture; the caller's tint gives it its colour. */
    public static Model3D plain(String name){
        return plain(name, Surface.metal);
    }

    /** The surface is fixed by the first call for each model. */
    public static Model3D plain(String name, Surface surface){
        return loaded.get(name, () -> with(new Model3D(name, null, false), surface));
    }

    /** Another model with the same shape and a different surface. */
    public static Model3D copy(String key, String name, Surface surface){
        return loaded.get(key, () -> with(new Model3D(name, null, false), surface));
    }

    private static Model3D with(Model3D model, Surface surface){
        model.surface = surface;
        return model;
    }
}

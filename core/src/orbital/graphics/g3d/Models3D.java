package orbital.graphics.g3d;

import arc.struct.*;

/** The baked 3D models, loaded the first time each one is drawn. Graphics thread only. */
public class Models3D{
    private static final ObjectMap<String, Model3D> loaded = new ObjectMap<>();

    /** A model whose texture is its own game sprite, drawn with hard pixel edges. */
    public static Model3D sprite(String name){
        return loaded.get(name, () -> new Model3D(name, name, true));
    }

    /** The same hull painted with another sprite of identical silhouette. */
    public static Model3D variant(String name, String texture){
        return loaded.get(texture, () -> new Model3D(name, texture, true));
    }

    public static Model3D portal(){
        return loaded.get("portal", () -> new Model3D("portal", "portal", false));
    }

    /** A model that came without texture; the caller's tint gives it its colour. */
    public static Model3D plain(String name){
        return loaded.get(name, () -> new Model3D(name, null, false));
    }
}

package orbital.graphics.g3d;

import arc.struct.*;
import orbital.graphics.g3d.Model3D.*;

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
        return loaded.get("portal", () -> with(new Model3D("portal", "portal", false), Surface.relic));
    }

    /** Ship and buildings of the cargo trips; they share one palette whose saturated cells are lamps. */
    public static Model3D voyage(String name){
        return loaded.get(name, () -> with(new Model3D(name, "voyage", false), Surface.hull));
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

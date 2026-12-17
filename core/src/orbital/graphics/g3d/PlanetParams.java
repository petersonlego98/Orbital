package orbital.graphics.g3d;

import arc.*;
import arc.math.geom.*;
import arc.util.*;
import orbital.content.*;
import orbital.graphics.g3d.PlanetRenderer.*;
import orbital.type.*;

/** Parameters for rendering a solar system. */
public class PlanetParams{
    public @Nullable Vec3 freightFocus;
    /** World shown alone, for the menu that inspects it. */
    public @Nullable Planet previewDestination;
    /** Both ends of a trip: always drawn, and the near one in full detail. */
    public transient @Nullable Planet tripNear, tripFar;
    /** Draws more objects into the scene, before the bloom. */
    public transient @Nullable Runnable foreground;

    boolean draws(Planet body){
        if(previewDestination != null) return body == previewDestination;
        return body.visible() || leadsTo(body, tripNear) || leadsTo(body, tripFar);
    }

    private static boolean leadsTo(Planet body, @Nullable Planet target){
        for(Planet p = target; p != null; p = p.parent){
            if(p == body) return true;
        }
        return false;
    }

    /** @return whether this world fills the view and deserves its detailed surface. */
    boolean inspects(Planet body){
        return tripNear != null ? tripNear == body : previewDestination == body || (!systemView && planet == body);
    }

    boolean drawsAir(){
        return alwaysDrawAtmosphere || Core.settings.getBool("atmosphere");
    }
    /** If true, the camera frames the whole solar system from above instead of a planet. */
    public boolean systemView = false;
    /** Base camera distance used only while in system view. */
    public float systemDistance = 34f;
    /** Camera direction relative to the planet. Length is determined by zoom. */
    public Vec3 camPos = new Vec3(0f, 0f, 4f);
    /** If not null, this is the position of the "previous" planet for smooth camera movement. */
    public @Nullable Vec3 otherCamPos;
    /** Interpolation value for otherCamPos. */
    public float otherCamAlpha = 0f;
    /** Camera up vector. */
    public Vec3 camUp = new Vec3(0f, 1f, 0f);
    /** the unit length direction vector of the camera **/
    public Vec3 camDir = new Vec3(0, 0, -1);
    /** Planet being looked at. */
    public Planet planet = Planets.qatia;

    /** Zoom relative to planet. */
    public float zoom = 1f;
    /** Alpha of orbit rings and other UI elements. */
    public float uiAlpha = 1f;
    /** If false, orbit and sector grid are not drawn. */
    public boolean drawUi = false;
    /** If true, a space skybox is drawn. */
    public boolean drawSkybox = true;

    /** Handles drawing details. */
    public @Nullable transient PlanetInterfaceRenderer renderer;
    /** Viewport size. <=0 to use screen size. Do not change in rules. */
    public transient int viewW = -1, viewH = -1;
    /** If true, atmosphere will be drawn regardless of player options. */
    public transient boolean alwaysDrawAtmosphere = false;
}

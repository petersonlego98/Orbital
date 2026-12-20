package orbital.graphics.g3d;

import arc.graphics.*;
import arc.math.geom.*;
import orbital.graphics.*;
import orbital.type.*;

/** A light orbital mesh per visible moon, with one shared close-up slot on mobile. */
public final class LunarMesh implements GenericMesh{
    private static LunarMesh foreground;
    private final Planet body;
    private final LunarRelief surface;
    private final Vec3 light = new Vec3();
    private Mesh distant, detailed;

    public LunarMesh(Planet body, int seed, Color tint){
        this.body = body;
        surface = new LunarRelief(seed, body.radius, tint);
    }

    java.util.function.Supplier<LunarGeometry> geometryBuilder(){
        LunarRelief snapshot = new LunarRelief(surface);
        float radius = body.radius;
        return () -> new LunarGeometry(snapshot, radius, 128);
    }

    private Mesh geometry(boolean close){
        if(!close){
            if(distant == null) distant = new LunarGeometry(surface, body.radius, 24).upload();
            return distant;
        }
        if(foreground != this){
            if(foreground != null) foreground.releaseDetail();
            LunarGeometry ready = CampaignGeometry.take(this);
            detailed = (ready == null ? new LunarGeometry(surface, body.radius, 128) : ready).upload();
            foreground = this;
        }
        return detailed;
    }

    @Override public void render(PlanetParams params, Mat3D projection, Mat3D transform){
        boolean inspect = params.inspects(body);
        boolean close = inspect && (foreground == this || !params.drawUi || !CampaignGeometry.defer(this));
        if(inspect && params.drawUi) orbital.diagnostics.StabilityProbe.mapDetail(close);
        Mesh model = geometry(close);
        var shader = Shaders.lunar;
        shader.bind();
        shader.setUniformMatrix4("u_proj", projection.val);
        shader.setUniformMatrix4("u_trans", transform.val);
        shader.setUniformf("u_lightdir", light.set(body.solarSystem.position).sub(body.position).nor());
        shader.setUniformf("u_detail", close ? 1f : 0f);
        model.render(shader, Gl.triangles);
    }

    private void releaseDetail(){
        if(detailed != null) detailed.dispose();
        detailed = null;
        if(foreground == this) foreground = null;
    }

    @Override public void dispose(){
        releaseDetail();
        if(distant != null) distant.dispose();
        distant = null;
    }
}

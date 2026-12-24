package orbital.graphics.g3d;

import arc.graphics.*;
import arc.graphics.g2d.Draw;
import arc.graphics.g3d.*;
import arc.graphics.gl.FrameBuffer;
import arc.math.*;
import arc.math.geom.*;
import orbital.Vars;
import orbital.graphics.g3d.MenuPrepTimes.Stage;
import orbital.content.Planets;

/** Exercise the first GL draws separately, without changing the visible camera or firing map events. */
final class MenuMapPasses{
    private static final Stage[] split = {Stage.target, Stage.starMesh, Stage.surface, Stage.planetMesh,
        Stage.planet, Stage.corona, Stage.ring, Stage.portal, Stage.release};
    private static final Stage[] original = {Stage.surface, Stage.planet, Stage.corona, Stage.portal};
    private final boolean grouped;

    MenuMapPasses(boolean grouped){
        this.grouped = grouped;
    }
    private final Camera3D camera = new Camera3D();
    private final Mat3D transform = new Mat3D();
    private final PlanetParams params = new PlanetParams();
    private FrameBuffer buffer;
    private int index;
    private long next;

    static Stage due(boolean grouped, int index, long now, long next){
        var passes = grouped ? original : split;
        return index >= passes.length || (index > 0 && now - next < 0) ? null : passes[index];
    }

    boolean advance(MenuPrepTimes times){
        Stage pass = due(grouped, index, System.nanoTime(), next);
        times.select(pass == null ? Stage.waitTick : pass);
        if(pass == null) return false;
        run(pass);
        next = System.nanoTime() + 50_000_000L;
        return ++index == (grouped ? original : split).length;
    }

    private void run(Stage pass){
        if(pass == Stage.release) return; // Owner disposes the framebuffer on completion.
        if(buffer == null){
            buffer = new FrameBuffer(Pixmap.Format.rgba8888, 16, 16, true);
            camera.resize(16, 16);
            camera.fov = 60f;
            camera.far = 150f;
            params.planet = Planets.qatia.solarSystem;
            params.systemView = true;
            if(pass == Stage.target) return;
        }
        if(pass == Stage.starMesh || pass == Stage.planetMesh){
            var body = pass == Stage.starMesh ? params.planet : Planets.qatia;
            if(body.mesh instanceof WorldMesh mesh) mesh.prepareFar();
            return;
        }
        camera.position.set(.18f, 1f, .24f).setLength(params.systemDistance).add(params.planet.position);
        camera.up.set(Vec3.Y);
        camera.lookAt(params.planet.position);
        camera.update();
        Draw.flush();
        boolean blend = Gl.isEnabled(Gl.blend), depth = Gl.isEnabled(Gl.depthTest), cull = Gl.isEnabled(Gl.cullFace);
        int mask = Gl.getInt(Gl.depthWritemask), face = Gl.getInt(Gl.cullFaceMode);
        int src = Gl.getInt(Gl.blendSrcRgb), dst = Gl.getInt(Gl.blendDstRgb);
        int srcA = Gl.getInt(Gl.blendSrcAlpha), dstA = Gl.getInt(Gl.blendDstAlpha);
        buffer.begin(Color.clear);
        try{
            Gl.depthMask(true);
            Gl.clear(Gl.depthBufferBit);
            Gl.enable(Gl.depthTest);
            Gl.enable(Gl.cullFace);
            Gl.cullFace(Gl.back);
            switch(pass){
                case surface, planet -> {
                    var body = pass == Stage.surface ? params.planet : Planets.qatia;
                    if(body.mesh instanceof WorldMesh mesh) mesh.render(params, camera.combined, body.getTransform(transform));
                }
                case corona -> {
                    if(params.drawsAir() && params.planet.mesh instanceof WorldMesh mesh && mesh.isStar()){
                        BodyEffects.draw(camera, params.planet);
                    }
                }
                case ring, portal -> {
                    var batch = Vars.renderer.planets.batch;
                    if(grouped) StarPortal.draw(camera, batch, params.planet.position, 2.4f, 0f, 0f, 1f);
                    else StarPortal.preparePart(camera, batch, params.planet.position, pass == Stage.ring);
                }
            }
        }finally{
            Gl.depthMask(mask != 0);
            Gl.cullFace(face);
            restore(Gl.cullFace, cull);
            restore(Gl.depthTest, depth);
            Gl.blendFuncSeparate(src, dst, srcA, dstA);
            restore(Gl.blend, blend);
            buffer.end();
        }

    }

    private static void restore(int capability, boolean enabled){
        if(enabled) Gl.enable(capability);
        else Gl.disable(capability);
    }

    void dispose(){
        if(buffer != null) buffer.dispose();
        buffer = null;
    }
}

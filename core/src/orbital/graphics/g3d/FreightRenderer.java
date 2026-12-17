package orbital.graphics.g3d;

import arc.graphics.*;
import arc.graphics.g3d.*;
import arc.math.*;
import arc.math.geom.*;
import orbital.game.*;
import orbital.graphics.*;
import orbital.type.*;

public final class FreightRenderer{
    private static final Vec3 point = new Vec3(), ahead = new Vec3();
    private static final Mat3D transform = new Mat3D();
    private static final Color tint = new Color();

    static void draw(VertexBatch3D batch, Planet planet, float alpha){
        if(alpha <= 0.02f || orbital.Vars.net.active()) return;
        for(Sector s : planet.sectors){
            FreightTrip trip = s.info.freight;
            if(trip == null) continue;
            Sector target = FreightNetwork.target(trip);
            if(target == null || target.planet.solarSystem != planet.solarSystem) continue;
            route(batch, planet, target.planet, alpha, trip.progress(System.currentTimeMillis()));
        }
    }

    private static void route(VertexBatch3D batch, Planet planet, Planet end, float alpha, float progress){
            for(int i = 0; i <= 48; i++){
                batch.vertex(position(planet, end, i / 48f), tint.set(Pal.engine).a(alpha * 0.36f));
            }
            batch.flush(Gl.lineStrip);
            for(int i = 0; i <= 12; i++){
                float f = i / 12f;
                batch.vertex(position(planet, end, Math.max(0f, progress - (1f - f) * 0.09f)),
                    tint.set(Pal.accent).lerp(Color.white, f).a(alpha * f));
            }
            batch.flush(Gl.lineStrip);
            //the ship itself, nose along the route
            ahead.set(position(planet, end, Math.min(1f, progress + 0.01f))).sub(position(planet, end, Math.max(0f, progress - 0.01f)));
            if(ahead.isZero(0.00001f)) ahead.set(Vec3.Y);
            transform.setToTranslation(position(planet, end, progress)).rotate(Vec3.Y, ahead.nor()).scale(0.16f, 0.16f, 0.16f);
            Gl.disable(Gl.blend);
            Models3D.voyage("cargo").render(orbital.Vars.renderer.planets.cam, transform, Color.white, 0f, tint.set(Pal.accent).a(0.5f), 1f);
            Gl.enable(Gl.blend);
    }

    private static Vec3 position(Planet a, Planet b, float f){
        float height = Mathf.lerp(a.radius, b.radius, f) * VoyageScene.clearance + 0.08f + Mathf.sin(f * Mathf.pi) * 0.55f;
        return VoyageScene.clear(a.solarSystem, point.set(a.position).lerp(b.position, f).add(a == b ? Mathf.cos(f * Mathf.pi) * a.radius : 0, height, 0));
    }
}

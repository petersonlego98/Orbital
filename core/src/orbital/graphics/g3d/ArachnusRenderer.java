package orbital.graphics.g3d;

import arc.graphics.*;
import arc.graphics.g3d.*;
import arc.math.geom.*;
import orbital.game.space.*;
import orbital.game.space.SpaceBattle.*;

final class ArachnusRenderer{
    private static final String[] guns = {"spectre", "spectre", "scathe-preview", "foreshadow"};
    private static final Color glow = Color.valueOf("ff4b44"), laser = Color.valueOf("44ff72");
    private final Mat3D transform = new Mat3D();
    private final Vec3 axis = new Vec3();
    private final Camera3D camera;

    ArachnusRenderer(Camera3D camera){
        this.camera = camera;
    }

    void draw(Ship ship, float dissolve){
        Arachnus a = ship.arachnus;
        for(int i = 0; i < 4; i++){
            Vec3 mount = a.mounts[i];
            float yaw = a.phase < 0 ? ship.yaw : SpaceBattle.heading(a.aim.x - mount.x, a.aim.z - mount.z);
            part(guns[i], mount, yaw, a.size * (i < 2 ? 0.21f : 0.26f), dissolve);
        }
        for(int i = 0; i < a.legs.length; i++){
            Arachnus.Leg leg = a.legs[i];
            if(!leg.alive()) continue;
            part("toxopid-joint-base", leg.hip, ship.yaw, a.size * 0.13f, dissolve);
            bone("toxopid-leg-base", leg.hip, leg.knee, dissolve);
            bone("toxopid-leg", leg.knee, leg.foot, dissolve);
            part("toxopid-foot", leg.foot, SpaceBattle.heading(leg.foot.x - leg.hip.x, leg.foot.z - leg.hip.z),
                a.size * 0.14f, dissolve);
        }
    }

    private void part(String name, Vec3 center, float yaw, float size, float dissolve){
        transform.setToTranslation(center).rotate(Vec3.Y, yaw).scale(size, size, size);
        Models3D.sprite(name).render(camera, transform, Color.white, 0f, glow, 0.12f, dissolve);
    }

    private void bone(String name, Vec3 start, Vec3 end, float dissolve){
        axis.set(end).sub(start);
        float length = axis.len() * 1.05f;
        float yaw = (float)Math.toDegrees(Math.atan2(-axis.z, axis.x));
        float pitch = (float)Math.toDegrees(Math.asin(axis.y / axis.len()));
        transform.setToTranslation(axis.scl(0.5f).add(start)).rotate(Vec3.Y, yaw).rotate(Vec3.Z, pitch)
            .scale(length, length, length);
        Models3D.sprite(name).render(camera, transform, Color.white, 0f, glow, 0.12f, dissolve);
    }

    void beams(Fx3D fx, SpaceBattle battle, Arachnus a){
        for(int i = a.pair; i < 8; i += 4){
            if(!a.active(i)) continue;
            Vec3 start = a.legs[i].foot;
            if(battle.blocked(start, a.aim)) continue;
            if(a.phase < Arachnus.charge){
                fx.beam(start, a.aim, 0.28f, laser, 0.65f, 0.8f);
                continue;
            }
            // Keep the green edge visible around the core even on large late-wave copies.
            float width = Math.min(3.4f, 2f + a.scale * 0.16f);
            fx.beam(start, a.aim, width, laser, 0.95f, 0.85f);
            fx.beam(start, a.aim, width * 0.28f, Color.white, 0.85f, 0.75f);
        }
    }
}

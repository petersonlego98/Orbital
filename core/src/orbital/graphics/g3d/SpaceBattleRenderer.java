package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.g3d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import orbital.game.space.*;
import orbital.game.space.SpaceBattle.*;

import static orbital.Vars.*;

/** Draws a {@link SpaceBattle} with the star map's skybox, bloom and vertex batch. */
public class SpaceBattleRenderer{
    private static final Color
        playerRim = Color.valueOf("84f491").a(0.35f), enemyRim = Color.valueOf("ff5a4a").a(0.55f),
        droneTint = Color.valueOf("8a4a44"), ruinTint = Color.valueOf("2b3247"), ruinRim = Color.valueOf("6f7fd0").a(0.2f),
        artifactTint = Color.valueOf("7a6cc0"), artifactRim = Color.valueOf("b79cff").a(0.9f), guide = Color.valueOf("7fe9ff"),
        rockTint = Color.valueOf("8a7f78"), rockRim = Color.valueOf("ffb07a").a(0.25f),
        iceTint = Color.valueOf("bfe6ff"), iceRim = Color.valueOf("9fdcff").a(0.4f), sun = Color.valueOf("ff7a3a");

    public final Camera3D cam = new Camera3D();
    /** Orbit around the Oct: degrees and distance. Yaw 0 looks at -Z, away from the portal. */
    public float yaw, pitch = 30f, distance = 34f;

    private final Mat3D ship = new Mat3D(), part = new Mat3D();
    private final Vec3 focus = new Vec3(), side = new Vec3(), point = new Vec3(), base = new Vec3(), up = new Vec3();
    private final Vec3 v1 = new Vec3(), v2 = new Vec3(), v3 = new Vec3(), v4 = new Vec3();
    /** Just above the horizon, where the default view can see it, on the side the light comes from. */
    private final Vec3 sunDir = new Vec3(0.5f, 0.03f, -0.86f).nor();
    private final Color color = new Color(), clear = new Color();
    private boolean snapped;
    private float storm;

    /** Returns to the starting view and makes the camera jump to the ship instead of gliding there. */
    public void reset(){
        yaw = 0f;
        pitch = 30f;
        distance = 34f;
        snapped = false;
        storm = 0f;
    }

    /** Loads every model at once, so that no wave stutters when a new enemy shows up. */
    public void preload(SpaceBattle battle){
        Models3D.sprite("oct");
        Models3D.variant("oct", "oct-brood");
        Models3D.portal();
        for(Turret turret : battle.turrets) Models3D.sprite(turret.gun.name());
        for(String name : new String[]{"drone", "ruin", "artifact", "rock"}) Models3D.plain(name);
    }

    public void render(SpaceBattle battle, int width, int height){
        PlanetRenderer planets = renderer.planets;
        updateCamera(battle, width, height);

        Draw.flush();
        Gl.clear(Gl.depthBufferBit);
        Gl.enable(Gl.depthTest);
        Gl.depthMask(true);
        Gl.enable(Gl.cullFace);
        Gl.cullFace(Gl.back);

        planets.bloom.blending = false;
        planets.bloom.resize(width, height);
        planets.bloom.capture();

        //the skybox is drawn around the origin, so it never gets closer
        point.set(cam.position);
        cam.position.setZero();
        cam.update();
        Gl.depthMask(false);
        planets.skybox.render(cam.combined);
        Gl.depthMask(true);
        cam.position.set(point);
        cam.update();

        drawSun(battle, planets.batch);
        drawScenery(battle, planets.batch);
        if(battle.state != State.lost) drawPlayer(battle);
        for(Ship enemy : battle.enemies) drawEnemy(enemy);
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        for(Rock rock : battle.rocks){
            if(hides(battle, rock)) drawRock(battle, rock, 0.3f);
        }
        drawLights(battle, planets.batch);

        planets.bloom.render();
        Gl.enable(Gl.blend);
        Gl.disable(Gl.cullFace);
        Gl.disable(Gl.depthTest);
    }

    private void updateCamera(SpaceBattle battle, int width, int height){
        if(!snapped){
            focus.set(battle.player.pos);
            snapped = true;
        }else{
            focus.lerp(battle.player.pos, Mathf.clamp(Core.graphics.getDeltaTime() * 7f));
        }
        cam.fov = 55f;
        cam.near = 0.5f;
        cam.far = 400f;
        cam.up.set(Vec3.Y);
        cam.resize(width, height);
        //a portrait screen sees a narrow slice: step back so the fight still fits
        float dist = distance * (width < height ? 1.45f : 1f);
        cam.position.set(Mathf.sinDeg(yaw) * Mathf.cosDeg(pitch), Mathf.sinDeg(pitch), Mathf.cosDeg(yaw) * Mathf.cosDeg(pitch)).scl(dist).add(focus);
        cam.lookAt(focus);
        cam.update();
    }

    /** The flare star, always at the same place in the sky; it swells and whitens during a storm. */
    private void drawSun(SpaceBattle battle, VertexBatch3D batch){
        float warning = battle.stormCountdown() > 0f ? 1f - battle.stormCountdown() / SpaceBattle.stormWarning : 0f;
        storm = Mathf.lerp(storm, battle.storm() ? 1f : warning * 0.5f, Mathf.clamp(Core.graphics.getDeltaTime() * 3f));
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.one);
        Gl.disable(Gl.depthTest);
        Gl.disable(Gl.cullFace);
        batch.proj(cam.combined);
        point.set(sunDir).scl(300f).add(cam.position);
        float pulse = 1f + Mathf.absin(Time.globalTime, 5f, 0.08f) * storm;
        glow(batch, point, (95f + storm * 160f) * pulse, color.set(sun).a(0.45f + storm * 0.3f), 40);
        glow(batch, point, (34f + storm * 14f) * pulse, color.set(sun).lerp(Color.white, 0.35f + storm * 0.5f).a(1f), 40);
        glow(batch, point, 22f * pulse, color.set(Color.white).a(0.9f), 40);
        batch.flush(Gl.triangles);
        Gl.enable(Gl.depthTest);
        Gl.enable(Gl.cullFace);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.disable(Gl.blend);
    }

    private void drawScenery(SpaceBattle battle, VertexBatch3D batch){
        //the ruin lies flat below the arena as a landmark that tells up from down
        ship.setToTranslation(0f, -75f, 0f).rotate(Vec3.Y, battle.time * 0.8f).rotate(Vec3.X, -90f).scale(210f, 210f, 210f);
        Models3D.plain("ruin").render(cam, ship, ruinTint, 0f, ruinRim, 0f);

        float size = SpaceBattle.artifactRadius * 2f;
        ship.setToTranslation(0f, Mathf.sin(battle.time, 1f, 0.5f), 0f).rotate(Vec3.Y, battle.time * 14f).scale(size, size, size);
        Models3D.plain("artifact").render(cam, ship, artifactTint, 0f, artifactRim, 0.6f);

        for(Rock rock : battle.rocks){
            if(!hides(battle, rock)) drawRock(battle, rock, 1f);
        }
        size = SpaceBattle.iceRadius * 2f;
        ship.setToTranslation(SpaceBattle.iceX, 0f, SpaceBattle.iceZ).rotate(Vec3.Y, battle.time * 3f).scale(size, size, size);
        Models3D.plain("rock").render(cam, ship, iceTint, 0f, iceRim, 0f);

        StarPortal.draw(cam, batch, point.set(0f, 0f, SpaceBattle.portalZ), SpaceBattle.portalRadius * 3.2f, 0f, 0f, 1f);
    }

    /** @return whether an asteroid stands between the camera and the Oct; those are drawn see-through. */
    private boolean hides(SpaceBattle battle, Rock rock){
        return SpaceBattle.crosses(cam.position, battle.player.pos, rock.pos.x, rock.pos.y, rock.pos.z, rock.radius + 2f);
    }

    private void drawRock(SpaceBattle battle, Rock rock, float alpha){
        float size = rock.radius * 2f;
        ship.setToTranslation(rock.pos).rotate(rock.axis, battle.time * rock.spin).scale(size, size, size);
        Models3D.plain("rock").render(cam, ship, color.set(rockTint).a(alpha), 0f, rockRim, 0f);
    }

    private void drawPlayer(SpaceBattle battle){
        Ship player = battle.player;
        Model3D hull = Models3D.sprite("oct");
        float size = player.kind.size;
        ship.setToTranslation(player.pos).rotate(Vec3.Y, player.yaw).rotate(Vec3.Z, player.roll).scale(size, size, size);
        hull.render(cam, ship, Color.white, player.flash * 0.35f, playerRim, 1f);

        for(Turret turret : battle.turrets){
            Model3D model = Models3D.sprite(turret.gun.name());
            float scale = turret.gun.size * 0.8f;
            part.set(ship).translate(turret.x, hull.topAt(turret.x, turret.z) + model.extent.y * scale * 0.7f, turret.z)
                .rotate(Vec3.Y, turret.yaw - player.yaw).scale(scale, scale, scale);
            model.render(cam, part, Color.white, player.flash * 0.35f, playerRim, 1f);
        }
    }

    private void drawEnemy(Ship enemy){
        boolean boss = enemy.kind == Kind.brood;
        float size = enemy.kind.size;
        //the drone was sculpted facing +Z, the opposite of the hulls
        ship.setToTranslation(enemy.pos).rotate(Vec3.Y, enemy.yaw + (boss ? 0f : 180f))
            .rotate(Vec3.Z, boss ? enemy.roll : -enemy.roll).scale(size, size, size);
        (boss ? Models3D.variant("oct", "oct-brood") : Models3D.plain("drone"))
            .render(cam, ship, boss ? Color.white : droneTint, enemy.flash * 0.3f, enemyRim, boss ? 0.3f : 1f);
    }

    /** Everything that shines: guides, engines, shots, beams and explosions, added over the scene. */
    private void drawLights(SpaceBattle battle, VertexBatch3D batch){
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.one);
        Gl.depthMask(false);
        Gl.disable(Gl.cullFace);
        batch.proj(cam.combined);

        circle(batch, 0f, 0f, SpaceBattle.arenaRadius, 72, 0.12f, color.set(guide).a(0.35f));
        circle(batch, 0f, 0f, SpaceBattle.artifactRange, 48, 0.08f, color.set(artifactRim).a(battle.nearArtifact() ? 0.8f : 0.3f));

        circle(batch, SpaceBattle.iceX, SpaceBattle.iceZ, SpaceBattle.iceRange, 48, 0.08f, color.set(iceRim).a(battle.nearIce() ? 0.8f : 0.3f));

        if(battle.state != State.lost){
            altitude(batch, battle.player, color.set(playerRim).a(0.45f));
            engine(batch, battle.player, color.set(guide));
        }
        for(Ship enemy : battle.enemies){
            altitude(batch, enemy, color.set(enemyRim).a(0.4f));
            engine(batch, enemy, color.set(enemyRim).a(1f));
        }

        for(Shot shot : battle.shots){
            point.set(shot.vel).setLength(shot.missile ? 2.6f : 1.8f);
            base.set(shot.pos).sub(point);
            line(batch, base, shot.pos, shot.size, clear.set(shot.color).a(0f), shot.color);
            glow(batch, shot.pos, shot.size * (shot.missile ? 1.8f : 1.2f), color.set(shot.color), 8);
        }

        for(Effect effect : battle.effects){
            float out = 1f - effect.fin();
            if(effect.beam){
                color.set(effect.color).a(out);
                line(batch, effect.from, effect.to, effect.size * out, color, color);
                color.set(Color.white).a(out);
                line(batch, effect.from, effect.to, effect.size * 0.35f * out, color, color);
            }else{
                glow(batch, effect.from, effect.size * (0.35f + effect.fin() * 0.65f), color.set(effect.color).a(out), 14);
                glow(batch, effect.from, effect.size * 0.4f * out, color.set(Color.white).a(out), 10);
            }
        }
        batch.flush(Gl.triangles);

        Gl.depthMask(true);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
    }

    /** Stem down to the arena's middle plane, so height can be read at a glance. */
    private void altitude(VertexBatch3D batch, Ship target, Color color){
        line(batch, base.set(target.pos.x, 0f, target.pos.z), target.pos, 0.05f, color, color);
        circle(batch, target.pos.x, target.pos.z, target.kind.radius() * 0.5f, 18, 0.06f, color);
    }

    private void engine(VertexBatch3D batch, Ship target, Color color){
        float power = Mathf.clamp(target.vel.len() / 14f);
        //tail of the hull: opposite to the heading
        SpaceBattle.turn(point.set(0f, 0f, target.kind.size * 0.46f), target.yaw).add(target.pos);
        glow(batch, point, target.kind.size * (0.09f + power * 0.1f) * (0.9f + Mathf.absin(Time.globalTime, 3f, 0.2f)), color, 12);
    }

    private void circle(VertexBatch3D batch, float x, float z, float radius, int points, float stroke, Color color){
        for(int i = 0; i < points; i++){
            float a1 = i * 360f / points, a2 = (i + 1) * 360f / points;
            v1.set(x + Mathf.cosDeg(a1) * (radius - stroke), 0f, z + Mathf.sinDeg(a1) * (radius - stroke));
            v2.set(x + Mathf.cosDeg(a1) * (radius + stroke), 0f, z + Mathf.sinDeg(a1) * (radius + stroke));
            v3.set(x + Mathf.cosDeg(a2) * (radius + stroke), 0f, z + Mathf.sinDeg(a2) * (radius + stroke));
            v4.set(x + Mathf.cosDeg(a2) * (radius - stroke), 0f, z + Mathf.sinDeg(a2) * (radius - stroke));
            quad(batch, color, color);
        }
    }

    /** Camera-facing strip between two points. */
    private void line(VertexBatch3D batch, Vec3 from, Vec3 to, float width, Color start, Color end){
        side.set(to).sub(from).crs(cam.position.x - from.x, cam.position.y - from.y, cam.position.z - from.z);
        if(side.len() < 0.0001f) return;
        side.setLength(width / 2f);
        v1.set(from).add(side);
        v2.set(from).sub(side);
        v3.set(to).sub(side);
        v4.set(to).add(side);
        quad(batch, start, end);
    }

    private void quad(VertexBatch3D batch, Color start, Color end){
        batch.vertex(v1, start);
        batch.vertex(v2, start);
        batch.vertex(v3, end);
        batch.vertex(v1, start);
        batch.vertex(v3, end);
        batch.vertex(v4, end);
        flushIfFull(batch);
    }

    /** Camera-facing disc that fades to nothing at its edge. */
    private void glow(VertexBatch3D batch, Vec3 pos, float radius, Color color, int points){
        side.set(cam.direction).crs(cam.up).nor();
        up.set(side).crs(cam.direction).nor();
        float alpha = color.a;
        for(int i = 0; i < points; i++){
            float a1 = i * 360f / points, a2 = (i + 1) * 360f / points;
            v1.set(pos).add(side, Mathf.cosDeg(a1) * radius).add(up, Mathf.sinDeg(a1) * radius);
            v2.set(pos).add(side, Mathf.cosDeg(a2) * radius).add(up, Mathf.sinDeg(a2) * radius);
            batch.vertex(pos, color);
            color.a = 0f;
            batch.vertex(v1, color);
            batch.vertex(v2, color);
            color.a = alpha;
        }
        flushIfFull(batch);
    }

    private void flushIfFull(VertexBatch3D batch){
        if(batch.getNumVertices() > batch.getMaxVertices() - 128) batch.flush(Gl.triangles);
    }
}

package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.g3d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import orbital.graphics.g3d.Fx3D.*;
import orbital.graphics.g3d.Model3D.*;

import static orbital.Vars.*;

/**
 * Short film that takes the player from a sector to the 3D battlefield: the electric comet passes by, strikes the
 * portal next to Quatia, and the overloaded ring swallows the camera.
 */
public class CometScene{
    /** Seconds: end of the chase, the impact, and the end of the film. */
    public static final float chase = 2.9f, impact = 5.2f, length = 7.4f;
    /** Colours of the electric comet, shared with the streak over the sector. */
    public static final Color bolt = Color.valueOf("8fe4ff"), core = Color.valueOf("5a7bff");

    private static final float ringSize = 26f, ringRadius = ringSize * 0.31f;
    private static final Color iceTint = Color.valueOf("5f86b8"), smoke = Color.valueOf("39457a");

    public final Camera3D cam = new Camera3D();

    private final Vec3 comet = new Vec3(), start = new Vec3(150f, 62f, 230f), look = new Vec3(), point = new Vec3(), to = new Vec3(), dir = new Vec3();
    private final Mat3D transform = new Mat3D();
    private final Color color = new Color();
    private final Scene scene = new Scene();

    private Fx3D fx;
    private Shader planetShader;
    private float time;
    private boolean struck;

    public float time(){
        return time;
    }

    /** Loads everything before the first frame. */
    public void start(boolean max){
        if(fx == null){
            fx = new Fx3D();
            planetShader = new Shader(Core.files.internal("shaders/planet3d.vert"), Core.files.internal("shaders/planet3d.frag"));
        }
        fx.clear();
        fx.limit = max ? 1400 : 450;
        scene.detail = max;
        scene.haze = 0f;
        time = 0f;
        struck = false;
        Models3D.portal();
        Models3D.plain("rock", Surface.rock);
    }

    /** Jumps to the moment right before the cut to the battle. */
    public void skip(){
        time = Math.max(time, length - 0.25f);
    }

    public boolean done(){
        return time >= length;
    }

    /** How white the screen is: the impact, then the way out. */
    public float flash(){
        float hit = time >= impact ? Math.max(0f, 1f - (time - impact) * 2.6f) * 0.8f : 0f;
        return Math.max(hit, Interp.pow3In.apply(Mathf.clamp((time - length + 0.9f) / 0.9f)));
    }

    private Vec3 cometAt(float time, Vec3 out){
        //slow while it fills the screen, then it falls into the ring
        float f = Mathf.clamp(time / impact);
        return out.set(start).scl(1f - (f * 0.45f + f * f * f * 0.55f));
    }

    public void update(float delta){
        time = Math.min(time + delta, length);
        cometAt(time, comet);
        dir.set(start).nor();
        if(time < impact) emitTail(delta);
        else if(!struck) strike();
        else emitTunnel(delta);
        fx.update(delta);
    }

    private int count(float perSecond, float delta){
        float amount = perSecond * delta * (fx.limit > 1000 ? 1f : 0.35f);
        return (int)amount + (Mathf.chance(amount % 1f) ? 1 : 0);
    }

    private void emitTail(float delta){
        for(int i = count(130f, delta); i > 0; i--){
            point.setToRandomDirection().scl(Mathf.random(1.5f, 3.6f)).add(comet);
            Particle p = fx.add(Fx3D.smoke, point, i % 3 == 0 ? bolt : core, Mathf.random(0.7f, 1.5f), 1.6f, Mathf.random(4f, 8f));
            p.vel.setToRandomDirection().scl(2.5f).add(dir, Mathf.random(4f, 16f));
            p.spin = Mathf.range(70f);
            p.alpha = 0.3f;
        }
        for(int i = count(110f, delta); i > 0; i--){
            point.setToRandomDirection().scl(3.4f).add(comet);
            Particle p = fx.add(Fx3D.glow, point, bolt, Mathf.random(0.4f, 1f), 0.22f, 0.04f);
            p.vel.setToRandomDirection().scl(9f).add(dir, Mathf.random(10f, 34f));
            p.stretch = 0.07f;
        }
        //the ring wakes up as the comet comes closer
        for(int i = count(70f * Mathf.clamp(time / impact), delta); i > 0; i--) ringSpark(6f);
    }

    private void ringSpark(float speed){
        float angle = Mathf.random(360f), radius = ringRadius * Mathf.random(0.9f, 1.5f);
        point.set(Mathf.cosDeg(angle) * radius, Mathf.sinDeg(angle) * radius, Mathf.range(1f));
        Particle p = fx.add(Fx3D.glow, point, StarPortal.light, Mathf.random(0.4f, 0.9f), 0.3f, 0.04f);
        p.vel.set(-point.y, point.x, Mathf.range(4f)).setLength(speed);
        p.stretch = 0.09f;
    }

    private void strike(){
        struck = true;
        point.setZero();
        fx.add(Fx3D.glow, point, Color.white, 0.5f, 22f, 46f);
        fx.add(Fx3D.star, point, bolt, 1f, 60f, 10f);
        for(int i = 0; i < 4; i++) fx.add(Fx3D.wave, point, i % 2 == 0 ? bolt : core, 0.7f + i * 0.35f, 4f, 34f + i * 16f).alpha = 0.8f;
        for(int i = 0; i < 260; i++){
            Particle p = fx.add(Fx3D.glow, point, i % 4 == 0 ? Color.white : bolt, Mathf.random(0.5f, 1.8f), 0.32f, 0.04f);
            p.vel.setToRandomDirection().scl(Mathf.random(12f, 60f));
            p.drag = 0.8f;
            p.stretch = 0.09f;
        }
        for(int i = 0; i < 40; i++){
            Particle p = fx.add(Fx3D.smoke, point, smoke, Mathf.random(1f, 2f), 4f, Mathf.random(9f, 16f));
            p.vel.setToRandomDirection().scl(Mathf.random(4f, 18f));
            p.spin = Mathf.range(50f);
            p.drag = 1.4f;
            p.alpha = 0.45f;
        }
    }

    /** Streaks converging on the middle of the ring while the camera falls into it. */
    private void emitTunnel(float delta){
        for(int i = count(420f, delta); i > 0; i--){
            float angle = Mathf.random(360f), radius = Mathf.random(6f, 26f);
            point.set(Mathf.cosDeg(angle) * radius, Mathf.sinDeg(angle) * radius, cam.position.z + Mathf.random(-30f, 6f));
            Particle p = fx.add(Fx3D.glow, point, i % 3 == 0 ? Color.white : StarPortal.light, 0.6f, 0.16f, 0.05f);
            p.vel.set(-point.x, -point.y, -point.z - 30f).scl(1.5f);
            p.stretch = 0.12f;
        }
        for(int i = count(120f, delta); i > 0; i--) ringSpark(22f);
    }

    private void updateCamera(int width, int height){
        cam.up.set(Vec3.Y);
        cam.near = 0.3f;
        cam.far = 900f;
        float shake = 0f, fov = 55f;

        if(time < chase){
            //flying beside the comet, with Quatia and the ring ahead
            float f = time / chase;
            point.set(dir).crs(Vec3.Y).nor();
            cam.position.set(comet).add(point, Mathf.lerp(-13f, -8f, f)).add(dir, Mathf.lerp(-6f, 24f, Interp.smooth.apply(f))).add(0f, Mathf.lerp(1f, 6f, f), 0f);
            look.set(comet).scl(Mathf.lerp(1f, 0.8f, f * f));
            shake = 0.12f;
        }else if(time < impact){
            //behind the ring and to the side: the comet comes down past its edge
            float f = (time - chase) / (impact - chase);
            cam.position.set(Mathf.lerp(17f, 12f, f), Mathf.lerp(-12f, -8f, f), Mathf.lerp(-46f, -38f, f));
            look.set(comet).scl(0.22f);
            shake = 0.05f + f * f * 0.5f;
        }else{
            //pulled through
            float f = Mathf.clamp((time - impact) / (length - impact)), in = Interp.pow3In.apply(f), turn = Interp.smooth.apply(Mathf.clamp(f * 1.6f));
            cam.position.set(-17f * (1f - turn), -3f * (1f - turn), Mathf.lerp(32f, 1.2f, in));
            look.set(0f, 0f, -6f * turn);
            cam.up.set(Vec3.Y).rotate(Vec3.Z, in * 110f);
            shake = 0.7f * (1f - f) + in * 0.3f;
            fov = 55f + in * 70f;
        }
        if(width < height) fov = Math.min(fov * 1.35f, 125f);
        shake *= Core.settings.getInt("screenshake", 4) / 4f;
        cam.position.add(Mathf.sin(time * 71f) * shake, Mathf.sin(time * 83f + 1f) * shake, Mathf.sin(time * 97f + 2f) * shake * 0.5f);
        cam.fov = fov;
        cam.resize(width, height);
        cam.lookAt(look);
        cam.update();
    }

    public void render(int width, int height){
        PlanetRenderer planets = renderer.planets;
        updateCamera(width, height);

        Draw.flush();
        Gl.disable(Gl.blend);
        Gl.enable(Gl.depthTest);
        Gl.depthMask(true);
        Gl.enable(Gl.cullFace);
        Gl.cullFace(Gl.back);
        planets.bloom.blending = false;
        planets.bloom.resize(width, height);
        planets.bloom.capture();
        Gl.clear(Gl.depthBufferBit);

        point.set(cam.position);
        cam.position.setZero();
        cam.update();
        Gl.depthMask(false);
        planets.skybox.render(cam.combined);
        Gl.depthMask(true);
        cam.position.set(point);
        cam.update();

        drawPlanet();

        float charge = time < impact ? Interp.pow2In.apply(Mathf.clamp(time / impact)) : 1f;
        scene.lights[0] = time < impact ? comet.x : 0f;
        scene.lights[1] = time < impact ? comet.y : 0f;
        scene.lights[2] = time < impact ? comet.z : 4f;
        scene.lights[3] = 1f / (60f * 60f);
        scene.lightColors[0] = bolt.r * (0.6f + charge);
        scene.lightColors[1] = bolt.g * (0.6f + charge);
        scene.lightColors[2] = bolt.b * (0.6f + charge);
        Model3D.scene = scene;
        if(time < impact){
            transform.setToTranslation(comet).rotate(look.set(0.3f, 1f, 0.2f).nor(), time * 90f).scale(7.5f, 6.2f, 6.6f);
            Models3D.plain("rock", Surface.rock).render(cam, transform, iceTint, 0.12f + flicker() * 0.12f, color.set(bolt).a(0.9f), 0f);
        }
        StarPortal.draw(cam, planets.batch, point.setZero(), ringSize, 0f, 0f, 1f);
        Model3D.scene = null;

        drawEffects(charge);

        planets.bloom.render();
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.disable(Gl.cullFace);
        Gl.disable(Gl.depthTest);
    }

    /** Irregular, like a failing lamp; changes 24 times per second. */
    private float flicker(){
        return Mathf.randomSeed((long)(time * 24f) + 11, 0f, 1f);
    }

    /** Quatia from close up. The mesh of the star map is made to be seen small. */
    private void drawPlanet(){
        Gl.disable(Gl.depthTest);
        fx.begin(cam);
        point.set(62f, -58f, -175f);
        fx.face(to.set(point).sub(cam.position).nor());
        planetShader.bind();
        planetShader.setUniformf("u_sun", 0.62f, 0.48f, 0.62f);
        planetShader.setUniformf("u_time", time);
        fx.custom(planetShader, Model3D.rockDetail(), point, 78f * 1.35f, 1.35f);
        fx.end();
        Gl.enable(Gl.depthTest);
    }

    private void drawEffects(float charge){
        fx.begin(cam);
        int seed = (int)(time * 24f) * 977;
        float flicker = flicker();

        if(time < impact){
            fx.beam(to.set(comet).add(dir, 95f), comet, 9f, core, 0f, 0.55f);
            fx.beam(to.set(comet).add(dir, 60f), comet, 4f, bolt, 0f, 0.8f);
            fx.sprite(Fx3D.glow, comet, 13f + flicker * 3f, core, 0.55f);
            fx.sprite(Fx3D.glow, comet, 7.5f, bolt, 0.45f);
            fx.sprite(Fx3D.star, comet, 15f + flicker * 9f, flicker * 40f, bolt, 0.4f, 0f);

            for(int i = 0; i < 9; i++){
                randomDirection(seed + i * 7, point).scl(3.2f).add(comet);
                randomDirection(seed + i * 7 + 3, to).scl(6f + Mathf.randomSeed(seed + i, 7f)).add(comet).add(dir, Mathf.randomSeed(seed + i * 3L, 12f));
                fx.lightning(point, to, 1.3f, 0.2f, i % 3 == 0 ? Color.white : bolt, 0.9f, seed + i * 100);
            }
        }

        //arcs run along the ring, and bridge the last stretch to the comet
        int arcs = (int)(charge * 12f);
        for(int i = 0; i < arcs; i++){
            float angle = Mathf.randomSeed(seed + i * 13L, 360f), span = Mathf.randomSeed(seed + i * 17L, 25f, 80f), radius = ringRadius * 1.25f;
            point.set(Mathf.cosDeg(angle) * radius, Mathf.sinDeg(angle) * radius, 2f);
            to.set(Mathf.cosDeg(angle + span) * radius, Mathf.sinDeg(angle + span) * radius, 2f);
            fx.lightning(point, to, 2.4f, 0.22f, StarPortal.light, charge, seed + i * 50 + 5000);
            if(time < impact && charge > 0.45f && i < 5) fx.lightning(point, comet, 5f, 0.3f, bolt, (charge - 0.45f) * 1.6f, seed + i * 50 + 9000);
        }
        fx.sprite(Fx3D.glow, point.setZero(), ringRadius * (1.6f + charge * 1.6f + flicker * 0.3f), StarPortal.deep, 0.35f + charge * 0.5f);
        if(time >= impact) fx.sprite(Fx3D.glow, point, ringRadius * 1.5f, Color.white, 0.7f);

        fx.drawParticles();
        fx.end();
    }

    private static Vec3 randomDirection(int seed, Vec3 out){
        float yaw = Mathf.randomSeed(seed, 360f), y = Mathf.randomSeedRange(seed + 1L, 1f), flat = Mathf.sqrt(1f - y * y);
        return out.set(Mathf.cosDeg(yaw) * flat, y, Mathf.sinDeg(yaw) * flat);
    }
}

package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.g3d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import orbital.graphics.*;
import orbital.graphics.g3d.Model3D.*;

import static orbital.Vars.*;

/**
 * Cargo ships over the map of a sector, in true perspective: a camera hangs above the ground at the height that makes
 * the plane of the map match the 2D view, so a ship that climbs really comes towards the player.
 */
public final class SectorFlight{
    private static final float fov = 50f, shipSize = 46f;
    /** The buffer is drawn premultiplied: light adds up, hulls and smoke cover. */
    private static final Blending premultiplied = new Blending(Gl.one, Gl.oneMinusSrcAlpha);
    private static final Vec3 light = new Vec3(-0.45f, 0.80f, 0.40f).nor();
    private static final Color flame = Color.valueOf("ffb05a"), core = Color.valueOf("fff1d6"), smoke = Color.valueOf("a9a5a3"), rim = Color.valueOf("9fc4ff").a(0.25f);

    private static final Seq<Flight> flights = new Seq<>(), standing = new Seq<>(), pool = new Seq<>();
    private static final Camera3D cam = new Camera3D();
    private static final Mat3D transform = new Mat3D();
    private static final Scene scene = new Scene();
    private static final Vec3 at = new Vec3(), past = new Vec3(), nose = new Vec3(), point = new Vec3(), to = new Vec3(), side = new Vec3(), other = new Vec3(), lastLight = new Vec3();
    private static final Color tint = new Color();
    private static Fx3D fx;
    private static FrameBuffer buffer;

    private static class Flight{
        float x, y, fin, scale;
        boolean landing;
        boolean blue;
        int seed;
        final Color tint = new Color(1f, 1f, 1f, 1f);
    }

    private SectorFlight(){}

    /**
     * Queues a ship for this frame. Call from a draw method.
     * @param fin 0 to 1, from the ground to the sky, or the other way around when landing
     * @param scale 1 for the pads of the colony
     */
    public static void draw(float x, float y, float fin, boolean landing, float scale, int seed){
        draw(x, y, fin, landing, scale, seed, null);
    }

    /**
     * Queues a ship for this frame with the blue and silver hull.
     * @param hullTint non-null paints the hull blue and silver, null keeps the default white hull
     */
    public static void draw(float x, float y, float fin, boolean landing, float scale, int seed, @Nullable Color hullTint){
        if(headless) return;
        Flight flight = pool.any() ? pool.pop() : new Flight();
        flight.blue = hullTint != null;
        flight.tint.set(Color.white);
        flight.x = x;
        flight.y = y;
        flight.fin = Mathf.clamp(fin);
        flight.landing = landing;
        flight.scale = scale;
        flight.seed = seed;

        //flat shadow on the ground, running away from the light as the ship climbs
        float high = height(flight, flight.fin), size = shipSize * scale;
        float z = Draw.z();
        Draw.z(Layer.flyingUnitLow - 1f);
        Drawf.shadow(x + high * 0.45f, y - high * 0.40f, size * (1f + high * 0.004f), Mathf.clamp(1f - high / 320f) * 0.8f);
        Draw.z(z);
        //all 3D cargo ships draw above the petronio markers and their labels
        boolean parked = landing && flight.fin >= 1f;
        (parked ? standing : flights).add(flight);
        if((parked ? standing : flights).size == 1) Draw.draw(Layer.flyingUnit + 2f, parked ? () -> render(standing) : () -> render(SectorFlight.flights));
    }

    /** Height over the map in world units. */
    private static float height(Flight flight, float fin){
        float rise = flight.landing ? 1f - Mathf.clamp(fin / 0.86f) : Mathf.clamp((fin - 0.10f) / 0.90f);
        return Mathf.pow(rise, 2.4f) * eyeHeight() * 1.25f;
    }

    private static float eyeHeight(){
        return Core.camera.height / 2f / Mathf.sinDeg(fov / 2f) * Mathf.cosDeg(fov / 2f);
    }

    /** Centre of the ship in the space of the camera: X to the right, Y up to the viewer, Z down the map. */
    private static Vec3 place(Flight flight, float fin, Vec3 out){
        float high = height(flight, fin), lean = high * 0.26f;
        float way = flight.seed % 2 == 0 ? 1f : -1f;
        return out.set(flight.x + lean * way, high + shipSize * flight.scale * 0.5f, -flight.y - lean * 0.8f);
    }

    private static void render(Seq<Flight> flights){
        if(fx == null) fx = new Fx3D();
        if(buffer == null) buffer = new FrameBuffer(Pixmap.Format.rgba8888, 2, 2, true);
        int width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
        float shrink = Math.min(1f, 1440f / Math.max(width, height));
        buffer.resize(Math.max(2, (int)(width * shrink)), Math.max(2, (int)(height * shrink)));

        float high = eyeHeight();
        cam.fov = fov;
        cam.near = high * 0.02f;
        cam.far = high * 1.6f;
        cam.resize(width, height);
        cam.position.set(Core.camera.position.x, high, -Core.camera.position.y);
        cam.direction.set(0f, -1f, 0f);
        cam.up.set(0f, 0f, -1f);
        cam.update();

        lastLight.set(Model3D.lightDir);
        Model3D.lightDir.set(light);
        Model3D.scene = scene;
        buffer.begin(Color.clear);
        //the sprite batch leaves the depth locked, and a locked depth cannot be cleared
        Gl.depthMask(true);
        Gl.clear(Gl.depthBufferBit);
        Gl.enable(Gl.depthTest);
        Gl.enable(Gl.cullFace);
        Gl.cullFace(Gl.back);
        for(Flight flight : flights) render(flight);
        Gl.disable(Gl.cullFace);
        Gl.disable(Gl.depthTest);
        buffer.end();
        Model3D.scene = null;
        Model3D.lightDir.set(lastLight);
        pool.addAll(flights);
        flights.clear();

        Draw.blend(premultiplied);
        Draw.color();
        Draw.rect(Draw.wrap(buffer.getTexture()), Core.camera.position.x, Core.camera.position.y, Core.camera.width, -Core.camera.height);
        Draw.flush();
        Draw.blend();
    }

    private static void render(Flight flight){
        float size = shipSize * flight.scale, fin = flight.fin, time = Time.globalTime / 60f;
        place(flight, fin, at);
        //the nose follows the path, always upwards
        place(flight, Math.max(0f, fin - 0.02f), past);
        nose.set(at).sub(past).scl(flight.landing ? -1f : 1f).add(0f, size * 0.12f, 0f);
        nose.nor();
        float power = flight.landing ? Mathf.clamp(fin * 6f) * Mathf.clamp((0.90f - fin) * 25f) : Mathf.clamp(fin * 14f);

        java.util.Arrays.fill(scene.lightColors, 0f);
        point.set(at).add(nose, -size * 0.45f);
        scene.lights[0] = point.x;
        scene.lights[1] = point.y;
        scene.lights[2] = point.z;
        scene.lights[3] = 1f / (size * size * 4f);
        scene.lightColors[0] = flame.r * power;
        scene.lightColors[1] = flame.g * power;
        scene.lightColors[2] = flame.b * power;

        fx.begin(cam);
        exhaust(flight, size, power, time);
        fx.end();

        Gl.disable(Gl.blend);
        transform.setToTranslation(at).rotate(Vec3.Y, nose).rotate(Vec3.Y, flight.seed * 37f % 90f + fin * 80f).scale(size, size, size);
        (flight.blue ? Models3D.voyageBlue() : Models3D.voyage("cargo")).render(cam, transform, flight.tint, 0f, rim, 0.3f);

        fx.begin(cam);
        flames(size, power, time);
        fx.end();
    }

    /** Smoke that rolls over the pad and the trail hanging below the ship. */
    private static void exhaust(Flight flight, float size, float power, float time){
        float fin = flight.fin, ground = 2f;
        //seconds of a ring of puffs, counted from the moment the jets touch the pad
        float blow = flight.landing ? (fin - 0.55f) / 0.45f : fin * 1.5f;
        if(blow > 0f){
            for(int i = 0; i < 40; i++){
                float age = blow * 1.7f - Mathf.randomSeed(flight.seed + i * 17L, 0.7f);
                if(age <= 0f || age >= 1f) continue;
                float angle = i * 137.5f + flight.seed, far = size * (0.18f + Interp.pow2Out.apply(age) * (0.9f + Mathf.randomSeed(i * 5L, 0.8f)));
                point.set(flight.x + Mathf.cosDeg(angle) * far, ground + age * size * 0.25f, -flight.y + Mathf.sinDeg(angle) * far);
                tint.set(smoke).lerp(flame, (1f - age) * 0.35f);
                fx.sprite(Fx3D.smoke, point, size * (0.16f + age * 0.42f), i * 71f + age * 60f, tint, (1f - age) * Math.min(age * 8f, 1f) * 0.55f, 0.9f);
            }
        }
        if(power > 0f){
            for(int i = 0; i < 22; i++){
                float age = (time * 1.6f + i / 22f) % 1f, before = flight.landing ? fin + age * 0.10f : fin - age * 0.14f;
                if(before <= 0.10f && !flight.landing || before >= 1f) continue;
                place(flight, before, point).add(nose, -size * (0.55f + age * 0.5f));
                if(point.y < ground) continue;
                tint.set(smoke).lerp(flame, (1f - age) * 0.5f);
                fx.sprite(Fx3D.smoke, point, size * (0.07f + age * 0.22f), i * 49f + age * 80f, tint, (1f - age) * 0.42f * power, 0.85f);
            }
            fx.sprite(Fx3D.glow, point.set(flight.x, ground, -flight.y), size * 1.5f, flame, power * 0.55f * Mathf.clamp(1f - at.y / (size * 5f)));
        }
    }

    private static void flames(float size, float power, float time){
        if(power <= 0.01f) return;
        float wave = 0.9f + 0.1f * Mathf.sin(time * 47f);
        for(int i = -1; i < 4; i++){
            boolean main = i < 0;
            float wide = (main ? 0.13f : 0.075f) * size, length = (main ? 0.9f : 0.5f) * size * power * wave;
            Mat3D.prj(main ? point.set(0f, 0.11f - 0.5f, 0f) : point.set(i % 2 == 0 ? 0.311f : -0.311f, 0.14f - 0.5f, i < 2 ? 0.311f : -0.311f), transform);
            to.set(point).add(nose, -length);
            fx.beam(to, point, wide * 1.6f, flame, 0f, 0.9f * power);
            to.set(point).add(nose, -length * 0.6f);
            fx.beam(to, point, wide * 0.8f, core, 0f, power);
        }
    }
}

package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.g3d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import orbital.content.*;
import orbital.gen.*;
import orbital.graphics.g3d.Fx3D.*;
import orbital.graphics.g3d.Model3D.*;
import orbital.type.*;

import static orbital.Vars.*;

/**
 * The whole trip of a cargo ship in 3D: it leaves the pad of one sector, climbs through the clouds, crosses space
 * with both worlds in sight and lands on the pad of the other sector.
 */
public class VoyageScene{
    public enum Phase{launch, space, landing}

    /** Moment of each act, as a fraction of it: engines on, lift-off, touchdown. */
    private static final float ignition = 0.10f, liftoff = 0.24f, touchdown = 0.74f;
    private static final float shipSize = 10f, padSize = 18f, ceiling = 170f, deck = 92f;
    private static final Vec3 groundLight = new Vec3(0.52f, 0.46f, 0.55f).nor();
    private static final Color
        flame = Color.valueOf("ffb05a"), core = Color.valueOf("fff1d6"), plasma = Color.valueOf("ff7440"), blue = Color.valueOf("8fc8ff"),
        smoke = Color.valueOf("b9b4b0"), hullRim = Color.valueOf("9fc4ff").a(0.12f), warpTint = Color.valueOf("a9d4ff");

    private final Camera3D cam = new Camera3D();
    private final PlanetParams view = new PlanetParams();
    private final Scene scene = new Scene();
    private final Mat3D transform = new Mat3D(), turning = new Mat3D();
    private final Vec3 ship = new Vec3(), nose = new Vec3(), nozzle = new Vec3(), point = new Vec3(), to = new Vec3(), look = new Vec3(), side = new Vec3(), swap = new Vec3();
    private final Vec3 outA = new Vec3(), outB = new Vec3(), endA = new Vec3(), endB = new Vec3(), eyeA = new Vec3(), eyeB = new Vec3(), lastLight = new Vec3();
    private final Color tint = new Color(), cover = new Color();

    private Planet from, target;
    private @Nullable Sector start, end;
    private Fx3D fx;
    private DepartureWindow opening;
    private @Nullable VoyageGround ground;
    private @Nullable Phase lastPhase;
    private float last, clock, curtain, size, flight, thrust;

    /** @param start sector the ship leaves, or null when only the worlds matter */
    public void set(Planet from, @Nullable Sector start, Planet to, @Nullable Sector end){
        this.from = from;
        opening = new DepartureWindow();
        target = to;
        this.start = start;
        this.end = end;
        lastPhase = null;
        view.systemView = true;
        view.drawSkybox = true;
        view.drawUi = false;
        view.uiAlpha = 0f;
        view.alwaysDrawAtmosphere = true;
        view.freightFocus = new Vec3();
        view.foreground = this::drawTraveller;
    }

    /** Free per-trip GPU resources. Models and the planet renderer are shared. */
    public void dispose(){
        if(ground != null) ground.dispose();
        ground = null;
        if(fx != null){
            fx.dispose();
            fx = null;
            var probe = orbital.diagnostics.StabilityProbe.active;
            if(probe != null) probe.released++;
        }
        from = null;
        lastPhase = null;
    }

    /** Splits a trip of {@code total} seconds into its three acts and draws the one playing now. */
    public void renderAt(float seconds, float total, float delta){
        float up = Math.min(6f, total * 0.30f), down = Math.min(6.5f, total * 0.32f), cruise = total - up - down;
        if(from != null && fx == null && opening.allows(seconds, up, System.nanoTime()) && ScenePreparation.requestDeparture(from)){
            Draw.color(Color.black);
            Fill.crect(0f, 0f, Core.graphics.getWidth(), Core.graphics.getHeight());
            Draw.color();
            return;
        }
        if(seconds < up) render(Phase.launch, Math.max(0f, seconds / up), delta);
        else if(seconds < up + cruise) render(Phase.space, (seconds - up) / cruise, delta);
        else render(Phase.landing, Math.min(1f, (seconds - up - cruise) / down), delta);
    }

    /**
     * Draws one frame over the whole screen.
     * @param t progress of the phase, 0 to 1
     * @param delta seconds since the last frame; 0 while paused
     */
    public void render(Phase phase, float t, float delta){
        // A dialog may still draw during its closing animation after hidden() ran.
        if(from == null) return;
        var probe = orbital.diagnostics.StabilityProbe.active;
        long started = probe == null ? 0 : System.nanoTime();
        boolean transition = lastPhase != phase;
        if(fx == null){
            fx = VoyagePreparation.effects(from);
            if(probe != null){
                probe.opened++;
                probe.fx = System.nanoTime() - started;
            }
            for(String name : new String[]{"cargo", "pad", "depot"}) Models3D.voyage(name);
            if(probe != null) probe.models = System.nanoTime() - started - probe.fx;
        }
        //the light quality is the same choice the player made for the battle in space
        boolean rich = !Core.settings.getBool(SpaceBattleRenderer.lightKey, false);
        fx.limit = rich ? 1100 : 350;
        scene.detail = rich;
        scene.haze = 0f;
        java.util.Arrays.fill(scene.lightColors, 0f);

        if(phase != lastPhase || t < last - 0.02f){
            fx.clear();
            last = t;
        }
        clock += delta;
        int width = Core.graphics.getWidth(), height = Core.graphics.getHeight();
        lastLight.set(Model3D.lightDir);
        Model3D.scene = scene;
        try{
            switch(phase){
                case launch -> surface(from, false, t, delta, width, height);
                case space -> space(t);
                case landing -> surface(target, true, t, delta, width, height);
            }
        }finally{
            Model3D.scene = null;
            Model3D.lightDir.set(lastLight);
        }
        if(delta > 0f) sounds(phase, t);
        lastPhase = phase;
        last = t;
        if(probe != null){
            long elapsed = System.nanoTime() - started;
            if(probe.scene.count == 0) probe.firstDraw = elapsed;
            probe.frameScene += elapsed;
            probe.scenePhase = phase.name();
            probe.changing = transition;
            probe.scene.record(elapsed);
            if(transition) probe.transition.record(elapsed);
        }

        //each act opens and closes behind a cloud, or in the dark where there is no air
        if(curtain > 0.003f){
            Draw.color(cover, curtain);
            Fill.crect(0f, 0f, width, height);
            Draw.color();
        }
    }

    private void sounds(Phase phase, float t){
        float volume = Core.audio.sfxVolume;
        if(phase == Phase.launch && passed(ignition, t)) Sounds.padLaunch.play(volume, 0.9f, 0f);
        if(phase == Phase.space && from.solarSystem != target.solarSystem && passed(0.46f, t)) Sounds.windHowl.play(volume * 0.8f, 1.6f, 0f);
        if(phase == Phase.landing && passed(0.22f, t)) Sounds.padLaunch.play(volume * 0.8f, 0.7f, 0f);
        if(phase == Phase.landing && passed(touchdown, t)) Sounds.padLand.play(volume, 1f, 0f);
    }

    private boolean passed(float moment, float t){
        return last < moment && t >= moment;
    }

    // ---- ground ----

    private float altitude(boolean landing, float t){
        if(landing) return ceiling * Mathf.pow(1f - Mathf.clamp(t / touchdown), 2.1f);
        return ceiling * Mathf.pow(Mathf.clamp((t - liftoff) / (1f - liftoff)), 2.3f);
    }

    private void surface(Planet world, boolean landing, float t, float delta, int width, int height){
        if(ground == null || ground.world != world){
            if(ground != null) ground.dispose();
            var probe = orbital.diagnostics.StabilityProbe.active;
            long before = probe == null ? 0 : System.nanoTime();
            ground = landing ? new VoyageGround(world) : VoyagePreparation.ground(world);
            if(probe != null && probe.ground == 0) probe.ground = System.nanoTime() - before;
        }
        float y = altitude(landing, t), high = y / ceiling;
        float deckTop = -Models3D.voyage("pad").extent.y * padSize + padSize * 0.062f + padPlane();
        ship.set(0f, deckTop + shipSize * 0.5f + y, 0f);
        //re-entry glow first, engines after; on the way up the fire starts before the ship moves
        float entry = landing && ground.air ? Mathf.clamp(1f - t / 0.30f) : 0f;
        thrust = landing ? Mathf.clamp((t - 0.20f) * 8f) * (t < touchdown ? 0.55f + 0.45f * Mathf.clamp(t / touchdown * 1.4f - 0.4f) : Mathf.clamp(1f - (t - touchdown) * 26f))
            : Mathf.clamp((t - ignition) / 0.10f);
        if(landing && !ground.air) thrust = Math.max(thrust, t < 0.2f ? 0.4f : 0f);
        float flicker = 0.9f + 0.1f * Mathf.sin(clock * 61f) * Mathf.sin(clock * 37f);
        nozzle.set(ship).add(0f, shipSize * (0.10f - 0.5f), 0f);

        shot(landing, t, high, width, height);
        if(delta > 0f) emitGround(landing, t, y, deckTop, delta);
        fx.update(delta);

        PlanetRenderer planets = renderer.planets;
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
        drawSky(planets, high);

        Model3D.lightDir.set(groundLight);
        if(ground.air) scene.sun.set(0.85f, 0.78f, 0.68f);
        else scene.sun.set(0.76f, 0.74f, 0.70f);
        light(0, nozzle, flame, 40f, thrust * 0.95f * flicker);
        light(1, point.set(-6f, 9f, 5f), blue, 16f, 0.35f);
        ground.render(cam, groundLight, nozzle, thrust * 1.5f * flicker * (1f - high));
        drawBase(high);

        float shiver = thrust * (y < 1f ? 0.035f : 0.02f);
        transform.setToTranslation(ship.x + Mathf.range(shiver), ship.y, ship.z + Mathf.range(shiver)).rotate(Vec3.Y, 22f + y * 0.35f).scale(shipSize, shipSize, shipSize);
        Models3D.voyage("cargo").render(cam, transform, Color.white, 0f, tint.set(plasma).lerp(hullRim, 1f - entry).a(0.12f + entry * 1.6f), 0.3f);

        fx.begin(cam);
        if(ground.air) drawClouds();
        drawFlames(ship, nose.set(Vec3.Y), shipSize, thrust * flicker, ground.air ? flame : blue);
        if(entry > 0f) drawEntry(entry);
        fx.drawParticles();
        fx.end();

        planets.bloom.render();
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.disable(Gl.cullFace);
        Gl.disable(Gl.depthTest);

        if(ground.air) cover.set(ground.horizon).lerp(Color.white, 0.35f);
        else cover.set(Color.black);
        float closing = landing ? 1f - t / 0.07f : (t - 0.93f) / 0.07f, opening = landing ? 0f : 1f - t / DepartureWindow.fade;
        curtain = Mathf.clamp(Math.max(closing, opening));
        if(opening > closing) cover.set(Color.black);
    }

    /** Height of the pad's centre. */
    private static float padPlane(){
        return Models3D.voyage("pad").extent.y * padSize - 0.15f;
    }

    private void shot(boolean landing, float t, float high, int width, int height){
        float climb = Interp.smooth.apply(Mathf.clamp(high * 1.35f)), tall = width < height ? 1.42f : 1f;
        float angle = landing ? 100f - t * 46f : 38f + t * 40f, dist = Mathf.lerp(landing ? 25f : 23f, 34f, climb) * tall;
        //close to the ground the camera looks up at the ship; from above, down at the land it leaves behind
        float lift = Mathf.lerp(4.2f, 27f, climb);
        cam.position.set(Mathf.cosDeg(angle) * dist, ship.y - shipSize * 0.5f + lift - (1f - climb) * Math.min(ship.y - shipSize * 0.5f, 9f) * 0.6f, Mathf.sinDeg(angle) * dist);
        cam.position.y = Math.max(cam.position.y, 2.6f);
        look.set(0f, ship.y + Mathf.lerp(0.6f, -2f, climb), 0f);
        float shake = thrust * (1f - climb) * 0.16f * Core.settings.getInt("screenshake", 4) / 4f;
        if(landing && t >= touchdown) shake += Math.max(0f, 1f - (t - touchdown) * 12f) * 0.25f;
        cam.position.add(Mathf.sin(clock * 71f) * shake, Mathf.sin(clock * 83f + 1f) * shake, Mathf.sin(clock * 97f + 2f) * shake);
        cam.up.set(Vec3.Y);
        cam.fov = 52f;
        cam.near = 0.5f;
        cam.far = 900f;
        cam.resize(width, height);
        cam.lookAt(look);
        cam.update();
    }

    private void light(int slot, Vec3 at, Color color, float radius, float strength){
        int o = slot * 4;
        scene.lights[o] = at.x;
        scene.lights[o + 1] = at.y;
        scene.lights[o + 2] = at.z;
        scene.lights[o + 3] = 1f / (radius * radius);
        scene.lightColors[o] = color.r * strength;
        scene.lightColors[o + 1] = color.g * strength;
        scene.lightColors[o + 2] = color.b * strength;
    }

    private void drawSky(PlanetRenderer planets, float high){
        swap.set(cam.position);
        cam.position.setZero();
        cam.update();
        Gl.disable(Gl.depthTest);
        Gl.depthMask(false);
        planets.skybox.render(cam.combined);
        if(ground.air){
            //the sky gets thinner with height and lets the stars through
            float thick = 1f - 0.72f * high * high;
            Gl.enable(Gl.blend);
            Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
            Gl.disable(Gl.cullFace);
            VertexBatch3D batch = planets.batch;
            batch.proj(cam.combined);
            int rows = 9, columns = 24;
            for(int row = 0; row < rows; row++){
                float a = row == 0 ? -89f : Mathf.pow((row - 1f) / (rows - 1f), 1.5f) * 90f, b = Mathf.pow(row / (rows - 1f), 1.5f) * 90f;
                for(int i = 0; i < columns; i++){
                    float left = i * 360f / columns, right = (i + 1) * 360f / columns;
                    dome(batch, a, left, thick);
                    dome(batch, a, right, thick);
                    dome(batch, b, right, thick);
                    dome(batch, a, left, thick);
                    dome(batch, b, right, thick);
                    dome(batch, b, left, thick);
                }
            }
            batch.flush(Gl.triangles);
            Gl.enable(Gl.cullFace);
        }
        fx.begin(cam);
        fx.face(groundLight);
        point.set(groundLight).scl(300f);
        Color sun = ground.world.solarSystem.lightColor;
        fx.sprite(Fx3D.glow, point, ground.air ? 120f : 46f, tint.set(sun).lerp(flame, 0.4f), ground.air ? 0.5f : 0.35f);
        fx.sprite(Fx3D.glow, point, 24f, sun, 1f);
        fx.sprite(Fx3D.star, point, 66f, clock * 0.8f, sun, 0.6f, 0f);
        fx.end();
        cam.position.set(swap);
        cam.update();
        Gl.enable(Gl.depthTest);
        Gl.depthMask(true);
    }

    private void dome(VertexBatch3D batch, float lat, float lon, float thick){
        float flat = Mathf.cosDeg(lat) * 400f, up = Interp.pow2Out.apply(Mathf.clamp(lat / 80f));
        tint.set(ground.horizon).lerp(ground.zenith, up);
        tint.a = thick * Mathf.lerp(1f, 0.80f, up);
        batch.vertex(point.set(Mathf.cosDeg(lon) * flat, Mathf.sinDeg(lat) * 400f, Mathf.sinDeg(lon) * flat), tint);
    }

    private void drawBase(float high){
        float pulse = 0.75f + 0.35f * Mathf.sin(clock * 3f);
        transform.setToTranslation(0f, padPlane(), 0f).scale(padSize, padSize, padSize);
        Models3D.voyage("pad").render(cam, transform, Color.white, 0f, hullRim, pulse);
        Model3D depot = Models3D.voyage("depot");
        //colonies are built on the grid of the sector, so the blocks stay aligned with the tiles of the floor
        for(int i = 0; i < 3; i++){
            float scale = padSize / 4f * 13f, x = i == 0 ? -10f : i == 1 ? 9f : 1f, z = i == 0 ? -5f : i == 1 ? -8f : 12f;
            transform.setToTranslation(x * padSize / 4f, depot.extent.y * scale - 0.15f, z * padSize / 4f).rotate(Vec3.Y, i * 90f).scale(scale, scale, scale);
            depot.render(cam, transform, Color.white, 0f, hullRim, pulse);
        }
    }

    /** Deck of clouds that the ship crosses; puffs that touch the lens fade instead of filling the screen. */
    private void drawClouds(){
        int clouds = fx.limit > 1000 ? 46 : 26;
        for(int i = 0; i < clouds; i++){
            float angle = i * 137.5f, far = i < 8 ? 10f + i * 4f : 34f + Mathf.randomSeed(i * 7L + 3, 190f), bulk = 16f + Mathf.randomSeed(i * 13L + 5, 16f);
            float shade = 0.55f + Mathf.randomSeed(i * 5L, 0.3f);
            //a few puffs side by side hide the shape of each one
            for(int j = 0; j < 4; j++){
                long seed = i * 31L + j * 977L;
                point.set(Mathf.cosDeg(angle) * far + clock * 0.5f + Mathf.randomSeedRange(seed, bulk * 0.9f), deck + Mathf.randomSeedRange(i * 11L, 9f) + Mathf.randomSeedRange(seed + 1, bulk * 0.18f), Mathf.sinDeg(angle) * far + Mathf.randomSeedRange(seed + 2, bulk * 0.9f));
                float wide = bulk * (0.8f + Mathf.randomSeed(seed + 3, 0.5f)), near = Mathf.clamp((point.dst(cam.position) - wide * 0.45f) / 26f);
                tint.set(ground.horizon).lerp(Color.white, shade).mul(0.80f + j * 0.04f);
                fx.sprite(Fx3D.smoke, point, wide, seed % 360 + clock * 0.7f, tint, 0.46f * near, 0.95f);
            }
        }
    }

    /** @param up direction of the nose */
    private void drawFlames(Vec3 ship, Vec3 up, float size, float power, Color color){
        if(power <= 0.01f) return;
        float wave = 0.92f + 0.08f * Mathf.sin(clock * 47f);
        for(int i = -1; i < 4; i++){
            //the main bell, then the four boosters
            boolean main = i < 0;
            float width = (main ? 0.13f : 0.075f) * size, length = (main ? 0.95f : 0.52f) * size * power * wave;
            //the model was just drawn with this transform, so the fire stays in the bells however it is turned
            Mat3D.prj(main ? point.set(0f, 0.11f - 0.5f, 0f) : point.set(i % 2 == 0 ? 0.311f : -0.311f, 0.14f - 0.5f, i < 2 ? 0.311f : -0.311f), transform);
            to.set(point).add(up, -length);
            fx.beam(to, point, width * 1.5f, color, 0f, 0.85f * power);
            to.set(point).add(up, -length * 0.62f);
            fx.beam(to, point, width * 0.8f, core, 0f, power);
            fx.sprite(Fx3D.glow, point, width * 2.1f, color, 0.7f * power);
            if(!main) continue;
            //shock diamonds
            for(int j = 1; j < 5; j++){
                fx.sprite(Fx3D.glow, to.set(point).add(up, -length * j * 0.17f), width * (0.75f - j * 0.11f), core, 0.75f * power * (1f - j * 0.17f));
            }
        }
    }

    private void drawEntry(float entry){
        float glow = entry * (0.85f + 0.15f * Mathf.sin(clock * 53f));
        point.set(ship).add(0f, -shipSize * 0.52f, 0f);
        fx.sprite(Fx3D.glow, point, shipSize * 0.75f, plasma, glow * 0.9f);
        fx.sprite(Fx3D.glow, point, shipSize * 0.40f, core, glow * 0.7f);
        for(int i = 0; i < 18; i++){
            float angle = i * 20f + clock * 35f, out = shipSize * (0.24f + 0.10f * Mathf.sin(i * 2.1f + clock * 9f));
            to.set(ship).add(Mathf.cosDeg(angle) * out, -shipSize * 0.42f, Mathf.sinDeg(angle) * out);
            point.set(ship).add(Mathf.cosDeg(angle) * out * 1.7f, shipSize * (0.65f + 0.45f * Mathf.randomSeed(i + (int)(clock * 20f) * 31L, 1f)), Mathf.sinDeg(angle) * out * 1.7f);
            fx.beam(point, to, shipSize * 0.07f, plasma, 0f, glow * 0.7f);
        }
    }

    private int count(float perSecond, float delta){
        float amount = perSecond * delta * (fx.limit > 1000 ? 1f : 0.35f);
        return (int)amount + (Mathf.chance(amount % 1f) ? 1 : 0);
    }

    private void emitGround(boolean landing, float t, float y, float deckTop, float delta){
        boolean air = ground.air;
        if(thrust > 0.05f && y < 34f){
            //the jets hit the pad and roll outwards
            float near = 1f - y / 34f;
            for(int i = count(150f * thrust * near, delta); i > 0; i--){
                float angle = Mathf.random(360f), speed = Mathf.random(9f, 24f) * (0.5f + near * 0.6f);
                point.set(Mathf.cosDeg(angle), 0f, Mathf.sinDeg(angle)).scl(Mathf.random(1.5f, 5f)).add(0f, deckTop + 0.3f, 0f);
                Particle p = fx.add(Fx3D.smoke, point, tint.set(smoke).mul(Mathf.random(0.62f, 0.9f)).lerp(ground.mid, air ? 0.12f : 0.5f).lerp(flame, Mathf.random(0.16f) * thrust), Mathf.random(1.1f, air ? 3f : 1.6f), 1.3f, Mathf.random(4.5f, air ? 9.5f : 5f));
                p.vel.set(Mathf.cosDeg(angle) * speed, Mathf.random(0.4f, air ? 4.2f : 1.2f), Mathf.sinDeg(angle) * speed);
                p.drag = air ? 1.3f : 0.2f;
                p.spin = Mathf.range(50f);
                p.solid = 0.9f;
                p.alpha = air ? 0.40f : 0.30f;
            }
            for(int i = count(60f * thrust * near, delta); i > 0; i--){
                float angle = Mathf.random(360f);
                Particle p = fx.add(Fx3D.glow, point.set(0f, deckTop + 0.4f, 0f), flame, Mathf.random(0.3f, 0.9f), 0.16f, 0.03f);
                p.vel.set(Mathf.cosDeg(angle), Mathf.random(0.05f, 0.5f), Mathf.sinDeg(angle)).scl(Mathf.random(14f, 34f));
                p.stretch = 0.05f;
                p.drag = 1.1f;
            }
        }
        if(thrust > 0.05f && y > 2f && air){
            for(int i = count(55f, delta); i > 0; i--){
                point.set(nozzle).add(Mathf.range(0.8f), -shipSize * 0.7f, Mathf.range(0.8f));
                Particle p = fx.add(Fx3D.smoke, point, tint.set(smoke).lerp(flame, 0.2f), Mathf.random(1.4f, 2.6f), 1.1f, Mathf.random(3f, 5.5f));
                p.vel.set(Mathf.range(1.4f), -9f, Mathf.range(1.4f));
                p.spin = Mathf.range(60f);
                p.solid = 0.85f;
                p.alpha = 0.38f;
            }
        }
        //cold vapour from the tanks while the ship waits on the pad
        if(y < 0.5f && thrust < 0.5f){
            for(int i = count(26f, delta); i > 0; i--){
                int leg = Mathf.random(3);
                float angle = leg * 90f + 67f;
                point.set(Mathf.cosDeg(angle) * 2f, deckTop + shipSize * 0.25f, Mathf.sinDeg(angle) * 2f);
                Particle p = fx.add(Fx3D.smoke, point, Color.white, Mathf.random(0.6f, 1.3f), 0.25f, Mathf.random(1f, 2f));
                p.vel.set(Mathf.cosDeg(angle) * 3f, -0.8f, Mathf.sinDeg(angle) * 3f);
                p.drag = 1.5f;
                p.solid = 0.5f;
                p.alpha = 0.22f;
            }
        }
        //air rushing past on the climb and on the dive
        if(air && y > 24f){
            for(int i = count(70f * Mathf.clamp(y / 90f), delta); i > 0; i--){
                point.setToRandomDirection().scl(Mathf.random(6f, 22f)).add(ship).add(0f, landing ? -12f : 12f, 0f);
                Particle p = fx.add(Fx3D.glow, point, Color.white, 0.5f, 0.07f, 0.04f);
                p.vel.set(0f, landing ? 70f : -70f, 0f);
                p.stretch = 0.07f;
                p.alpha = 0.32f;
            }
        }
    }

    // ---- space ----

    /** The black hole is drawn on a wider sphere, so the ship keeps its distance. */
    private static float bulk(Planet world){
        return world.mesh instanceof WorldMesh mesh && mesh.isHole() ? world.radius * 3.3f : world.radius;
    }

    private static Vec3 outward(Planet world, @Nullable Sector sector, Mat3D matrix, Vec3 out){
        return Mat3D.rot(out.set(sector == null ? Vec3.X : sector.tile.v), world.getTransform(matrix)).nor();
    }

    private void plan(){
        if(from == target){
            outward(from, start, turning, outA);
            outward(target, end, turning, outB);
            if(outA.dst(outB) < 0.02f) outB.add(0.1f, 0.06f, 0.1f).nor();
            return;
        }
        boolean far = from.solarSystem != target.solarSystem;
        leave(from, target, far, outA);
        leave(target, from, far, outB);
    }

    /** Side of a world the ship leaves from or arrives at: in the light, and towards the trip. */
    private void leave(Planet world, Planet other, boolean far, Vec3 out){
        if(far) point.set(world.position).sub(world.solarSystem.position);
        else point.set(other.position).sub(world.position);
        if(point.isZero(0.001f)) point.set(1f, 0f, 0f);
        point.nor();
        to.set(world.solarSystem.position).sub(world.position).nor();
        out.set(point).scl(0.5f).add(to, 0.35f).add(point.z * 0.55f, 0.34f, -point.x * 0.55f).nor();
    }

    /** Lowest flight over a world, in radii: above the mountains and the clouds, with room for the whole ship. */
    static final float clearance = 1.6f;

    /** Pushes a place out of every body of a system, so no route goes through one. */
    static Vec3 clear(Planet body, Vec3 place){
        float least = bulk(body) * (clearance - 0.04f), dist = place.dst(body.position);
        if(dist < least){
            if(dist < 0.0001f) place.add(0f, least, 0f);
            else place.sub(body.position).scl(least / dist).add(body.position);
        }
        for(Planet child : body.children) clear(child, place);
        return place;
    }

    /** Place of the ship at a moment of the crossing. */
    private Vec3 path(float s, Vec3 out){
        return clear((from.solarSystem != target.solarSystem && s >= 0.5f ? target : from).solarSystem, course(s, out));
    }

    private Vec3 course(float s, Vec3 out){
        float a = bulk(from), b = bulk(target);
        if(from == target){
            float u = Interp.smooth.apply(s), wide = outA.angle(outB) / 180f;
            out.set(outA).slerp(outB, u).nor();
            return out.scl(a * (clearance + Mathf.sin(u * Mathf.pi) * (0.10f + 0.5f * wide))).add(from.position);
        }
        endA.set(from.position).add(outA, a * clearance);
        endB.set(target.position).add(outB, b * clearance);
        if(from.solarSystem != target.solarSystem){
            //a jump between stars: each half is a straight run that ends, or starts, far above its world
            boolean first = s < 0.5f;
            float u = Mathf.pow(first ? s * 2f : 2f - s * 2f, 3.2f);
            Vec3 base = first ? endA : endB, dir = first ? outA : outB;
            return out.set(base).add(dir, u * 15f).add(0f, u * 5f, 0f);
        }
        float dist = endA.dst(endB), u = Interp.pow3.apply(Mathf.lerp(s, Interp.smooth.apply(s), 0.4f)), v = 1f - u;
        //leaves and arrives straight up, and passes above the star
        float rise = dist * 0.42f;
        return out.setZero().add(endA, v * v * v + 3f * v * v * u).add(endB, u * u * u + 3f * v * u * u)
            .add(outA, 3f * v * v * u * a * 1.6f).add(outB, 3f * v * u * u * b * 1.6f)
            .add(0f, 3f * v * u * rise, 0f);
    }

    private void space(float t){
        plan();
        boolean jump = from.solarSystem != target.solarSystem, first = t < 0.5f;
        Planet near = first ? from : target;
        view.planet = near;
        view.tripNear = near;
        view.tripFar = jump ? near : first ? target : from;

        path(t, ship);
        path(Math.min(1f, t + 0.004f), point);
        path(Math.max(0f, t - 0.004f), to);
        nose.set(point).sub(to);
        if(jump && Math.abs(t - 0.5f) < 0.004f) nose.set(first ? outA : swap.set(outB).scl(-1f));
        if(nose.isZero(0.0000001f)) nose.set(outA);
        nose.nor();

        //turns around to brake with the engines before the descent
        float flip = Interp.smooth.apply(Mathf.clamp((t - (from == target ? 0.70f : 0.62f)) / 0.16f));
        Vec3 down = from == target ? point.set(ship).sub(target.position).nor() : point.set(outB);
        if(flip > 0f){
            swap.set(nose).crs(down);
            if(swap.isZero(0.01f)) swap.set(nose).crs(Math.abs(nose.y) > 0.9f ? Vec3.X : Vec3.Y);
            swap.nor().crs(down).scl(-1f);
            nose.scl(1f - flip).add(down, flip).add(swap, Mathf.sin(flip * Mathf.pi) * 0.9f).nor();
        }
        thrust = Math.max(Mathf.clamp(1f - Math.max(0f, t - 0.30f) * 5f), Mathf.clamp((t - 0.84f) * 10f) * 0.9f);
        if(from != target) thrust = Math.max(thrust, 0.35f * (1f - flip));
        flight = from == target ? 0f : Interp.smooth.apply(Mathf.clamp((t - 0.20f) / 0.16f)) * (1f - Interp.smooth.apply(Mathf.clamp((t - 0.62f) / 0.16f)));
        if(!jump) flight *= 0.55f;

        float k = Interp.smooth.apply(Mathf.clamp((t - 0.22f) / 0.56f)), bulk = Mathf.lerp(from.radius, target.radius, k);
        float distance = bulk * (0.42f + 0.16f * Mathf.sin(t * Mathf.pi));
        if(Core.graphics.getWidth() < Core.graphics.getHeight()) distance *= 1.3f;
        size = distance * 0.22f;

        //from outside, with the world behind the ship; in between the camera swings around to face the destination
        eye(from == target ? point.set(ship).sub(from.position).nor() : outA, eyeA);
        eye(from == target ? point : outB, eyeB);
        look.set(eyeA).scl(1f - k).add(eyeB, k);
        if(from != target){
            swap.set(nose).crs(Vec3.Y);
            if(swap.isZero(0.01f)) swap.set(1f, 0f, 0f);
            look.add(swap.nor(), Mathf.sin(k * Mathf.pi) * 0.9f).add(nose, -Mathf.sin(k * Mathf.pi) * 0.6f);
        }
        look.nor();
        //the scene keeps Y up, so the camera may not look straight along it
        if(Math.abs(look.y) > 0.82f){
            float flat = Math.max(0.001f, Mathf.len(look.x, look.z)), scale = 0.57f / flat;
            look.set(look.x * scale, Math.signum(look.y) * 0.82f, look.z * scale);
        }
        view.freightFocus.set(ship);
        view.camPos.set(look);
        view.systemDistance = distance;
        view.zoom = 1f;

        to.set(near.solarSystem.position).sub(ship);
        Model3D.lightDir.set(to.isZero(0.001f) ? groundLight : to.nor());
        scene.sun.set(0.95f, 0.91f, 0.85f);
        light(0, swap.set(ship).add(nose, -size * 0.6f), from.hasAtmosphere || t > 0.5f ? flame : blue, size * 2.2f, thrust * 1.1f);

        Camera3D lens = renderer.planets.cam;
        float oldNear = lens.near, oldFov = lens.fov;
        try{
            lens.near = Math.min(oldNear, distance * 0.10f);
            lens.fov = oldFov + flight * (jump ? 26f : 12f);
            renderer.planets.render(view);
        }finally{
            lens.near = oldNear;
            lens.fov = oldFov;
        }

        //the clouds of the departure open, the jump flashes, the clouds of the arrival close
        float open = 1f - t / 0.06f, close = (t - 0.94f) / 0.06f, flash = jump ? 1f - Math.abs(t - 0.5f) / 0.035f : 0f;
        curtain = Mathf.clamp(Math.max(flash, Math.max(open, close)));
        Planet veil = open > close ? from : target;
        if(flash > open && flash > close) cover.set(Color.white);
        else if(veil.hasAtmosphere) cover.set(veil.atmosphereColor).lerp(Color.white, 0.22f).mul(0.74f).lerp(Color.white, 0.35f);
        else cover.set(Color.black);
        cover.a = 1f;
    }

    private void eye(Vec3 out, Vec3 result){
        result.set(out).crs(Math.abs(out.y) > 0.9f ? Vec3.X : Vec3.Y).nor().scl(0.86f).add(out, 0.46f).nor();
    }

    /** Ship, exhaust and speed lines, drawn by the planet renderer into its own scene. */
    private void drawTraveller(){
        Camera3D lens = renderer.planets.cam;
        Gl.enable(Gl.depthTest);
        Gl.depthMask(true);
        Gl.enable(Gl.cullFace);
        Gl.cullFace(Gl.back);
        Gl.disable(Gl.blend);
        transform.setToTranslation(ship).rotate(Vec3.Y, nose).rotate(Vec3.Y, clock * 9f).scale(size, size, size);
        Models3D.voyage("cargo").render(lens, transform, Color.white, 0f, hullRim, 0.3f);

        fx.begin(lens);
        drawFlames(ship, nose, size, thrust * (0.94f + 0.06f * Mathf.sin(clock * 61f)), blue);
        if(flight > 0.01f){
            side.set(nose).crs(Math.abs(nose.y) > 0.9f ? Vec3.X : Vec3.Y).nor();
            swap.set(nose).crs(side).nor();
            int lines = fx.limit > 1000 ? 110 : 55;
            for(int i = 0; i < lines; i++){
                float f = (clock * (0.7f + Mathf.randomSeed(i, 0.9f)) + Mathf.randomSeed(i + 500L, 1f)) % 1f;
                float angle = Mathf.randomSeed(i + 900L, 360f), out = size * (0.9f + Mathf.randomSeed(i + 1300L, 6f)), along = (0.5f - f) * size * 22f;
                point.set(ship).add(nose, along).add(side, Mathf.cosDeg(angle) * out).add(swap, Mathf.sinDeg(angle) * out);
                to.set(point).add(nose, size * (1f + flight * 5f));
                fx.beam(point, to, size * 0.014f, i % 4 == 0 ? Color.white : warpTint, 0f, flight * Math.min(1f, Math.min(f, 1f - f) * 6f) * 0.85f);
            }
            fx.sprite(Fx3D.glow, point.set(ship).add(nose, size * 0.5f), size * 0.7f, warpTint, flight * 0.35f);
        }
        fx.end();
        Gl.enable(Gl.blend);
    }
}

package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g3d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import orbital.content.*;
import orbital.type.*;

/**
 * What rises above the surface of each kind of world: eruptions, geysers, auroras, meteors, the gas of the stars and
 * the jets of the black hole. Everything is a function of the clock, so nothing has to be stored or updated and any
 * number of cameras can look at the same world.
 */
final class BodyEffects{
    private static final Color
        lava = Color.valueOf("ff7a2a"), ember = Color.valueOf("ffc36b"), ash = Color.valueOf("4a403e"), steam = Color.valueOf("dff4ff"),
        green = Color.valueOf("5dffb0"), violet = Color.valueOf("9a7bff"), jet = Color.valueOf("8fb8ff"), hot = Color.valueOf("ffd9a0"),
        sand = Color.valueOf("e8b878"), meteor = Color.valueOf("ffe2b8");

    private static final Vec3
        at = new Vec3(), to = new Vec3(), normal = new Vec3(), side = new Vec3(), other = new Vec3(), center = new Vec3(), sun = new Vec3(), pole = new Vec3();
    private static final Mat3D transform = new Mat3D();
    private static final Color tint = new Color();

    private static Fx3D fx;
    private static Shader corona;
    private static float time, radius, fade;
    private static int seed;

    /** Direction of a volcano or geyser from the centre, in the frame of the world. */
    static Vec3 vent(Planet body, int index, Vec3 out){
        int seed = body.name.hashCode() + index * 911;
        //spread around the equator, away from the poles
        float lon = index * 360f / WorldMesh.maxVents + Mathf.randomSeed(seed, 55f), y = Mathf.randomSeedRange(seed + 1, 0.62f);
        float flat = Mathf.sqrt(1f - y * y);
        return out.set(Mathf.cosDeg(lon) * flat, y, Mathf.sinDeg(lon) * flat);
    }

    /** @return how strongly a volcano is erupting, 0 to 1. Each one sleeps and wakes at its own pace. */
    static float eruption(Planet body, int index){
        float cycle = WorldMesh.seconds() / (17f + index * 5f) + Mathf.randomSeed(body.name.hashCode() + index * 37L, 1f);
        return 0.22f + 0.78f * Mathf.pow(Math.max(0f, Mathf.sin(cycle * Mathf.PI2) + 0.4f) / 1.4f, 0.6f);
    }

    static @Nullable WorldBiome biome(Planet body){
        return body instanceof ExpeditionWorld world ? world.biome : body == Planets.krios0 ? WorldBiome.dusk : body == Planets.qatia ? WorldBiome.forest : null;
    }

    static void prepareEffects(){
        if(fx == null) fx = new Fx3D();
    }

    static void prepareCorona(){
        if(corona == null) corona = new Shader(Core.files.internal("shaders/starcorona.vert"), Core.files.internal("shaders/starcorona.frag"));
    }

    static void draw(Camera3D cam, Planet body){
        WorldMesh mesh = body.mesh instanceof WorldMesh world ? world : null;
        boolean star = mesh != null && mesh.isStar(), hole = mesh != null && mesh.isHole();
        float size = body.radius / Math.max(0.001f, cam.position.dst(body.position));
        fade = star || hole ? 1f : Mathf.clamp((size - 0.07f) * 14f);
        if(fade <= 0f || !cam.frustum.containsSphere(body.position, body.radius * (hole ? 5f : 2.7f))) return;

        prepareEffects();
        time = WorldMesh.seconds();
        radius = body.radius;
        seed = body.name.hashCode();
        center.set(body.position);
        sun.set(body.solarSystem.position).sub(center).nor();
        body.getTransform(transform);

        fx.begin(cam);
        if(star) star(mesh.color(), size > 0.1f);
        else if(hole) hole(cam.position);
        else world(body, biome(body));
        fx.end();
        //the maps that share this frame draw translucent lines right after
        Gl.enable(Gl.blend);
    }

    private static void world(Planet body, @Nullable WorldBiome biome){
        boolean air = body.radius >= 0.5f;
        if(biome == null){
            meteors(0.35f, false);
            return;
        }
        switch(biome){
            case magma -> {
                for(int i = 0; i < WorldMesh.maxVents; i++) volcano(body, i, 1f);
            }
            case ash -> {
                //old volcanoes: more smoke than fire
                for(int i = 0; i < 2; i++) volcano(body, i, 0.55f);
                meteors(0.5f, air);
            }
            case iron -> meteors(0.9f, air);
            case frost -> {
                for(int i = 0; i < 3; i++) geyser(body, i, steam);
                if(air) aurora(green, violet, 0.8f);
            }
            case scarlet -> {
                for(int i = 0; i < 3; i++) geyser(body, i, tint.set(mid(body)).lerp(Color.white, 0.45f).cpy());
                if(air) aurora(mid(body), violet, 0.6f);
            }
            case ocean, forest -> {
                if(air) aurora(green, violet, 0.5f);
                meteors(0.18f, true);
            }
            case storm -> aurora(high(body), violet, 0.9f);
            case sandsea -> {
                for(int i = 0; i < 4; i++) twister(body, i);
            }
            case prism, jade -> {
                for(int i = 0; i < WorldMesh.maxVents; i++) crystal(body, i, high(body));
                motes(high(body), 34);
            }
            case dusk -> {
                if(air) aurora(high(body), violet, 1f);
                motes(high(body), 22);
            }
        }
    }

    private static Color mid(Planet body){
        return body instanceof ExpeditionWorld world && world.style != null ? world.style.mid : biome(body).mid;
    }

    private static Color high(Planet body){
        return body instanceof ExpeditionWorld world && world.style != null ? world.style.high : biome(body).light;
    }

    /** Puts {@link #normal} on a vent, with {@link #side} and {@link #other} lying on the ground. */
    private static void stand(Planet body, int index){
        Mat3D.rot(vent(body, index, normal), transform);
        base(normal);
    }

    private static void base(Vec3 up){
        side.set(up).crs(Math.abs(up.y) > 0.9f ? Vec3.X : Vec3.Y).nor();
        other.set(up).crs(side).nor();
    }

    /** Point above the place set by {@link #stand}: height and offsets along the ground in radii. */
    private static Vec3 above(Vec3 out, float height, float x, float y){
        return out.set(normal).scl(1f + height).add(side, x).add(other, y).scl(radius).add(center);
    }

    private static float daylight(){
        return 0.16f + 0.84f * Mathf.clamp(normal.dot(sun) * 2f + 0.35f);
    }

    private static float random(int index, float max){
        return Mathf.randomSeed(seed * 31L + index * 7919L, max);
    }

    private static void volcano(Planet body, int index, float fire){
        stand(body, index);
        float power = eruption(body, index), light = daylight();
        float height = 0.12f + 0.32f * power;
        //the wind bends the column the same way all over the world
        float lean = 0.10f + 0.06f * power;
        int puffs = 26;
        for(int i = 0; i < puffs; i++){
            float age = (time * (0.07f + 0.05f * power) + i / (float)puffs + index * 0.13f) % 1f;
            float spread = (0.014f + 0.115f * Mathf.pow(age, 0.8f)) * (0.55f + power * 0.6f);
            float angle = random(index * 100 + i, Mathf.PI2) + age * 1.5f;
            float wander = spread * 0.45f;
            above(at, height * (1f - (1f - age) * (1f - age)) + 0.004f, age * age * lean + Mathf.cos(angle) * wander, Mathf.sin(angle) * wander);
            float glow = Mathf.clamp(1f - age * 3.2f) * power * fire;
            tint.set(ash).mul(light * (0.7f + 0.5f * age)).lerp(lava, glow * 0.85f);
            float alpha = Math.min(age * 14f, 1f) * (1f - age) * (0.45f + 0.5f * power) * fade;
            fx.sprite(Fx3D.smoke, at, spread * radius * 1.5f, random(i, 360f) + age * 70f, tint, alpha, 1f);
        }

        //fountain of lava: each drop is a short streak on its own arc
        int drops = (int)(38 * power * fire);
        for(int i = 0; i < drops; i++){
            float age = (time * (0.55f + random(i + 40, 0.3f)) + random(i, 1f)) % 1f;
            float angle = random(i * 3 + 7 + (int)(time * 0.5f) % 13, Mathf.PI2), push = 0.035f + random(i + 90, 0.06f);
            drop(at, age, angle, push, power);
            drop(to, Math.max(0f, age - 0.07f), angle, push, power);
            fx.beam(to, at, 0.011f * radius, tint.set(ember).lerp(lava, age), 0f, (1f - age * age) * fade);
        }
        above(at, 0.006f, 0f, 0f);
        float flicker = 0.85f + 0.15f * Mathf.sin(time * 11f + index * 2f);
        fx.sprite(Fx3D.glow, at, (0.06f + 0.16f * power) * radius * flicker, lava, power * fire * 0.75f * fade);
        fx.sprite(Fx3D.glow, at, 0.045f * radius * flicker, hot, power * fire * fade);
    }

    private static void drop(Vec3 out, float age, float angle, float push, float power){
        float height = (age * 0.46f - age * age * 0.44f) * (0.35f + power * 1.15f), reach = push * age * (0.6f + power);
        above(out, height, Mathf.cos(angle) * reach, Mathf.sin(angle) * reach);
    }

    /** Vapour thrown straight into space, as on the moons of ice. */
    private static void geyser(Planet body, int index, Color color){
        stand(body, index);
        float power = eruption(body, index);
        tint.set(color).mul(daylight() * 0.9f);
        for(int i = 0; i < 16; i++){
            float age = (time * 0.22f + i / 16f) % 1f, fan = 0.20f * age * (random(index * 50 + i, 2f) - 1f), fan2 = 0.20f * age * (random(index * 50 + i + 500, 2f) - 1f);
            above(at, age * (0.14f + 0.26f * power), fan, fan2);
            fx.sprite(Fx3D.smoke, at, (0.012f + 0.09f * age) * radius, random(i, 360f), tint, (1f - age) * Math.min(age * 10f, 1f) * 0.34f * power * fade, 0.25f);
        }
        for(int i = 0; i < 5; i++){
            float angle = i * Mathf.PI2 / 5f, fan = 0.05f + 0.02f * Mathf.sin(time * 2f + i);
            above(to, 0f, 0f, 0f);
            above(at, 0.12f + 0.24f * power, Mathf.cos(angle) * fan, Mathf.sin(angle) * fan);
            fx.beam(to, at, 0.018f * radius, tint, 0.5f * power * fade, 0f);
        }
    }

    /** Column of sand that wanders over the desert. */
    private static void twister(Planet body, int index){
        Mat3D.rot(vent(body, index, normal).rotate(Vec3.Y, time * (0.7f + index * 0.2f)), transform);
        normal.add(0f, 0.05f * Mathf.sin(time * 0.21f + index * 2f), 0f).nor();
        base(normal);
        tint.set(sand).mul(daylight() * 0.8f);
        for(int i = 0; i < 18; i++){
            float f = (i / 18f + time * 0.06f) % 1f, angle = f * 15f - time * 3.4f + index, wide = 0.006f + 0.036f * f * f;
            above(at, 0.004f + f * 0.15f, Mathf.cos(angle) * wide + f * f * 0.03f, Mathf.sin(angle) * wide);
            fx.sprite(Fx3D.smoke, at, (0.014f + 0.032f * f) * radius, i * 47f + time * 60f, tint, Math.min(f * 8f, 1f) * (1f - f) * 0.62f * fade, 0.85f);
        }
    }

    /** Beam of light that a cluster of crystals sends up when the energy reaches it. */
    private static void crystal(Planet body, int index, Color color){
        stand(body, index);
        float beat = Mathf.pow(Math.max(0f, Mathf.sin(time * 0.9f + index * 1.7f)), 3f);
        above(at, 0.002f, 0f, 0f);
        for(int i = 0; i < 4; i++){
            float angle = i * 1.9f + index, lean = 0.03f + 0.02f * i;
            above(to, 0.10f + 0.12f * beat + random(index * 9 + i, 0.06f), Mathf.cos(angle) * lean, Mathf.sin(angle) * lean);
            fx.beam(at, to, 0.010f * radius, color, (0.25f + 0.65f * beat) * fade, 0f);
        }
        fx.sprite(Fx3D.glow, at, (0.04f + 0.06f * beat) * radius, color, (0.3f + 0.6f * beat) * fade);
        fx.sprite(Fx3D.star, at, (0.06f + 0.16f * beat) * radius, time * 9f, color, beat * 0.8f * fade, 0f);
    }

    /** Lights that drift over the ground. */
    private static void motes(Color color, int count){
        for(int i = 0; i < count; i++){
            float lon = random(i, 360f) + time * (1.2f + random(i + 300, 2.4f)), y = random(i + 600, 1.7f) - 0.85f + Mathf.sin(time * 0.3f + i) * 0.05f;
            float flat = Mathf.sqrt(Math.max(0f, 1f - y * y)), height = 1.03f + random(i + 900, 0.12f) + Mathf.sin(time * 0.6f + i * 2f) * 0.012f;
            at.set(Mathf.cosDeg(lon) * flat, y, Mathf.sinDeg(lon) * flat).scl(height * radius).add(center);
            float blink = 0.5f + 0.5f * Mathf.sin(time * (1.1f + random(i + 70, 1.6f)) + i);
            fx.sprite(Fx3D.glow, at, (0.010f + 0.012f * blink) * radius, color, (0.2f + 0.8f * blink) * fade);
        }
    }

    /** Curtains of light around both poles. */
    private static void aurora(Color low, Color high, float strength){
        int steps = 84;
        for(int end = -1; end <= 1; end += 2){
            pole.set(0.10f, end, 0.06f * end).nor();
            base(pole);
            for(int i = 0; i < steps; i++){
                float turn = i * Mathf.PI2 / steps;
                float wave = Mathf.sin(turn * 3f + time * 0.35f) * 0.045f + Mathf.sin(turn * 7f - time * 0.6f) * 0.022f;
                float ring = 0.34f + wave;
                normal.set(pole).scl(Mathf.sqrt(1f - ring * ring)).add(side, Mathf.cos(turn) * ring).add(other, Mathf.sin(turn) * ring);
                float power = 0.5f + 0.5f * Mathf.sin(turn * 5f + time * 0.9f + Mathf.sin(turn * 2f - time * 0.4f) * 2f);
                //washed out by the sun
                power *= strength * (1f - 0.75f * Mathf.clamp(normal.dot(sun) * 1.6f)) * fade;
                if(power < 0.02f) continue;
                float height = 0.075f + 0.075f * Mathf.sin(turn * 4f + time * 0.5f) * 0.6f + 0.02f * Mathf.sin(turn * 17f + time * 2f);
                at.set(normal).scl(radius * 1.018f).add(center);
                to.set(normal).scl(radius * (1.03f + height * 0.45f)).add(center);
                fx.beam(at, to, 0.034f * radius, low, power * 0.08f, power * 0.36f);
                at.set(normal).scl(radius * (1.04f + height)).add(center);
                fx.beam(to, at, 0.034f * radius, high, power * 0.34f, 0f);
            }
        }
    }

    /** Shooting stars that flash on impact, or burn up when there is air. */
    private static void meteors(float rate, boolean air){
        for(int i = 0; i < 4; i++){
            float clock = time * rate * (0.32f + i * 0.07f) + random(i, 1f);
            int turn = (int)clock;
            float age = clock - turn;
            int key = turn * 17 + i * 1009;
            float lon = random(key, 360f), y = random(key + 1, 1.5f) - 0.75f, flat = Mathf.sqrt(1f - y * y);
            normal.set(Mathf.cosDeg(lon) * flat, y, Mathf.sinDeg(lon) * flat);
            Mat3D.rot(normal, transform);
            base(normal);
            float fall = 0.28f, reach = air ? 0.07f : 0f;
            if(age < fall){
                float f = age / fall;
                above(at, reach + (1f - f) * 0.5f, (1f - f) * 0.55f, 0f);
                above(to, reach + (1f - f) * 0.5f + 0.11f, (1f - f) * 0.55f + 0.12f, 0f);
                fx.beam(to, at, 0.011f * radius, meteor, 0f, Math.min(f * 2f, 1f) * fade);
                fx.sprite(Fx3D.glow, at, (air ? 0.022f + 0.03f * f : 0.02f) * radius, meteor, f * fade);
            }else{
                float f = (age - fall) / (1f - fall), out = Mathf.pow(1f - f, 3f);
                above(at, reach + 0.006f, 0f, 0f);
                fx.sprite(Fx3D.glow, at, (0.05f + 0.10f * f) * radius, lava, out * fade);
                fx.sprite(Fx3D.star, at, 0.14f * (1f - f) * radius, random(key, 90f), meteor, out * fade, 0f);
                if(air) continue;
                fx.disc(Fx3D.wave, at, normal, (0.02f + 0.12f * f) * radius, ember, out * 0.8f * fade);
                for(int j = 0; j < 5; j++){
                    float angle = j * 1.256f + key;
                    above(at, 0.01f + (f - f * f) * 0.14f, Mathf.cos(angle) * 0.09f * f, Mathf.sin(angle) * 0.09f * f);
                    fx.sprite(Fx3D.smoke, at, (0.012f + 0.035f * f) * radius, j * 70f, tint.set(ash).lerp(Color.white, 0.2f).mul(daylight()), out * 0.6f * fade, 1f);
                }
            }
        }
    }

    private static void star(Color color, boolean detail){
        prepareCorona();
        ScenePreparation.prepareCorona();
        corona.bind();
        corona.setUniformf("u_color", color.r, color.g, color.b);
        corona.setUniformf("u_seed", random(1, 1f));
        corona.setUniformf("u_time", time);
        fx.custom(corona, Model3D.rockDetail(), center, radius * 2.6f, 2.6f);
        if(!detail) return;

        //loops of gas that follow the magnetic field
        for(int i = 0; i < 7; i++){
            float clock = time / (13f + i * 2.5f) + random(i, 1f);
            int turn = (int)clock;
            float age = clock - turn, power = Mathf.sin(age * Mathf.pi);
            int key = turn * 31 + i * 733;
            float lon = random(key, 360f), y = random(key + 1, 1.5f) - 0.75f, flat = Mathf.sqrt(1f - y * y);
            normal.set(Mathf.cosDeg(lon) * flat, y, Mathf.sinDeg(lon) * flat);
            base(normal);
            float twist = random(key + 2, Mathf.PI2), span = 0.12f + random(key + 3, 0.17f), height = (0.10f + random(key + 4, 0.26f)) * (0.35f + power * 0.65f);
            pole.set(side).scl(Mathf.cos(twist)).add(other, Mathf.sin(twist));
            for(int strand = 0; strand < 3; strand++){
                for(int j = 0; j <= 16; j++){
                    float f = j / 16f, a = (f * 2f - 1f) * span * (1f + strand * 0.10f);
                    float wobble = Mathf.sin(f * 9f + time * 1.6f + strand * 2f + i) * 0.010f;
                    to.set(normal).scl(Mathf.cos(a)).add(pole, Mathf.sin(a)).nor()
                        .scl(radius * (0.995f + Mathf.sin(f * Mathf.pi) * height * (1f - strand * 0.17f) + wobble * Mathf.sin(f * Mathf.pi))).add(center);
                    if(j > 0){
                        float flow = 0.55f + 0.45f * Mathf.sin(f * 14f - time * 3f + strand);
                        tint.set(color).lerp(hot, 0.25f + 0.5f * flow);
                        fx.beam(at, to, (0.016f - strand * 0.003f) * radius, tint, power * flow * 0.8f, power * flow * 0.8f);
                    }
                    at.set(to);
                }
            }
        }
        //flares: bright points that throw matter away from the star
        for(int i = 0; i < 3; i++){
            float clock = time / (9f + i * 4f) + random(i + 50, 1f);
            int turn = (int)clock;
            float age = clock - turn;
            int key = turn * 53 + i * 421;
            float lon = random(key, 360f), y = random(key + 1, 1.2f) - 0.6f, flat = Mathf.sqrt(1f - y * y);
            normal.set(Mathf.cosDeg(lon) * flat, y, Mathf.sinDeg(lon) * flat);
            base(normal);
            float out = (1f - age) * Math.min(age * 12f, 1f);
            above(at, 0.01f, 0f, 0f);
            fx.sprite(Fx3D.glow, at, (0.10f + 0.14f * age) * radius, hot, out);
            fx.sprite(Fx3D.star, at, 0.34f * out * radius, 45f, hot, out * 0.7f, 0f);
            for(int j = 0; j < 9; j++){
                float angle = j * 2.4f, reach = age * (0.35f + random(key + j, 0.5f));
                above(at, reach, Mathf.cos(angle) * reach * 0.28f, Mathf.sin(angle) * reach * 0.28f);
                fx.sprite(Fx3D.smoke, at, (0.04f + 0.16f * age) * radius, j * 63f + age * 40f, tint.set(color).lerp(hot, 0.3f), out * 0.45f, 0f);
            }
        }
    }

    private static void hole(Vec3 eye){
        //the sphere the light is traced on would hide what leaves the poles
        fx.flush();
        Gl.disable(Gl.depthTest);
        normal.set(0.24f, 1f, 0.12f).nor();
        base(normal);
        for(int end = -1; end <= 1; end += 2){
            //the jet that points away comes out from behind the shadow of the hole
            float facing = to.set(eye).sub(center).nor().dot(normal) * end, start = facing > 0f ? 0.5f : Math.min(3f, 1.2f / Math.max(0.3f, Mathf.sqrt(1f - facing * facing)));
            at.set(normal).scl(end * radius * start).add(center);
            float beat = 0.8f + 0.2f * Mathf.sin(time * 2.3f + end);
            //it lights up on the way out, with no cut at the base
            to.set(normal).scl(end * radius * (start + 0.7f)).add(center);
            fx.beam(at, to, 0.34f * radius, jet, 0f, 0.30f * beat);
            fx.beam(at, to, 0.10f * radius, Color.white, 0f, 0.55f * beat);
            at.set(to);
            to.set(normal).scl(end * radius * (start + 4.1f)).add(center);
            fx.beam(at, to, 0.34f * radius, jet, 0.30f * beat, 0f);
            to.set(normal).scl(end * radius * (start + 2.9f)).add(center);
            fx.beam(at, to, 0.10f * radius, Color.white, 0.55f * beat, 0f);
            for(int i = 0; i < 8; i++){
                float f = (time * 0.17f + i / 8f + (end + 1) * 0.03f) % 1f, turn = f * 9f - time * 1.6f, wide = 0.05f + 0.12f * f;
                at.set(normal).scl(end * (start + 0.1f + f * 3.6f)).add(side, Mathf.cos(turn) * wide).add(other, Mathf.sin(turn) * wide).scl(radius).add(center);
                fx.sprite(Fx3D.glow, at, (0.10f + 0.16f * f) * radius, jet, (1f - f) * Math.min(f * 6f, 1f) * 0.7f);
            }
        }
        fx.flush();
        Gl.enable(Gl.depthTest);
        //matter on its way in: outside the disk, spiralling faster as it falls
        for(int i = 0; i < 44; i++){
            float f = (time * (0.035f + random(i, 0.03f)) + random(i + 100, 1f)) % 1f, d = 3.9f - 1.3f * f, turn = random(i + 200, Mathf.PI2) + 11f * f * f + f * 3f;
            float lift = (random(i + 300, 0.5f) - 0.25f) * (1f - f);
            spiral(at, d, turn, lift);
            spiral(to, d + 0.05f, turn - 0.10f - 0.10f * f, lift);
            fx.beam(to, at, 0.022f * radius, tint.set(lava).lerp(hot, f), 0f, Math.min(f * 5f, 1f) * (1f - Mathf.pow(f, 6f)) * 0.8f);
        }
    }

    private static void spiral(Vec3 out, float distance, float turn, float lift){
        out.set(side).scl(Mathf.cos(turn) * distance).add(other, Mathf.sin(turn) * distance).add(normal, lift).scl(radius).add(center);
    }
}

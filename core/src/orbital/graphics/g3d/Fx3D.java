package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.Texture.*;
import arc.graphics.g3d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import orbital.engine.particles.ParticleAcceleration;

/**
 * Textured particles and energy shapes of the 3D battle, drawn in one pass. Colours are premultiplied, so light
 * (solid 0) and smoke (solid 1) share the same blending and need no sorting into separate batches.
 */
public class Fx3D{
    public static ParticleAcceleration acceleration;
    private Camera3D camera;
    private int thermalLimit = Integer.MAX_VALUE;
    /** Cells of models/fx.png. */
    public static final int glow = 0, smoke = 1, wave = 2, star = 3;

    private final VertexBatch3D batch = new VertexBatch3D(24000, false, true, 1);
    private final Texture texture = new Texture(Core.files.internal("models/fx.png"), true);
    private final Seq<Particle> particles = new Seq<>(false), pool = new Seq<>();
    private final Vec3 right = new Vec3(), up = new Vec3(), eye = new Vec3(), side = new Vec3();
    private final Vec3 a = new Vec3(), b = new Vec3(), last = new Vec3(), next = new Vec3();

    /** Most particles alive at once; new ones are dropped beyond it. */
    public int limit = 1400;

    public static class Particle{
        public final Vec3 pos = new Vec3(), vel = new Vec3();
        public final Color color = new Color();
        public float time, life, from, to, rotation, spin, drag, solid, alpha;
        /** Seconds of movement drawn as a streak; 0 draws a sprite. */
        public float stretch;
        public int cell;
    }

    public Fx3D(){
        texture.setFilter(TextureFilter.mipMapLinearLinear, TextureFilter.linear);
    }

    public Texture texture(){
        return texture;
    }

    /** Release only the GPU objects owned by this particle renderer. */
    public void dispose(){
        batch.dispose();
        texture.dispose();
    }

    public void clear(){
        pool.addAll(particles);
        particles.clear();
    }

    /** @return a light particle to be adjusted by the caller; never null, but it may not be shown when there are too many. */
    public Particle add(int cell, Vec3 pos, Color color, float life, float from, float to){
        Particle p = pool.any() ? pool.pop() : new Particle();
        p.cell = cell;
        p.pos.set(pos);
        p.vel.setZero();
        p.color.set(color);
        p.life = life;
        p.from = from;
        p.to = to;
        p.time = p.spin = p.drag = p.solid = p.stretch = 0f;
        p.alpha = 1f;
        p.rotation = Mathf.random(360f);
        if(particles.size < Math.min(limit, thermalLimit)) particles.add(p);
        return p;
    }

    public void update(float delta){
        thermalLimit = acceleration != null && Core.settings.getBool(ParticleAcceleration.thermalKey, false)
            ? acceleration.limit(limit) : Integer.MAX_VALUE;
        for(int i = particles.size - 1; i >= 0; i--){
            Particle p = particles.get(i);
            p.time += delta;
            if(p.time >= p.life){
                particles.remove(i);
                pool.add(p);
                continue;
            }
            p.vel.scl(Math.max(0f, 1f - p.drag * delta));
            p.pos.add(p.vel, delta);
            p.rotation += p.spin * delta;
        }
    }

    public void begin(Camera3D cam){
        camera = cam;
        eye.set(cam.position);
        right.set(cam.direction).crs(cam.up).nor();
        up.set(right).crs(cam.direction).nor();
        batch.proj(cam.combined);
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.one, Gl.oneMinusSrcAlpha);
        Gl.depthMask(false);
        Gl.disable(Gl.cullFace);
    }

    public void end(){
        flush();
        Gl.depthMask(true);
        Gl.enable(Gl.cullFace);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.disable(Gl.blend);
    }

    /** Draws what is waiting; needed before a change of GL state. */
    void flush(){
        if(batch.getNumVertices() == 0) return;
        texture.bind(0);
        batch.flush(Gl.triangles);
    }

    public void drawParticles(){
        if(acceleration != null && particles.size >= ParticleAcceleration.minimum && camera != null){
            boolean vulkan = Core.settings.getBool(ParticleAcceleration.vulkanKey, false);
            if(vulkan || Core.settings.getBool(ParticleAcceleration.gpuKey, false)){
                flush();
                texture.bind(0);
                if(acceleration.draw(particles, camera, right, up, vulkan)) return;
            }
        }
        for(Particle p : particles){
            float fin = p.time / p.life;
            //quick fade in, so nothing pops; slower fade out
            float alpha = p.alpha * Math.min(fin * 12f, 1f) * (1f - fin * fin);
            float size = Mathf.lerp(p.from, p.to, p.solid > 0f ? Interp.pow2Out.apply(fin) : fin);
            if(p.stretch > 0f){
                beam(a.set(p.pos).add(p.vel, -p.stretch), p.pos, size, p.color, 0f, alpha);
            }else{
                sprite(p.cell, p.pos, size, p.rotation, p.color, alpha, p.solid);
            }
        }
    }

    /** Sprite turned to the camera. */
    public void sprite(int cell, Vec3 pos, float radius, float rotation, Color color, float alpha, float solid){
        if(alpha <= 0.003f || radius <= 0f) return;
        float cos = Mathf.cosDeg(rotation) * radius, sin = Mathf.sinDeg(rotation) * radius;
        a.set(right).scl(cos).add(up, sin);
        b.set(up).scl(cos).add(right, -sin);
        quad(cell, pos, color, alpha, solid);
    }

    public void sprite(int cell, Vec3 pos, float radius, Color color, float alpha){
        sprite(cell, pos, radius, 0f, color, alpha, 0f);
    }

    /** Sprite lying on the plane with this normal, such as a shock wave. */
    public void disc(int cell, Vec3 pos, Vec3 normal, float radius, Color color, float alpha){
        if(alpha <= 0.003f) return;
        a.set(normal).crs(Math.abs(normal.y) > 0.9f ? Vec3.X : Vec3.Y).setLength(radius);
        b.set(normal).crs(a).setLength(radius);
        quad(cell, pos, color, alpha, 0f);
    }

    private void quad(int cell, Vec3 pos, Color color, float alpha, float solid){
        float u = (cell % 2) * 0.5f + 0.004f, v = (cell / 2) * 0.5f + 0.004f, u2 = u + 0.492f, v2 = v + 0.492f;
        float r = color.r * alpha, g = color.g * alpha, bl = color.b * alpha, s = alpha * solid;
        vertex(pos, -1f, -1f, u, v, r, g, bl, s);
        vertex(pos, 1f, -1f, u2, v, r, g, bl, s);
        vertex(pos, 1f, 1f, u2, v2, r, g, bl, s);
        vertex(pos, -1f, -1f, u, v, r, g, bl, s);
        vertex(pos, 1f, 1f, u2, v2, r, g, bl, s);
        vertex(pos, -1f, 1f, u, v2, r, g, bl, s);
        if(batch.getNumVertices() > batch.getMaxVertices() - 64) flush();
    }

    private void vertex(Vec3 pos, float sx, float sy, float u, float v, float r, float g, float bl, float s){
        batch.color(r, g, bl, s);
        batch.texCoord(u, v);
        batch.vertex(pos.x + a.x * sx + b.x * sy, pos.y + a.y * sx + b.y * sy, pos.z + a.z * sx + b.z * sy);
    }

    /** Soft strip between two points, with its own strength at each end. */
    public void beam(Vec3 from, Vec3 to, float width, Color color, float alphaFrom, float alphaTo){
        side.set(to).sub(from).crs(eye.x - from.x, eye.y - from.y, eye.z - from.z);
        if(side.len2() < 0.000001f) return;
        side.setLength(width);
        //across the middle of the glow cell: bright core, soft edges
        corner(from, 1f, color, alphaFrom);
        corner(from, -1f, color, alphaFrom);
        corner(to, -1f, color, alphaTo);
        corner(from, 1f, color, alphaFrom);
        corner(to, -1f, color, alphaTo);
        corner(to, 1f, color, alphaTo);
        if(batch.getNumVertices() > batch.getMaxVertices() - 64) flush();
    }

    private void corner(Vec3 pos, float sign, Color color, float alpha){
        batch.color(color.r * alpha, color.g * alpha, color.b * alpha, 0f);
        batch.texCoord(0.25f, 0.25f + sign * 0.24f);
        batch.vertex(pos.x + side.x * sign, pos.y + side.y * sign, pos.z + side.z * sign);
    }

    /** Jagged electric arc; the same seed gives the same shape. */
    public void lightning(Vec3 from, Vec3 to, float spread, float width, Color color, float alpha, int seed){
        float length = from.dst(to);
        int steps = Mathf.clamp((int)(length / 2f), 4, 24);
        last.set(from);
        for(int i = 1; i <= steps; i++){
            float f = i / (float)steps, amount = spread * Mathf.sin(f * Mathf.pi);
            next.set(from).lerp(to, f).add(
                Mathf.randomSeedRange(seed + i * 31L, amount), Mathf.randomSeedRange(seed + i * 57L + 7, amount), Mathf.randomSeedRange(seed + i * 83L + 3, amount));
            beam(last, next, width, color, alpha, alpha);
            last.set(next);
        }
    }

    /** Glowing circle on the horizontal plane. */
    public void circle(float x, float y, float z, float radius, int points, float width, Color color, float alpha){
        last.set(x + radius, y, z);
        for(int i = 1; i <= points; i++){
            float angle = i * 360f / points;
            next.set(x + Mathf.cosDeg(angle) * radius, y, z + Mathf.sinDeg(angle) * radius);
            beam(last, next, width, color, alpha, alpha);
            last.set(next);
        }
    }

    /** Draws a quad centred on a point with another shader; its texture coordinates go from -extent to extent. */
    public void custom(arc.graphics.gl.Shader shader, Texture map, Vec3 pos, float radius, float extent){
        flush();
        a.set(right).scl(radius);
        b.set(up).scl(radius);
        float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, -1}, {1, 1}, {-1, 1}};
        for(float[] c : corners){
            vertex(pos, c[0], c[1], c[0] * extent, c[1] * extent, 1f, 1f, 1f, 1f);
        }
        map.bind(0);
        batch.flush(Gl.triangles, shader);
    }

    /** Turns the sprites to a fixed direction instead of the camera's, for things painted on the sky. */
    public void face(Vec3 direction){
        right.set(direction).crs(Vec3.Y).nor();
        up.set(right).crs(direction).nor();
    }
}

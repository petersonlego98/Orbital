package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.g3d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import orbital.game.moba.*;
import orbital.game.moba.MobaMatch.*;

/**
 * Draws a running {@link MobaMatch} as a 3D scene with the look of the game.
 *
 * <ul>
 * <li><b>Ground and walls</b> — the map tiles are textured with the 2D floor sprites of the game
 * ({@code floor-metal-floor}, {@code floor-grass}, {@code floor-metal-floor-damaged} and
 * {@code floor-stone-wall} for the raised walls), one 32 px sprite cell per map tile, the same
 * 8-world-unit scale as the 2D sector.</li>
 * <li><b>Structures</b> — towers, inhibitor and Núcleo use the game models ({@code swarmer} →
 * {@code spectre} → {@code foreshadow}, inhibitor a bigger {@code foreshadow}, Núcleo a
 * {@code core-foundation} block with a {@code foreshadow} mounted on top), drawn unlit and tinted
 * with the team colour.</li>
 * <li><b>Units</b> — the improved ground-unit models ({@link GroundUnitRenderer#drawModel}), with
 * procedural locomotion animation (bob, roll, pitch by unit kind), aiming towards the target and a
 * recoil kick on each shot.</li>
 * <li><b>Shots</b> — every {@link MobaMatch.Projectile} in flight is drawn as a streak and glow (or
 * a beam for energy weapons) from the muzzle to the projectile, with the look given by
 * {@link MobaShots}; the damage is applied by the rules engine when the shot arrives.</li>
 * </ul>
 *
 * <p>Everything is unlit: the textures are the sprite palettes and must keep their exact colours.
 * Ground, marks and shots share the depth buffer with the unit and structure models.</p>
 */
public class MobaSceneRenderer{
    private static final float wallHeight = 1.6f;
    /** Side of one sprite cell inside the 256 px, 8 × 8 floor atlases. */
    private static final float floorCell = 1f / 8f;
    /** Seconds the recoil kick lasts after a shot. */
    private static final float recoilTime = 0.28f;

    // ---- structure models and sizes -----------------------------------------------------------
    /** Tower model per tier (1 to 3): game sprites already baked into {@code models/*.o3d}. */
    public static final String[] towerModels = {"swarmer", "spectre", "foreshadow"};
    /** Vertical stretch of each tower model: they are low reliefs, stretched so they read as towers. */
    public static final float[] towerStretch = {1.6f, 1.8f, 7.0f};
    /** World height of the top of each tower tier, for the health bars. */
    public static final float[] towerTop = {17f, 18f, 16f};
    public static final String inhibitorModel = "foreshadow";
    public static final float inhibitorStretch = 7.5f, inhibitorTop = 19f;
    public static final String coreModel = "core-foundation", coreCrown = "foreshadow";
    /** Footprint of the Núcleo model: twice its radius (3.0 tiles) in world units. */
    public static final float coreScale = 48f;
    /** Footprint and vertical stretch of the foreshadow mounted on top of the Núcleo. */
    public static final float crownScale = 24f, crownStretch = 6f;
    /** Height of the core-foundation block: 2 * extent.y (0.105) * scale. */
    public static final float coreBaseHeight = 10.08f;
    /** Height of the foreshadow crown: 2 * extent.y (0.03534) * scale * stretch. */
    public static final float coreCrownHeight = 10.18f;
    /** Top of the Núcleo (crown tip), for the health bars. */
    public static final float coreTop = 21.5f;

    // ---- colours ------------------------------------------------------------------------------
    private static final Color blueTeam = Color.valueOf("3f8cff"), redTeam = Color.valueOf("ff5446");
    /** Team tint multiplied over the grey game sprites of the structures. */
    private static final Color blueTint = new Color(0.60f, 0.80f, 1.00f, 1f);
    private static final Color redTint = new Color(1.00f, 0.58f, 0.52f, 1f);
    private static final Color blueFloor = new Color(0.66f, 0.80f, 1.00f, 1f);
    private static final Color redFloor = new Color(1.00f, 0.76f, 0.72f, 1f);
    private static final Color jungleFloor = new Color(0.88f, 0.95f, 0.86f, 1f);
    private static final Color wallTopTint = new Color(0.94f, 0.94f, 0.98f, 1f);
    private static final Color wallSideTint = new Color(0.58f, 0.58f, 0.64f, 1f);
    private static final Color neutralPlate = Color.valueOf("3c3a24"), monsterPlate = Color.valueOf("42204a");
    private static final Color bluePlate = Color.valueOf("1b3050"), redPlate = Color.valueOf("4a1e1c");

    private static final int texLane = 0, texJungle = 1, texBase = 2, texWall = 3;

    public final Camera3D cam = new Camera3D();
    /** Orbit around {@link #focus}: degrees, distance in world units and vertical field of view. */
    public float yaw = 35f, pitch = 54f, distance = 300f, fov = 46f;
    public final Vec3 focus = new Vec3();

    /** Textured batch for the floor and wall quads (one texture coordinate set). */
    private final VertexBatch3D ground = new VertexBatch3D(48000, false, true, 1);
    /** Colour-only batch for the ground marks (plates and fountains). */
    private final VertexBatch3D batch = new VertexBatch3D(12000, false, true, 0);
    private final GroundUnitRenderer units = new GroundUnitRenderer();
    private final Fx3D fx = new Fx3D();
    private final Texture[] floors = new Texture[4];
    private final Mat3D transform = new Mat3D(), part = new Mat3D();
    private final Vec3 look = new Vec3(), from = new Vec3(), head = new Vec3(), tail = new Vec3();
    private final Color color = new Color(), side = new Color(), top = new Color(), white = new Color(1f, 1f, 1f, 1f);
    private final Color shotColor = new Color();
    private final ObjectMap<Integer, Anim> anims = new ObjectMap<>();
    /** Render clock for the idle float of hovers and the Núcleo glow. */
    private float animTime;

    /** Per-entity render state: last position (to measure speed), step phase, facing and blend. */
    private static final class Anim{
        float x, y, facing, phase, moving;
    }

    public MobaSceneRenderer(){
        floors[texLane] = floor("floor-metal-floor");
        floors[texJungle] = floor("floor-grass");
        floors[texBase] = floor("floor-metal-floor-damaged");
        floors[texWall] = floor("floor-stone-wall");
        reset();
    }

    private static Texture floor(String name){
        Texture texture = new Texture(Core.files.internal("models/" + name + ".png"), true);
        texture.setFilter(Texture.TextureFilter.mipMapLinearLinear, Texture.TextureFilter.nearest);
        texture.setWrap(Texture.TextureWrap.repeat);
        return texture;
    }

    /** Back to the default view, centred on the map. */
    public void reset(){
        yaw = 35f;
        pitch = 54f;
        distance = 300f;
        float mid = MobaMap.size * MobaMap.tileSize * 0.5f;
        focus.set(mid, 0f, mid);
    }

    public void dispose(){
        batch.dispose();
        ground.dispose();
        fx.dispose();
        for(Texture texture : floors) if(texture != null) texture.dispose();
    }

    /** Draws the whole match into the current GL viewport. Expects a cleared colour buffer. */
    public void render(MobaMatch match, int width, int height){
        updateCamera(width, height);
        float dt = Core.graphics == null ? 0f : Mathf.clamp(Core.graphics.getDeltaTime(), 0f, 0.1f);
        animTime += dt;

        Draw.flush();
        Gl.enable(Gl.depthTest);
        Gl.depthMask(true);
        Gl.disable(Gl.blend);
        Gl.disable(Gl.cullFace);
        Gl.clear(Gl.depthBufferBit);

        drawGround(match);
        batch.proj(cam.combined);
        drawMarks(match);
        batch.flush(Gl.triangles);

        drawStructures(match, dt);
        drawUnits(match, dt);
        drawShots(match);

        Gl.disable(Gl.depthTest);
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
    }

    private void updateCamera(int width, int height){
        cam.up.set(Vec3.Y);
        cam.near = 4f;
        cam.far = 2400f;
        //a portrait screen sees a narrow slice: widen the view so the lane still fits
        cam.fov = Math.min(84f, fov * (width < height ? 1.35f : 1f));
        cam.resize(width, height);
        float p = Mathf.clamp(pitch, 14f, 86f);
        float cos = Mathf.cosDeg(p);
        cam.position.set(
            focus.x + Mathf.sinDeg(yaw) * cos * distance,
            focus.y + Mathf.sinDeg(p) * distance,
            focus.z + Mathf.cosDeg(yaw) * cos * distance
        );
        cam.lookAt(look.set(focus));
        cam.update();
    }

    // ---- ground -------------------------------------------------------------------------------

    private static int floorLayer(MobaMap.Tile kind){
        return switch(kind){
            case lane -> texLane;
            case jungle -> texJungle;
            case base -> texBase;
            default -> -1;
        };
    }

    /** Deterministic cell pick inside the 8 × 8 floor atlas, so the tiles never change between frames. */
    private static int tileHash(int x, int y){
        int h = x * 374761393 + y * 668265263 + 0x9e3779b9;
        h = (h ^ (h >>> 13)) * 1274126177;
        return (h ^ (h >>> 16)) & 0x7fffffff;
    }

    private void drawGround(MobaMatch match){
        float ts = MobaMap.tileSize;
        MobaMap map = match.map;
        ground.proj(cam.combined);

        //floors: lane, jungle and base, one texture at a time
        for(int layer = 0; layer < 3; layer++){
            floors[layer].bind(0);
            for(int y = 0; y < MobaMap.size; y++){
                for(int x = 0; x < MobaMap.size; x++){
                    MobaMap.Tile kind = map.tileAt(x, y);
                    if(floorLayer(kind) != layer) continue;
                    int h = tileHash(x, y);
                    float u0 = (h & 7) * floorCell, v0 = ((h >> 3) & 7) * floorCell;
                    float u1 = u0 + floorCell, v1 = v0 + floorCell;
                    float x0 = x * ts, z0 = y * ts, x1 = x0 + ts, z1 = z0 + ts;
                    floorTint(kind, x + 0.5f, y + 0.5f);
                    quadT(x0, 0f, z0, u0, v0, x1, 0f, z0, u1, v0, x1, 0f, z1, u1, v1, x0, 0f, z1, u0, v1, color);
                }
            }
            ground.flush(Gl.triangles);
        }

        //walls: the stone-wall sprite on top and on the faces that touch a lower tile
        floors[texWall].bind(0);
        for(int y = 0; y < MobaMap.size; y++){
            for(int x = 0; x < MobaMap.size; x++){
                if(map.tileAt(x, y) != MobaMap.Tile.wall) continue;
                int h = tileHash(x, y);
                float u0 = (h & 7) * floorCell, v0 = ((h >> 3) & 7) * floorCell;
                float u1 = u0 + floorCell, v1 = v0 + floorCell;
                float x0 = x * ts, z0 = y * ts, x1 = x0 + ts, z1 = z0 + ts;
                color.set(wallTopTint);
                quadT(x0, wallHeight, z0, u0, v0, x1, wallHeight, z0, u1, v0, x1, wallHeight, z1, u1, v1, x0, wallHeight, z1, u0, v1, color);
                side.set(wallSideTint);
                if(map.tileAt(x, y - 1) != MobaMap.Tile.wall) wallFace(x0, z0, x1, z0, u0, v0, u1, v1, side);
                if(map.tileAt(x, y + 1) != MobaMap.Tile.wall) wallFace(x0, z1, x1, z1, u0, v0, u1, v1, side);
                if(map.tileAt(x - 1, y) != MobaMap.Tile.wall) wallFace(x0, z0, x0, z1, u0, v0, u1, v1, side);
                if(map.tileAt(x + 1, y) != MobaMap.Tile.wall) wallFace(x1, z0, x1, z1, u0, v0, u1, v1, side);
            }
        }
        ground.flush(Gl.triangles);
    }

    private void floorTint(MobaMap.Tile kind, float cx, float cy){
        if(kind == MobaMap.Tile.base){
            float[] b = MobaMap.corePos(0), r = MobaMap.corePos(1);
            boolean blue = Math.hypot(cx - b[0], cy - b[1]) <= Math.hypot(cx - r[0], cy - r[1]);
            color.set(blue ? blueFloor : redFloor);
        }else if(kind == MobaMap.Tile.jungle){
            color.set(jungleFloor);
        }else{
            color.set(white);
        }
    }

    /** Vertical wall face between two ground points, textured with one sprite cell (bottom at {@code v1}, top at {@code v0}). */
    private void wallFace(float ax, float az, float bx, float bz, float u0, float v0, float u1, float v1, Color c){
        quadT(ax, 0f, az, u0, v1, bx, 0f, bz, u1, v1, bx, wallHeight, bz, u1, v0, ax, wallHeight, az, u0, v0, c);
    }

    // ---- team plates and fountains ------------------------------------------------------------

    private void drawMarks(MobaMatch match){
        float ts = MobaMap.tileSize;
        //fountains: a team-coloured disc behind each core
        for(int team = 0; team < 2; team++){
            float[] f = MobaMap.fountainPos(team);
            color.set(team == 0 ? bluePlate : redPlate);
            disc(f[0] * ts, 0.05f, f[1] * ts, MobaMap.fountainRadius * ts, 28);
        }
        //team plate under each living structure, so the side reads from afar
        for(int i = 0; i < match.structures.size(); i++){
            Structure s = match.structures.get(i);
            if(!s.alive) continue;
            color.set(s.team == 0 ? bluePlate : redPlate);
            disc(s.x * ts, 0.05f, s.y * ts, s.radius * ts * 1.04f, 18);
        }
        for(int i = 0; i < match.entities.size(); i++){
            Entity e = match.entities.get(i);
            if(!e.alive || e instanceof Structure) continue;
            if(e.team == 0) color.set(bluePlate);
            else if(e.team == 1) color.set(redPlate);
            else if(e instanceof Monster) color.set(monsterPlate);
            else color.set(neutralPlate);
            disc(e.x * ts, 0.07f, e.y * ts, e.radius * ts * 1.05f, 12);
        }
    }

    private void disc(float cx, float y, float cz, float radius, int points){
        for(int i = 0; i < points; i++){
            float a0 = i * 360f / points, a1 = (i + 1) * 360f / points;
            tri(cx, y, cz,
                cx + Mathf.cosDeg(a0) * radius, y, cz + Mathf.sinDeg(a0) * radius,
                cx + Mathf.cosDeg(a1) * radius, y, cz + Mathf.sinDeg(a1) * radius, color);
        }
    }

    // ---- structures ---------------------------------------------------------------------------

    private void drawStructures(MobaMatch match, float dt){
        float ts = MobaMap.tileSize;
        for(int i = 0; i < match.structures.size(); i++){
            Structure s = match.structures.get(i);
            if(!s.alive) continue;
            Anim a = anims.get(s.id);
            if(a == null){
                a = new Anim();
                a.facing = facing(match, s);
                anims.put(s.id, a);
            }
            //towers turn to their target and kick back when they shoot
            float target = facing(match, s);
            a.facing += angleDelta(a.facing, target) * Mathf.clamp(dt * 6f, 0f, 1f);
            float kick = recoil(match.time, s.lastAttackTime);
            float cx = s.x * ts - Mathf.cosDeg(a.facing) * kick * 1.4f;
            float cz = s.y * ts + Mathf.sinDeg(a.facing) * kick * 1.4f;
            Color tint = s.team == 0 ? blueTint : redTint;
            float scale = 2f * s.radius * ts;
            if(s.isCore){
                //the foundation block of the game with a foreshadow mounted on top as crown
                drawModel(coreModel, cx, 0f, cz, a.facing, coreScale, 1f, tint);
                drawModel(coreCrown, cx, coreBaseHeight * 0.92f, cz, a.facing, crownScale, crownStretch, tint);
            }else if(s.isInhibitor){
                drawModel(inhibitorModel, cx, 0f, cz, a.facing, scale, inhibitorStretch, tint);
            }else{
                int tier = Mathf.clamp(s.tier, 1, towerModels.length) - 1;
                drawModel(towerModels[tier], cx, 0f, cz, a.facing, scale, towerStretch[tier], tint);
            }
        }
    }

    /** Draws a game model standing on {@code baseY}, stretched in Y, tinted with the team colour. */
    private void drawModel(String name, float cx, float baseY, float cz, float rotation, float scale, float yStretch, Color tint){
        Model3D model = Models3D.unit(name);
        float half = model.extent.y * scale * yStretch;
        GroundUnitRenderer.place(part, cx, baseY + half, cz, rotation, scale);
        part.scale(1f, yStretch, 1f);
        model.render(cam, part, tint, 0f, white, 0f);
    }

    // ---- units --------------------------------------------------------------------------------

    private void drawUnits(MobaMatch match, float dt){
        float ts = MobaMap.tileSize;
        if(anims.size > 700) anims.clear();
        for(int i = 0; i < match.entities.size(); i++){
            Entity e = match.entities.get(i);
            if(e instanceof Structure || !e.alive) continue;
            GroundUnits3D.Unit u = GroundUnits3D.get(e.unit);
            if(u == null || u.tripo == null) continue;
            Anim a = anims.get(e.id);
            if(a == null){
                a = new Anim();
                a.x = e.x;
                a.y = e.y;
                a.facing = facing(match, e);
                anims.put(e.id, a);
            }
            //speed measured from the last frame: drives the step cadence and the idle blend
            float moved = (float)Math.hypot(e.x - a.x, e.y - a.y);
            a.x = e.x;
            a.y = e.y;
            boolean walking = moved > 0.0012f;
            a.moving += ((walking ? 1f : 0f) - a.moving) * Mathf.clamp(dt * 9f, 0f, 1f);
            a.phase += moved * 3.6f / Math.max(0.55f, e.radius);
            float target = facing(match, e);
            a.facing += angleDelta(a.facing, target) * Mathf.clamp(dt * 10f, 0f, 1f);

            float moving = a.moving;
            float kick = recoil(match.time, e.lastAttackTime);
            float bob = 0f, pitchDeg = 0f, rollDeg = 0f, yawDeg = 0f;
            switch(u.kind){
                case "mech" -> {
                    bob = Mathf.sin(a.phase * 2f) * 0.9f * moving;
                    rollDeg = Mathf.sin(a.phase) * 3.5f * moving;
                    pitchDeg = -kick * 7f;
                }
                case "legs" -> {
                    bob = Math.abs(Mathf.sin(a.phase)) * 1.3f * moving;
                    rollDeg = Mathf.sin(a.phase) * 4.5f * moving;
                    pitchDeg = -kick * 5f;
                }
                case "tank" -> {
                    bob = Mathf.sin(a.phase * 2f) * 0.5f * moving;
                    pitchDeg = Mathf.sin(a.phase) * 1.8f * moving - kick * 8f;
                    rollDeg = Mathf.sin(a.phase * 0.5f) * 1.2f * moving;
                }
                case "crawl" -> {
                    yawDeg = Mathf.sin(a.phase) * 5f * moving;
                    pitchDeg = -kick * 4f;
                }
                default -> {
                    //hover: slow float, always on, stronger while moving
                    bob = Mathf.sin(animTime * 2.2f + e.id * 0.7f) * (0.6f + 0.9f * moving);
                    rollDeg = Mathf.sin(animTime * 1.7f + e.id * 1.3f) * 2.5f;
                    pitchDeg = -kick * 6f;
                }
            }
            //recoil pushes the model backwards along its facing
            float back = kick * Math.min(2.2f, e.radius * 0.9f);
            float fx = Mathf.cosDeg(a.facing), fz = -Mathf.sinDeg(a.facing);
            float s = visualScale(e, u);
            GroundUnitRenderer.place(transform, e.x * ts - fx * back, bob, e.y * ts - fz * back, a.facing + yawDeg, s);
            if(pitchDeg != 0f) transform.rotate(Vec3.X, pitchDeg);
            if(rollDeg != 0f) transform.rotate(Vec3.Z, rollDeg);
            units.drawModel(cam, u, transform);
        }
    }

    // ---- shots --------------------------------------------------------------------------------

    private void drawShots(MobaMatch match){
        float ts = MobaMap.tileSize;
        fx.begin(cam);
        //pulsing team glow on the crown of each Núcleo
        for(int i = 0; i < match.structures.size(); i++){
            Structure s = match.structures.get(i);
            if(!s.alive || !s.isCore) continue;
            Color c = s.team == 0 ? blueTeam : redTeam;
            float pulse = 0.55f + 0.45f * Mathf.sin(animTime * 2.6f + s.team);
            head.set(s.x * ts, coreBaseHeight + coreCrownHeight * 0.55f, s.y * ts);
            fx.sprite(Fx3D.glow, head, 11f + pulse * 3f, c, 0.30f + pulse * 0.22f);
        }
        for(int i = 0; i < match.projectiles.size(); i++){
            Projectile p = match.projectiles.get(i);
            MobaShots.Style st = MobaShots.of(p);
            shotColor.set(st.r, st.g, st.b, 1f);
            //direction from the shooter to the target at fire time, and the muzzle point
            float dx = p.tx - p.sx, dy = p.ty - p.sy;
            float len = (float)Math.hypot(dx, dy);
            if(len < 1e-4f){
                dx = 0f;
                dy = 1f;
            }else{
                dx /= len;
                dy /= len;
            }
            float radius = p.source != null ? p.source.radius : 1f;
            float muzzle = Math.min(1.8f, radius * 0.8f);
            float height = p.source != null ? Math.max(2.5f, unitTop(p.source) * 0.55f) : 5f;
            from.set((p.sx + dx * muzzle) * ts, height, (p.sy + dy * muzzle) * ts);
            head.set(p.x * ts, height, p.y * ts);
            float tailLen = st.length * ts;
            tail.set(head.x - dx * tailLen, height, head.z - dy * tailLen);
            if(st.beam){
                fx.beam(tail, head, st.width * ts * 1.6f, shotColor, 0f, 0.95f);
                fx.sprite(Fx3D.glow, head, st.width * ts * 2.4f, shotColor, 0.9f);
            }else{
                fx.beam(tail, head, st.width * ts, shotColor, 0.08f, 1f);
                fx.sprite(Fx3D.glow, head, st.width * ts * 1.5f, shotColor, 0.85f);
            }
            //short muzzle flash right after the shot
            if(p.time < 0.09f){
                fx.sprite(Fx3D.glow, from, st.width * ts * (2.2f + 3f * p.time), shotColor, 0.8f * (1f - p.time / 0.09f));
            }
        }
        fx.end();
    }

    // ---- helpers ------------------------------------------------------------------------------

    /** World units per sprite pixel so that the model's longest side spans twice the entity radius. */
    public static float visualScale(Entity e, GroundUnits3D.Unit u){
        return 2f * e.radius * MobaMap.tileSize / Math.max(1f, u.tripo.size());
    }

    /**
     * Rotation for {@link GroundUnitRenderer#place}: a unit that is aiming faces its target; lane
     * units face the way their lane runs (the enemy direction for red), neutral jungle life faces
     * the middle of the map and champions face the enemy core.
     */
    public static float facing(MobaMatch match, Entity e){
        if(e.aiming && (Math.abs(e.aimX - e.x) > 0.02f || Math.abs(e.aimY - e.y) > 0.02f)){
            return face(e, e.aimX, e.aimY);
        }
        if(e instanceof Minion || e instanceof Reinforcement){
            float[] t = match.map.lane((int)e.lane).tangent(e.p);
            float deg = (float)Math.toDegrees(Math.atan2(-t[1], t[0]));
            return e.team == 1 ? deg + 180f : deg;
        }
        if(e instanceof Camp || e instanceof Monster){
            return face(e, MobaMap.size * 0.5f, MobaMap.size * 0.5f);
        }
        float[] core = MobaMap.corePos(1 - Math.max(0, e.team));
        return face(e, core[0], core[1]);
    }

    /** The scene maps tile x to world X and tile y to world Z, so a tile direction (dx, dy) faces with atan2(-dy, dx). */
    private static float face(Entity e, float tx, float ty){
        return (float)Math.toDegrees(Math.atan2(-(ty - e.y), tx - e.x));
    }

    /** Shortest signed angle from {@code from} to {@code to}, in degrees. */
    static float angleDelta(float from, float to){
        float d = (to - from) % 360f;
        if(d > 180f) d -= 360f;
        if(d < -180f) d += 360f;
        return d;
    }

    /** 1 right at a shot, falling to 0 over {@link #recoilTime}: drives the recoil kick. */
    public static float recoil(float now, float lastAttackTime){
        float t = now - lastAttackTime;
        if(t < 0f || t > recoilTime) return 0f;
        float f = 1f - t / recoilTime;
        return f * f;
    }

    /** World height of the top of an entity, for the health bars drawn over the scene. */
    public float unitTop(Entity e){
        if(e instanceof Structure s){
            if(s.isCore) return coreTop;
            if(s.isInhibitor) return inhibitorTop;
            return towerTop[Mathf.clamp(s.tier, 1, towerTop.length) - 1];
        }
        GroundUnits3D.Unit u = GroundUnits3D.get(e.unit);
        if(u == null || u.tripo == null) return 3f;
        return 2f * Models3D.unit3d(u.tripo.model).extent.y * u.tripo.size() * visualScale(e, u);
    }

    // ---- primitives ---------------------------------------------------------------------------

    private void quadT(float ax, float ay, float az, float au, float av,
                       float bx, float by, float bz, float bu, float bv,
                       float cx, float cy, float cz, float cu, float cv,
                       float dx, float dy, float dz, float du, float dv, Color c){
        triT(ax, ay, az, au, av, bx, by, bz, bu, bv, cx, cy, cz, cu, cv, c);
        triT(ax, ay, az, au, av, cx, cy, cz, cu, cv, dx, dy, dz, du, dv, c);
    }

    private void triT(float ax, float ay, float az, float au, float av,
                      float bx, float by, float bz, float bu, float bv,
                      float cx, float cy, float cz, float cu, float cv, Color c){
        if(ground.getNumVertices() > ground.getMaxVertices() - 12) ground.flush(Gl.triangles);
        ground.color(c.r, c.g, c.b, 1f);
        ground.texCoord(au, av);
        ground.vertex(ax, ay, az);
        ground.texCoord(bu, bv);
        ground.vertex(bx, by, bz);
        ground.texCoord(cu, cv);
        ground.vertex(cx, cy, cz);
    }

    private void tri(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, Color c){
        if(batch.getNumVertices() > batch.getMaxVertices() - 12) batch.flush(Gl.triangles);
        batch.color(c.r, c.g, c.b, 1f);
        batch.vertex(ax, ay, az);
        batch.vertex(bx, by, bz);
        batch.vertex(cx, cy, cz);
    }
}

package orbital.graphics.g3d;

import arc.*;
import arc.audio.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.g3d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import orbital.game.moba.*;
import orbital.game.moba.MobaMatch.*;
import orbital.game.moba.MobaShots.Kind;
import orbital.gen.Sounds;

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
    private static final float wallHeight = 4.2f;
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
    private static final Color blueFloor = new Color(0.76f, 0.87f, 1.00f, 1f);
    private static final Color redFloor = new Color(1.00f, 0.84f, 0.80f, 1f);
    private static final Color jungleFloor = new Color(0.94f, 1.00f, 0.92f, 1f);
    private static final Color wallTopTint = new Color(0.96f, 0.96f, 0.99f, 1f);
    private static final Color wallSideTint = new Color(0.62f, 0.62f, 0.68f, 1f);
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
    private final Color shotColor = new Color(), coreColor = new Color(), tmpColor = new Color();
    private final Color dust = new Color(0.80f, 0.79f, 0.72f, 1f);
    private final Vec3 dustPos = new Vec3(), fxPos = new Vec3(), camRight = new Vec3(), muzzleTmp = new Vec3();
    private final Gait gait = new Gait();
    private final ObjectMap<Integer, Anim> anims = new ObjectMap<>();
    private final IntMap<TrackedShot> prevShots = new IntMap<>(), currShots = new IntMap<>();
    private final IntMap<TrackedEntity> aliveEntities = new IntMap<>();
    private final ObjectFloatMap<String> soundCooldown = new ObjectFloatMap<>();
    private final IntSeq removedShots = new IntSeq(), deadEntities = new IntSeq();
    private int shootSoundsThisFrame, hitSoundsThisFrame, deathSoundsThisFrame;
    /** Render clock for the idle float of hovers and the Núcleo glow. */
    private float animTime;

    /** Last seen state of a projectile so we can detect hits and trigger 2D impact VFX/SFX. */
    private static final class TrackedShot{
        float x, y, z, sx, sz, time;
        /** Muzzle offset from the shooter centre, in tiles, and muzzle height, captured at fire time. */
        float ox, oz, height;
        MobaShots.Style style;
        int id;
    }

    /** Last seen state of a living entity so we can trigger 2D death explosion VFX/SFX. */
    private static final class TrackedEntity{
        float x, y, z, radius;
        String unit;
        boolean structure, core;
        int tier;
    }

    /** Per-entity render state: smoothed position, velocity, step phase, facing and blend. */
    private static final class Anim{
        float x, y, rx, ry, vx, vy, speed, lastSpeed, accel;
        float facing, phase, moving, idle, turn;
        boolean init;
    }

    /** Locomotion pose of a unit in its local frame: offsets in world units, angles in degrees. */
    public static final class Gait{
        public float bob, pitch, roll, yaw, squash, shiftX, surge;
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
        shootSoundsThisFrame = hitSoundsThisFrame = deathSoundsThisFrame = 0;
        camRight.set(cam.direction).crs(cam.up).nor();
        fx.update(dt);

        Draw.flush();
        Gl.enable(Gl.depthTest);
        Gl.depthMask(true);
        Gl.disable(Gl.blend);
        Gl.disable(Gl.cullFace);
        //clear both colour and depth so the menu scene never bleeds behind the sector
        Gl.clearColor(0.08f, 0.09f, 0.12f, 1f);
        Gl.clear(Gl.colorBufferBit | Gl.depthBufferBit);

        drawGround(match);
        batch.proj(cam.combined);
        drawMarks(match);
        batch.flush(Gl.triangles);

        drawStructures(match, dt);
        drawUnits(match, dt);
        trackDeaths(match);
        drawShots(match);

        Gl.disable(Gl.depthTest);
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
    }

    private void updateCamera(int width, int height){
        cam.up.set(Vec3.Y);
        cam.near = 4f;
        cam.far = 3600f;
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
        //the map doubled to 288 tiles for the literal 2D ranges: only emit tiles around the
        //camera focus, with a window that grows with the zoom distance
        int view = Math.min(MobaMap.size, (int)(distance * 1.7f / ts) + 8);
        int xMin = Math.max(0, (int)(focus.x / ts) - view), xMax = Math.min(MobaMap.size, (int)(focus.x / ts) + view);
        int yMin = Math.max(0, (int)(focus.z / ts) - view), yMax = Math.min(MobaMap.size, (int)(focus.z / ts) + view);

        //floors: lane, jungle and base, one texture at a time with seamless sector tiling
        for(int layer = 0; layer < 3; layer++){
            floors[layer].bind(0);
            for(int y = yMin; y < yMax; y++){
                for(int x = xMin; x < xMax; x++){
                    MobaMap.Tile kind = map.tileAt(x, y);
                    if(floorLayer(kind) != layer) continue;
                    float u0 = (x & 7) * floorCell, v0 = (y & 7) * floorCell;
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
        for(int y = yMin; y < yMax; y++){
            for(int x = xMin; x < xMax; x++){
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
            Anim a = anims.get(e.id);
            float px = a != null && a.init ? a.rx : e.x;
            float py = a != null && a.init ? a.ry : e.y;
            disc(px * ts, 0.07f, py * ts, e.radius * ts * 1.05f, 12);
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
                a.x = a.rx = e.x;
                a.y = a.ry = e.y;
                a.facing = facing(match, e);
                //deterministic phase offset so units in a wave never march in robotic lockstep
                a.phase = ((e.id * 1.6180339f) % 1f) * (Mathf.pi * 2f);
                a.init = true;
                anims.put(e.id, a);
            }
            //the simulation steps at 30 Hz: detect when the entity advances a tick and estimate velocity
            float dxSim = e.x - a.x, dySim = e.y - a.y;
            float moved = (float)Math.hypot(dxSim, dySim);
            if(moved > 2.5f){
                //teleport or respawn: snap immediately without sliding across the map
                a.x = a.rx = e.x;
                a.y = a.ry = e.y;
                a.vx = a.vy = a.speed = a.lastSpeed = a.accel = 0f;
                a.idle = 1f;
            }else{
                if(moved > 0.0008f){
                    float tickDt = Math.max(1f / 60f, a.idle + dt);
                    float ivx = dxSim / tickDt, ivy = dySim / tickDt;
                    float velBlend = Mathf.clamp(tickDt * 18f, 0.25f, 0.85f);
                    a.vx += (ivx - a.vx) * velBlend;
                    a.vy += (ivy - a.vy) * velBlend;
                    a.x = e.x;
                    a.y = e.y;
                    a.idle = 0f;
                }else{
                    a.idle += dt;
                    if(a.idle > 0.09f){
                        //simulation has been still long enough: bleed off residual velocity
                        float damp = Mathf.clamp(dt * 14f, 0f, 1f);
                        a.vx -= a.vx * damp;
                        a.vy -= a.vy * damp;
                    }
                }
                //smooth rendered position toward the simulation position so 60/120 Hz screens stay fluid
                float follow = 1f - (float)Math.exp(-dt * 20f);
                a.rx += (a.x - a.rx) * follow;
                a.ry += (a.y - a.ry) * follow;
            }

            float rawSpeed = (float)Math.hypot(a.vx, a.vy);
            a.lastSpeed = a.speed;
            a.speed += (rawSpeed - a.speed) * Mathf.clamp(dt * 10f, 0f, 1f);
            if(dt > 1e-4f){
                float rawAccel = Mathf.clamp((a.speed - a.lastSpeed) / dt, -10f, 10f);
                a.accel += (rawAccel - a.accel) * Mathf.clamp(dt * 7f, 0f, 1f);
            }

            //speed-weighted moving blend: snappy start, gentle deceleration settle
            float targetMoving = Mathf.clamp(a.speed / 1.8f, 0f, 1f);
            float moveRate = targetMoving > a.moving ? 11f : 7f;
            a.moving += (targetMoving - a.moving) * Mathf.clamp(dt * moveRate, 0f, 1f);

            //advance step phase continuously every frame so the gait never stutters at 30 Hz
            float strideFreq = "legs".equals(u.kind) ? 4.4f : "tank".equals(u.kind) ? 4.0f : 3.4f;
            a.phase += a.speed * dt * strideFreq / Math.max(0.55f, e.radius);

            //when retreating or moving, orient the hull toward the actual travel direction so units turn around instead of walking backwards
            boolean retreating = e instanceof Champion ch && ch.retreating;
            float targetFacing;
            if(e.aiming && !retreating){
                //shooting: hull faces the target; the sidestep velocity must not spin the unit
                targetFacing = facing(match, e);
            }else if(a.speed > 0.35f){
                targetFacing = (float)Math.toDegrees(Math.atan2(-a.vy, a.vx));
            }else{
                targetFacing = facing(match, e);
            }
            float turn = angleDelta(a.facing, targetFacing);
            float turnRate = retreating ? 14f : (a.speed > 0.35f ? 10f : 11f);
            //hard cap on hull turn speed so a velocity flip can never whip the model around
            float step = turn * Mathf.clamp(dt * turnRate, 0f, 1f);
            a.facing += Mathf.clamp(step, -300f * dt, 300f * dt);
            if(dt > 1e-4f) a.turn += (Mathf.clamp(turn / dt, -160f, 160f) - a.turn) * Mathf.clamp(dt * 8f, 0f, 1f);

            float kick = recoil(match.time, e.lastAttackTime);
            float size = e.radius * ts;
            //bank into turns; animate applies it only while moving, so aiming on the spot does not wobble the hull
            float lean = Mathf.clamp(a.turn * 0.06f, -7f, 7f);
            animate(gait, u.kind, a.phase, a.moving, lean, kick, animTime, e.id, size, a.accel);
            //recoil pushes the model backwards along its facing; stride adds a subtle forward surge and lateral shift
            float back = kick * Math.min(2.2f, e.radius * 0.9f) - gait.surge;
            float dirX = Mathf.cosDeg(a.facing), dirZ = -Mathf.sinDeg(a.facing);
            float rightX = Mathf.sinDeg(a.facing), rightZ = Mathf.cosDeg(a.facing);
            //draw using the 2D procedural articulated architecture (mirrored mech legs, tank treads, stepping spider legs, aiming/recoiling weapons)
            float aimBlend = (e.aiming && !retreating) ? 1f : 0f;
            float aimTarget = (e.aiming && !retreating) ? face(e, e.aimX, e.aimY) : a.facing;
            float aimYaw = angleDelta(a.facing, aimTarget);
            float recoilPx = kick * 6f;
            float s = u.body != null
                ? 2f * e.radius * ts / Math.max(1f, u.body.size())
                : visualScale(e, u);
            float wx = a.rx * ts - dirX * back + rightX * gait.shiftX;
            float wz = a.ry * ts - dirZ * back + rightZ * gait.shiftX;
            GroundUnitRenderer.place(transform, wx, gait.bob, wz, a.facing + gait.yaw, s);
            if(gait.pitch != 0f) transform.rotate(Vec3.X, gait.pitch);
            if(gait.roll != 0f) transform.rotate(Vec3.Z, gait.roll);
            if(gait.squash != 0f) transform.scale(1f - gait.squash * 0.5f, 1f + gait.squash, 1f - gait.squash * 0.5f);
            if(u.body != null){
                units.draw(cam, u, transform, aimYaw, aimBlend, recoilPx, a.phase, a.moving);
            }else{
                units.drawModel(cam, u, transform);
            }
        }
    }

    /**
     * Procedural locomotion pose of a unit, applied to its model by the unit pass.
     *
     * @param kind locomotion kind from {@code units3d.json}: mech, legs, tank, crawl or hover
     * @param phase step phase in radians, advanced by the distance walked
     * @param moving 0 stopped, 1 walking (smoothed)
     * @param lean bank into turns in degrees, positive turns left
     * @param kick recoil of the last shot, 0 to 1
     * @param time render clock in seconds
     * @param id entity id, so stopped units do not breathe in sync
     * @param size world radius of the unit, scales the vertical bob
     */
    public static void animate(Gait out, String kind, float phase, float moving, float lean, float kick, float time, int id, float size){
        animate(out, kind, phase, moving, lean, kick, time, id, size, 0f);
    }

    /**
     * Extended procedural locomotion pose including longitudinal acceleration inertia.
     *
     * @param accel smoothed forward acceleration in tiles/s² (positive accelerating, negative braking)
     */
    public static void animate(Gait out, String kind, float phase, float moving, float lean, float kick, float time, int id, float size, float accel){
        out.bob = out.pitch = out.roll = out.yaw = out.squash = out.shiftX = out.surge = 0f;
        float amp = Math.min(3.2f, 0.14f * size);
        float idle = 1f - moving;
        //no bank on the spot: the hull only leans into a turn while it drives
        lean *= moving;
        float inertia = Mathf.clamp(accel * 0.65f, -5.5f, 5.5f);
        //subtle multi-harmonic breathing while stopped, so idle units feel alive without jitter
        float breath = (Mathf.sin(time * 1.45f + id * 0.9f) * 0.5f + 0.5f) * amp * 0.10f * idle;
        switch(kind){
            case "mech" -> {
                //weighted bipedal stomp: rounded lift, heavier drop, brief ground plant + lateral weight shift
                float raw = Math.abs(Mathf.sin(phase));
                float step = (float)Math.pow(raw, 0.78f);
                //sharp squash spike near foot contact (raw close to 0), slight stretch at peak lift
                float impact = (1f - raw);
                impact = impact * impact;
                float sway = Mathf.sin(phase);
                out.bob = step * amp * moving + breath;
                out.roll = sway * 5.2f * moving + lean;
                out.yaw = sway * 2.4f * moving;
                out.shiftX = -sway * Math.min(1.4f, size * 0.08f) * moving;
                out.surge = Mathf.cos(phase * 2f) * Math.min(0.9f, size * 0.045f) * moving;
                out.pitch = (2.1f + Mathf.cos(phase * 2f) * 1.35f) * moving + inertia * 0.55f - kick * 7f;
                out.squash = (step * 0.055f - impact * 0.075f) * moving;
            }
            case "legs" -> {
                //multi-legged scuttle: brisk tripod ripple with subtle lateral pull and counter-twist
                float raw = Math.abs(Mathf.sin(phase * 2f));
                float step = (float)Math.pow(raw, 0.85f);
                float sway = Mathf.sin(phase);
                out.bob = step * amp * 0.62f * moving + breath;
                out.roll = sway * 4.0f * moving + lean;
                out.yaw = Mathf.cos(phase) * 3.1f * moving;
                out.shiftX = -sway * Math.min(0.9f, size * 0.05f) * moving;
                out.surge = Mathf.sin(phase * 2f) * Math.min(0.5f, size * 0.03f) * moving;
                out.pitch = (1.6f + Mathf.cos(phase * 2f) * 0.85f) * moving + inertia * 0.4f - kick * 5f;
                out.squash = (step - 0.55f) * 0.045f * moving;
            }
            case "tank" -> {
                //suspended tracks: minimal vertical bounce, realistic pitch on accel/brake and terrain undulation
                float rumble = Math.abs(Mathf.sin(phase * 3.2f)) * 0.7f + Math.abs(Mathf.sin(phase * 5.1f)) * 0.3f;
                float engineIdle = (Mathf.sin(time * 22f + id * 1.7f) * 0.5f + 0.5f) * amp * 0.03f * idle;
                out.bob = rumble * amp * 0.16f * moving + engineIdle;
                out.pitch = (Mathf.sin(phase * 0.9f) * 1.6f + Mathf.sin(phase * 2.1f) * 0.65f) * moving + inertia * 0.85f - kick * 8f;
                out.roll = Mathf.sin(phase * 0.48f) * 1.5f * moving + lean * 0.65f;
                out.yaw = Mathf.sin(phase * 0.48f) * 0.6f * moving;
            }
            case "crawl" -> {
                //serpentine: fluid S-wave swing with counter-roll and low crawl undulation
                float wave = Mathf.sin(phase);
                out.bob = Math.abs(wave) * amp * 0.28f * moving;
                out.yaw = wave * 9.5f * moving;
                out.shiftX = wave * Math.min(0.8f, size * 0.05f) * moving;
                out.roll = Mathf.cos(phase) * 3.2f * moving + lean * 0.4f;
                out.pitch = Mathf.sin(phase * 2f) * 1.0f * moving - kick * 4f;
            }
            default -> {
                //hover: layered harmonic drift so it never loops rigidly, pitching into thrust
                float w1 = Mathf.sin(time * 2.1f + id * 0.7f);
                float w2 = Mathf.sin(time * 3.3f + id * 1.9f);
                float wave = (w1 * 0.7f + w2 * 0.3f) * 0.5f + 0.5f;
                out.bob = wave * amp * 0.46f * (0.6f + 0.8f * moving);
                out.roll = Mathf.sin(time * 1.65f + id * 1.3f) * 2.6f * (0.4f + 0.6f * moving) + lean * 0.85f;
                out.pitch = Mathf.cos(time * 2.1f + id * 0.7f) * 1.2f * (0.4f + 0.6f * moving) - 4.2f * moving - inertia * 0.5f - kick * 6f;
            }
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
        drawDust(match);

        //track current projectiles against last frame to detect new shots (shoot SFX/muzzle) and hits (hit VFX/SFX)
        currShots.clear();
        for(int i = 0; i < match.projectiles.size(); i++){
            Projectile p = match.projectiles.get(i);
            MobaShots.Style st = MobaShots.of(p);
            shotColor.set(st.r, st.g, st.b, 1f);
            coreColor.set(st.fr, st.fg, st.fb, 1f);

            //shot direction: from the projectile toward its target, as the 2D bullet rotation
            //follows the aim; tx,ty track the (homing) target, sx,sy are the fire position
            float dx = p.tx - p.x, dy = p.ty - p.y;
            float len = (float)Math.hypot(dx, dy);
            if(len < 1e-4f){
                dx = p.x - p.sx;
                dy = p.y - p.sy;
                len = (float)Math.hypot(dx, dy);
            }
            if(len < 1e-4f){
                dx = 0f;
                dy = 1f;
            }else{
                dx /= len;
                dy /= len;
            }
            //muzzle point on the actual weapon, captured on the first frame like the 2D
            //bullet spawn (mount offset + shootY along the weapon), then kept for the flight
            TrackedShot prev = prevShots.get(p.id);
            float ox, oz, height;
            if(prev != null){
                ox = prev.ox;
                oz = prev.oz;
                height = prev.height;
            }else{
                muzzleOffset(p, dx, dy);
                ox = muzzleTmp.x;
                oz = muzzleTmp.z;
                height = muzzleTmp.y;
            }
            from.set((p.sx + ox) * ts, height, (p.sy + oz) * ts);
            if(st.beam){
                //continuous weapons stay attached to the barrel, as in the 2D update where the
                //bullet is repositioned on the muzzle every tick
                muzzleOffset(p, dx, dy);
                from.set((p.source != null ? p.source.x : p.sx) * ts + muzzleTmp.x * ts, muzzleTmp.y,
                    (p.source != null ? p.source.y : p.sy) * ts + muzzleTmp.z * ts);
                head.set(p.x * ts, height, p.y * ts);
            }else{
                //the projectile leaves the muzzle and converges to the target centre, instead of
                //starting at the shooter centre as the rules position does
                float decay = Mathf.clamp(1f - p.time / Math.max(0.05f, p.total));
                head.set((p.x + ox * decay) * ts, height, (p.y + oz * decay) * ts);
            }

            //first frame this projectile exists: trigger authentic 2D shoot sound + muzzle FX
            if(!prevShots.containsKey(p.id)){
                spawnMuzzleFx(st, from, dx, dy, ts);
                if(shootSoundsThisFrame < 4 && playSound(st.shootSound, from, 0.28f, 0.06f)){
                    shootSoundsThisFrame++;
                }
            }

            TrackedShot tsEntry = new TrackedShot();
            tsEntry.id = p.id;
            tsEntry.x = head.x;
            tsEntry.y = head.y;
            tsEntry.z = head.z;
            tsEntry.sx = from.x;
            tsEntry.sz = from.z;
            tsEntry.time = p.time;
            tsEntry.ox = ox;
            tsEntry.oz = oz;
            tsEntry.height = height;
            tsEntry.style = st;
            currShots.put(p.id, tsEntry);

            drawProjectile(p, st, dx, dy, height, ts);
        }

        //any projectile that vanished before timing out arrived at its target: trigger 2D hit VFX + SFX
        removedShots.clear();
        for(IntMap.Entry<TrackedShot> entry : prevShots.entries()){
            if(!currShots.containsKey(entry.key)){
                TrackedShot s = entry.value;
                if(s.time < 4.5f){
                    fxPos.set(s.x, s.y, s.z);
                    spawnHitFx(s.style, fxPos, s.id, ts);
                    if(s.style.hitSound != null && hitSoundsThisFrame < 3 && playSound(s.style.hitSound, fxPos, 0.26f, 0.07f)){
                        hitSoundsThisFrame++;
                    }
                }
                removedShots.add(entry.key);
            }
        }
        prevShots.clear();
        prevShots.putAll(currShots);

        //draw all active particles (muzzle sparks, smoke trails, explosions, waves, lightning sparks)
        fx.drawParticles();
        fx.end();
    }

    /**
     * Muzzle of the shooter's main weapon, in {@link #muzzleTmp}: x/z are the offset from the
     * shooter centre in tiles, y is the world height. Mirrors the 2D spawn point of
     * {@code Weapon.bullet()}: mount offset on the hull (alternating mirrored barrels, as the
     * shoot pattern does) plus the barrel tip along the weapon direction. Units without a
     * catalogued weapon (vela, corvus, merui, crawler) fire from the front of the body, and
     * towers from the top of the turret, as their 2D counterparts do.
     */
    private void muzzleOffset(Projectile p, float dx, float dy){
        Entity src = p.source;
        if(src == null){
            muzzleTmp.set(dx * 0.8f, 5f, dy * 0.8f);
            return;
        }
        if(src instanceof Structure){
            float reach = Math.max(0.5f, src.radius * 0.85f);
            muzzleTmp.set(dx * reach, Math.max(3f, unitTop(src) * 0.8f), dy * reach);
            return;
        }
        GroundUnits3D.Unit u = GroundUnits3D.get(src.unit);
        Anim a = anims.get(src.id);
        //hull facing in tile space: forward (cos, -sin), right (sin, cos), as in drawUnits
        float facing = a != null && a.init ? a.facing : (float)Math.toDegrees(Math.atan2(-dy, dx));
        float fx = Mathf.cosDeg(facing), fy = -Mathf.sinDeg(facing);
        float rx = Mathf.sinDeg(facing), ry = Mathf.cosDeg(facing);
        float height = Math.max(2.5f, unitTop(src) * 0.75f);
        if(u == null || u.body == null){
            muzzleTmp.set(dx * src.radius * 0.8f, height, dy * src.radius * 0.8f);
            return;
        }
        //sprite pixels to tiles, with the same scale drawUnits gives the model
        float pxToTiles = 2f * src.radius / Math.max(1f, u.body.size());
        GroundUnits3D.Weapon main = null;
        for(GroundUnits3D.Weapon w : u.weapons){
            if(main == null || w.w * w.h > main.w * main.h) main = w;
        }
        if(main == null){
            float fwd = u.body.h * 0.5f * pxToTiles;
            muzzleTmp.set(fx * fwd, height, fy * fwd);
            return;
        }
        float side = main.mirror && (p.id & 1) == 0 ? -1f : 1f;
        float lateral = side * main.x * pxToTiles;
        float mountFwd = main.y * pxToTiles;
        float tip = main.h * 0.5f * pxToTiles;
        //rotating weapons point at the target; fixed weapons point where the hull points
        float tx = main.rotate ? dx : fx, ty = main.rotate ? dy : fy;
        muzzleTmp.set(
            rx * lateral + fx * mountFwd + tx * tip,
            height,
            ry * lateral + fy * mountFwd + ty * tip);
    }

    private void drawProjectile(Projectile p, MobaShots.Style st, float dx, float dy, float height, float ts){
        float w = st.width * ts;
        float tailLen = st.length * ts;
        switch(st.kind){
            case beam, laser -> {
                //full beam from muzzle to current head, matching Vela (continuous plasma) / Corvus (heavy laser)
                fx.beam(from, head, w * 1.65f, shotColor, 0.65f, 0.95f);
                fx.beam(from, head, w * 0.70f, coreColor, 0.85f, 1.0f);
                fx.sprite(Fx3D.glow, head, w * 2.4f, shotColor, 0.80f);
                fx.sprite(Fx3D.star, head, w * 1.5f, coreColor, 0.95f);
                if(st.lightning){
                    fx.lightning(from, head, ts * 0.55f, w * 0.35f, shotColor, 0.85f, p.id + (int)(animTime * 18f));
                }
            }
            case rail -> {
                //crisp high-energy railgun beam (Locus / Foreshadow)
                fx.beam(from, head, w * 1.45f, shotColor, 0.25f, 0.95f);
                fx.beam(from, head, w * 0.55f, coreColor, 0.55f, 1.0f);
                fx.sprite(Fx3D.star, head, w * 2.2f, coreColor, 0.95f);
                if(st.lightning && Math.sin(animTime * 30f + p.id) > 0f){
                    fx.lightning(from, head, ts * 0.35f, w * 0.28f, shotColor, 0.85f, p.id + (int)(animTime * 24f));
                }
            }
            case lightning -> {
                //jagged electric arc from muzzle to target (Pulsar)
                int seed = p.id * 17 + (int)(animTime * 20f);
                fx.lightning(from, head, ts * 0.65f, w * 0.75f, shotColor, 0.95f, seed);
                fx.lightning(from, head, ts * 0.32f, w * 0.32f, coreColor, 1.0f, seed + 5);
                fx.sprite(Fx3D.glow, head, w * 1.8f, shotColor, 0.85f);
            }
            case flame -> {
                //flickering flame stream (Mace flamethrower)
                float progress = Mathf.clamp(p.time / Math.max(0.05f, p.total));
                float r = w * (0.9f + progress * 1.3f);
                fx.sprite(Fx3D.glow, head, r, shotColor, 0.85f);
                fx.sprite(Fx3D.smoke, head, r * 0.75f, coreColor, 0.75f);
                if(Mathf.chance(0.55f)){
                    Fx3D.Particle fp = fx.add(Fx3D.glow, head, shotColor, 0.22f, r * 0.8f, r * 1.5f);
                    fp.vel.set(Mathf.range(6f), Mathf.random(4f, 10f), Mathf.range(6f));
                    fp.alpha = 0.7f;
                }
            }
            case liquid -> {
                //molten slag glob + splash droplets (Atrax)
                tail.set(head.x - dx * tailLen * 0.7f, height, head.z - dy * tailLen * 0.7f);
                fx.beam(tail, head, w * 0.95f, shotColor, 0.2f, 0.95f);
                fx.sprite(Fx3D.glow, head, w * 1.4f, coreColor, 0.95f);
                if(Mathf.chance(0.45f)){
                    Fx3D.Particle lp = fx.add(Fx3D.glow, head, shotColor, 0.25f, w * 0.7f, w * 0.1f);
                    lp.vel.set(Mathf.range(4f), Mathf.random(-2f, 5f), Mathf.range(4f));
                    lp.alpha = 0.75f;
                }
            }
            case blast -> {
                //crawler detonation flash
                fx.sprite(Fx3D.glow, head, w * 2.2f, shotColor, 0.9f);
                fx.sprite(Fx3D.star, head, w * 1.6f, coreColor, 0.95f);
            }
            case missile, artillery -> {
                //arcing rocket/shell with 2D smoke trail (Swarmer, Tecta, Cleroi, Merui, Arkyid, Collaris, Toxopid)
                float frac = Mathf.clamp(p.time / Math.max(0.05f, p.total));
                float arc = st.kind == Kind.artillery ? Mathf.sin(frac * Mathf.pi) * ts * 1.6f : 0f;
                tail.set(head.x - dx * tailLen, height + arc * 0.8f, head.z - dy * tailLen);
                fxPos.set(head.x, height + arc, head.z);
                fx.beam(tail, fxPos, w * 1.1f, shotColor, 0.12f, 1f);
                fx.beam(tail, fxPos, w * 0.48f, coreColor, 0.35f, 1f);
                fx.sprite(Fx3D.glow, fxPos, w * 1.6f, shotColor, 0.9f);
                fx.sprite(Fx3D.star, fxPos, w * 0.9f, coreColor, 0.95f);
                if(Mathf.chance(0.6f)){
                    Fx3D.Particle sm = fx.add(Fx3D.smoke, tail, shotColor, 0.28f, w * 0.6f, w * 1.4f);
                    sm.solid = 0.7f;
                    sm.alpha = 0.45f;
                }
            }
            default -> {
                //two-tone bolt matching 2D BasicBulletType / LaserBoltBulletType
                tail.set(head.x - dx * tailLen, height, head.z - dy * tailLen);
                fx.beam(tail, head, w * 1.1f, shotColor, 0.08f, 1f);
                fx.beam(tail, head, w * 0.48f, coreColor, 0.25f, 1f);
                fx.sprite(Fx3D.glow, head, w * 1.45f, shotColor, 0.85f);
                fx.sprite(Fx3D.glow, head, w * 0.70f, coreColor, 0.95f);
            }
        }
        //short muzzle flash right after the shot
        if(p.time < 0.09f){
            float f = 1f - p.time / 0.09f;
            fx.sprite(Fx3D.glow, from, w * (2.0f + 2.6f * p.time), shotColor, 0.85f * f);
            fx.sprite(Fx3D.star, from, w * (1.4f + 1.8f * p.time), coreColor, 0.90f * f);
        }
    }

    private void spawnMuzzleFx(MobaShots.Style st, Vec3 pos, float dx, float dy, float ts){
        float s = st.width * ts;
        shotColor.set(st.r, st.g, st.b, 1f);
        coreColor.set(st.fr, st.fg, st.fb, 1f);
        Fx3D.Particle flash = fx.add(Fx3D.star, pos, coreColor, 0.14f, s * 2.2f, s * 0.3f);
        flash.alpha = 0.9f;
        int sparks = st.kind == Kind.artillery || st.kind == Kind.laser ? 5 : 2;
        for(int i = 0; i < sparks; i++){
            Fx3D.Particle sp = fx.add(Fx3D.glow, pos, shotColor, 0.22f, s * 0.7f, 0.1f);
            sp.vel.set(dx * Mathf.random(18f, 38f) + Mathf.range(10f), Mathf.random(2f, 10f), dy * Mathf.random(18f, 38f) + Mathf.range(10f));
            sp.drag = 4f;
            sp.stretch = 0.05f;
            sp.alpha = 0.85f;
        }
    }

    private void spawnHitFx(MobaShots.Style st, Vec3 pos, int seed, float ts){
        shotColor.set(st.r, st.g, st.b, 1f);
        coreColor.set(st.fr, st.fg, st.fb, 1f);
        float w = st.width * ts;
        float radius = st.splash > 0f ? st.splash * ts * 0.55f : w * 2.8f;

        switch(st.hit){
            case massive, blast, sap -> {
                Fx3D.Particle ring = fx.add(Fx3D.wave, pos, shotColor, 0.38f, radius * 0.2f, radius * 1.35f);
                ring.alpha = 0.85f;
                Fx3D.Particle flash = fx.add(Fx3D.glow, pos, coreColor, 0.22f, radius * 0.9f, radius * 0.15f);
                flash.alpha = 0.95f;
                int count = st.hit == MobaShots.Hit.massive ? 12 : 7;
                for(int i = 0; i < count; i++){
                    float ang = Mathf.random(360f);
                    float spd = Mathf.random(14f, st.hit == MobaShots.Hit.massive ? 48f : 32f);
                    Fx3D.Particle sp = fx.add(Fx3D.glow, pos, i % 2 == 0 ? shotColor : coreColor, 0.32f, w * 0.9f, 0.1f);
                    sp.vel.set(Mathf.cosDeg(ang) * spd, Mathf.random(5f, 22f), Mathf.sinDeg(ang) * spd);
                    sp.drag = 3.2f;
                    sp.stretch = 0.06f;
                }
                Fx3D.Particle sm = fx.add(Fx3D.smoke, pos, shotColor, 0.52f, radius * 0.35f, radius * 1.05f);
                sm.solid = 0.85f;
                sm.alpha = 0.45f;
                sm.vel.y = 6f;
            }
            case wave -> {
                //Erekir techBlue shockwave ring (Merui, Cleroi)
                Fx3D.Particle ring = fx.add(Fx3D.wave, pos, shotColor, 0.36f, radius * 0.25f, radius * 1.4f);
                ring.alpha = 0.95f;
                Fx3D.Particle core = fx.add(Fx3D.star, pos, coreColor, 0.18f, w * 2.5f, 0.1f);
                core.alpha = 0.9f;
            }
            case inst -> {
                //Foreshadow instHit / instBomb
                Fx3D.Particle ring = fx.add(Fx3D.wave, pos, shotColor, 0.42f, radius * 0.2f, radius * 1.6f);
                ring.alpha = 0.95f;
                Fx3D.Particle star = fx.add(Fx3D.star, pos, coreColor, 0.28f, radius * 1.25f, radius * 0.1f);
                star.alpha = 1f;
                for(int i = 0; i < 8; i++){
                    float ang = Mathf.random(360f);
                    Fx3D.Particle sp = fx.add(Fx3D.glow, pos, shotColor, 0.34f, w * 0.8f, 0.1f);
                    sp.vel.set(Mathf.cosDeg(ang) * 38f, Mathf.random(4f, 18f), Mathf.sinDeg(ang) * 38f);
                    sp.drag = 3f;
                    sp.stretch = 0.08f;
                }
            }
            case flame -> {
                for(int i = 0; i < 4; i++){
                    Fx3D.Particle fp = fx.add(Fx3D.glow, pos, i == 0 ? coreColor : shotColor, 0.26f, w * 1.2f, w * 0.3f);
                    fp.vel.set(Mathf.range(10f), Mathf.random(6f, 16f), Mathf.range(10f));
                    fp.alpha = 0.8f;
                }
            }
            case melt -> {
                Fx3D.Particle flash = fx.add(Fx3D.glow, pos, shotColor, 0.20f, w * 2.2f, w * 0.2f);
                flash.alpha = 0.85f;
                Fx3D.Particle core = fx.add(Fx3D.star, pos, coreColor, 0.16f, w * 1.4f, 0.1f);
                core.alpha = 0.95f;
            }
            default -> {
                Fx3D.Particle flash = fx.add(Fx3D.glow, pos, coreColor, 0.15f, w * 1.8f, 0.1f);
                flash.alpha = 0.9f;
                for(int i = 0; i < 3; i++){
                    float ang = Mathf.random(360f);
                    Fx3D.Particle sp = fx.add(Fx3D.glow, pos, shotColor, 0.20f, w * 0.55f, 0.1f);
                    sp.vel.set(Mathf.cosDeg(ang) * 20f, Mathf.random(3f, 12f), Mathf.sinDeg(ang) * 20f);
                    sp.drag = 4f;
                    sp.stretch = 0.05f;
                }
            }
        }

        if(st.lightning){
            fxPos.set(pos.x + Mathf.range(ts * 1.1f), pos.y + Mathf.random(ts * 0.3f, ts * 1.0f), pos.z + Mathf.range(ts * 1.1f));
            fx.lightning(pos, fxPos, ts * 0.4f, w * 0.42f, shotColor, 0.9f, seed + 13);
        }
    }

    private void trackDeaths(MobaMatch match){
        float ts = MobaMap.tileSize;
        deadEntities.clear();
        for(IntMap.Entry<TrackedEntity> entry : aliveEntities.entries()){
            deadEntities.add(entry.key);
        }
        for(int i = 0; i < match.entities.size(); i++){
            Entity e = match.entities.get(i);
            if(!e.alive) continue;
            deadEntities.removeValue(e.id);
            TrackedEntity te = aliveEntities.get(e.id);
            if(te == null){
                te = new TrackedEntity();
                aliveEntities.put(e.id, te);
            }
            te.x = e.x * ts;
            te.z = e.y * ts;
            te.y = e instanceof Structure ? 6f : Math.max(2f, e.radius * ts * 0.4f);
            te.radius = e.radius * ts;
            te.unit = e.unit;
            te.structure = e instanceof Structure;
            te.core = e instanceof Structure s && s.isCore;
            te.tier = e instanceof Structure s ? s.tier : 0;
        }
        for(int i = 0; i < deadEntities.size; i++){
            int id = deadEntities.get(i);
            TrackedEntity te = aliveEntities.remove(id);
            if(te == null) continue;
            fxPos.set(te.x, te.y, te.z);
            MobaShots.Style st = te.structure
                ? (te.tier >= 3 ? MobaShots.towerTier3 : te.tier == 2 ? MobaShots.towerTier2 : MobaShots.towerTier1)
                : MobaShots.styleFor(te.unit);
            if(st == null) st = MobaShots.fallback;
            tmpColor.set(st.r, st.g, st.b, 1f);
            float blast = te.core ? te.radius * 2.4f : te.radius * 1.6f;
            Fx3D.Particle wave = fx.add(Fx3D.wave, fxPos, tmpColor, 0.55f, blast * 0.2f, blast * 1.4f);
            wave.alpha = 0.95f;
            Fx3D.Particle flash = fx.add(Fx3D.glow, fxPos, white, 0.30f, blast, 0.2f);
            flash.alpha = 1f;
            int count = te.core ? 20 : te.structure ? 14 : 9;
            for(int k = 0; k < count; k++){
                float ang = Mathf.random(360f);
                float spd = Mathf.random(14f, te.structure ? 55f : 36f);
                Fx3D.Particle sp = fx.add(Fx3D.glow, fxPos, k % 2 == 0 ? tmpColor : white, 0.45f, blast * 0.22f, 0.1f);
                sp.vel.set(Mathf.cosDeg(ang) * spd, Mathf.random(8f, 30f), Mathf.sinDeg(ang) * spd);
                sp.drag = 2.6f;
                sp.stretch = 0.08f;
            }
            Fx3D.Particle sm = fx.add(Fx3D.smoke, fxPos, tmpColor, 0.85f, blast * 0.4f, blast * 1.25f);
            sm.solid = 0.9f;
            sm.alpha = 0.65f;
            sm.vel.y = 10f;
            String deathSnd = te.core ? "explosionCore" : st.deathSound;
            if(deathSoundsThisFrame < 2 && playSound(deathSnd, fxPos, te.structure ? 0.55f : 0.36f, 0.08f)){
                deathSoundsThisFrame++;
            }
        }
    }

    /** Plays a 2D game sound with distance attenuation, stereo pan and per-clip throttling. */
    private boolean playSound(String key, Vec3 pos, float baseVol, float cooldown){
        if(key == null || Core.audio == null) return false;
        float last = soundCooldown.get(key, -99f);
        if(animTime - last < cooldown) return false;
        float dist = pos.dst(cam.position);
        float maxDist = Math.max(380f, distance * 1.9f);
        if(dist > maxDist) return false;
        float att = 1f - Mathf.clamp((dist - 80f) / (maxDist - 80f));
        float vol = baseVol * att * att;
        if(vol < 0.02f) return false;
        Sound sound = resolveSound(key);
        if(sound == null || sound == Sounds.none) return false;
        float dx = pos.x - focus.x, dz = pos.z - focus.z;
        float pan = Mathf.clamp((dx * camRight.x + dz * camRight.z) / Math.max(80f, distance), -0.8f, 0.8f);
        sound.play(vol, Mathf.random(0.93f, 1.07f), pan);
        soundCooldown.put(key, animTime);
        return true;
    }

    private static Sound resolveSound(String key){
        return switch(key){
            case "shoot" -> Sounds.shoot;
            case "shootFlame" -> Sounds.shootFlame;
            case "shootScepter" -> Sounds.shootScepter;
            case "shootScepterSecondary" -> Sounds.shootScepterSecondary;
            case "shootReign" -> Sounds.shootReign;
            case "shootLaser" -> Sounds.shootLaser;
            case "shootPulsar" -> Sounds.shootPulsar;
            case "shootBeamPlasma" -> Sounds.shootBeamPlasma;
            case "shootCorvus" -> Sounds.shootCorvus;
            case "explosionCrawler" -> Sounds.explosionCrawler;
            case "shootAtrax" -> Sounds.shootAtrax;
            case "shootSap" -> Sounds.shootSap;
            case "shootArtillerySap" -> Sounds.shootArtillerySap;
            case "shootToxopidShotgun" -> Sounds.shootToxopidShotgun;
            case "shootStell" -> Sounds.shootStell;
            case "shootLocus" -> Sounds.shootLocus;
            case "shootTank" -> Sounds.shootTank;
            case "shootConquer" -> Sounds.shootConquer;
            case "shootMerui" -> Sounds.shootMerui;
            case "shootCleroi" -> Sounds.shootCleroi;
            case "shootMalign" -> Sounds.shootMalign;
            case "shootCollaris" -> Sounds.shootCollaris;
            case "shootElude" -> Sounds.shootElude;
            case "shootMissile" -> Sounds.shootMissile;
            case "shootSpectre" -> Sounds.shootSpectre;
            case "shootForeshadow" -> Sounds.shootForeshadow;
            case "explosion" -> Sounds.explosion;
            case "explosionDull" -> Sounds.explosionDull;
            case "explosionCleroi" -> Sounds.explosionCleroi;
            case "explosionArtilleryShock" -> Sounds.explosionArtilleryShock;
            case "explosionArtilleryShockBig" -> Sounds.explosionArtilleryShockBig;
            case "shockBullet" -> Sounds.shockBullet;
            case "explosionTitan" -> Sounds.explosionTitan;
            case "explosionCore" -> Sounds.explosionCore;
            case "unitExplode1" -> Sounds.unitExplode1;
            case "unitExplode2" -> Sounds.unitExplode2;
            case "unitExplode3" -> Sounds.unitExplode3;
            default -> Sounds.shoot;
        };
    }

    /** Dust puffs at the feet of walking ground units, one per step (two tracks for tanks); drawn inside the {@link #fx} pass. */
    private void drawDust(MobaMatch match){
        float ts = MobaMap.tileSize;
        for(int i = 0; i < match.entities.size(); i++){
            Entity e = match.entities.get(i);
            if(e instanceof Structure || !e.alive) continue;
            GroundUnits3D.Unit u = GroundUnits3D.get(e.unit);
            if(u == null || u.tripo == null || "hover".equals(u.kind)) continue;
            Anim a = anims.get(e.id);
            if(a == null || a.moving < 0.25f) continue;
            float size = e.radius * ts;
            float cycle = a.phase / Mathf.pi;
            float f = cycle - (float)Math.floor(cycle);
            float dirX = Mathf.cosDeg(a.facing), dirZ = -Mathf.sinDeg(a.facing);
            //right side of the unit in world space (local +X maps to +Z at facing 0)
            float rightX = Mathf.sinDeg(a.facing), rightZ = Mathf.cosDeg(a.facing);
            boolean tank = "tank".equals(u.kind);
            boolean mech = "mech".equals(u.kind);
            int puffs = tank ? 2 : 1;
            //peak crisply right after foot plant (f near 0.15) then dissipate smoothly
            float env = f * (1f - f) * 4f;
            float alpha = a.moving * (mech ? 0.30f : 0.22f) * env * env;
            if(alpha <= 0.01f) continue;
            float grow = (mech ? 0.20f : 0.15f) + 0.45f * f;
            float behind = size * (0.48f + 0.42f * f);
            float lift = 0.25f + size * (0.04f + 0.12f * f);
            float px = a.init ? a.rx : e.x;
            float py = a.init ? a.ry : e.y;
            for(int k = 0; k < puffs; k++){
                //single-foot units alternate the side each step; tracks puff on both sides
                float lateral = tank ? (k == 0 ? -1f : 1f) * size * 0.22f
                    : (((int)cycle & 1) == 0 ? 1f : -1f) * size * 0.18f;
                dustPos.set(px * ts - dirX * behind + rightX * lateral, lift, py * ts - dirZ * behind + rightZ * lateral);
                fx.sprite(Fx3D.smoke, dustPos, size * grow, dust, alpha);
            }
        }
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
        ground.color(c.r, c.g, c.b, 1f);
        ground.texCoord(bu, bv);
        ground.vertex(bx, by, bz);
        ground.color(c.r, c.g, c.b, 1f);
        ground.texCoord(cu, cv);
        ground.vertex(cx, cy, cz);
    }

    private void tri(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, Color c){
        if(batch.getNumVertices() > batch.getMaxVertices() - 12) batch.flush(Gl.triangles);
        batch.color(c.r, c.g, c.b, 1f);
        batch.vertex(ax, ay, az);
        batch.color(c.r, c.g, c.b, 1f);
        batch.vertex(bx, by, bz);
        batch.color(c.r, c.g, c.b, 1f);
        batch.vertex(cx, cy, cz);
    }
}

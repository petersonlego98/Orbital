package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.Pixmap.*;
import arc.graphics.Texture.*;
import arc.graphics.g2d.*;
import arc.graphics.g3d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.game.multiplayer.PlayerColors;
import orbital.game.space.*;
import orbital.game.space.SpaceBattle.*;
import orbital.graphics.g3d.Fx3D.*;
import orbital.graphics.g3d.Model3D.*;
import orbital.type.*;

import static orbital.Vars.*;

/** Draws a {@link SpaceBattle}: sky, shadows, models, particles and the reactions of the camera. */
public class SpaceBattleRenderer{
    /** Setting of the player for lighter 3D graphics; the trips between worlds follow it too. */
    public static final String lightKey = "orbital.portal-light-graphics";

    private static final Color
        playerRim = Color.valueOf("84f491").a(0.3f), enemyRim = Color.valueOf("ff5a4a").a(0.4f),
        droneTint = Color.valueOf("9a5a50"), ruinTint = Color.valueOf("363c54"), ruinRim = Color.valueOf("6f7fd0").a(0.12f),
        artifactTint = Color.valueOf("7a6cc0"), artifactRim = Color.valueOf("b79cff").a(0.9f), guide = Color.valueOf("7fe9ff"),
        rockTint = Color.valueOf("8f8075"), rockRim = Color.valueOf("ffb07a").a(0.12f), shardTint = Color.valueOf("4c4a52"),
        iceTint = Color.valueOf("93b8cf"), iceRim = Color.valueOf("9fdcff").a(0.3f), sun = Color.valueOf("ff7a3a"),
        flame = Color.valueOf("ffb35c"), soot = Color.valueOf("2a2630"), dust = Color.valueOf("8d8fb5"), shieldTint = Color.valueOf("84f4c8"),
        sunLight = new Color(1.0f, 0.88f, 0.72f), stormLight = new Color(1.5f, 0.95f, 0.6f);
    private static final Color[] nebula = {
        Color.valueOf("5b2f9e"), Color.valueOf("2b4fa8"), Color.valueOf("8a2f6a"), Color.valueOf("1f7a8c")
    };
    private static final int shadowSize = 1024;
    private static final float shadowRange = 19f;
    /** All game bodies orbit their real stars inside the expanded battlefield, far apart from each other. */
    private static final float celestialOrbitScale = SpaceBattle.arenaRadius * 0.008f;
    private static final float celestialBaseDistance = SpaceBattle.arenaRadius * 0.56f;
    private static final float celestialDistanceStep = SpaceBattle.arenaRadius * 0.05f;
    private static final float celestialFar = SpaceBattle.arenaRadius * 3f;
    private static final float celestialWorldScale = SpaceBattle.arenaRadius / 150f;

    public final Camera3D cam = new Camera3D();
    /** Orbit around the Oct: degrees and distance. Yaw 0 looks at -Z, away from the portal. */
    public float yaw, pitch = 19f, distance = 34f;
    /** Sun on the screen and how visible it is, for the lens flare. */
    public final Vec2 sunScreen = new Vec2();
    public float sunVisible;

    private final Mat3D ship = new Mat3D(), part = new Mat3D(), view = new Mat3D();
    private final Vec3 focus = new Vec3(), point = new Vec3(), base = new Vec3(), normal = new Vec3(), hitDir = new Vec3(0f, 1f, 0f);
    /** Just above the horizon, where the default view can see it, on the side the light comes from. */
    private final Vec3 sunDir = new Vec3(0.5f, -0.02f, -0.86f).nor();
    private final Color color = new Color();
    private final Scene scene = new Scene();
    private final float[] lightPower = new float[4];
    private final Seq<Shard> shards = new Seq<>();
    private final Seq<CelestialBody> celestialBodies = new Seq<>();
    private final Seq<Planet> celestialPlanets = new Seq<>();
    private final Seq<Vec3> savedPlanetPositions = new Seq<>();
    private final PlanetParams celestialView = new PlanetParams();
    private final Mat3D bodyTransform = new Mat3D();
    private final Vec3 savedPlanetCamera = new Vec3(), savedPlanetDirection = new Vec3(), savedPlanetUp = new Vec3();
    private final Color mpTint = new Color(), mpRim = new Color();
    private final Vec3 celestialOffset = new Vec3();
    private boolean celestialBuilt;
    private SpaceBattle obstacleBattle;

    private Fx3D fx;
    private final ArachnusRenderer arachnus = new ArachnusRenderer(cam);
    private FrameBuffer shadowMap;
    private Shader shieldShader;
    private boolean snapped, max = true;
    private float portalAlpha, storm, shake, fovKick, shieldFx, shieldPower;

    /** Tumbling piece of a destroyed ship. */
    private static class Shard{
        final Vec3 pos = new Vec3(), vel = new Vec3(), axis = new Vec3();
        final Color tint = new Color();
        float angle, spin, size, time, life;
    }

    /** One far-away body from the game's planet list, scaled so it still reads in the sky. */
    private static class CelestialBody{
        Planet planet;
        CelestialBody parentBody;
        final Vec3 pos = new Vec3(), center = new Vec3();
        float radius, scale, spin, tiltX, tiltZ;
    }

    /** Returns to the starting view and makes the camera jump to the ship instead of gliding there. */
    public void reset(){
        yaw = 0f;
        pitch = 19f;
        distance = 34f;
        snapped = false;
        storm = shake = fovKick = shieldFx = portalAlpha = 0f;
        shards.clear();
        if(fx != null) fx.clear();
    }

    /** Loads everything at once, so that no wave stutters when a new enemy shows up. */
    public void preload(SpaceBattle battle){
        Models3D.sprite("oct");
        for(String name : new String[]{"oct-brood", "flare-brood", "zenith-brood"}) Models3D.sprite(name);
        Models3D.portal();
        for(Turret turret : battle.turrets) Models3D.sprite(turret.gun.name());
        for(String name : new String[]{"ruin", "shard", "sphere"}) Models3D.plain(name);
        Models3D.plain("artifact", Surface.relic);
        for(String name : new String[]{"rock", "rock-low"}) Models3D.plain(name, Surface.rock);
        ice();
        ensureCelestialBodies();
        if(fx == null){
            fx = new Fx3D();
            shieldShader = new Shader(Core.files.internal("shaders/shield3d.vert"), Core.files.internal("shaders/shield3d.frag"));
        }
    }

    /** Lays every planet and star of the game inside the expanded arena, each solar system far from the others. */
    public static ObjectMap<Planet, Vec3> layoutCelestial(Seq<Planet> planets, Vec3 sunDir){
        ObjectMap<Planet, Vec3> layout = new ObjectMap<>();
        ObjectMap<Planet, Seq<Planet>> systems = new ObjectMap<>();
        Seq<Planet> roots = groupSystems(planets, systems);
        for(int i = 0; i < roots.size; i++){
            Planet root = roots.get(i);
            Vec3 center = rootCenter(root, i, roots.size, sunDir);
            for(Planet planet : systems.get(root)){
                layoutPlanet(planet, root, center, tiltX(i), tiltZ(i), layout);
            }
        }
        return layout;
    }

    private static Seq<Planet> groupSystems(Seq<Planet> planets, ObjectMap<Planet, Seq<Planet>> systems){
        Seq<Planet> roots = new Seq<>();
        for(Planet planet : planets){
            Planet root = planet.solarSystem;
            Seq<Planet> list = systems.get(root);
            if(list == null){
                list = new Seq<>();
                systems.put(root, list);
                roots.add(root);
            }
            list.add(planet);
        }
        return roots;
    }

    private static Vec3 rootCenter(Planet root, int i, int count, Vec3 sunDir){
        Vec3 center = new Vec3();
        if(root == Planets.sun){
            center.set(sunDir);
        }else{
            float angle = i * 360f / count + 18f;
            float elevation = -0.12f + 0.08f * (i % 4);
            float horizontal = Mathf.sqrt(Math.max(0f, 1f - elevation * elevation));
            center.set(Mathf.cosDeg(angle) * horizontal, elevation, Mathf.sinDeg(angle) * horizontal);
        }
        return center.scl(celestialBaseDistance + (i % 4) * celestialDistanceStep);
    }

    private static float tiltX(int i){
        return (i * 37 % 50) - 25f;
    }

    private static float tiltZ(int i){
        return (i * 53 % 60) - 30f;
    }

    private static Vec3 orbitOffset(Planet planet, float tiltX, float tiltZ, Vec3 out){
        float angle = planet.getOrbitAngle();
        float orbit = planet.orbitRadius * celestialOrbitScale;
        return out.set(Mathf.cosDeg(angle) * orbit, 0f, Mathf.sinDeg(angle) * orbit).rotate(Vec3.X, tiltX).rotate(Vec3.Z, tiltZ);
    }

    private static void layoutPlanet(Planet planet, Planet root, Vec3 center, float tiltX, float tiltZ, ObjectMap<Planet, Vec3> layout){
        if(layout.containsKey(planet)) return;
        Vec3 pos = new Vec3();
        if(planet.parent == null || planet.parent.solarSystem != root){
            pos.set(center);
        }else{
            layoutPlanet(planet.parent, root, center, tiltX, tiltZ, layout);
            Vec3 parent = layout.get(planet.parent);
            pos.set(parent).add(orbitOffset(planet, tiltX, tiltZ, new Vec3()));
        }
        layout.put(planet, pos);
    }

    private void ensureCelestialBodies(){
        if(celestialBuilt) return;
        celestialBuilt = true;
        celestialView.systemView = true;
        celestialView.drawUi = false;
        celestialView.uiAlpha = 0f;
        celestialView.drawSkybox = true;

        Seq<Planet> planets = new Seq<>(content.planets());
        ObjectMap<Planet, Seq<Planet>> systems = new ObjectMap<>();
        Seq<Planet> roots = groupSystems(planets, systems);
        ObjectMap<Planet, CelestialBody> byPlanet = new ObjectMap<>();
        for(int i = 0; i < roots.size; i++){
            Planet root = roots.get(i);
            Vec3 center = rootCenter(root, i, roots.size, sunDir);
            float tx = tiltX(i), tz = tiltZ(i);
            for(Planet planet : systems.get(root)){
                addCelestial(planet, root, center, tx, tz, byPlanet);
            }
        }
    }

    private void addCelestial(Planet planet, Planet root, Vec3 center, float tx, float tz, ObjectMap<Planet, CelestialBody> byPlanet){
        if(byPlanet.containsKey(planet)) return;
        CelestialBody parent = null;
        if(planet.parent != null && planet.parent.solarSystem == root){
            addCelestial(planet.parent, root, center, tx, tz, byPlanet);
            parent = byPlanet.get(planet.parent);
        }
        CelestialBody body = new CelestialBody();
        body.planet = planet;
        body.parentBody = parent;
        body.center.set(center);
        body.tiltX = tx;
        body.tiltZ = tz;
        float base = planet.mesh instanceof WorldMesh world ? world.meshRadius() : planet.radius;
        body.radius = Math.max(2.4f, base * celestialWorldScale);
        body.scale = body.radius / Math.max(0.001f, base);
        body.spin = (planet.id % 2 == 0 ? 1f : -1f) * (1.5f + planet.id % 4);
        celestialBodies.add(body);
        byPlanet.put(planet, body);
        celestialPlanets.add(planet);
        savedPlanetPositions.add(new Vec3(planet.position));
        updateCelestialPosition(body);
    }

    private void updateCelestialPosition(CelestialBody body){
        if(body.parentBody == null) body.pos.set(body.center);
        else body.pos.set(body.parentBody.pos).add(orbitOffset(body.planet, body.tiltX, body.tiltZ, celestialOffset));
    }

    private void updateCelestialPositions(){
        for(CelestialBody body : celestialBodies) updateCelestialPosition(body);
    }

    private void syncCelestialObstacles(SpaceBattle battle){
        if(obstacleBattle != battle){
            obstacleBattle = battle;
            battle.bodies.clear();
            for(int i = 0; i < celestialBodies.size; i++) battle.bodies.add(new SpaceBattle.Body());
        }
        for(int i = 0; i < celestialBodies.size && i < battle.bodies.size; i++){
            CelestialBody body = celestialBodies.get(i);
            SpaceBattle.Body obstacle = battle.bodies.get(i);
            obstacle.pos.set(body.pos);
            obstacle.radius = body.radius;
        }
    }

    private void drawCelestialBodies(SpaceBattle battle){
        if(celestialBodies.isEmpty()) return;
        for(int i = 0; i < celestialPlanets.size; i++){
            Planet planet = celestialPlanets.get(i);
            savedPlanetPositions.get(i).set(planet.position);
            planet.position.set(celestialBodies.get(i).pos);
        }
        PlanetRenderer planets = renderer.planets;
        savedPlanetCamera.set(planets.cam.position);
        savedPlanetDirection.set(planets.cam.direction);
        savedPlanetUp.set(planets.cam.up);
        planets.cam.position.set(cam.position);
        planets.cam.direction.set(cam.direction);
        planets.cam.up.set(cam.up);

        Gl.disable(Gl.blend);
        Gl.enable(Gl.depthTest);
        Gl.depthMask(true);
        Gl.enable(Gl.cullFace);
        Gl.cullFace(Gl.back);
        try{
            for(CelestialBody body : celestialBodies){
                Planet planet = body.planet;
                if(planet.mesh == null || !cam.frustum.containsSphere(body.pos, body.radius * 1.3f)) continue;
                bodyTransform.setToTranslation(body.pos)
                    .rotate(Vec3.Y, planet.getRotation() + battle.time * body.spin)
                    .scale(body.scale, body.scale, body.scale);
                planet.draw(celestialView, cam.combined, bodyTransform);
            }
        }finally{
            for(int i = 0; i < celestialPlanets.size; i++){
                celestialPlanets.get(i).position.set(savedPlanetPositions.get(i));
            }
            planets.cam.position.set(savedPlanetCamera);
            planets.cam.direction.set(savedPlanetDirection);
            planets.cam.up.set(savedPlanetUp);
            Gl.disable(Gl.blend);
            Gl.enable(Gl.depthTest);
            Gl.depthMask(true);
            Gl.enable(Gl.cullFace);
            Gl.cullFace(Gl.back);
        }
    }

    private static Model3D ice(){
        return Models3D.copy("ice", "rock", Surface.ice);
    }

    /** @param max shadows, surface relief, smoother edges and all particles; off for weak devices */
    public void quality(boolean max){
        this.max = max;
        scene.detail = max;
        if(fx != null) fx.limit = max ? 1400 : 350;
    }

    /** Reacts to what happened in the battle. */
    public void cue(SpaceBattle battle, Cue cue, Vec3 pos){
        float near = Mathf.clamp(1.2f - pos.dst(focus) / 60f);
        switch(cue){
            case shootForeshadow -> shake(0.18f);
            case hit -> {
                shake(0.2f);
                shield(battle, pos, 1f);
            }
            case hullHit -> {
                shake(0.4f);
                sparks(pos, flame, 14, 14f);
            }
            case shieldDown -> {
                shake(0.5f);
                shield(battle, pos, 2f);
                wave(battle.player.pos, shieldTint, 12f, 0.7f);
                sparks(battle.player.pos, shieldTint, 40, 24f);
            }
            case shieldUp -> shield(battle, point.set(battle.player.pos).add(0f, 1f, 0f), 0.8f);
            case rockHit -> {
                for(int i = 0; i < amount(3); i++){
                    Particle p = fx.add(Fx3D.smoke, pos, dust, Mathf.random(0.6f, 1.2f), 0.4f, Mathf.random(1.2f, 2.2f));
                    p.vel.setToRandomDirection().scl(Mathf.random(1f, 4f));
                    p.drag = 2f;
                    p.solid = 0.8f;
                    p.alpha = 0.4f;
                }
            }
            case arrive -> {
                wave(pos, enemyRim, 9f, 0.6f);
                fx.add(Fx3D.star, pos, enemyRim, 0.5f, 10f, 0f).rotation = 0f;
                sparks(pos, enemyRim, 16, 16f);
            }
            case kill -> {
                shake(0.35f * near);
                blast(pos, Kind.drone.size, flame, 7, droneTint);
            }
            case bossKill -> {
                shake(0.7f + 0.3f * near);
                blast(pos, Kind.brood.size, enemyRim, 22, Color.scarlet);
            }
            case lost -> {
                shake(1f);
                blast(pos, Kind.oct.size * 1.4f, shieldTint, 26, shardTint);
            }
            case storm -> shake(0.3f);
            default -> {}
        }
    }

    private void shake(float amount){
        // Simultaneous hits share one impulse instead of amplifying each other.
        shake = Math.max(shake, amount);
    }

    private void shield(SpaceBattle battle, Vec3 pos, float power){
        hitDir.set(pos).sub(battle.player.pos);
        hitDir.y *= 1.9f;
        hitDir.nor();
        shieldFx = 1f;
        shieldPower = power;
    }

    private int amount(int count){
        return max ? count : Math.max(1, count / 3);
    }

    private void sparks(Vec3 pos, Color color, int count, float speed){
        for(int i = 0; i < amount(count); i++){
            Particle p = fx.add(Fx3D.glow, pos, color, Mathf.random(0.25f, 0.8f), Mathf.random(0.1f, 0.22f), 0.03f);
            p.vel.setToRandomDirection().scl(Mathf.random(0.3f, 1f) * speed);
            p.drag = 1.6f;
            p.stretch = 0.07f;
        }
    }

    private void wave(Vec3 pos, Color color, float radius, float life){
        Particle p = fx.add(Fx3D.wave, pos, color, life, radius * 0.15f, radius);
        p.alpha = 0.9f;
    }

    private void blast(Vec3 pos, float size, Color color, int pieces, Color tint){
        fx.add(Fx3D.glow, pos, Color.white, 0.22f, size * 1.6f, size * 2.6f);
        fx.add(Fx3D.star, pos, color, 0.45f, size * 2.6f, size * 0.6f).rotation = Mathf.range(20f);
        wave(pos, color, size * 2.4f, 0.75f);
        wave(pos, flame, size * 1.5f, 0.5f);
        sparks(pos, flame, (int)(size * 5f), size * 5f);
        for(int i = 0; i < amount((int)(size * 2.2f)); i++){
            //fire first, then the soot it leaves
            Particle fire = fx.add(Fx3D.smoke, pos, flame, Mathf.random(0.4f, 0.9f), size * 0.25f, size * Mathf.random(0.5f, 0.9f));
            fire.vel.setToRandomDirection().scl(size * Mathf.random(0.4f, 1.4f));
            fire.drag = 2.5f;
            fire.spin = Mathf.range(90f);
            Particle smoke = fx.add(Fx3D.smoke, pos, soot, Mathf.random(1.2f, 2.6f), size * 0.3f, size * Mathf.random(0.8f, 1.4f));
            smoke.vel.setToRandomDirection().scl(size * Mathf.random(0.2f, 0.8f));
            smoke.drag = 1.2f;
            smoke.spin = Mathf.range(40f);
            smoke.solid = 1f;
            smoke.alpha = 0.55f;
        }
        for(int i = 0; i < amount(pieces); i++){
            Shard shard = new Shard();
            shard.pos.set(pos);
            shard.vel.setToRandomDirection().scl(size * Mathf.random(0.8f, 2.6f));
            shard.axis.setToRandomDirection();
            shard.spin = Mathf.random(120f, 500f);
            shard.size = size * Mathf.random(0.06f, 0.2f);
            shard.life = Mathf.random(1.4f, 3f);
            shard.tint.set(tint).lerp(shardTint, Mathf.random(0.4f, 1f));
            shards.add(shard);
        }
    }

    /** @param delta seconds the battle advanced since the last frame; 0 while paused */
    public void render(SpaceBattle battle, int width, int height, float delta){
        PlanetRenderer planets = renderer.planets;
        ensureCelestialBodies();
        updateCelestialPositions();
        syncCelestialObstacles(battle);
        updateCamera(battle, width, height, delta);
        updateScene(battle, delta);
        emit(battle, delta);
        fx.update(delta);

        Draw.flush();
        Gl.disable(Gl.blend);
        Gl.enable(Gl.depthTest);
        Gl.depthMask(true);
        Gl.enable(Gl.cullFace);
        Gl.cullFace(Gl.back);
        if(max && battle.state != State.lost) drawShadowMap(battle);
        else scene.shadowMap = null;

        //drawn larger and shrunk by the final filter, which smooths the edges; capped for the memory of phones
        float scale = max ? Mathf.clamp(Mathf.sqrt(4.4e6f / (width * (float)height)), 1f, 1.5f) : 1f;
        planets.bloom.blending = false;
        planets.bloom.resize((int)(width * scale), (int)(height * scale));
        planets.bloom.capture();
        Gl.clear(Gl.depthBufferBit);

        Model3D.scene = scene;
        drawSky(battle, planets);
        drawCelestialBodies(battle);
        drawScenery(battle);
        if(battle.state != State.lost) drawPlayer(battle);
        for(RemoteOct oct : battle.remoteOcts){
            if(!oct.dead) drawRemoteOct(oct, battle);
        }
        for(Ship enemy : battle.enemies) drawEnemy(enemy);
        drawShards(delta);
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        for(Rock rock : battle.rocks){
            if(hides(battle, rock)) drawRock(battle, rock, 0.3f);
        }
        //the battle starts in front of the ring: fade it while it stands between the camera and the Oct
        point.set(0f, 0f, SpaceBattle.portalZ);
        boolean blocks = point.dst(battle.player.pos) > 18f
            && (point.dst(cam.position) < 14f || SpaceBattle.crosses(cam.position, battle.player.pos, point.x, point.y, point.z, SpaceBattle.portalRadius * 2.4f));
        portalAlpha = delta <= 0f ? portalAlpha : Mathf.lerp(portalAlpha, blocks ? 0.07f : 1f, Mathf.clamp(delta * 4f));
        StarPortal.draw(cam, planets.batch, point, SpaceBattle.portalRadius * 3.2f, 0f, 0f, portalAlpha);
        Model3D.scene = null;
        drawEffects(battle);
        drawShield(battle, delta);

        planets.bloom.render();
        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.srcAlpha, Gl.oneMinusSrcAlpha);
        Gl.disable(Gl.cullFace);
        Gl.disable(Gl.depthTest);
    }

    private void updateCamera(SpaceBattle battle, int width, int height, float delta){
        float real = Core.graphics.getDeltaTime();
        if(!snapped){
            focus.set(battle.player.pos);
            snapped = true;
        }else{
            focus.lerp(battle.player.pos, Mathf.clamp(real * 7f));
        }
        shake = Math.max(0f, shake - real * 3f);
        fovKick = Mathf.lerp(fovKick, battle.boosting() && battle.state == State.fighting ? 1f : 0f, Mathf.clamp(delta * 4f));
        //coming out of the portal: the view stretches and settles
        float jump = Mathf.clamp(1f - battle.time / 1.3f);
        cam.fov = 55f + fovKick * 9f + jump * jump * jump * 60f;
        cam.near = 0.5f;
        cam.far = celestialFar;
        cam.up.set(Vec3.Y);
        cam.resize(width, height);
        //a portrait screen sees a narrow slice: step back so the fight still fits
        float dist = distance * (width < height ? 1.45f : 1f);
        float force = shake * shake * 0.65f * Core.settings.getInt("screenshake", 4) / 4f;
        float t = battle.time * 38f;
        float y = yaw + Mathf.sin(t * 1.1f) * force, p = Mathf.clamp(pitch + Mathf.sin(t * 1.37f + 2f) * force, -89f, 89f);
        cam.position.set(Mathf.sinDeg(y) * Mathf.cosDeg(p), Mathf.sinDeg(p), Mathf.cosDeg(y) * Mathf.cosDeg(p)).scl(dist).add(focus);
        cam.lookAt(point.set(focus).add(0f, Mathf.sin(t * 0.9f) * force * 0.25f, 0f));
        cam.update();
    }

    private void updateScene(SpaceBattle battle, float delta){
        float warning = battle.stormCountdown() > 0f ? 1f - battle.stormCountdown() / SpaceBattle.stormWarning : 0f;
        storm = Mathf.lerp(storm, battle.storm() ? 1f : warning * 0.5f, Mathf.clamp(delta * 3f));
        scene.sun.set(sunLight).lerp(stormLight, storm * (0.8f + Mathf.absin(battle.time, 0.12f, 0.2f)));
        scene.haze = 0.9f;

        java.util.Arrays.fill(lightPower, 0f);
        java.util.Arrays.fill(scene.lightColors, 0f);
        light(point.setZero(), artifactRim, 24f, 0.9f);
        light(point.set(0f, 0f, SpaceBattle.portalZ), StarPortal.light, 26f, 0.55f);
        for(Effect effect : battle.effects){
            float out = 1f - effect.fin();
            if(effect.beam) light(effect.from, effect.color, 16f, effect.size * 3f * out);
            else if(effect.size > 1.5f) light(effect.from, effect.color, effect.size * 4f, Math.min(effect.size * 0.6f, 3f) * out);
        }
        if(shieldFx > 0f) light(point.set(hitDir).scl(7f).add(battle.player.pos), shieldTint, 14f, shieldFx * shieldPower * 0.4f);
    }

    /** Keeps the four point lights that matter most around the player. */
    private void light(Vec3 pos, Color color, float radius, float strength){
        float power = strength * radius / (12f + pos.dst(focus));
        int slot = 0;
        for(int i = 1; i < lightPower.length; i++){
            if(lightPower[i] < lightPower[slot]) slot = i;
        }
        if(power <= lightPower[slot]) return;
        lightPower[slot] = power;
        int o = slot * 4;
        scene.lights[o] = pos.x;
        scene.lights[o + 1] = pos.y;
        scene.lights[o + 2] = pos.z;
        scene.lights[o + 3] = 1f / (radius * radius);
        scene.lightColors[o] = color.r * strength;
        scene.lightColors[o + 1] = color.g * strength;
        scene.lightColors[o + 2] = color.b * strength;
    }

    /** Particles released continuously by ships, terrain and weather. */
    private void emit(SpaceBattle battle, float delta){
        if(delta <= 0f) return;
        boolean alive = battle.state != State.lost;
        if(alive) exhaust(battle.player, battle.boosting() ? Color.white : guide, delta);
        for(Ship enemy : battle.enemies) exhaust(enemy, enemyRim, delta);

        for(Ship ship : battle.enemies) damage(ship, delta);
        if(alive) damage(battle.player, delta);

        for(Shot shot : battle.shots){
            if(!shot.shown){
                shot.shown = true;
                fx.add(Fx3D.star, shot.pos, shot.color, 0.12f, shot.size * 5f, shot.size * 2f);
                if(shot.missile) wave(shot.pos, shot.color, 2.2f, 0.3f);
            }
            if(shot.missile){
                for(int i = count(45f, delta); i > 0; i--){
                    Particle p = fx.add(Fx3D.smoke, shot.pos, dust, Mathf.random(0.5f, 1.1f), shot.size * 0.5f, shot.size * 1.8f);
                    p.vel.setToRandomDirection().scl(0.6f);
                    p.spin = Mathf.range(80f);
                    p.solid = 0.7f;
                    p.alpha = 0.35f;
                }
            }
        }

        for(Effect effect : battle.effects){
            if(effect.shown) continue;
            effect.shown = true;
            if(effect.beam){
                if(effect.size > 0.3f){
                    //the railgun leaves ionised gas along its path
                    float length = effect.from.dst(effect.to);
                    for(int i = 0; i < amount((int)(length * 1.5f)); i++){
                        point.set(effect.from).lerp(effect.to, Mathf.random()).add(Mathf.range(0.3f), Mathf.range(0.3f), Mathf.range(0.3f));
                        Particle p = fx.add(Fx3D.glow, point, effect.color, Mathf.random(0.4f, 1.1f), 0.28f, 0.05f);
                        p.vel.setToRandomDirection().scl(Mathf.random(0.5f, 2.5f));
                    }
                    fx.add(Fx3D.star, effect.from, effect.color, 0.3f, 4.5f, 1f).rotation = 0f;
                    wave(effect.from, effect.color, 3.5f, 0.35f);
                }
            }else{
                sparks(effect.from, effect.color, (int)(3f + effect.size * 4f), 7f + effect.size * 3f);
                if(effect.size > 2f && effect.size < 5f) wave(effect.from, effect.color, effect.size * 1.4f, 0.4f);
            }
        }

        //specks of dust give the empty space a sense of speed
        for(int i = count(60f, delta); i > 0; i--){
            point.setToRandomDirection().scl(Mathf.random(8f, 34f)).add(focus).add(battle.player.vel, 0.8f);
            Particle p = fx.add(Fx3D.glow, point, dust, 1.6f, 0.07f, 0.07f);
            p.alpha = 0.5f;
            p.vel.set(battle.player.vel).scl(-0.15f);
            if(battle.boosting()) p.stretch = 0.35f;
        }
        for(int i = count(12f, delta); i > 0; i--){
            base.setToRandomDirection();
            point.set(base).scl(SpaceBattle.iceRadius * 0.95f).add(SpaceBattle.iceX, 0f, SpaceBattle.iceZ);
            Particle p = fx.add(Fx3D.smoke, point, iceTint, Mathf.random(2f, 3.5f), 1f, 3.5f);
            p.vel.set(base).scl(0.9f);
            p.spin = Mathf.range(20f);
            p.alpha = 0.13f;
        }
        if(alive && battle.nearIce() && battle.fuel < SpaceBattle.maxFuel) pull(point.set(SpaceBattle.iceX, 0f, SpaceBattle.iceZ), battle.player.pos, iceTint, delta);
        if(alive && battle.nearArtifact() && battle.player.health < battle.player.kind.health) pull(point.setZero(), battle.player.pos, playerRim, delta);

        for(int i = count(16f, delta); i > 0; i--){
            point.setToRandomDirection().scl(SpaceBattle.artifactRadius * Mathf.random(0.6f, 1.4f));
            Particle p = fx.add(Fx3D.glow, point, artifactRim, Mathf.random(1f, 2.2f), 0.16f, 0.02f);
            p.vel.set(-point.z, Mathf.range(1.5f), point.x).scl(0.45f);
        }
        for(int i = count(40f, delta); i > 0; i--){
            float angle = Mathf.random(360f), radius = SpaceBattle.portalRadius * Mathf.random(0.95f, 1.15f);
            point.set(Mathf.cosDeg(angle) * radius, Mathf.sinDeg(angle) * radius, SpaceBattle.portalZ);
            Particle p = fx.add(Fx3D.glow, point, StarPortal.light, Mathf.random(0.6f, 1.2f), 0.2f, 0.03f);
            //drawn into the swirl
            p.vel.set(-point.y - point.x * 0.6f, point.x - point.y * 0.6f, Mathf.range(2f)).scl(0.9f);
            p.stretch = 0.08f;
        }
        if(battle.storm()){
            for(int i = count(150f, delta); i > 0; i--){
                point.setToRandomDirection().scl(Mathf.random(10f, 45f)).add(focus).add(sunDir, 35f);
                Particle p = fx.add(Fx3D.glow, point, flame, 0.9f, 0.08f, 0.05f);
                p.vel.set(sunDir).scl(-Mathf.random(60f, 100f));
                p.stretch = 0.06f;
                p.alpha = 0.7f;
            }
        }
    }

    private void pull(Vec3 from, Vec3 to, Color color, float delta){
        for(int i = count(40f, delta); i > 0; i--){
            base.setToRandomDirection().scl(5f).add(from);
            Particle p = fx.add(Fx3D.glow, base, color, 0.8f, 0.3f, 0.06f);
            p.vel.set(to).sub(base).scl(1.25f);
            p.stretch = 0.05f;
        }
    }

    private int count(float perSecond, float delta){
        float amount = perSecond * delta * (max ? 1f : 0.3f);
        return (int)amount + (Mathf.chance(amount % 1f) ? 1 : 0);
    }

    private Vec3 tail(Ship target, Vec3 out){
        return SpaceBattle.turn(out.set(0f, 0f, target.size() * 0.46f), target.yaw).add(target.pos);
    }

    private void exhaust(Ship target, Color color, float delta){
        float power = Mathf.clamp(target.vel.len() / 18f);
        if(target.age < 0.9f && target.kind != Kind.oct) return;
        float size = target.size();
        for(int i = count(26f * power + 4f, delta); i > 0; i--){
            Particle p = fx.add(Fx3D.glow, tail(target, point), color, Mathf.random(0.25f, 0.6f), size * 0.075f, size * 0.015f);
            SpaceBattle.turn(p.vel.set(Mathf.range(1.2f), Mathf.range(1.2f), size * (0.5f + power)), target.yaw).add(target.vel, 0.4f);
            p.alpha = 0.55f;
        }
    }

    /** Smoke and sparks of a hull that will not last long. */
    private void damage(Ship target, float delta){
        float left = target.health / target.kind.health;
        if(left > 0.4f) return;
        float size = target.size();
        for(int i = count(14f, delta); i > 0; i--){
            point.set(target.pos).add(Mathf.range(size * 0.25f), size * 0.1f, Mathf.range(size * 0.25f));
            Particle p = fx.add(Fx3D.smoke, point, soot, Mathf.random(0.9f, 1.8f), size * 0.06f, size * 0.22f);
            p.vel.set(Mathf.range(0.5f), 1.4f, Mathf.range(0.5f));
            p.spin = Mathf.range(60f);
            p.solid = 1f;
            p.alpha = 0.6f;
            if(Mathf.chance(0.3f)) sparks(point, flame, 4, 6f);
        }
    }

    private void drawShadowMap(SpaceBattle battle){
        if(shadowMap == null){
            shadowMap = new FrameBuffer(Format.rgba8888, shadowSize, shadowSize, true);
            shadowMap.getTexture().setFilter(TextureFilter.nearest);
        }
        point.set(battle.player.pos);
        view.setToLookAt(base.set(Model3D.lightDir).scl(60f).add(point), point, Vec3.Y);
        scene.shadowProj.setToOrtho(-shadowRange, shadowRange, -shadowRange, shadowRange, 1f, 110f).mul(view);

        shadowMap.begin(Color.white);
        Gl.clear(Gl.depthBufferBit);
        hullTransform(battle.player);
        Models3D.sprite("oct").renderShadow(scene.shadowProj, ship);
        for(Turret turret : battle.turrets){
            turretTransform(battle, turret).renderShadow(scene.shadowProj, part);
        }
        for(Ship enemy : battle.enemies){
            if(enemy.pos.dst(battle.player.pos) > shadowRange * 1.5f) continue;
            enemyTransform(enemy).renderShadow(scene.shadowProj, ship);
        }
        for(Rock rock : battle.rocks){
            //anything between the light and the player counts, however far
            if(!SpaceBattle.crosses(base, point, rock.pos.x, rock.pos.y, rock.pos.z, rock.radius + shadowRange)) continue;
            rockTransform(battle, rock);
            Models3D.plain("rock-low", Surface.rock).renderShadow(scene.shadowProj, ship);
        }
        shadowMap.end();
        scene.shadowMap = shadowMap.getTexture();
    }

    /** Skybox, nebula and the sun flare: all infinitely far, so drawn from the origin. */
    private void drawSky(SpaceBattle battle, PlanetRenderer planets){
        base.set(cam.position);
        cam.position.setZero();
        cam.update();
        Gl.disable(Gl.depthTest);
        Gl.depthMask(false);
        planets.skybox.render(cam.combined);

        fx.begin(cam);
        for(int i = 0; i < (max ? 14 : 5); i++){
            float angle = i * 137.5f, height = Mathf.randomSeedRange(i * 17L + 5, 0.45f);
            point.set(Mathf.cosDeg(angle), height, Mathf.sinDeg(angle)).nor().scl(250f);
            fx.face(normal.set(point).nor());
            fx.sprite(Fx3D.smoke, point, Mathf.randomSeed(i * 13L + 1, 80f, 150f), i * 71f + battle.time * 0.25f, nebula[i % nebula.length], 0.34f, 0f);
        }

        float pulse = 1f + Mathf.absin(Time.globalTime, 5f, 0.08f) * storm;
        point.set(sunDir).scl(250f);
        fx.face(sunDir);
        fx.sprite(Fx3D.glow, point, (150f + storm * 190f) * pulse, sun, 0.55f + storm * 0.35f);
        fx.sprite(Fx3D.glow, point, (46f + storm * 22f) * pulse, color.set(sun).lerp(Color.white, 0.4f + storm * 0.4f), 1f);
        fx.sprite(Fx3D.glow, point, 26f * pulse, Color.white, 1f);
        fx.sprite(Fx3D.star, point, (120f + storm * 120f) * pulse, battle.time * 0.6f, flame, 0.6f + storm * 0.4f, 0f);
        fx.end();

        cam.position.set(base);
        cam.update();
        Gl.enable(Gl.depthTest);
        Gl.depthMask(true);

        //for the lens flare: ahead of the camera and not behind a rock
        point.set(sunDir).scl(250f).add(cam.position);
        boolean visible = cam.direction.dot(sunDir) > 0f;
        for(Rock rock : battle.rocks){
            visible &= !SpaceBattle.crosses(cam.position, point, rock.pos.x, rock.pos.y, rock.pos.z, rock.radius);
        }
        cam.project(point);
        sunScreen.set(point.x, point.y);
        visible &= point.x > -50f && point.y > -50f && point.x < cam.width + 50f && point.y < cam.height + 50f;
        sunVisible = Mathf.lerp(sunVisible, visible ? 1f : 0f, Mathf.clamp(Core.graphics.getDeltaTime() * 8f));
    }

    private void drawScenery(SpaceBattle battle){
        //the ruin lies flat below the arena as a landmark that tells up from down
        ship.setToTranslation(0f, -95f, 0f).rotate(Vec3.Y, battle.time * 0.8f).rotate(Vec3.X, -90f).scale(210f, 210f, 210f);
        Models3D.plain("ruin").render(cam, ship, ruinTint, 0f, ruinRim, 0f);

        float size = SpaceBattle.artifactRadius * 2f;
        ship.setToTranslation(0f, Mathf.sin(battle.time, 1f, 0.5f), 0f).rotate(Vec3.Y, battle.time * 14f).scale(size, size, size);
        Models3D.plain("artifact", Surface.relic).render(cam, ship, artifactTint, 0f, artifactRim, 0.6f + Mathf.absin(battle.time, 0.5f, 0.4f));

        for(Rock rock : battle.rocks){
            if(!hides(battle, rock)) drawRock(battle, rock, 1f);
        }
        size = SpaceBattle.iceRadius * 2f;
        ship.setToTranslation(SpaceBattle.iceX, 0f, SpaceBattle.iceZ).rotate(Vec3.Y, battle.time * 3f).scale(size, size, size);
        ice().render(cam, ship, iceTint, 0f, iceRim, 0f);
    }

    /** @return whether an asteroid stands between the camera and the Oct; those are drawn see-through. */
    private boolean hides(SpaceBattle battle, Rock rock){
        return SpaceBattle.crosses(cam.position, battle.player.pos, rock.pos.x, rock.pos.y, rock.pos.z, rock.radius + 2f);
    }

    private void rockTransform(SpaceBattle battle, Rock rock){
        float size = rock.radius * 2f;
        ship.setToTranslation(rock.pos).rotate(rock.axis, battle.time * rock.spin).scale(size, size, size);
    }

    private void drawRock(SpaceBattle battle, Rock rock, float alpha){
        rockTransform(battle, rock);
        boolean near = max && rock.pos.dst(cam.position) < rock.radius * 14f;
        Models3D.plain(near ? "rock" : "rock-low", Surface.rock).render(cam, ship, color.set(rockTint).a(alpha), 0f, rockRim, 0f);
    }

    private void hullTransform(Ship player){
        float size = player.kind.size;
        ship.setToTranslation(player.pos).rotate(Vec3.Y, player.yaw).rotate(Vec3.Z, player.roll).scale(size, size, size);
    }

    /** Seats a turret on the hull that {@link #hullTransform} placed. */
    private Model3D turretTransform(SpaceBattle battle, Turret turret){
        Model3D model = Models3D.sprite(turret.gun.name());
        float scale = turret.gun.size * 0.8f;
        part.set(ship).translate(turret.x, Models3D.sprite("oct").topAt(turret.x, turret.z) + model.extent.y * scale * 0.7f, turret.z)
            .rotate(Vec3.Y, turret.yaw - battle.player.yaw).scale(scale, scale, scale);
        return model;
    }

    private void dominantColors(int rgb, float rimAlpha){
        if(rgb < 0){
            mpTint.set(Color.white);
            mpRim.set(playerRim);
            return;
        }
        float r = PlayerColors.red(rgb), g = PlayerColors.green(rgb), b = PlayerColors.blue(rgb);
        mpTint.set(Color.white).lerp(r, g, b, 1f, 0.72f);
        mpRim.set(r, g, b, rimAlpha);
    }

    private void drawPlayer(SpaceBattle battle){
        Ship player = battle.player;
        hullTransform(player);
        float flash = battle.shield > 0f ? 0f : player.flash * 0.3f, glow = 1f + Mathf.absin(battle.time, 0.7f, 0.25f);
        dominantColors(battle.localColor, 0.55f);
        Color tint = battle.localColor < 0 ? Color.white : mpTint, rim = battle.localColor < 0 ? playerRim : mpRim;
        Models3D.sprite("oct").render(cam, ship, tint, flash, rim, glow);
        for(Turret turret : battle.turrets){
            turretTransform(battle, turret).render(cam, part, tint, flash, rim, 1f);
        }
    }

    private void drawRemoteOct(RemoteOct oct, SpaceBattle battle){
        float size = Kind.oct.size;
        ship.setToTranslation(oct.pos).rotate(Vec3.Y, oct.yaw).rotate(Vec3.Z, oct.roll).scale(size, size, size);
        dominantColors(oct.color, 0.5f);
        float glow = 0.6f + Mathf.absin(battle.time * 0.6f, 0.8f, 0.15f);
        Models3D.sprite("oct").render(cam, ship, mpTint, 0f, mpRim, glow);
    }

    private Model3D enemyTransform(Ship enemy){
        boolean boss = enemy.kind == Kind.brood;
        float size = enemy.size();
        ship.setToTranslation(enemy.pos).rotate(Vec3.Y, enemy.yaw)
            // The source Brood hull has a baked 16.9 degree bank. Level the boss deck.
            .rotate(Vec3.Z, enemy.arachnus == null ? enemy.roll : -16.9f).scale(size, size, size);
        return Models3D.sprite(boss ? "oct-brood" : enemy.zenith ? "zenith-brood" : "flare-brood");
    }

    private void drawEnemy(Ship enemy){
        boolean boss = enemy.kind == Kind.brood;
        //materialises out of embers on arrival
        float missing = Mathf.clamp(1f - enemy.age / (boss ? 1.6f : 0.9f));
        enemyTransform(enemy).render(cam, ship, Color.white, enemy.flash * 0.3f, enemyRim, 0.08f, missing);
        if(enemy.arachnus != null) arachnus.draw(enemy, missing);
    }

    private void drawShards(float delta){
        for(Shard shard : shards){
            shard.time += delta;
            shard.pos.add(shard.vel, delta);
            shard.vel.scl(1f - 0.35f * delta);
            shard.angle += shard.spin * delta;
            float size = shard.size * Mathf.clamp((shard.life - shard.time) * 2f);
            ship.setToTranslation(shard.pos).rotate(shard.axis, shard.angle).scale(size, size, size);
            Models3D.plain("shard").render(cam, ship, shard.tint, 0f, color.set(flame).a(Mathf.clamp(1f - shard.time)), 0f);
            if(shard.time < 1.2f && count(20f, delta) > 0){
                fx.add(Fx3D.smoke, shard.pos, flame, 0.5f, shard.size * 0.8f, shard.size * 0.2f).alpha = 0.5f;
            }
        }
        shards.removeAll(s -> s.time >= s.life);
    }

    /** Guides, engines, shots, beams, explosions and particles. */
    private void drawEffects(SpaceBattle battle){
        fx.begin(cam);

        fx.circle(0f, 0f, 0f, SpaceBattle.arenaRadius, 96, 0.3f, guide, 0.28f);
        fx.circle(0f, 0f, 0f, SpaceBattle.artifactRange, 56, 0.22f, artifactRim, battle.nearArtifact() ? 0.8f : 0.25f);
        fx.circle(SpaceBattle.iceX, 0f, SpaceBattle.iceZ, SpaceBattle.iceRange, 56, 0.22f, iceRim, battle.nearIce() ? 0.8f : 0.25f);

        //heart of the artifact and mouth of the portal
        float beat = Mathf.absin(battle.time, 0.5f, 0.25f);
        fx.sprite(Fx3D.glow, point.setZero(), 4.5f + beat * 3f, artifactRim, 0.6f);
        fx.sprite(Fx3D.star, point.setZero(), 7f + beat * 5f, battle.time * 25f, artifactRim, 0.5f, 0f);
        for(int i = 0; i < 3; i++){
            float f = (battle.time * 0.45f + i / 3f) % 1f;
            fx.disc(Fx3D.wave, point.set(0f, 0f, SpaceBattle.portalZ), Vec3.Z, SpaceBattle.portalRadius * (1.15f - f), StarPortal.light, f * (1f - f) * 2.2f * portalAlpha);
        }
        fx.sprite(Fx3D.glow, point.set(0f, 0f, SpaceBattle.portalZ), 11f, StarPortal.deep, 0.5f * portalAlpha);

        if(battle.state != State.lost){
            altitude(battle.player, playerRim, 0.5f);
            engine(battle, battle.player, guide, battle.boosting() ? 1.8f : 1f);
        }
        for(Ship enemy : battle.enemies){
            if(enemy.arachnus != null) arachnus.beams(fx, battle, enemy.arachnus);
            altitude(enemy, enemyRim, 0.4f);
            if(enemy.age > 0.9f) engine(battle, enemy, enemyRim, 1f);
        }

        for(Shot shot : battle.shots){
            point.set(shot.pos).sub(base.set(shot.vel).setLength(shot.missile ? 3.4f : 3f));
            fx.beam(point, shot.pos, shot.size * 1.3f, shot.color, 0f, 1f);
            fx.beam(point, shot.pos, shot.size * 0.5f, Color.white, 0f, 0.9f);
            fx.sprite(Fx3D.glow, shot.pos, shot.size * (shot.missile ? 3.2f : 2.2f), shot.color, 0.9f);
        }

        for(Effect effect : battle.effects){
            float out = 1f - effect.fin();
            if(effect.beam){
                fx.beam(effect.from, effect.to, effect.size * 3.6f * out, effect.color, out * 0.7f, out * 0.7f);
                fx.beam(effect.from, effect.to, effect.size * 1.2f * out, Color.white, out, out);
                if(effect.size > 0.3f){
                    int seed = (int)(battle.time * 24f) * 1000;
                    fx.lightning(effect.from, effect.to, 1.1f, 0.22f, effect.color, out, seed);
                    fx.lightning(effect.from, effect.to, 1.7f, 0.14f, Color.white, out * 0.7f, seed + 500);
                }
                fx.sprite(Fx3D.glow, effect.to, effect.size * 6f * out, effect.color, out);
            }else{
                fx.sprite(Fx3D.glow, effect.from, effect.size * (0.8f + effect.fin() * 0.8f), effect.color, out);
                fx.sprite(Fx3D.glow, effect.from, effect.size * 0.7f * out, Color.white, out);
            }
        }

        fx.drawParticles();
        fx.end();
    }

    /** Stem down to the arena's middle plane, so height can be read at a glance. */
    private void altitude(Ship target, Color color, float alpha){
        fx.beam(base.set(target.pos.x, 0f, target.pos.z), target.pos, 0.1f, color, alpha, alpha * 0.3f);
        fx.circle(target.pos.x, 0f, target.pos.z, target.radius() * 0.5f, 20, 0.12f, color, alpha);
    }

    private void engine(SpaceBattle battle, Ship target, Color color, float boost){
        float power = Mathf.clamp(target.vel.len() / 14f), size = target.size();
        float flicker = 0.88f + Mathf.absin(battle.time * 60f, 2.3f, 0.24f);
        tail(target, point);
        SpaceBattle.turn(base.set(0f, 0f, size * (0.18f + power * 0.42f) * boost * flicker), target.yaw).add(point);
        fx.beam(base, point, size * 0.11f, color, 0f, 0.9f);
        fx.beam(base, point, size * 0.05f, Color.white, 0f, 0.9f);
        fx.sprite(Fx3D.glow, point, size * (0.13f + power * 0.1f) * flicker * Math.min(boost, 1.4f), color, 0.9f);
        fx.sprite(Fx3D.star, point, size * (0.12f + power * 0.22f) * flicker * boost, color, 0.35f * power);
    }

    private void drawShield(SpaceBattle battle, float delta){
        shieldFx = Math.max(0f, shieldFx - delta * 1.5f);
        if(shieldFx <= 0f || battle.state == State.lost) return;
        Ship player = battle.player;
        float size = player.kind.size * 1.28f;
        ship.setToTranslation(player.pos).scale(size, size * 0.55f, size);

        Gl.enable(Gl.blend);
        Gl.blendFunc(Gl.one, Gl.one);
        Gl.depthMask(false);
        Gl.disable(Gl.cullFace);
        shieldShader.bind();
        shieldShader.setUniformf("u_campos", cam.position);
        shieldShader.setUniformf("u_center", player.pos);
        shieldShader.setUniformf("u_hit", hitDir);
        shieldShader.setUniformf("u_color", shieldTint.r, shieldTint.g, shieldTint.b);
        shieldShader.setUniformf("u_fin", 1f - shieldFx);
        shieldShader.setUniformf("u_power", shieldPower);
        Models3D.plain("sphere").render(shieldShader, cam, ship);
        Gl.depthMask(true);
        Gl.enable(Gl.cullFace);
        Gl.disable(Gl.blend);
    }

    /** Glow texture for the lens flare drawn over the frame. */
    public TextureRegion flare(){
        return new TextureRegion(fx.texture(), 0, 0, 256, 256);
    }
}

package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.actions.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.content.Blocks;
import orbital.core.GameState.State;
import orbital.game.Gamemode;
import orbital.game.Rules;
import orbital.game.Team;
import orbital.game.moba.*;
import orbital.game.moba.MobaMatch.*;
import orbital.gen.Icon;
import orbital.graphics.Pal;
import orbital.input.CameraGestures;
import orbital.type.UnitType;
import orbital.world.blocks.units.RepairTurret;
import orbital.ui.*;
import java.util.ArrayDeque;
import java.util.Iterator;
import static orbital.Vars.*;

/**
 * HUD and controls of the 5v5 MOBA mode over the real 2D sector of the game: the match runs in
 * the world through {@link MobaRuntime} (real 2D units and blocks, the game renderer and camera),
 * and this dialog draws only the match HUD on top of it.
 *
 * <p>HUD layout: minimap and allied roster at the top left, kills and timer at the top center,
 * gold and K/D/A with the pause and exit buttons at the top right, a virtual joystick and the
 * followed champion's health bar at the bottom left, and the attack/skill cluster with the
 * recall, regen and spell buttons at the bottom right.</p>
 *
 * <p>Controls: the joystick or WASD/the arrow keys pan the camera (or move the player's
 * champion), the minimap jumps to a point, the mouse wheel zooms, C cycles the followed champion
 * and F toggles following. Skill buttons cast the followed champion's abilities.</p>
 */
public class MobaDialog extends BaseDialog{
    private static final Color barBlue = Color.valueOf("4fa3ff"), barRed = Color.valueOf("ff5a4a");
    private static final Color barNeutral = Color.valueOf("c9b458"), barMonster = Color.valueOf("d06bff");
    private static final Color barShield = Color.valueOf("84f4c8");

    // HUD palette
    private static final Color hudBlue = Color.valueOf("2f8fff"), hudRed = Color.valueOf("ff4b3e");
    private static final Color hudGold = Color.valueOf("ffc84a"), hudGreen = Color.valueOf("4de08a");
    private static final Color hudCyan = Color.valueOf("66d9ff"), hudPurple = Color.valueOf("c979ff");
    private static final Color hudWhite = new Color(1f, 1f, 1f, 1f);
    private static final Color hudDark = Color.valueOf("070b12"), hudPanel = Color.valueOf("0f1622");
    private static final Color hudGray = Color.valueOf("9fb0c8");
    private static final Color[] abilityTint = {
        Color.valueOf("45b7ff"), Color.valueOf("ffb35c"), Color.valueOf("55e094"), Color.valueOf("c979ff")
    };
    private static final float feedLife = 4.2f;

    private static boolean open;
    /** Set on hide(): the HUD must not act (or pause the menu state) while it fades out. */
    private boolean closing;

    private final Vec2 screen = new Vec2(), screen2 = new Vec2();
    /** Repair turret sprites of the nexus, loaded once: base and rotating top. */
    private TextureRegion[] repairIcons;
    private MobaMatch match;
    private float endTime;
    private int followedSlot;
    private int playerSlot = -1;
    private Champion controlled;
    private int playerTeam;
    private MobaRoom room;
    private float lastX, lastY;
    /** Camera zoom of the menu session, restored when the MOBA sector closes. */
    private float savedScale;
    /** Default HUD visibility, restored when the MOBA sector closes. */
    private boolean savedHud = true;
    /** Whether we already paused the game state (pause button or a dialog over the HUD). */
    private boolean pauseApplied;

    private boolean submit(MobaCommand cmd){
        if(room == null) return MobaControl.submit(match, controlled, cmd);
        if(cmd.action == MobaCommand.Action.move){
            if(cmd.x == lastX && cmd.y == lastY) return true;
            if(!room.command(cmd)) return false;
            lastX = cmd.x;
            lastY = cmd.y;
            return true;
        }
        return room.command(cmd);
    }
    private final MobaAim aim = new MobaAim();
    private boolean follow = true, paused;
    /** Joystick axis in [-1, 1]: x right, y up. */
    private float joyX, joyY;

    /** Minimap terrain texture, built once from the map tiles and shared across HUD rebuilds. */
    private Texture minimapTex;
    private TextureRegion minimapRegion;
    private MobaHud hud;

    private static final class FeedLine{
        String text;
        float life;
    }

    private final ArrayDeque<FeedLine> recentFeed = new ArrayDeque<>();
    private int feedSeen;

    public MobaDialog(){
        super("", hudStyle());

        addListener(new InputListener(){
            @Override
            public boolean keyDown(InputEvent event, KeyCode key){
                if(key == KeyCode.escape || key == KeyCode.back){
                    //handled after this event, so closing does not also reach the scene behind
                    Core.app.post(MobaDialog.this::hide);
                    return true;
                }
                return isCameraKey(key);
            }

            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY){
                renderer.scaleCamera(amountY);
                return true;
            }
        });
        hidden(() -> {
            closing = true;
            open = false;
            if(room != null){
                orbital.net.MobaEos.leave();
                room = null;
            }
            MobaRuntime.stop();
            paused = false;
            pauseApplied = false;
            if(ui != null && ui.hudfrag != null) ui.hudfrag.shown = savedHud;
            if(renderer != null && savedScale > 0f) renderer.setScale(savedScale);
            if(minimapTex != null){
                minimapTex.dispose();
                minimapTex = null;
                minimapRegion = null;
            }
            hud = null;
            if(state != null && state.isGame()) logic.reset();
            if(mobile) platform.endForceLandscape();
        });
        onResize(() -> {
            if(isShown()) build();
        });
    }

    /** Dialog style of the HUD layer: no backdrop and no window, the 2D world shows through. */
    private static DialogStyle hudStyle(){
        DialogStyle style = new DialogStyle();
        style.background = null;
        style.stageBackground = null;
        style.titleFont = Fonts.def;
        style.titleFontColor = Pal.accent;
        return style;
    }

    private static boolean isCameraKey(KeyCode key){
        return switch(key){
            case w, a, s, d, c, f, b, g, v, num1, num2, num3, num4, up, down, left, right, space -> true;
            default -> false;
        };
    }

    /** @return whether a MOBA scene is on screen. */
    public static boolean isOpen(){
        return open;
    }

    /** The running match. */
    public MobaMatch match(){
        return match;
    }

    /** Opens the sector and starts a fresh match. */
    public void open(){
        MobaPlayerDialogs.choose(slot -> {
            playerSlot = slot;
            playerTeam = 0;
            startSector();
        }, () -> MobaLobbyDialog.open(session -> {
            room = session;
            int seat = room.game.seat(orbital.net.EosBridge.nativeGetLocalPuid());
            playerTeam = seat / 5;
            playerSlot = seat % 5;
            startSector();
        }));
    }

    /** Loads the MOBA map as a real 2D sector and shows the HUD over it. */
    private void startSector(){
        closing = false;
        MobaRuntime.install();
        MobaMatch m = room == null ? MobaMode.newMatch(System.nanoTime()) : room.game.match;
        configure(m);
        MobaRuntime.expect(m, room);
        savedScale = renderer.getScale();
        savedHud = ui.hudfrag.shown;
        ui.hudfrag.shown = false;
        ui.minimapfrag.hide();
        control.playMap(MobaMode.map(), Gamemode.moba.apply(new Rules()), false, false);
        open = true;
        if(mobile) platform.beginForceLandscape();
        ensureMinimap();
        build();
        //no fade: the HUD is a transparent layer over the world
        show(Core.scene, Actions.sequence());
        color.a = 1f;
    }

    /** Marks the player's champion as human-controlled (bots drive every other champion). */
    private void configure(MobaMatch m){
        if(room == null && playerSlot >= 0){
            Champion c = m.champion(playerTeam, playerSlot);
            if(c != null){
                c.human = true;
                c.jungling = false;
            }
        }
    }

    private void restart(){
        MobaMatch m = MobaMode.newMatch(System.nanoTime());
        configure(m);
        MobaRuntime.begin(m, room);
        bind(m);
    }

    /** Attaches the HUD to the match that the world runtime is running. */
    private void bind(MobaMatch m){
        match = m;
        aim.clear();
        endTime = 0f;
        followedSlot = Math.max(0, playerSlot);
        controlled = playerSlot < 0 ? null : m.champion(playerTeam, playerSlot);
        follow = true;
        paused = false;
        joyX = joyY = 0f;
        recentFeed.clear();
        feedSeen = 0;
        snapToChampion(1f);
    }

    private void build(){
        clearChildren();
        margin(0f);
        hud = new MobaHud();
        stack(hud, new Table(this::buildResult)).grow();
    }

    private void ensureMinimap(){
        if(minimapTex != null) return;
        MobaMap map = MobaMap.standard();
        int res = 192;
        Color lane = Color.valueOf("5d636e"), jungle = Color.valueOf("243d2c");
        Color baseBlue = Color.valueOf("21426e"), baseRed = Color.valueOf("6b2a27"), wall = Color.valueOf("0b0f16");
        Color baseBlueDeep = Color.valueOf("1a3358"), baseRedDeep = Color.valueOf("55201e");
        float[] b = MobaMap.corePos(0), r = MobaMap.corePos(1);
        Pixmap pix = new Pixmap(res, res);
        for(int py = 0; py < res; py++){
            for(int px = 0; px < res; px++){
                float tx = (px + 0.5f) / res * MobaMap.size;
                float ty = (1f - (py + 0.5f) / res) * MobaMap.size;
                int ix = Mathf.clamp((int)tx, 0, MobaMap.size - 1), iy = Mathf.clamp((int)ty, 0, MobaMap.size - 1);
                MobaMap.Tile kind = map.tileAt(ix, iy);
                Color c;
                if(kind == MobaMap.Tile.lane){
                    c = lane;
                }else if(kind == MobaMap.Tile.jungle){
                    c = jungle;
                }else if(kind == MobaMap.Tile.base){
                    boolean blue = Math.hypot(tx - b[0], ty - b[1]) <= Math.hypot(tx - r[0], ty - r[1]);
                    c = blue ? (Math.hypot(tx - b[0], ty - b[1]) < MobaMap.baseRadius * 0.55f ? baseBlueDeep : baseBlue)
                        : (Math.hypot(tx - r[0], ty - r[1]) < MobaMap.baseRadius * 0.55f ? baseRedDeep : baseRed);
                }else{
                    c = wall;
                }
                pix.set(px, py, c);
            }
        }
        minimapTex = new Texture(pix);
        minimapTex.setFilter(Texture.TextureFilter.linear);
        pix.dispose();
        minimapRegion = new TextureRegion(minimapTex);
    }

    // ---- frame ---------------------------------------------------------------------------------

    @Override
    public void act(float delta){
        super.act(delta);
        //the dialog fades out for a few frames after hide(): never touch the game state then
        if(closing || !isShown()) return;
        if(match == null){
            //the sector loads a few ticks after playMap(); adopt the match the runtime begins
            MobaMatch live = MobaRuntime.match();
            if(live != null && MobaRuntime.active()) bind(live);
            return;
        }
        if(room != null){
            if(room.game == null) return;
            if(room.game.match != match){
                MobaRuntime.begin(room.game.match, room);
                bind(room.game.match);
            }
        }
        boolean modal = Core.scene.getDialog() != this;
        applyPause(modal);
        float seconds = Math.min(Core.graphics.getDeltaTime(), 0.1f);
        if(!modal) readCamera(seconds);
        else submit(MobaCommand.move(0, 0));
        updateFeed(paused || match.over ? 0f : seconds);
        if(match.over) endTime += seconds;
    }

    /** Pauses the world (and the match runtime) while the pause button or a sub-dialog is open. */
    private void applyPause(boolean modal){
        boolean should = paused || modal;
        if(should == pauseApplied) return;
        pauseApplied = should;
        if(should){
            if(!state.isPaused()) state.set(State.paused);
        }else if(state.isPaused()){
            state.set(State.playing);
        }
    }

    private void updateFeed(float dt){
        if(feedSeen > match.feed.size()) feedSeen = 0;
        while(feedSeen < match.feed.size()){
            FeedLine line = new FeedLine();
            line.text = match.feed.get(feedSeen++);
            line.life = feedLife;
            recentFeed.addLast(line);
        }
        if(dt > 0f){
            for(Iterator<FeedLine> it = recentFeed.iterator(); it.hasNext();){
                FeedLine line = it.next();
                line.life -= dt;
                if(line.life <= 0f) it.remove();
            }
        }
        while(recentFeed.size() > 3) recentFeed.removeFirst();
    }

    private void readCamera(float seconds){
        float mx = (down(KeyCode.d) || down(KeyCode.right) ? 1f : 0f) - (down(KeyCode.a) || down(KeyCode.left) ? 1f : 0f) + joyX;
        float my = (down(KeyCode.w) || down(KeyCode.up) ? 1f : 0f) - (down(KeyCode.s) || down(KeyCode.down) ? 1f : 0f) + joyY;
        mx = Mathf.clamp(mx, -1f, 1f);
        my = Mathf.clamp(my, -1f, 1f);
        if(controlled != null){
            if(!paused && !match.over && controlled.alive){
                submit(MobaCommand.move(mx, my));
                if(Core.input.keyDown(KeyCode.space)) action(MobaCommand.Action.attack, 0);
                if(Core.input.keyTap(KeyCode.num1)) action(MobaCommand.Action.cast, 0);
                if(Core.input.keyTap(KeyCode.num2)) action(MobaCommand.Action.cast, 1);
                if(Core.input.keyTap(KeyCode.num3)) action(MobaCommand.Action.cast, 2);
                if(Core.input.keyTap(KeyCode.num4)) action(MobaCommand.Action.cast, 3);
                if(Core.input.keyTap(KeyCode.b)) action(MobaCommand.Action.recall, 0);
                if(Core.input.keyTap(KeyCode.g)) action(MobaCommand.Action.regen, 0);
                if(Core.input.keyTap(KeyCode.v)) submit(MobaCommand.spell(mx, my));
            }
        }else if(mx != 0f || my != 0f){
            follow = false;
            float speed = Core.camera.width * 0.9f * seconds;
            Core.camera.position.x += mx * speed;
            Core.camera.position.y += my * speed;
        }
        if(controlled == null && Core.input.keyTap(KeyCode.c)){
            followedSlot = (followedSlot + 1) % 5;
            follow = true;
        }
        if(Core.input.keyTap(KeyCode.f)) follow = !follow;
        if(follow) snapToChampion(Mathf.clamp(seconds * 6f, 0f, 1f));
        clampCamera();
    }

    private static boolean down(KeyCode key){
        return Core.input.keyDown(key);
    }

    private void snapToChampion(float k){
        if(match == null) return;
        Champion c = match.champion(playerTeam, followedSlot);
        float tx = MobaRuntime.worldX(c), ty = MobaRuntime.worldY(c);
        Core.camera.position.x += (tx - Core.camera.position.x) * k;
        Core.camera.position.y += (ty - Core.camera.position.y) * k;
    }

    private void clampCamera(){
        Core.camera.position.x = CameraGestures.clampAxis(Core.camera.position.x, Core.camera.width, world.unitWidth());
        Core.camera.position.y = CameraGestures.clampAxis(Core.camera.position.y, Core.camera.height, world.unitHeight());
    }

    private void action(MobaCommand.Action action, int index){
        if(!paused && controlled != null) submit(MobaCommand.use(action, index, aim.id()));
    }

    // ---- result panel --------------------------------------------------------------------------

    private void buildResult(Table t){
        t.touchable = Touchable.childrenOnly;
        t.visible(() -> match != null && match.over && endTime > 0.8f);
        t.table(Styles.black8, panel -> {
            panel.margin(18f);
            panel.label(() -> match.winner == 0 ? Core.bundle.get("moba.blue.wins") : match.winner == 1 ? Core.bundle.get("moba.red.wins") : Core.bundle.get("moba.draw"))
                .style(Styles.outlineLabel).fontScale(1.4f).row();
            panel.label(() -> {
                int sec = (int)match.time;
                return String.format("%02d:%02d", sec / 60, sec % 60) + "   "
                    + Core.bundle.format("moba.result", match.towersDestroyed(1), match.towersDestroyed(0), totalKills(0), totalKills(1));
            }).pad(10f).row();
            panel.table(buttons -> {
                buttons.defaults().size(170f, 56f).pad(4f);
                if(room == null) buttons.button("@moba.again", Icon.refresh, () -> {
                    restart();
                    build();
                });
                if(Core.graphics.isPortrait()) buttons.row();
                buttons.button("@back", Icon.left, this::hide);
            });
        });
    }

    private int totalKills(int team){
        int n = 0;
        for(Champion c : match.champions) if(c.team == team) n += c.kills;
        return n;
    }

    // ---- HUD -----------------------------------------------------------------------------------

    /**
     * Match HUD drawn in screen pixels: minimap, team roster, scoreboard, gold/KDA,
     * joystick, health panel, attack and skill cluster. Handles its own touches (multi-touch:
     * joystick and skills can be used at the same time). Also draws the overlay that lives in
     * the world: shots in flight, health bars and the aim marker.
     */
    private class MobaHud extends Element{
        private final Mat oldTransform = new Mat(), identity = new Mat();
        private final GlyphLayout glyphs = new GlyphLayout();
        private final Color lineColor = new Color();
        private final float[] pressAt = new float[32];
        private final float[] skillCx = new float[4], skillCy = new float[4];
        private final float[] miniCx = new float[5], miniCy = new float[5];
        private final int[] pointerMode = new int[8], pointerPending = new int[8];
        private int joyPointer = -1, mapPointer = -1;
        private float knobX, knobY;

        // layout, in screen pixels
        private float W, H, u;
        private float mapX, mapY, mapInnerX, mapInnerY, mapSize, mapInnerSize;
        private float rosterX, rosterW, rosterH, rosterTop;
        private float joyCx, joyCy, joyR;
        private float panelX, panelY, panelW, panelH;
        private float atkCx, atkCy, atkR, skillR, miniR;
        private float exitCx, exitCy, pauseCx, pauseCy, topBtnR;
        private float goldX, goldY, goldW, goldH;
        private float scoreY, scoreH, scoreCenterHalf, scoreWing;
        private float enemyStartX, enemyY, enemyR;

        MobaHud(){
            touchable = Touchable.enabled;
            java.util.Arrays.fill(pressAt, -99f);
            java.util.Arrays.fill(pointerPending, -1);
            addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    return onTouchDown(x, y, pointer);
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    onTouchDragged(x, y, pointer);
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    onTouchUp(x, y, pointer);
                }
            });
        }

        private void updateLayout(){
            W = Core.graphics.getWidth();
            H = Core.graphics.getHeight();
            u = H / 100f;

            mapSize = 23f * u;
            mapX = 2.4f * u;
            mapY = H - 2.4f * u - mapSize;
            float inset = 0.75f * u;
            mapInnerX = mapX + inset;
            mapInnerY = mapY + inset;
            mapInnerSize = mapSize - inset * 2f;

            rosterX = mapX;
            rosterW = mapSize;
            rosterH = 3.5f * u;
            rosterTop = mapY - 0.9f * u;

            joyR = 7.4f * u;
            joyCx = 2.6f * u + joyR;
            joyCy = 2.6f * u + joyR + 1.0f * u;

            panelX = 2.4f * u;
            panelY = joyCy + joyR + 1.5f * u;
            panelW = 25f * u;
            panelH = 5.0f * u;

            atkR = 6.0f * u;
            atkCx = W - 3.2f * u - atkR;
            atkCy = 2.8f * u + atkR;
            skillR = 4.1f * u;
            float arc = 15.4f * u;
            float[] angles = {180f, 148f, 116f, 84f};
            for(int i = 0; i < 4; i++){
                skillCx[i] = atkCx + Mathf.cosDeg(angles[i]) * arc;
                skillCy[i] = atkCy + Mathf.sinDeg(angles[i]) * arc;
            }
            miniR = 2.45f * u;
            for(int i = 0; i < 5; i++){
                miniCx[i] = W - (53.8f - i * 5.6f) * u;
                miniCy[i] = 2.0f * u + miniR;
            }

            topBtnR = 2.15f * u;
            exitCx = W - 2.4f * u - topBtnR;
            exitCy = H - 2.4f * u - topBtnR;
            pauseCx = exitCx - (topBtnR * 2f + 0.8f * u);
            pauseCy = exitCy;
            goldW = 21f * u;
            goldH = 5.2f * u;
            goldX = pauseCx - topBtnR - 1.0f * u - goldW;
            goldY = H - 2.4f * u - goldH;

            scoreH = 5.8f * u;
            scoreY = H - 2.4f * u - scoreH;
            scoreCenterHalf = 6.0f * u;
            scoreWing = 15.5f * u;

            enemyR = 1.7f * u;
            enemyY = 31.4f * u;
            enemyStartX = W - 2.6f * u - enemyR - 4 * 3.8f * u;
        }

        private float rosterRowY(int slot){
            return rosterTop - (slot + 1) * rosterH - slot * (0.45f * u);
        }

        // ---- draw ----------------------------------------------------------------------------

        @Override
        public void draw(){
            if(match == null) return;
            updateLayout();
            oldTransform.set(Draw.trans());
            Draw.trans(identity);
            Draw.blend();
            //the 2D pass may leave culling on, which hides the 2D quads of the stage
            Gl.disable(Gl.cullFace);
            drawTowerRanges();
            drawNexus();
            drawBeams();
            drawShots();
            drawBars();
            aim.draw(controlled, u);
            drawMinimap();
            drawRoster();
            drawOwnPanel();
            drawJoystick();
            drawScoreboard();
            drawTopRight();
            drawFeed();
            drawSkillCluster();
            drawEnemyRow();
            drawPaused();
            drawHint();
            Draw.color();
            Draw.trans(oldTransform);
        }

        /**
         * Range of the towers near the player's champion: the circle fades in while approaching
         * (8 tiles before the edge) and stays while inside it, blue for allied towers and red
         * for enemy ones. Inside an enemy tower's range, taking its damage (or being its current
         * target) turns the area into a pulsing red aura, with a ring around the champion.
         */
        private void drawTowerRanges(){
            Champion me = controlled != null ? controlled : match.champion(playerTeam, followedSlot);
            if(me == null || !me.alive) return;
            float ts = MobaMap.tileSize;
            float pxPerWorld = W / Math.max(1f, Core.camera.width);
            float approach = 8f;
            for(int i = 0; i < match.structures.size(); i++){
                Structure t = match.structures.get(i);
                if(!t.isTower || !t.alive) continue;
                float dist = (float)Math.hypot(me.x - t.x, me.y - t.y);
                if(dist > t.range + approach) continue;
                boolean enemy = t.team != me.team;
                boolean inside = dist <= t.range;
                float fade = inside ? 1f : Mathf.clamp((t.range + approach - dist) / approach);
                boolean targeted = enemy && inside && t.aiming
                    && Math.hypot(t.aimX - me.x, t.aimY - me.y) < 3f;
                boolean hurt = enemy && inside && match.time - me.lastDamageTime < 0.6f;
                boolean aura = targeted || hurt;
                screen.set(t.x * ts, t.y * ts);
                Core.camera.project(screen);
                float r = t.range * ts * pxPerWorld;
                Color tint = enemy ? hudRed : hudCyan;
                float pulse = 0.5f + 0.5f * Mathf.sin(Time.time * 10f);
                Draw.color(tint, (aura ? 0.13f + 0.09f * pulse : enemy ? 0.07f : 0.05f) * fade);
                Fill.circle(screen.x, screen.y, r);
                line(Math.max(1.5f, pxPerWorld * (aura ? 2.6f : inside ? 1.8f : 1.2f)),
                    tint, (aura ? 0.75f + 0.25f * pulse : inside ? 0.65f : 0.45f) * fade);
                Lines.circle(screen.x, screen.y, r);
                if(aura){
                    screen2.set(me.x * ts, me.y * ts);
                    Core.camera.project(screen2);
                    float ar = (me.radius + 1.1f + 0.25f * pulse) * ts * pxPerWorld;
                    Draw.color(hudRed, 0.16f + 0.10f * pulse);
                    Fill.circle(screen2.x, screen2.y, ar);
                    line(Math.max(2f, pxPerWorld * 2f), hudRed, 0.65f + 0.35f * pulse);
                    Lines.circle(screen2.x, screen2.y, ar);
                }
            }
            Lines.stroke(1f);
            Draw.color();
        }

        /**
         * The nexus of each team: a core with a repair turret on top, drawn over the solid
         * placeholder tile the runtime placed (a real core block would respawn a player unit
         * into the match). The repair turret turns to the nearest damaged ally in its radius
         * and beams it; the healing itself is the fountain rule of the match.
         */
        private void drawNexus(){
            float ts = MobaMap.tileSize;
            float pxPerWorld = W / Math.max(1f, Core.camera.width);
            if(repairIcons == null) repairIcons = ((RepairTurret)Blocks.repairTurret).icons();
            for(int i = 0; i < match.structures.size(); i++){
                Structure core = match.structures.get(i);
                if(!core.isCore || !core.alive) continue;
                screen.set(core.x * ts, core.y * ts);
                Core.camera.project(screen);
                float coreSize = Blocks.coreNucleus.size * ts * pxPerWorld;
                if(screen.x < -coreSize || screen.x > W + coreSize || screen.y < -coreSize || screen.y > H + coreSize) continue;
                float cx = screen.x, cy = screen.y;
                Team team = core.team == 0 ? Team.sharded : Team.crux;
                Draw.color(Color.white);
                Draw.rect(Blocks.coreNucleus.region, cx, cy, coreSize, coreSize);
                TextureRegion teamRegion = Blocks.coreNucleus.teamRegions[team.id];
                if(teamRegion != null && teamRegion.found()){
                    if(teamRegion == Blocks.coreNucleus.teamRegion) Draw.color(team.color);
                    Draw.rect(teamRegion, cx, cy, coreSize, coreSize);
                }
                //repair turret on top of the core, aiming at the ally the rules are mending
                boolean mending = match.time < core.repairUntil;
                float angle;
                if(mending){
                    angle = Angles.angle(core.repairX - core.x, core.repairY - core.y);
                    screen2.set(core.repairX * ts, core.repairY * ts);
                    Core.camera.project(screen2);
                    Lines.stroke(Math.max(1.5f, pxPerWorld * 1.4f), lineColor.set(0.60f, 1f, 0.66f, 0.55f));
                    Lines.line(cx, cy, screen2.x, screen2.y);
                    Lines.stroke(Math.max(1f, pxPerWorld * 0.6f), lineColor.set(1f, 1f, 1f, 0.8f));
                    Lines.line(cx, cy, screen2.x, screen2.y);
                    Lines.stroke(1f);
                }else{
                    float mid = MobaMap.size * 0.5f;
                    angle = Angles.angle(mid - core.x, mid - core.y);
                }
                float repairSize = Blocks.repairTurret.size * ts * pxPerWorld;
                Draw.color(Color.white);
                Draw.rect(repairIcons[0], cx, cy, repairSize, repairSize);
                Draw.rect(repairIcons[1], cx, cy, repairSize, repairSize, angle - 90f);
            }
            Draw.color();
        }

        /** Beam flashes of instant weapons and repair beams, projected to screen pixels. */
        private void drawBeams(){
            float ts = MobaMap.tileSize;
            float pxPerWorld = W / Math.max(1f, Core.camera.width);
            for(MobaRuntime.BeamFx beam : MobaRuntime.beams()){
                MobaShots.Style st = "tower".equals(beam.kind)
                    ? beam.tier >= 3 ? MobaShots.towerTier3
                        : beam.tier == 2 ? MobaShots.towerTier2 : MobaShots.towerTier1
                    : MobaShots.styleFor(beam.unit);
                if(st == null) st = MobaShots.fallback;
                screen.set(beam.x * ts, beam.y * ts);
                Core.camera.project(screen);
                screen2.set(beam.tx * ts, beam.ty * ts);
                Core.camera.project(screen2);
                Lines.stroke(Math.max(2f, 3f * pxPerWorld), lineColor.set(st.r, st.g, st.b, 0.55f));
                Lines.line(screen.x, screen.y, screen2.x, screen2.y);
                Lines.stroke(Math.max(1f, 1.2f * pxPerWorld), lineColor.set(st.fr, st.fg, st.fb, 0.95f));
                Lines.line(screen.x, screen.y, screen2.x, screen2.y);
            }
            //repair beams of the vela mounts
            for(int i = 0; i < match.entities.size(); i++){
                Entity e = match.entities.get(i);
                if(!e.alive || e instanceof Structure || match.time >= e.repairUntil) continue;
                screen.set(MobaRuntime.worldX(e), MobaRuntime.worldY(e));
                Core.camera.project(screen);
                screen2.set(e.repairX * ts, e.repairY * ts);
                Core.camera.project(screen2);
                Lines.stroke(Math.max(1.5f, 1.6f * pxPerWorld), lineColor.set(0.60f, 1f, 0.66f, 0.5f));
                Lines.line(screen.x, screen.y, screen2.x, screen2.y);
                Lines.stroke(Math.max(1f, 0.7f * pxPerWorld), lineColor.set(1f, 1f, 1f, 0.85f));
                Lines.line(screen.x, screen.y, screen2.x, screen2.y);
            }
            Lines.stroke(1f);
            Draw.color();
        }

        /**
         * Shots of the rules engine in flight, projected from world tiles to screen pixels, at the
         * real bullet size: width and height in world units from the 2D definition.
         */
        private void drawShots(){
            if(match.projectiles.isEmpty()) return;
            float ts = MobaMap.tileSize;
            float pxPerWorld = W / Math.max(1f, Core.camera.width);
            for(int i = 0; i < match.projectiles.size(); i++){
                Projectile p = match.projectiles.get(i);
                MobaShots.Style st = MobaShots.of(p);
                float bulletWidth = p.bullet != null ? p.bullet.width : st.width * ts;
                float bulletHeight = p.bullet != null ? p.bullet.height : st.length * ts;
                float width = Math.max(1.5f, bulletWidth * pxPerWorld);
                if(p.visual){
                    //continuous beam from the muzzle to the end of the laser
                    screen.set(p.x * ts, p.y * ts);
                    Core.camera.project(screen);
                    screen2.set(p.tx * ts, p.ty * ts);
                    Core.camera.project(screen2);
                    Lines.stroke(width * 1.6f, lineColor.set(st.r, st.g, st.b, 0.45f));
                    Lines.line(screen.x, screen.y, screen2.x, screen2.y);
                    Lines.stroke(Math.max(1f, width * 0.7f), lineColor.set(st.fr, st.fg, st.fb, 0.95f));
                    Lines.line(screen.x, screen.y, screen2.x, screen2.y);
                    continue;
                }
                float dx = p.vx, dy = p.vy;
                float len = (float)Math.hypot(dx, dy);
                if(len < 1e-4f){
                    dx = 1f;
                    dy = 0f;
                    len = 1f;
                }
                dx /= len;
                dy /= len;
                float px = p.x, py = p.y;
                if(p.bullet != null && p.bullet.weaveMag != 0f){
                    //tecta and conquer missiles weave around their flight line
                    float weave = (float)Math.sin(p.time * 60f / Math.max(0.1f, p.bullet.weaveScale))
                        * p.bullet.weaveMag / ts;
                    px += -dy * weave;
                    py += dx * weave;
                }
                screen.set(px * ts, py * ts);
                Core.camera.project(screen);
                if(screen.x < -60f || screen.x > W + 60f || screen.y < -60f || screen.y > H + 60f) continue;
                float tail = bulletHeight * pxPerWorld;
                float tailX = screen.x - dx * tail, tailY = screen.y - dy * tail;
                //trail fading behind the bullet
                Lines.stroke(width * 0.8f, lineColor.set(st.r, st.g, st.b, 0.35f));
                Lines.line(screen.x - dx * tail * 2.2f, screen.y - dy * tail * 2.2f, screen.x, screen.y);
                Lines.stroke(width, lineColor.set(st.r, st.g, st.b, 0.9f));
                Lines.line(tailX, tailY, screen.x, screen.y);
                Draw.color(st.fr, st.fg, st.fb, 1f);
                Fill.circle(screen.x, screen.y, Math.max(1.5f, width * 0.55f));
            }
            Draw.color();
            Lines.stroke(1f);
        }

        /** Health and shield bars over the units and structures, projected from the world. */
        private void drawBars(){
            float ts = MobaMap.tileSize;
            float pxPerWorld = W / Math.max(1f, Core.camera.width);
            for(int i = 0; i < match.entities.size(); i++){
                Entity e = match.entities.get(i);
                if(!e.alive) continue;
                boolean champion = e instanceof Champion, monster = e instanceof Monster, structure = e instanceof Structure;
                boolean reinforcement = e instanceof Reinforcement, camp = e instanceof Camp;
                //minions only show a bar once damaged: a wave would be a wall of bars
                if(e instanceof Minion && e.hp >= e.maxHp) continue;
                float ww = champion ? 12f : structure ? 15f : monster ? 19f : reinforcement ? 15f : camp ? 7f : 4.5f;
                float hh = champion || monster || structure || reinforcement ? 1.4f : 0.8f;
                float w = ww * pxPerWorld, h = Math.max(2f, hh * pxPerWorld);
                screen.set(MobaRuntime.worldX(e), MobaRuntime.worldY(e) + e.radius * ts * 0.9f + 3f);
                Core.camera.project(screen);
                float sx = screen.x, sy = screen.y;
                if(sx < -w || sx > W + w || sy < -30f || sy > H + 30f) continue;
                Draw.color(Color.black, 0.65f);
                Fill.crect(sx - w / 2f - 1f, sy - 1f, w + 2f, h + 2f);
                Draw.color(barColor(e));
                float frac = e.maxHp <= 0f ? 0f : Mathf.clamp(e.hp / e.maxHp);
                Fill.crect(sx - w / 2f, sy, w * frac, h);
                if(e.shield + e.fieldShield > 0f){
                    Draw.color(barShield);
                    Fill.crect(sx - w / 2f, sy + h,
                        w * Mathf.clamp((e.shield + e.fieldShield) / Math.max(1f, e.maxHp)), 2f);
                }
                if(champion){
                    Champion c = (Champion)e;
                    Fonts.outline.setColor(barColor(e));
                    Fonts.outline.getData().setScale(0.7f);
                    Fonts.outline.draw(c.name, sx, sy + h + 4f, Align.center);
                    Fonts.outline.getData().setScale(1f);
                    if(c == match.champion(playerTeam, followedSlot)){
                        Draw.color(Pal.accent);
                        Lines.stroke(2f);
                        Lines.circle(sx, sy + h + 16f, 4f);
                    }
                }
            }
            Draw.color();
        }

        private Color barColor(Entity e){
            if(e.team == 0) return barBlue;
            if(e.team == 1) return barRed;
            return e instanceof Monster ? barMonster : barNeutral;
        }

        private void drawMinimap(){
            oct(mapX, mapY, mapSize, mapSize, 1.0f * u, hudPanel, 0.82f);
            if(minimapRegion != null && minimapRegion.found()){
                Draw.color(Color.white);
                Draw.rect(minimapRegion, mapInnerX + mapInnerSize / 2f, mapInnerY + mapInnerSize / 2f, mapInnerSize, mapInnerSize);
            }
            // structures
            for(int i = 0; i < match.structures.size(); i++){
                Structure s = match.structures.get(i);
                if(!s.alive) continue;
                float mx = mapPX(s.x), my = mapPY(s.y);
                Color tc = s.team == 0 ? hudBlue : hudRed;
                if(s.isCore){
                    diamond(mx, my, 1.05f * u, tc, hudWhite);
                }else if(s.isInhibitor){
                    diamond(mx, my, 0.72f * u, tc, hudDark);
                }else{
                    float d = 0.62f * u;
                    Draw.color(hudDark, 0.8f);
                    Fill.crect(mx - d / 2f - 0.12f * u, my - d / 2f - 0.12f * u, d + 0.24f * u, d + 0.24f * u);
                    Draw.color(tc, 1f);
                    Fill.crect(mx - d / 2f, my - d / 2f, d, d);
                }
            }
            // jungle camps and monsters
            for(int i = 0; i < match.camps.size(); i++){
                Camp c = match.camps.get(i);
                if(!c.alive) continue;
                Draw.color(0.85f, 0.75f, 0.35f, 0.9f);
                Fill.circle(mapPX(bx(c)), mapPY(by(c)), 0.18f * u);
            }
            for(int i = 0; i < match.monsters.size(); i++){
                Monster m = match.monsters.get(i);
                if(!m.alive) continue;
                diamond(mapPX(bx(m)), mapPY(by(m)), 0.52f * u, hudPurple, hudDark);
            }
            // minions and reinforcements
            float dot = 0.17f * u;
            for(int i = 0; i < match.minions.size(); i++){
                Minion m = match.minions.get(i);
                if(!m.alive) continue;
                Draw.color(m.team == 0 ? hudBlue : hudRed, 0.95f);
                Fill.circle(mapPX(bx(m)), mapPY(by(m)), dot);
            }
            for(int i = 0; i < match.reinforcements.size(); i++){
                Reinforcement r = match.reinforcements.get(i);
                if(!r.alive) continue;
                Color tc = r.team == 0 ? hudBlue : hudRed;
                Draw.color(hudWhite, 0.9f);
                Fill.circle(mapPX(bx(r)), mapPY(by(r)), 0.5f * u);
                Draw.color(tc, 1f);
                Fill.circle(mapPX(bx(r)), mapPY(by(r)), 0.36f * u);
            }
            // champions
            for(int i = 0; i < match.champions.size(); i++){
                Champion c = match.champions.get(i);
                if(!c.alive) continue;
                float mx = mapPX(bx(c)), my = mapPY(by(c));
                Color tc = c.team == 0 ? hudBlue : hudRed;
                float r = 0.68f * u;
                boolean followed = c.team == playerTeam && c.slot == followedSlot;
                if(followed){
                    line(2.4f, hudGold, 0.95f);
                    Lines.circle(mx, my, r + 0.32f * u);
                }
                Draw.color(hudDark, 0.9f);
                Fill.circle(mx, my, r);
                Draw.color(tc, 1f);
                Fill.circle(mx, my, r * 0.72f);
            }
            drawMapView();
            octLine(mapX, mapY, mapSize, mapSize, 1.0f * u, hudCyan, 0.55f, 2f);
        }

        /** Rectangle of the world seen by the 2D camera, drawn over the minimap. */
        private void drawMapView(){
            float ts = MobaMap.tileSize;
            float halfW = Core.camera.width * 0.5f, halfH = Core.camera.height * 0.5f;
            float x0 = mapPX((Core.camera.position.x - halfW) / ts);
            float x1 = mapPX((Core.camera.position.x + halfW) / ts);
            float y0 = mapPY((Core.camera.position.y - halfH) / ts);
            float y1 = mapPY((Core.camera.position.y + halfH) / ts);
            line(1.6f, hudWhite, 0.85f);
            Lines.rect(x0, y0, x1 - x0, y1 - y0);
        }

        private void drawRoster(){
            for(int slot = 0; slot < 5; slot++){
                Champion c = match.champion(playerTeam, slot);
                float y = rosterRowY(slot);
                boolean sel = slot == followedSlot;
                oct(rosterX, y, rosterW, rosterH, 0.7f * u, hudPanel, sel ? 0.92f : 0.66f);
                if(sel) octLine(rosterX, y, rosterW, rosterH, 0.7f * u, hudGold, 0.85f, 1.8f);
                float pr = rosterH * 0.40f;
                float pcx = rosterX + 0.5f * u + pr;
                float pcy = y + rosterH * 0.56f;
                portrait(c.unit, pcx, pcy, pr, c.team == 0 ? hudBlue : hudRed, 1f, !c.alive);
                //level badge
                float bx = pcx - pr * 0.72f, by = y + rosterH * 0.22f;
                Draw.color(hudDark, 0.95f);
                Fill.circle(bx, by, 0.62f * u);
                line(1.2f, hudGold, 0.8f);
                Lines.circle(bx, by, 0.62f * u);
                text(c.level + "", bx, by, 0.9f * u, hudWhite, 1f, Align.center);
                float tx = pcx + pr + 0.55f * u;
                float room = rosterX + rosterW - 0.35f * u - tx;
                text(c.name, tx, y + rosterH * 0.74f, 1.3f * u, hudWhite, c.alive ? 1f : 0.55f, Align.left);
                float frac = c.maxHp <= 0f ? 0f : Mathf.clamp(c.hp / c.maxHp);
                bar(tx, y + 0.5f * u, room, 0.8f * u, frac, c.alive ? hudGreen : hudGray, hudDark, 1f);
                if(c.shield > 0f){
                    Draw.color(hudCyan, 0.9f);
                    Fill.crect(tx, y + 1.3f * u, room * Mathf.clamp((c.shield + c.fieldShield) / Math.max(1f, c.maxHp)), 0.26f * u);
                }
                if(!c.alive){
                    text((int)Math.ceil(Math.max(0f, c.respawnTimer)) + "s", rosterX + rosterW - 0.6f * u,
                        y + rosterH * 0.56f, 1.4f * u, hudWhite, 0.95f, Align.right);
                }
            }
        }

        private void drawOwnPanel(){
            Champion c = match.champion(playerTeam, followedSlot);
            oct(panelX, panelY, panelW, panelH, 0.9f * u, hudPanel, 0.80f);
            octLine(panelX, panelY, panelW, panelH, 0.9f * u, c.team == 0 ? hudBlue : hudRed, 0.65f, 1.8f);
            float pr = 2.15f * u;
            float pcx = panelX + 0.6f * u + pr;
            float pcy = panelY + panelH * 0.52f;
            portrait(c.unit, pcx, pcy, pr, hudGold, 1f, !c.alive);
            float bx = pcx - pr * 0.72f, by = panelY + 0.78f * u;
            Draw.color(hudDark, 0.95f);
            Fill.circle(bx, by, 0.72f * u);
            line(1.3f, hudGold, 0.85f);
            Lines.circle(bx, by, 0.72f * u);
            text(c.level + "", bx, by, 1.0f * u, hudWhite, 1f, Align.center);
            float tx = pcx + pr + 0.6f * u;
            float tw = panelX + panelW - 0.6f * u - tx;
            text(c.name + "  ·  " + c.role.label, tx, panelY + panelH * 0.76f, 1.35f * u, hudWhite, 0.98f, Align.left);
            float hpY = panelY + panelH * 0.36f, hpH = 1.35f * u;
            float frac = c.maxHp <= 0f ? 0f : Mathf.clamp(c.hp / c.maxHp);
            bar(tx, hpY, tw, hpH, frac, c.alive ? hudGreen : hudGray, hudDark, 1f);
            if(c.shield > 0f){
                Draw.color(hudCyan, 0.92f);
                Fill.crect(tx, hpY, tw * Mathf.clamp((c.shield + c.fieldShield) / Math.max(1f, c.maxHp)), hpH);
            }
            String hpText = c.alive ? ((int)c.hp + " / " + (int)c.maxHp)
                : "+" + (int)Math.ceil(Math.max(0f, c.respawnTimer)) + "s";
            text(hpText, tx + tw / 2f, hpY + hpH / 2f, 0.95f * u, hudWhite, 0.95f, Align.center);
            float xpY = panelY + panelH * 0.18f, xpH = 0.42f * u;
            float xpFrac = c.xpNext() <= 0 ? 0f : Mathf.clamp(c.xp / c.xpNext());
            Draw.color(hudDark, 0.8f);
            Fill.crect(tx, xpY, tw, xpH);
            Draw.color(hudCyan, 0.85f);
            Fill.crect(tx, xpY, tw * xpFrac, xpH);
        }

        private void drawJoystick(){
            Draw.color(hudDark, 0.38f);
            Fill.circle(joyCx, joyCy, joyR);
            line(Math.max(2f, 0.25f * u), hudWhite, 0.42f);
            Lines.circle(joyCx, joyCy, joyR);
            line(1.4f, hudWhite, 0.16f);
            Lines.circle(joyCx, joyCy, joyR * 0.62f);
            for(int i = 0; i < 4; i++){
                float a = i * 90f;
                float cx = joyCx + Mathf.cosDeg(a) * joyR * 0.80f, cy = joyCy + Mathf.sinDeg(a) * joyR * 0.80f;
                float px = -Mathf.sinDeg(a), py = Mathf.cosDeg(a);
                float bx = cx - Mathf.cosDeg(a) * 0.22f * u, by = cy - Mathf.sinDeg(a) * 0.22f * u;
                Draw.color(hudWhite, 0.30f);
                Fill.tri(cx + Mathf.cosDeg(a) * 0.42f * u, cy + Mathf.sinDeg(a) * 0.42f * u,
                    bx + px * 0.36f * u, by + py * 0.36f * u,
                    bx - px * 0.36f * u, by - py * 0.36f * u);
            }
            float kx = joyCx + knobX, ky = joyCy + knobY;
            float kr = joyR * 0.43f;
            Draw.color(hudDark, 0.85f);
            Fill.circle(kx, ky, kr);
            Draw.color(hudBlue, 0.30f);
            Fill.circle(kx, ky, kr * 0.86f);
            line(Math.max(2f, 0.22f * u), hudWhite, 0.75f);
            Lines.circle(kx, ky, kr);
            Draw.color(hudWhite, 0.22f);
            Fill.circle(kx - kr * 0.22f, ky + kr * 0.25f, kr * 0.24f);
        }

        private void drawScoreboard(){
            float cx = W / 2f, y = scoreY, h = scoreH;
            float cut = 0.9f * u;
            float wingOuter = scoreCenterHalf + scoreWing, slant = cut * 1.4f;
            poly(hudBlue, 0.88f,
                cx - scoreCenterHalf, y, cx - wingOuter, y, cx - wingOuter + slant, y + h, cx - scoreCenterHalf, y + h);
            poly(hudRed, 0.88f,
                cx + scoreCenterHalf, y, cx + wingOuter, y, cx + wingOuter - slant, y + h, cx + scoreCenterHalf, y + h);
            oct(cx - scoreCenterHalf, y, scoreCenterHalf * 2f, h, cut, hudDark, 0.92f);
            octLine(cx - scoreCenterHalf, y, scoreCenterHalf * 2f, h, cut, hudWhite, 0.22f, 1.4f);
            float wingMid = scoreCenterHalf + scoreWing * 0.46f;
            float numY = y + h * 0.64f, infoY = y + h * 0.24f;
            text(totalKills(0) + "", cx - wingMid, numY, 2.6f * u, hudWhite, 1f, Align.center);
            text(totalKills(1) + "", cx + wingMid, numY, 2.6f * u, hudWhite, 1f, Align.center);
            text("T" + match.towersDestroyed(1) + "  $" + shortNumber(match.totalGold(0)), cx - wingMid, infoY, 1.05f * u, hudWhite, 0.88f, Align.center);
            text("T" + match.towersDestroyed(0) + "  $" + shortNumber(match.totalGold(1)), cx + wingMid, infoY, 1.05f * u, hudWhite, 0.88f, Align.center);
            int sec = (int)match.time;
            text(String.format("%02d:%02d", sec / 60, sec % 60), cx, y + h * 0.50f, 2.3f * u, hudWhite, 1f, Align.center);
        }

        private void drawTopRight(){
            Champion c = match.champion(playerTeam, followedSlot);
            oct(goldX, goldY, goldW, goldH, 0.8f * u, hudPanel, 0.82f);
            octLine(goldX, goldY, goldW, goldH, 0.8f * u, hudGold, 0.35f, 1.4f);
            float coinX = goldX + 2.0f * u, coinY = goldY + goldH * 0.70f;
            Draw.color(hudGold, 0.95f);
            Fill.circle(coinX, coinY, 1.0f * u);
            line(1.4f, hudDark, 0.9f);
            Lines.circle(coinX, coinY, 1.0f * u);
            text("$", coinX, coinY, 1.15f * u, hudDark, 1f, Align.center);
            text(((int)c.gold) + "", goldX + goldW - 0.8f * u, coinY, 1.55f * u, hudGold, 1f, Align.right);
            text("K/D/A", goldX + 1.0f * u, goldY + goldH * 0.27f, 0.95f * u, hudGray, 0.95f, Align.left);
            text(c.kills + " / " + c.deaths + " / " + c.assists, goldX + goldW - 0.8f * u,
                goldY + goldH * 0.27f, 1.25f * u, hudWhite, 1f, Align.right);
            drawRoundButton(exitCx, exitCy, topBtnR, Icon.left.getRegion(), hudWhite, 1);
            drawRoundButton(pauseCx, pauseCy, topBtnR, (paused ? Icon.play : Icon.pause).getRegion(), paused ? hudGold : hudWhite, 2);
        }

        private void drawRoundButton(float cx, float cy, float r, TextureRegion region, Color tint, int flashId){
            float f = flash(flashId);
            circleBase(cx, cy, r, tint, 0.75f, 1f);
            if(f > 0f){
                Draw.color(hudWhite, 0.28f * f);
                Fill.circle(cx, cy, r);
            }
            if(region != null && region.found()){
                float size = r * 1.05f;
                Draw.color(tint, 0.95f);
                Draw.rect(region, cx, cy, size, size);
            }
        }

        private void drawFeed(){
            if(recentFeed.isEmpty()) return;
            float cx = W / 2f;
            float top = scoreY - 0.8f * u;
            int shown = 0;
            for(Iterator<FeedLine> it = recentFeed.descendingIterator(); it.hasNext() && shown < 2; ){
                FeedLine l = it.next();
                float a = Mathf.clamp(l.life / 0.7f);
                float fs = 1.15f * u;
                float w = textWidth(l.text, fs) + 2.2f * u, h = 2.1f * u;
                oct(cx - w / 2f, top - h, w, h, 0.5f * u, hudDark, 0.62f * a);
                text(l.text, cx, top - h / 2f, fs, hudWhite, 0.95f * a, Align.center);
                top -= h + 0.4f * u;
                shown++;
            }
        }

        private void drawSkillCluster(){
            Champion c = match.champion(playerTeam, followedSlot);
            // basic attack button
            float af = flash(15);
            circleBase(atkCx, atkCy, atkR, hudWhite, 0.75f, 1f);
            if(af > 0f){
                Draw.color(hudGold, 0.28f * af);
                Fill.circle(atkCx, atkCy, atkR);
            }
            float ir = atkR * 0.44f;
            line(Math.max(2.5f, 0.32f * u), hudWhite, 0.92f);
            Lines.circle(atkCx, atkCy, ir);
            for(int i = 0; i < 4; i++){
                float a = i * 90f;
                Lines.line(atkCx + Mathf.cosDeg(a) * ir, atkCy + Mathf.sinDeg(a) * ir,
                    atkCx + Mathf.cosDeg(a) * atkR * 0.72f, atkCy + Mathf.sinDeg(a) * atkR * 0.72f);
            }
            Draw.color(hudWhite, 0.95f);
            Fill.circle(atkCx, atkCy, atkR * 0.10f);

            // abilities: Q, W, E and R arranged around the attack button
            String[] keys = {"Q", "W", "E", "R"};
            float[] maxCd = {6f, 14f, 16f, 90f};
            for(int slot = 0; slot < 4; slot++){
                float cx = skillCx[slot], cy = skillCy[slot];
                Color tint = abilityTint[slot];
                int rank = c.abilityRank[slot];
                float cd = c.abilityCd[slot];
                boolean learned = rank > 0;
                float f = flash(3 + slot);
                circleBase(cx, cy, skillR, learned ? tint : hudGray, learned ? 0.9f : 0.35f, 1f);
                if(learned){
                    Draw.color(tint, 0.20f);
                    Fill.circle(cx, cy, skillR * 0.80f);
                }
                if(f > 0f){
                    Draw.color(hudWhite, 0.28f * f);
                    Fill.circle(cx, cy, skillR);
                }
                if(learned && cd > 0f){
                    Draw.color(hudDark, 0.62f);
                    Fill.circle(cx, cy, skillR * 0.86f);
                    float frac = Mathf.clamp(cd / maxCd[slot]);
                    int seg = 30;
                    line(Math.max(2f, 0.26f * u), tint, 0.9f);
                    int steps = Math.max(1, (int)(seg * frac + 0.5f));
                    float r0 = skillR * 0.88f;
                    for(int k = 0; k < steps; k++){
                        float a0 = 90f - k * 360f / seg, a1 = 90f - (k + 1) * 360f / seg;
                        Lines.line(cx + Mathf.cosDeg(a0) * r0, cy + Mathf.sinDeg(a0) * r0,
                            cx + Mathf.cosDeg(a1) * r0, cy + Mathf.sinDeg(a1) * r0);
                    }
                    text((int)Math.ceil(cd) + "", cx, cy, 2.1f * u, hudWhite, 1f, Align.center);
                }else{
                    text(keys[slot], cx, cy + 0.1f * u, 2.25f * u, learned ? hudWhite : hudGray,
                        (learned ? 1f : 0.45f) * (c.alive ? 1f : 0.6f), Align.center);
                    int maxRank = MobaRoster.abilityMaxRank[slot];
                    float pipW = 0.42f * u, gap = 0.18f * u;
                    float total = maxRank * pipW + (maxRank - 1) * gap;
                    float px = cx - total / 2f, py = cy - skillR * 0.64f;
                    for(int k = 0; k < maxRank; k++){
                        Draw.color(k < rank ? tint : hudDark, k < rank ? 0.95f : 0.7f);
                        Fill.crect(px + k * (pipW + gap), py, pipW, 0.28f * u);
                    }
                }
                if(canLearn(c, slot)){
                    float bx = cx + skillR * 0.72f, by = cy + skillR * 0.72f;
                    Draw.color(hudGold, 0.95f);
                    Fill.circle(bx, by, 1.05f * u);
                    line(1.4f, hudDark, 0.9f);
                    Lines.circle(bx, by, 1.05f * u);
                    text("+", bx, by + 0.05f * u, 1.5f * u, hudDark, 1f, Align.center);
                }
            }
            // recall, regen, dash spell, upgrades and shop
            drawMiniButton(0, Icon.home.getRegion(), match.atFountain(c) ? hudGray : hudCyan, 7,
                c.recallTime, MobaMatch.recallChannel);
            drawMiniButton(1, Icon.add.getRegion(), c.hp >= c.maxHp ? hudGray : hudGreen, 8,
                c.regenCd, MobaMatch.regenCooldown);
            drawMiniButton(2, Icon.power.getRegion(), hudPurple, 9, c.spellCd, MobaMatch.spellCooldown);
            drawMiniButton(3, Icon.upOpen.getRegion(), hudGold, 10, 0f, 1f);
            if(c.skillPoints > 0){
                float bx = miniCx[3] + miniR * 0.72f, by = miniCy[3] + miniR * 0.72f;
                Draw.color(hudGold, 0.95f);
                Fill.circle(bx, by, 0.95f * u);
                text(c.skillPoints + "", bx, by, 1.1f * u, hudDark, 1f, Align.center);
            }
            drawMiniButton(4, Icon.box.getRegion(), hudPurple, 11, 0f, 1f);
        }

        private void drawMiniButton(int index, TextureRegion region, Color tint, int id, float cd, float cdMax){
            float cx = miniCx[index], cy = miniCy[index];
            float f = flash(id);
            circleBase(cx, cy, miniR, tint, 0.85f, 1f);
            Draw.color(tint, 0.16f);
            Fill.circle(cx, cy, miniR * 0.8f);
            if(f > 0f){
                Draw.color(hudWhite, 0.30f * f);
                Fill.circle(cx, cy, miniR);
            }
            if(region != null && region.found()){
                Draw.color(tint, cd > 0f ? 0.45f : 0.95f);
                Draw.rect(region, cx, cy, miniR * 1.15f, miniR * 1.15f);
            }
            if(cd > 0f){
                Draw.color(hudDark, 0.55f);
                Fill.circle(cx, cy, miniR * 0.86f);
                float frac = Mathf.clamp(cd / cdMax);
                int seg = 24, steps = Math.max(1, (int)(seg * frac + 0.5f));
                line(Math.max(2f, 0.24f * u), tint, 0.9f);
                float r0 = miniR * 0.88f;
                for(int k = 0; k < steps; k++){
                    float a0 = 90f - k * 360f / seg, a1 = 90f - (k + 1) * 360f / seg;
                    Lines.line(cx + Mathf.cosDeg(a0) * r0, cy + Mathf.sinDeg(a0) * r0,
                        cx + Mathf.cosDeg(a1) * r0, cy + Mathf.sinDeg(a1) * r0);
                }
                text((int)Math.ceil(cd) + "", cx, cy, 1.5f * u, hudWhite, 1f, Align.center);
            }
        }

        private boolean canLearn(Champion c, int slot){
            int rank = c.abilityRank[slot];
            return controlled != null && c == controlled && c.skillPoints > 0
                && rank < MobaRoster.abilityMaxRank[slot]
                && c.level >= MobaRoster.abilityLevel[slot][rank];
        }

        private void drawEnemyRow(){
            for(int i = 0; i < 5; i++){
                Champion c = match.champion(1, i);
                float cx = enemyStartX + i * 3.8f * u, cy = enemyY;
                float r = enemyR;
                portrait(c.unit, cx, cy, r, hudRed, 1f, !c.alive);
                if(c.alive){
                    float frac = c.maxHp <= 0f ? 0f : Mathf.clamp(c.hp / c.maxHp);
                    float w = r * 1.8f, h = 0.3f * u, y = cy - r - 0.55f * u;
                    Draw.color(hudDark, 0.85f);
                    Fill.crect(cx - w / 2f, y, w, h);
                    Draw.color(hudRed, 0.95f);
                    Fill.crect(cx - w / 2f, y, w * frac, h);
                }else{
                    text((int)Math.ceil(Math.max(0f, c.respawnTimer)) + "", cx, cy, 1.15f * u, hudWhite, 0.9f, Align.center);
                }
            }
        }

        private void drawPaused(){
            if(!paused) return;
            float w = 24f * u, h = 6.4f * u;
            float x = W / 2f - w / 2f, y = H * 0.5f - h / 2f;
            oct(x, y, w, h, 1f * u, hudDark, 0.78f);
            octLine(x, y, w, h, 1f * u, hudGold, 0.6f, 2f);
            text(Core.bundle.get("moba.paused").toUpperCase(), W / 2f, H * 0.5f, 2.4f * u, hudGold, 1f, Align.center);
        }

        private void drawHint(){
            if(mobile || Core.app.isMobile()) return;
            text(Core.bundle.get("moba.controls"), W / 2f, 1.25f * u, 1.05f * u, hudGray, 0.85f, Align.center);
        }

        // ---- touch ---------------------------------------------------------------------------

        private int buttonAt(float px, float py){
            if(inCircle(px, py, exitCx, exitCy, topBtnR * 1.15f)) return 1;
            if(inCircle(px, py, pauseCx, pauseCy, topBtnR * 1.15f)) return 2;
            Champion c = match == null ? null : match.champion(playerTeam, followedSlot);
            if(c != null){
                for(int i = 0; i < 4; i++){
                    if(canLearn(c, i) && inCircle(px, py, skillCx[i] + skillR * 0.72f,
                        skillCy[i] + skillR * 0.72f, 1.35f * u)) return 25 + i;
                }
            }
            for(int i = 0; i < 4; i++) if(inCircle(px, py, skillCx[i], skillCy[i], skillR * 1.15f)) return 3 + i;
            for(int i = 0; i < 5; i++) if(inCircle(px, py, miniCx[i], miniCy[i], miniR * 1.2f)) return 7 + i;
            if(inCircle(px, py, atkCx, atkCy, atkR * 1.05f)) return 15;
            for(int slot = 0; slot < 5; slot++){
                if(inRect(px, py, rosterX, rosterRowY(slot), rosterW, rosterH)) return 20 + slot;
            }
            return -1;
        }

        private boolean onTouchDown(float x, float y, int pointer){
            if(match == null) return false;
            updateLayout();
            float scl = Scl.scl(1f);
            float px = x * scl, py = y * scl;
            int pi = Mathf.clamp(pointer, 0, pointerMode.length - 1);
            pointerMode[pi] = 0;
            pointerPending[pi] = -1;

            if(inRect(px, py, mapX, mapY, mapSize, mapSize)){
                mapPointer = pi;
                pointerMode[pi] = 2;
                moveCameraFromMinimap(px, py);
                return true;
            }
            int hit = buttonAt(px, py);
            if(hit == 1 || hit == 2){
                pointerPending[pi] = hit;
                return true;
            }
            if(match.over) return false;
            if(joyPointer == -1 && inCircle(px, py, joyCx, joyCy, joyR * 1.45f)){
                joyPointer = pi;
                pointerMode[pi] = 1;
                updateJoystick(px, py);
                return true;
            }
            if(hit != -1){
                pointerPending[pi] = hit;
                return true;
            }
            if(controlled != null && controlled.alive && !paused){
                aim.pick(match, controlled, px, py, 4.2f * u);
                return true;
            }
            return false;
        }

        private void onTouchDragged(float x, float y, int pointer){
            if(match == null) return;
            updateLayout();
            float scl = Scl.scl(1f);
            float px = x * scl, py = y * scl;
            int pi = Mathf.clamp(pointer, 0, pointerMode.length - 1);
            if(pointerMode[pi] == 1 && pi == joyPointer){
                updateJoystick(px, py);
            }else if(pointerMode[pi] == 2 && pi == mapPointer){
                moveCameraFromMinimap(px, py);
            }
        }

        private void onTouchUp(float x, float y, int pointer){
            int pi = Mathf.clamp(pointer, 0, pointerMode.length - 1);
            if(pointerMode[pi] == 1 && pi == joyPointer){
                joyPointer = -1;
                knobX = knobY = 0f;
                joyX = joyY = 0f;
            }
            if(pointerMode[pi] == 2 && pi == mapPointer) mapPointer = -1;
            int pending = pointerPending[pi];
            if(pending != -1 && match != null){
                updateLayout();
                float scl = Scl.scl(1f);
                if(buttonAt(x * scl, y * scl) == pending){
                    trigger(pending);
                }else if(controlled != null && !paused && (pending == 3 || pending == 15)
                    && buttonAt(x * scl, y * scl) == -1){
                    aim.pick(match, controlled, x * scl, y * scl, 4.2f * u);
                    if(aim.id() != 0) trigger(pending);
                }
            }
            pointerMode[pi] = 0;
            pointerPending[pi] = -1;
        }

        private void updateJoystick(float px, float py){
            float dx = px - joyCx, dy = py - joyCy;
            float len = (float)Math.hypot(dx, dy), max = joyR * 0.55f;
            if(len > max){
                dx *= max / len;
                dy *= max / len;
            }
            knobX = dx;
            knobY = dy;
            float nx = dx / max, ny = dy / max;
            if(Math.hypot(nx, ny) < 0.14f){
                joyX = joyY = 0f;
            }else{
                joyX = nx;
                joyY = ny;
            }
        }

        private void moveCameraFromMinimap(float px, float py){
            if(match == null) return;
            float fx = Mathf.clamp((px - mapInnerX) / mapInnerSize, 0f, 1f);
            float fy = Mathf.clamp((py - mapInnerY) / mapInnerSize, 0f, 1f);
            float limit = MobaMap.size * MobaMap.tileSize;
            Core.camera.position.set(fx * limit, fy * limit);
            clampCamera();
            follow = false;
        }

        private void trigger(int id){
            pressAt[id] = Time.time;
            switch(id){
                case 1 -> hide();
                case 2 -> { if(room == null) paused = !paused; }
                case 7 -> action(MobaCommand.Action.recall, 0);
                case 8 -> action(MobaCommand.Action.regen, 0);
                case 9 -> { if(!paused && controlled != null) submit(MobaCommand.spell(joyX, joyY)); }
                case 10, 11 -> {
                    if(!paused && controlled != null && controlled.alive){
                        if(id == 10) MobaPlayerDialogs.upgrades(match, controlled, MobaDialog.this::submit);
                        else MobaPlayerDialogs.shop(match, controlled, MobaDialog.this::submit);
                    }
                }
                case 15 -> action(MobaCommand.Action.attack, 0);
                default -> {
                    if(id >= 25 && id <= 28){
                        if(!paused && controlled != null) submit(MobaCommand.use(MobaCommand.Action.learn, id - 25, 0));
                    }else if(id >= 3 && id <= 6){
                        int slot = id - 3;
                        if(controlled != null && controlled.abilityRank[slot] == 0 && canLearn(controlled, slot)){
                            submit(MobaCommand.use(MobaCommand.Action.learn, slot, 0));
                        }else{
                            action(MobaCommand.Action.cast, slot);
                        }
                    }else if(id >= 20 && id <= 24){
                        //roster tap: spectating switches champion, playing re-centres the camera
                        if(controlled == null) followedSlot = id - 20;
                        follow = true;
                    }
                }
            }
        }

        private float flash(int id){
            return Mathf.clamp(1f - (Time.time - pressAt[id]) / 0.28f);
        }

        // ---- primitives ----------------------------------------------------------------------

        private float bx(Entity e){
            return MobaRuntime.worldX(e) / MobaMap.tileSize;
        }

        private float by(Entity e){
            return MobaRuntime.worldY(e) / MobaMap.tileSize;
        }

        private float mapPX(float tileX){
            return mapInnerX + Mathf.clamp(tileX / MobaMap.size, 0f, 1f) * mapInnerSize;
        }

        private float mapPY(float tileY){
            return mapInnerY + Mathf.clamp(tileY / MobaMap.size, 0f, 1f) * mapInnerSize;
        }

        private void diamond(float cx, float cy, float r, Color fill, Color edge){
            Draw.color(hudDark, 0.9f);
            Fill.poly(cx, cy, 4, r + 1.2f, 45f);
            Draw.color(fill, 1f);
            Fill.poly(cx, cy, 4, r, 45f);
            line(1.2f, edge, 0.9f);
            Lines.poly(cx, cy, 4, r, 45f);
        }

        private void line(float width, Color c, float alpha){
            Lines.stroke(width, lineColor.set(c).a(alpha));
        }

        private void poly(Color c, float alpha, float... xy){
            Draw.color(c, alpha);
            Fill.polyBegin();
            for(int i = 0; i < xy.length; i += 2) Fill.polyPoint(xy[i], xy[i + 1]);
            Fill.polyEnd();
        }

        private void oct(float x, float y, float w, float h, float cut, Color fill, float alpha){
            cut = Math.min(cut, Math.min(w, h) * 0.5f);
            Draw.color(fill, alpha);
            Fill.crect(x + cut, y, w - cut * 2f, h);
            Fill.crect(x, y + cut, w, h - cut * 2f);
            Fill.tri(x, y + cut, x + cut, y, x + cut, y + cut);
            Fill.tri(x + w - cut, y, x + w, y + cut, x + w - cut, y + cut);
            Fill.tri(x, y + h - cut, x + cut, y + h - cut, x + cut, y + h);
            Fill.tri(x + w - cut, y + h - cut, x + w, y + h - cut, x + w - cut, y + h);
        }

        private void octLine(float x, float y, float w, float h, float cut, Color col, float alpha, float stroke){
            cut = Math.min(cut, Math.min(w, h) * 0.5f);
            line(stroke, col, alpha);
            Lines.line(x + cut, y, x + w - cut, y);
            Lines.line(x + w - cut, y, x + w, y + cut);
            Lines.line(x + w, y + cut, x + w, y + h - cut);
            Lines.line(x + w, y + h - cut, x + w - cut, y + h);
            Lines.line(x + w - cut, y + h, x + cut, y + h);
            Lines.line(x + cut, y + h, x, y + h - cut);
            Lines.line(x, y + h - cut, x, y + cut);
            Lines.line(x, y + cut, x + cut, y);
        }

        private void bar(float x, float y, float w, float h, float frac, Color fill, Color back, float alpha){
            Draw.color(back, 0.85f * alpha);
            Fill.crect(x, y, w, h);
            frac = Mathf.clamp(frac);
            if(frac > 0f){
                Draw.color(fill, alpha);
                Fill.crect(x, y, w * frac, h);
            }
            line(1f, hudDark, 0.7f * alpha);
            Lines.rect(x, y, w, h);
        }

        private void circleBase(float cx, float cy, float r, Color rim, float rimAlpha, float alpha){
            Draw.color(hudDark, 0.78f * alpha);
            Fill.circle(cx, cy, r);
            line(Math.max(1.5f, r * 0.09f), rim, rimAlpha * alpha);
            Lines.circle(cx, cy, r);
            line(1f, hudWhite, 0.08f * alpha);
            Lines.circle(cx, cy, r * 0.86f);
        }

        private void portrait(String unit, float cx, float cy, float r, Color ring, float alpha, boolean dim){
            Draw.color(hudDark, 0.9f * alpha);
            Fill.circle(cx, cy, r);
            TextureRegion region = unitIcon(unit);
            if(region != null){
                float scale = (r * 1.75f) / Math.max(1f, Math.min(region.width, region.height));
                Draw.color(1f, 1f, 1f, (dim ? 0.35f : 1f) * alpha);
                Draw.rect(region, cx, cy, region.width * scale, region.height * scale);
            }else{
                String initial = unit == null || unit.isEmpty() ? "?" : unit.substring(0, 1).toUpperCase();
                text(initial, cx, cy, r * 1.1f, hudWhite, (dim ? 0.4f : 0.95f) * alpha, Align.center);
            }
            line(Math.max(1.5f, r * 0.14f), ring, 0.95f * alpha);
            Lines.circle(cx, cy, r);
        }

        private TextureRegion unitIcon(String unit){
            if(unit == null) return null;
            UnitType type = content.unit(unit);
            return type == null || type.fullIcon == null || !type.fullIcon.found() ? null : type.fullIcon;
        }

        private void text(String s, float x, float y, float sizePx, Color c, float alpha, int align){
            if(s == null || s.isEmpty()) return;
            Font font = Fonts.outline;
            font.getData().setScale(sizePx / (18f * Scl.scl(1f)));
            font.setColor(c.r, c.g, c.b, c.a * alpha);
            glyphs.setText(font, s);
            float tx = align == Align.center ? x - glyphs.width / 2f : align == Align.right ? x - glyphs.width : x;
            font.getCache().clear();
            font.getCache().addText(s, tx, y + glyphs.height / 2f);
            font.getCache().draw();
            font.getData().setScale(1f);
        }

        private float textWidth(String s, float sizePx){
            if(s == null || s.isEmpty()) return 0f;
            Font font = Fonts.outline;
            font.getData().setScale(sizePx / (18f * Scl.scl(1f)));
            glyphs.setText(font, s);
            float w = glyphs.width;
            font.getData().setScale(1f);
            return w;
        }

        private String shortNumber(float value){
            if(value >= 10000f) return Strings.fixed(value / 1000f, 1) + "k";
            return ((int)value) + "";
        }

        private boolean inCircle(float x, float y, float cx, float cy, float r){
            float dx = x - cx, dy = y - cy;
            return dx * dx + dy * dy <= r * r;
        }

        private boolean inRect(float x, float y, float rx, float ry, float rw, float rh){
            return x >= rx && x <= rx + rw && y >= ry && y <= ry + rh;
        }
    }
}

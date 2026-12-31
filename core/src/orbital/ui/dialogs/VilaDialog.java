package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.content.Blocks;
import orbital.content.UnitTypes;
import orbital.ctype.UnlockableContent;
import orbital.gen.Icon;
import orbital.graphics.Pal;
import orbital.type.UnitType;
import orbital.ui.Fonts;
import orbital.ui.Styles;
import orbital.world.Block;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Vila Orbital: a Clash-style village in the Orbital universe, drawn with the game's own sprites.
 *
 * <p>Technique: a fixed dimetric (2:1) projection. Buildings are isometric prisms whose top face
 * is the block's real composite icon ({@code fullIcon}: every sprite layer and team colour the
 * game itself generates), mapped onto the diamond with {@link Draw#quad}; the extruded sides are
 * shaded from the block's own map colour. Heroes (the five T5 ground units) and trees are
 * cylindrical billboards in the Mario 64 sense: flat sprites that always stand upright facing the
 * player, with an elliptical ground shadow. Everything is depth-sorted by grid position, so a
 * hero walks behind a turret and in front of a vault correctly.</p>
 *
 * <p>HUD is only the back button. Tapping a building or a hero opens its status panel, filled by
 * {@link ContentInfoDialog#buildInfo} — the exact stats sheet the game shows for that content.
 * Drag pans, pinch or the mouse wheel zooms. Debug builds only (see MenuFragment).</p>
 */
public class VilaDialog extends BaseDialog{
    /** Village grid is square; the core sits at its centre. */
    private static final float grid = 56f, centre = grid / 2f;

    private static final Color skyTop = Color.valueOf("0a1120"), skyBottom = Color.valueOf("1b2a44");
    private static final Color rockLeft = Color.valueOf("2c3140"), rockRight = Color.valueOf("3d4356");
    private static final Color gold = Color.valueOf("ffc84a"), beam = Color.valueOf("8dffb0");

    private final List<Building> buildings = new ArrayList<>();
    private final List<Hero> heroes = new ArrayList<>();
    private final List<Decor> decor = new ArrayList<>();
    private final List<Object> drawOrder = new ArrayList<>();

    private Building selectedBuilding;
    private Hero selectedHero;
    private Table status;
    private float camX, camY, zoom = 1f, time;

    private static final class Building{
        final Block block;
        final float gx, gy, height;
        final String role;
        final int level;

        Building(Block block, float gx, float gy, float height, String role, int level){
            this.block = block;
            this.gx = gx;
            this.gy = gy;
            this.height = height;
            this.role = role;
            this.level = level;
        }
    }

    private static final class Hero{
        final UnitType type;
        final float lane;
        float gx, gy, heading, phase;
        int waypoint;

        Hero(UnitType type, float lane, int waypoint){
            this.type = type;
            this.lane = lane;
            this.waypoint = waypoint;
            float[] p = waypoint(lane, waypoint);
            gx = p[0];
            gy = p[1];
            phase = lane * 1.7f;
        }

        static float[] waypoint(float lane, int index){
            float lo = centre - lane, hi = centre + lane;
            return switch(Math.floorMod(index, 4)){
                case 0 -> new float[]{lo, lo};
                case 1 -> new float[]{hi, lo};
                case 2 -> new float[]{hi, hi};
                default -> new float[]{lo, hi};
            };
        }
    }

    private static final class Decor{
        final Block block;
        final float gx, gy, scale;
        final boolean billboard;

        Decor(Block block, float gx, float gy, float scale, boolean billboard){
            this.block = block;
            this.gx = gx;
            this.gy = gy;
            this.scale = scale;
            this.billboard = billboard;
        }
    }

    public VilaDialog(){
        super("", hudStyle());
        buildVillage();

        clearChildren();
        margin(0f);
        stack(new VilaCanvas(), overlay()).grow();

        addListener(new InputListener(){
            @Override
            public boolean keyDown(InputEvent event, KeyCode key){
                if(key == KeyCode.escape || key == KeyCode.back){
                    Core.app.post(VilaDialog.this::hide);
                    return true;
                }
                return false;
            }
        });
        addCloseListener();
    }

    /** No window, no backdrop: the village itself is the screen. */
    private static DialogStyle hudStyle(){
        DialogStyle style = new DialogStyle();
        style.background = null;
        style.stageBackground = null;
        style.titleFont = Fonts.def;
        style.titleFontColor = Pal.accent;
        return style;
    }

    public void open(){
        show();
    }

    // ---- village layout ------------------------------------------------------------------------

    private void add(Block block, float gx, float gy, float height, String role, int level){
        buildings.add(new Building(block, gx, gy, height, role, level));
    }

    private void buildVillage(){
        //prefeitura e coração da vila
        add(Blocks.coreNucleus, 28, 28, 2.4f, "Prefeitura da colônia", 12);
        add(Blocks.repairTurret, 28, 22, 1.5f, "Reparo dos heróis", 8);
        add(Blocks.surgeTower, 28, 34.5f, 1.7f, "Torre de surge", 9);

        //defesas nos cantos e no meio norte
        add(Blocks.spectre, 14, 14, 1.9f, "Defesa", 10);
        add(Blocks.salvo, 42, 14, 1.6f, "Defesa", 9);
        add(Blocks.swarmer, 14, 42, 1.6f, "Defesa", 9);
        add(Blocks.foreshadow, 42, 42, 2.1f, "Defesa pesada", 11);
        add(Blocks.meltdown, 28, 12, 2.0f, "Defesa pesada", 11);
        add(Blocks.forceProjector, 20, 36, 1.3f, "Escudo da vila", 9);
        add(Blocks.mendProjector, 36, 20, 1.2f, "Reparo de construções", 8);
        add(Blocks.overdriveDome, 36, 36, 1.3f, "Aceleração", 9);
        add(Blocks.unitRepairTower, 20, 20, 1.4f, "Reparo de unidades", 8);

        //recursos e energia
        add(Blocks.blastDrill, 10, 28, 1.1f, "Coletor de minério", 10);
        add(Blocks.petronioRefinery, 46, 28, 1.4f, "Refinaria de petrônio", 11);
        add(Blocks.thoriumReactor, 20, 46, 1.7f, "Energia", 10);
        add(Blocks.impactReactor, 36, 46, 1.8f, "Energia", 11);
        add(Blocks.steamGenerator, 46, 20, 1.2f, "Energia", 7);
        add(Blocks.largeSolarPanel, 10, 46, 0.5f, "Energia solar", 7);
        add(Blocks.siliconCrucible, 10, 20, 1.2f, "Produção", 8);
        add(Blocks.surgeSmelter, 20, 10, 1.2f, "Produção", 9);
        add(Blocks.phaseWeaver, 36, 10, 1.1f, "Produção", 9);

        //armazenamento
        add(Blocks.vault, 22, 16, 0.9f, "Armazém", 10);
        add(Blocks.container, 34, 16, 0.8f, "Armazém", 8);
        add(Blocks.liquidTank, 22, 40, 1.0f, "Tanque de líquidos", 8);
        add(Blocks.batteryLarge, 34, 40, 0.9f, "Bateria", 8);

        //tropas: os heróis T5 nascem aqui
        add(Blocks.groundFactory, 16, 34, 1.1f, "Fábrica de unidades", 9);
        add(Blocks.airFactory, 40, 34, 1.1f, "Fábrica aérea", 9);
        add(Blocks.exponentialReconstructor, 28, 47, 1.5f, "Evolução T5", 12);

        //expedição e comércio
        add(Blocks.launchPad, 46, 36, 0.55f, "Plataforma de lançamento", 9);
        add(Blocks.advancedLaunchPad, 10, 36, 0.6f, "Plataforma avançada", 11);
        add(Blocks.intersectorTerminal, 10, 10, 0.8f, "Terminal intersetorial", 10);
        add(Blocks.exportMatrix, 47, 47, 0.7f, "Matriz de exportação", 11);
        add(Blocks.massDriver, 46, 10, 1.0f, "Condutor de massa", 8);

        //muralha de surge ao redor, com portões nas avenidas
        for(float p = 6f; p <= 50f; p += 4f){
            if(Math.abs(p - centre) > 3f){
                add(Blocks.surgeWallLarge, p, 6, 0.95f, "Muralha", 10);
                add(Blocks.surgeWallLarge, p, 50, 0.95f, "Muralha", 10);
                add(Blocks.surgeWallLarge, 6, p, 0.95f, "Muralha", 10);
                add(Blocks.surgeWallLarge, 50, p, 0.95f, "Muralha", 10);
            }
        }

        //heróis: os cinco T5 terrestres, patrulhando em anéis ao redor do núcleo
        heroes.add(new Hero(UnitTypes.reign, 9f, 0));
        heroes.add(new Hero(UnitTypes.corvus, 12f, 1));
        heroes.add(new Hero(UnitTypes.toxopid, 15f, 2));
        heroes.add(new Hero(UnitTypes.conquer, 12f, 3));
        heroes.add(new Hero(UnitTypes.collaris, 9f, 2));

        //árvores e pedras em billboard, minérios deitados no chão
        Block[] trees = {Blocks.pine, Blocks.snowPine, Blocks.sporePine, Blocks.whiteTree};
        float[][] treeAt = {{4, 12}, {4, 24}, {4, 40}, {52, 16}, {52, 32}, {52, 44}, {16, 4}, {32, 4},
            {44, 4}, {12, 52}, {28, 52}, {44, 52}, {8, 8}, {48, 8}, {8, 48}};
        for(int i = 0; i < treeAt.length; i++){
            decor.add(new Decor(trees[i % trees.length], treeAt[i][0], treeAt[i][1], 2.6f, true));
        }
        Block[] rocks = {Blocks.shaleBoulder, Blocks.sandBoulder, Blocks.daciteBoulder};
        float[][] rockAt = {{5, 18}, {51, 24}, {20, 52}, {38, 4}, {4, 34}, {52, 38}};
        for(int i = 0; i < rockAt.length; i++){
            decor.add(new Decor(rocks[i % rocks.length], rockAt[i][0], rockAt[i][1], 1.3f, true));
        }
        decor.add(new Decor(Blocks.oreCopper, 8, 25, 1.6f, false));
        decor.add(new Decor(Blocks.oreThorium, 48, 25, 1.6f, false));
        decor.add(new Decor(Blocks.orePetronio, 25, 8, 1.6f, false));
    }

    // ---- overlay: só o botão Voltar e o painel de status ----------------------------------------

    private Table overlay(){
        Table root = new Table();
        root.touchable = Touchable.childrenOnly;

        Table top = new Table();
        top.touchable = Touchable.childrenOnly;
        top.top().left();
        top.button("@back", Icon.left, this::hide).size(180f, 64f).pad(12f);
        root.add(top).grow().row();

        status = new Table();
        status.touchable = Touchable.childrenOnly;
        status.bottom().right();
        root.add(status).grow();
        return root;
    }

    private void showStatus(UnlockableContent content, String role, int level){
        status.clearChildren();
        if(content == null) return;

        float width = Math.min(460f, Core.graphics.getWidth() * 0.92f);
        float height = Math.min(560f, Core.graphics.getHeight() * 0.78f);
        status.table(Styles.black8, panel -> {
            panel.margin(14f);
            panel.table(head -> {
                head.add("[accent]" + role + "[]  [lightgray]Nível " + level).left().growX();
                head.button(Icon.cancel, Styles.clearNonei, () -> {
                    selectedBuilding = null;
                    selectedHero = null;
                    showStatus(null, "", 0);
                }).size(48f);
            }).growX().row();
            panel.pane(inner -> {
                inner.top().left();
                new ContentInfoDialog().buildInfo(inner, content, width - 40f);
            }).size(width, height);
        }).pad(12f);
    }

    private void select(Building building, Hero hero){
        selectedBuilding = building;
        selectedHero = hero;
        if(building != null){
            showStatus(building.block, building.role, building.level);
        }else if(hero != null){
            showStatus(hero.type, "Herói T5", 12);
        }else{
            showStatus(null, "", 0);
        }
    }

    // ---- simulation ------------------------------------------------------------------------------

    @Override
    public void act(float delta){
        super.act(delta);
        if(!isShown()) return;
        float dt = Math.min(Core.graphics.getDeltaTime(), 0.05f);
        time += dt;
        for(Hero hero : heroes){
            float[] target = Hero.waypoint(hero.lane, hero.waypoint + 1);
            float dx = target[0] - hero.gx, dy = target[1] - hero.gy;
            float dist = Mathf.len(dx, dy);
            //velocidade relativa real da unidade, reescalada para a vila
            float step = hero.type.speed * 2.4f * dt;
            if(dist <= step){
                hero.gx = target[0];
                hero.gy = target[1];
                hero.waypoint++;
            }else{
                hero.gx += dx / dist * step;
                hero.gy += dy / dist * step;
                hero.heading = Angles.angle(dx, dy);
            }
            hero.phase += dt * (2f + hero.type.speed * 6f);
        }
    }

    // ---- canvas ----------------------------------------------------------------------------------

    private class VilaCanvas extends Element{
        private final Mat oldTransform = new Mat(), identity = new Mat();
        private final Color tmp = new Color(), tmp2 = new Color();
        private final float[] px = new float[10], py = new float[10];
        private final boolean[] down = new boolean[10];
        private float W, H, tileW, tileH, downX, downY, pinchDist;
        private boolean dragged;

        VilaCanvas(){
            touchable = Touchable.enabled;
            addListener(new InputListener(){
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(pointer < 0 || pointer >= down.length) return false;
                    down[pointer] = true;
                    px[pointer] = x;
                    py[pointer] = y;
                    if(countDown() == 1){
                        downX = x;
                        downY = y;
                        dragged = false;
                    }else if(countDown() == 2){
                        pinchDist = pinchDistance();
                        dragged = true;
                    }
                    return true;
                }

                @Override
                public void touchDragged(InputEvent event, float x, float y, int pointer){
                    if(pointer < 0 || pointer >= down.length || !down[pointer]) return;
                    if(countDown() >= 2){
                        px[pointer] = x;
                        py[pointer] = y;
                        float dist = pinchDistance();
                        if(pinchDist > 0f && dist > 0f){
                            zoom = Mathf.clamp(zoom * dist / pinchDist, 0.55f, 2.8f);
                        }
                        pinchDist = dist;
                        return;
                    }
                    float dx = x - px[pointer], dy = y - py[pointer];
                    px[pointer] = x;
                    py[pointer] = y;
                    if(Mathf.len(x - downX, y - downY) > 12f) dragged = true;
                    if(dragged){
                        camX = Mathf.clamp(camX + dx, -W * 0.6f, W * 0.6f);
                        camY = Mathf.clamp(camY + dy, -H * 0.6f, H * 0.6f);
                    }
                }

                @Override
                public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                    if(pointer < 0 || pointer >= down.length) return;
                    boolean wasDown = down[pointer];
                    down[pointer] = false;
                    if(wasDown && !dragged && countDown() == 0){
                        tap(x, y);
                    }
                }

                @Override
                public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY){
                    zoom = Mathf.clamp(zoom * (amountY > 0f ? 0.9f : 1.1f), 0.55f, 2.8f);
                    return true;
                }
            });
        }

        private float frac(float v){
            return v - (float)Math.floor(v);
        }

        private int countDown(){
            int n = 0;
            for(boolean d : down) if(d) n++;
            return n;
        }

        private float pinchDistance(){
            int first = -1;
            for(int i = 0; i < down.length; i++){
                if(!down[i]) continue;
                if(first < 0) first = i;
                else return Mathf.len(px[i] - px[first], py[i] - py[first]);
            }
            return 0f;
        }

        //projeção dimétrica 2:1: gx para sudeste, gy para sudoeste
        private float isoX(float gx, float gy){
            return W / 2f + camX + (gx - gy) * tileW / 2f;
        }

        private float isoY(float gx, float gy){
            return H / 2f + camY - (gx + gy - grid) * tileH / 2f;
        }

        private void tap(float sx, float sy){
            //herói primeiro: o sprite em billboard é o alvo visual
            Hero bestHero = null;
            float bestDist = Float.MAX_VALUE;
            for(Hero hero : heroes){
                float size = heroSize(hero);
                float dist = Mathf.len(sx - isoX(hero.gx, hero.gy),
                    sy - (isoY(hero.gx, hero.gy) + size * 0.35f));
                if(dist < size * 0.55f && dist < bestDist){
                    bestDist = dist;
                    bestHero = hero;
                }
            }
            if(bestHero != null){
                select(null, bestHero);
                return;
            }

            //inversa da projeção, descontando a altura média dos prismas
            float dx = (sx - W / 2f - camX) / (tileW / 2f);
            float dy = -(sy - tileH * 0.8f - H / 2f - camY) / (tileH / 2f);
            float gx = centre + (dx + dy) / 2f, gy = centre + (dy - dx) / 2f;
            Building best = null;
            for(Building b : buildings){
                float half = b.block.size / 2f + 0.5f;
                if(Math.abs(gx - b.gx) <= half && Math.abs(gy - b.gy) <= half){
                    if(best == null || b.gx + b.gy > best.gx + best.gy) best = b;
                }
            }
            select(best, null);
        }

        private float heroSize(Hero hero){
            //hitSize real em unidades de mundo (8 por tile), levemente ampliado para leitura
            return hero.type.hitSize / 8f * tileW * 1.05f;
        }

        @Override
        public void draw(){
            W = Core.graphics.getWidth();
            H = Core.graphics.getHeight();
            tileW = Math.min(W / 58f, H / 33f) * zoom;
            tileH = tileW / 2f;

            oldTransform.set(Draw.trans());
            Draw.trans(identity);
            Draw.blend();
            Gl.disable(Gl.cullFace);

            drawSky();
            drawGround();

            drawOrder.clear();
            drawOrder.addAll(decor);
            drawOrder.addAll(buildings);
            drawOrder.addAll(heroes);
            drawOrder.sort(Comparator.comparingDouble(VilaCanvas::depth));
            for(Object item : drawOrder){
                if(item instanceof Building b) drawBuilding(b);
                else if(item instanceof Hero h) drawHero(h);
                else if(item instanceof Decor d) drawDecor(d);
            }

            Draw.color();
            Lines.stroke(1f);
            Draw.trans(oldTransform);
        }

        private static double depth(Object item){
            if(item instanceof Building b) return b.gx + b.gy;
            if(item instanceof Hero h) return h.gx + h.gy;
            Decor d = (Decor)item;
            return d.gx + d.gy;
        }

        private void drawSky(){
            //gradiente em faixas + estrelas fixas
            int bands = 24;
            for(int i = 0; i < bands; i++){
                tmp.set(skyBottom).lerp(skyTop, (float)i / (bands - 1));
                Draw.color(tmp);
                Fill.crect(0f, H * i / bands, W, H / bands + 1f);
            }
            Draw.color(Color.white, 0.75f);
            for(int i = 0; i < 140; i++){
                float sx = frac(Mathf.sin(i * 127.1f) * 43758.5f) * W;
                float sy = H * (0.35f + 0.65f * frac(Mathf.sin(i * 311.7f) * 12543.8f));
                float tw = 0.5f + Mathf.absin(time * 2f + i, 1f, 0.5f);
                Fill.circle(sx, sy, 1.1f * tw);
            }
            Draw.color();
        }

        private TextureRegion floorAt(int gx, int gy){
            boolean avenue = Math.abs(gx - centre) <= 1 || Math.abs(gy - centre) <= 1;
            boolean ring = Math.abs(Math.abs(gx - centre) - 12) <= 1 || Math.abs(Math.abs(gy - centre) - 12) <= 1;
            if(avenue) return Blocks.metalFloor3.region;
            if(ring && gx >= 14 && gx <= 42 && gy >= 14 && gy <= 42) return Blocks.darkPanel3.region;
            if(gx < 6 || gx > 49 || gy < 6 || gy > 49){
                return ((gx + gy) & 1) == 0 ? Blocks.shale.region : Blocks.dirt.region;
            }
            return ((gx + gy) & 1) == 0 ? Blocks.metalFloor.region : Blocks.metalTiles5.region;
        }

        private void drawGround(){
            //ilha flutuante: laterais de rocha sob o losango da vila
            float drop = tileW * 3.2f;
            float nx = isoX(0, 0), ny = isoY(0, 0);
            float ex = isoX(grid, 0), ey = isoY(grid, 0);
            float sx = isoX(grid, grid), sy = isoY(grid, grid);
            float wx = isoX(0, grid), wy = isoY(0, grid);
            Draw.color(rockLeft);
            poly(wx, wy, sx, sy, sx, sy - drop, wx, wy - drop);
            Draw.color(rockRight);
            poly(sx, sy, ex, ey, ex, ey - drop, sx, sy - drop);
            Draw.color();

            for(int gx = 0; gx < grid; gx++){
                for(int gy = 0; gy < grid; gy++){
                    TextureRegion floor = floorAt(gx, gy);
                    if(floor == null || !floor.found()) continue;
                    float c = Color.whiteFloatBits;
                    Draw.quad(floor,
                        isoX(gx, gy + 1), isoY(gx, gy + 1), c,
                        isoX(gx, gy), isoY(gx, gy), c,
                        isoX(gx + 1, gy), isoY(gx + 1, gy), c,
                        isoX(gx + 1, gy + 1), isoY(gx + 1, gy + 1), c);
                }
            }
            Draw.color();
        }

        /** Losango do topo de um prisma, já elevado. Ordem dos vértices: SO, NO, NE, SE. */
        private float[] topCorners(float gx, float gy, float half, float lift){
            return new float[]{
                isoX(gx - half, gy + half), isoY(gx - half, gy + half) + lift,
                isoX(gx - half, gy - half), isoY(gx - half, gy - half) + lift,
                isoX(gx + half, gy - half), isoY(gx + half, gy - half) + lift,
                isoX(gx + half, gy + half), isoY(gx + half, gy + half) + lift
            };
        }

        private void poly(float... points){
            Fill.polyBegin();
            for(int i = 0; i + 1 < points.length; i += 2){
                Fill.polyPoint(points[i], points[i + 1]);
            }
            Fill.polyEnd();
        }

        private void quad(TextureRegion region, float[] corners, float color){
            Draw.quad(region,
                corners[0], corners[1], color,
                corners[2], corners[3], color,
                corners[4], corners[5], color,
                corners[6], corners[7], color);
        }

        private void drawBuilding(Building b){
            float half = b.block.size / 2f;
            float lift = b.height * tileW * 0.55f;
            float[] base = topCorners(b.gx, b.gy, half, 0f);
            float[] top = topCorners(b.gx, b.gy, half, lift);

            //sombra no chão
            Draw.color(Color.black, 0.35f);
            poly(
                base[0] + tileW * 0.18f, base[1] - tileH * 0.18f,
                base[2] + tileW * 0.18f, base[3] - tileH * 0.18f,
                base[4] + tileW * 0.18f, base[5] - tileH * 0.18f,
                base[6] + tileW * 0.18f, base[7] - tileH * 0.18f);

            //laterais extrudadas, sombreadas a partir da cor real do bloco
            tmp.set(b.block.mapColor).lerp(rockRight, 0.55f);
            Draw.color(tmp2.set(tmp).mul(0.62f));
            poly(base[0], base[1], base[6], base[7], top[6], top[7], top[0], top[1]);
            Draw.color(tmp2.set(tmp).mul(0.85f));
            poly(base[6], base[7], base[4], base[5], top[4], top[5], top[6], top[7]);

            //topo: o ícone composto real do bloco, mapeado no losango
            TextureRegion icon = b.block.fullIcon != null && b.block.fullIcon.found()
                ? b.block.fullIcon : b.block.region;
            if(icon != null && icon.found()){
                quad(icon, top, Color.whiteFloatBits);
            }
            Draw.color();

            drawBuildingFx(b, top, lift);

            if(b == selectedBuilding){
                float pulse = 0.65f + Mathf.absin(time * 4f, 1f, 0.35f);
                Lines.stroke(Math.max(2f, tileW * 0.07f), tmp.set(gold).a(pulse));
                for(int i = 0; i < 4; i++){
                    int j = (i + 1) % 4;
                    Lines.line(base[i * 2], base[i * 2 + 1], base[j * 2], base[j * 2 + 1]);
                }
                label(b.block.localizedName, isoX(b.gx, b.gy), top[3] + tileW * 0.55f, gold);
            }
            Draw.color();
            Lines.stroke(1f);
        }

        private void drawBuildingFx(Building b, float[] top, float lift){
            float cx = isoX(b.gx, b.gy), cy = isoY(b.gx, b.gy) + lift;
            String name = b.block.name;

            //camadas reais do bloco: rotator girando, luzes e calor pulsando
            TextureRegion rotator = Core.atlas.find(name + "-rotator");
            if(rotator.found()){
                float angle = time * 140f;
                float half = b.block.size / 2f;
                float[] corners = new float[8];
                float[][] local = {{-half, half}, {-half, -half}, {half, -half}, {half, half}};
                for(int i = 0; i < 4; i++){
                    Vec2 v = Tmp.v1.set(local[i][0], local[i][1]).rotate(angle);
                    corners[i * 2] = isoX(b.gx + v.x, b.gy + v.y);
                    corners[i * 2 + 1] = isoY(b.gx + v.x, b.gy + v.y) + lift + 2f;
                }
                quad(rotator, corners, Color.whiteFloatBits);
            }
            TextureRegion lights = Core.atlas.find(name + "-lights");
            if(!lights.found()) lights = Core.atlas.find(name + "-light");
            if(lights.found()){
                float a = 0.45f + Mathf.absin(time * 3f + b.gx, 1f, 0.55f);
                quad(lights, topCorners(b.gx, b.gy, b.block.size / 2f, lift + 2f),
                    tmp.set(1f, 1f, 1f, a).toFloatBits());
            }
            TextureRegion heat = Core.atlas.find(name + "-heat");
            if(heat.found()){
                float a = 0.25f + Mathf.absin(time * 2.2f + b.gy, 1f, 0.4f);
                quad(heat, topCorners(b.gx, b.gy, b.block.size / 2f, lift + 2f),
                    tmp.set(1f, 0.75f, 0.45f, a).toFloatBits());
            }

            if(b.block == Blocks.coreNucleus){
                //torre de reparo no topo da prefeitura, varrendo a vila e curando o herói próximo
                float size = tileW * 1.9f;
                float angle = Mathf.sin(time * 0.7f) * 70f;
                Draw.color(Color.white);
                Draw.rect(Blocks.repairTurret.fullIcon, cx, cy + size * 0.32f, size, size, angle * 0.35f);
                Hero near = null;
                float best = Float.MAX_VALUE;
                for(Hero h : heroes){
                    float d = Mathf.len(h.gx - b.gx, h.gy - b.gy);
                    if(d < best){
                        best = d;
                        near = h;
                    }
                }
                if(near != null && best < 16f && Mathf.absin(time * 0.9f, 1f, 1f) > 0.25f){
                    float hx = isoX(near.gx, near.gy), hy = isoY(near.gx, near.gy) + heroSize(near) * 0.5f;
                    Lines.stroke(Math.max(1.5f, tileW * 0.06f), tmp.set(beam).a(0.55f));
                    Lines.line(cx, cy + size * 0.45f, hx, hy);
                    Lines.stroke(1f);
                }
            }else if(b.block == Blocks.forceProjector){
                float r = tileW * 3.4f * (1f + Mathf.absin(time * 2f, 1f, 0.04f));
                Draw.color(Pal.accent, 0.07f);
                Fill.circle(cx, cy + r * 0.35f, r);
                Lines.stroke(Math.max(1.5f, tileW * 0.05f), tmp.set(Pal.accent).a(0.5f));
                Lines.circle(cx, cy + r * 0.35f, r);
                Lines.stroke(1f);
            }else if(b.block == Blocks.advancedLaunchPad){
                TextureRegion pod = Core.atlas.find("advanced-launch-pad-pod");
                if(pod.found()){
                    float size = tileW * 2.6f;
                    float bob = Mathf.sin(time * 1.6f) * tileH * 0.35f;
                    Draw.color(Color.white);
                    Draw.rect(pod, cx, cy + size * 0.42f + bob, size, size);
                }
            }else if(b.block == Blocks.thoriumReactor || b.block == Blocks.impactReactor){
                Draw.blend(Blending.additive);
                Draw.color(Pal.accent, 0.10f + Mathf.absin(time * 3f, 1f, 0.06f));
                Fill.circle(cx, cy, tileW * 1.7f);
                Draw.blend();
            }
            Draw.color();
        }

        private void drawHero(Hero hero){
            float sx = isoX(hero.gx, hero.gy), sy = isoY(hero.gx, hero.gy);
            float size = heroSize(hero);
            float bob = Math.abs(Mathf.sin(hero.phase)) * tileH * 0.22f;

            //sombra elíptica no chão
            Draw.color(Color.black, 0.4f);
            Draw.rect("circle-shadow", sx, sy, size * 0.95f, size * 0.42f);

            if(hero == selectedHero){
                Lines.stroke(Math.max(2f, tileW * 0.07f), gold);
                Lines.circle(sx, sy, size * 0.52f);
                Lines.stroke(1f);
            }

            //billboard cilíndrico: sprite sempre em pé, virado para o jogador,
            //com uma inclinação leve na direção da marcha
            float tilt = Mathf.clamp(Mathf.sinDeg(hero.heading) * 16f, -16f, 16f);
            TextureRegion icon = hero.type.fullIcon != null && hero.type.fullIcon.found()
                ? hero.type.fullIcon : hero.type.region;
            Draw.color(Color.white);
            if(icon != null && icon.found()){
                Draw.rect(icon, sx, sy + size * 0.34f + bob, size, size * 0.94f, tilt);
            }
            Draw.color();

            //nome e vida do herói
            float barW = size * 0.72f, barY = sy + size * 0.86f + bob;
            Draw.color(Color.black, 0.65f);
            Fill.crect(sx - barW / 2f - 1f, barY - 1f, barW + 2f, 6f);
            Draw.color(Color.valueOf("4de08a"));
            Fill.crect(sx - barW / 2f, barY, barW, 4f);
            Draw.color();
            label(hero.type.localizedName, sx, barY + tileW * 0.42f, Color.white);
        }

        private void drawDecor(Decor d){
            float sx = isoX(d.gx, d.gy), sy = isoY(d.gx, d.gy);
            TextureRegion icon = d.block.fullIcon != null && d.block.fullIcon.found()
                ? d.block.fullIcon : d.block.region;
            if(icon == null || !icon.found()) return;
            if(d.billboard){
                float size = tileW * d.scale;
                Draw.color(Color.black, 0.35f);
                Draw.rect("circle-shadow", sx, sy, size * 0.8f, size * 0.34f);
                Draw.color(Color.white);
                Draw.rect(icon, sx, sy + size * 0.36f, size, size);
            }else{
                quad(icon, topCorners(d.gx, d.gy, d.scale / 2f, 1f), Color.whiteFloatBits);
            }
            Draw.color();
        }

        private void label(String text, float x, float y, Color color){
            Fonts.outline.setColor(color);
            Fonts.outline.getData().setScale(Mathf.clamp(tileW / 34f, 0.55f, 1.1f));
            Fonts.outline.draw(text, x, y, Align.center);
            Fonts.outline.getData().setScale(1f);
            Fonts.outline.setColor(Color.white);
        }
    }
}

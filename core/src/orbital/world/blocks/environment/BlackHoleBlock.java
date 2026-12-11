package orbital.world.blocks.environment;

import arc.Core;
import arc.graphics.*;
import arc.scene.style.TextureRegionDrawable;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.util.*;
import arc.util.noise.Simplex;
import orbital.content.Items;
import orbital.content.Planets;
import orbital.content.UnitTypes;
import orbital.entities.Units;
import orbital.game.EventType.UnitDestroyEvent;
import orbital.game.ExpeditionClock;
import orbital.game.GlobalInventory;
import orbital.game.Team;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.Item;
import orbital.type.ItemSeq;
import orbital.world.*;

import static orbital.Vars.*;

/**
 * Visual-only black hole for the Gargantua sector, in the style of the famous reference
 * depictions (Interstellar's Gargantua, the EHT M87* image): a turbulent accretion disk with
 * keplerian rotation, doppler beaming/redshift, a gravitationally lensed far-side image arcing
 * over the shadow, a noisy photon ring, plunging streams stretched by their own velocity,
 * relativistic jets and a starfield bent around the shadow. Drawn procedurally every frame;
 * the block itself is a single non-solid tile placed at the sector centre.
 */
public class BlackHoleBlock extends Prop{
    /** Radius of the black shadow, in world units (the disk spans most of the 1024-tile sector). */
    public float shadowRadius = 380f;
    /** Accretion disk extent as a multiple of the shadow radius. */
    public float diskOuterMul = 7.5f;
    /** Disk tilt: minor/major axis ratio of the projected ellipse. */
    public float diskTilt = 0.30f;
    /** Base rotation of the disk plane on screen, radians. */
    public float diskAngle = -0.32f;

    private static final Color
        ringHot = Color.valueOf("fff3d0"),
        ringMid = Color.valueOf("ffb84d"),
        ringCool = Color.valueOf("f25c14"),
        ringOuter = Color.valueOf("731a05"),
        jetColor = Color.valueOf("7ab8ff");

    public BlackHoleBlock(String name){
        super(name);
        solid = false;
        destructible = false;
        breakable = false;
        unitMoveBreakable = false;
        instantDeconstruct = false;
        health = 999999;
        size = 1;
    }

    @Override
    public void drawBase(Tile tile){
        //the hole is drawn by the space env renderer (see EnvRenderers): a single centre tile
        //would be culled whenever the camera is far from the middle of the max-size sector
    }

    /** Draws the hole centred at a world position. Called every frame by the space env renderer. */
    public void drawAt(float cx, float cy){
        float t = Time.time;
        float inner = shadowRadius * 1.35f;
        float outer = shadowRadius * diskOuterMul;
        float angle = diskAngle + Mathf.sin(t * 0.05f) * 0.045f;

        //deterministic starfield around the hole (the empty floor itself draws nothing);
        //stars near the shadow are displaced radially outward, as if bent by its gravity
        for(int i = 0; i < 7000; i++){
            float sx = cx + (Mathf.randomSeed(i * 13 + 5, 0f, 1f) * 2f - 1f) * 3400f;
            float sy = cy + (Mathf.randomSeed(i * 17 + 9, 0f, 1f) * 2f - 1f) * 3400f;
            float dx = sx - cx, dy = sy - cy;
            float dist = Mathf.sqrt(dx * dx + dy * dy) + 0.001f;
            if(dist < shadowRadius * 3.2f && dist > shadowRadius * 0.9f){
                float push = Math.min(shadowRadius * 0.9f, shadowRadius * shadowRadius * 0.7f / dist);
                sx += dx / dist * push;
                sy += dy / dist * push;
            }
            float tw = 0.35f + 0.65f * Mathf.absin(t * 0.7f + i * 1.37f, 1f, 1f);
            Draw.color(0.75f, 0.85f, 1f, 0.55f * tw);
            Fill.circle(sx, sy, Mathf.randomSeed(i * 3 + 1, 0.8f, 2.2f));
        }

        Draw.blend(Blending.additive);

        //relativistic jets along the polar axis (behind everything)
        Draw.z(Layer.blockProp - 0.02f);
        drawJets(cx, cy, angle, t);

        //far side of the disk, behind the shadow
        Draw.z(Layer.blockProp - 0.01f);
        drawDisk(cx, cy, inner, outer, angle, t, true, false);

        //shadow, soft inner glow and a noisy photon ring
        Draw.z(Layer.blockProp);
        Draw.color(Color.black);
        Fill.circle(cx, cy, shadowRadius * 1.06f);
        Draw.color(0f, 0f, 0f, 1f);
        Fill.circle(cx, cy, shadowRadius);

        float flicker = 0.78f + 0.22f * Mathf.sin(t * 2.3f);
        Draw.color(1f, 0.78f, 0.44f, 0.06f);
        Fill.circle(cx, cy, shadowRadius * 1.28f);
        Draw.color(1f, 0.85f, 0.55f, 0.10f);
        Fill.circle(cx, cy, shadowRadius * 1.12f);

        int ringSegs = 84;
        for(int k = 0; k < ringSegs; k++){
            float a0 = k / (float)ringSegs * Mathf.PI * 2f;
            float a1 = (k + 1) / (float)ringSegs * Mathf.PI * 2f;
            float r0 = photonRadius(a0, t), r1 = photonRadius(a1, t);
            float pulse = 0.75f + 0.25f * Mathf.sin(a0 * 3f - t * 4f);
            Draw.color(1f, 0.86f, 0.62f, 0.20f * flicker * pulse);
            Lines.stroke(6f);
            Lines.line(cx + Mathf.cos(a0) * r0, cy + Mathf.sin(a0) * r0, cx + Mathf.cos(a1) * r1, cy + Mathf.sin(a1) * r1);
            Draw.color(1f, 0.92f, 0.75f, 0.85f * flicker * pulse);
            Lines.stroke(2.2f);
            Lines.line(cx + Mathf.cos(a0) * r0, cy + Mathf.sin(a0) * r0, cx + Mathf.cos(a1) * r1, cy + Mathf.sin(a1) * r1);
        }
        Draw.color(1f, 0.85f, 0.6f, 0.15f);
        Lines.stroke(1f);
        Lines.circle(cx, cy, shadowRadius * 1.22f);

        //lensed image of the far disk arcing over the top of the shadow
        Draw.z(Layer.blockProp + 0.01f);
        drawDisk(cx, cy, inner, outer, angle, t, true, true);

        //inner rim glow, then the near side passing in front of the shadow
        Draw.z(Layer.blockProp + 0.02f);
        Draw.color(1f, 0.9f, 0.66f, 0.34f);
        Lines.stroke(shadowRadius * 0.16f);
        Lines.circle(cx, cy, inner);
        drawDisk(cx, cy, inner, outer, angle, t, false, false);

        //streams plunging from the inner disk into the shadow, stretched by their own velocity
        drawPlunge(cx, cy, inner, angle, t);

        Draw.blend();

        //orbital fragments are ringed over the disk so they never get lost in the glare;
        //normal blending on purpose: additive cyan would blow out to white over the bright disk
        for(Unit unit : Groups.unit){
            if(unit.type != UnitTypes.orbitalFragment || unit.dead) continue;
            float pulse = 0.6f + 0.4f * Mathf.absin(t * 3f, 1f, 1f);
            Draw.color(0.65f, 0.95f, 1f, 0.9f * pulse);
            Lines.stroke(3f);
            Lines.circle(unit.x, unit.y, unit.hitSize * 1.5f);
        }

        Draw.reset();
    }

    private float photonRadius(float ang, float t){
        return shadowRadius * 1.08f * (1f + 0.012f * Mathf.sin(ang * 7f + t * 3f) + 0.008f * Mathf.sin(ang * 13f - t * 2.1f));
    }

    /**
     * Draws one half of the disk (far side when {@code far}, near side otherwise). Inner rings
     * get a puffed three-layer profile; segment brightness/width rides co-rotating simplex
     * turbulence and overlapping ends fake motion blur. With {@code lensed}, the far side is
     * compressed into the bright arc hugging the top of the shadow, as gravity bends it there.
     */
    //region dive loop (phase 1): gravity near the hole, ore bands by depth, timed extraction

    /** Dive length in milliseconds before forced extraction. */
    public static final long diveMillis = 360_000L;
    private static long runStartMs;
    private static boolean runActive;

    /** Tangent speed of orbital fragments, world units per tick. */
    public static final float fragmentSpeed = 1.8f;
    private static long lastFragmentCheck;

    /** Depth band of a fragment: 0 = red (inner), 1 = green (mid), 2 = yellow (outer). */
    public static int fragmentTier(float dist){
        if(dist < 640f) return 0;
        if(dist < 950f) return 1;
        return 2;
    }

    private static final String[] fragmentTierNames = {"Petrônio Vermelho", "Petrônio Verde", "Petrônio Amarelo"};

    /** Keeps four fragments orbiting in each band; mined ones are replaced on a new phase. */
    private static void maintainFragments(float cx, float cy){
        long now = System.currentTimeMillis();
        if(now - lastFragmentCheck < 15_000L) return;
        lastFragmentCheck = now;
        int[] count = new int[3];
        for(Unit unit : Groups.unit){
            if(unit.type == UnitTypes.orbitalFragment && !unit.dead) count[fragmentTier(unit.dst(cx, cy))]++;
        }
        float[][] bands = {{480f, 600f}, {700f, 900f}, {1050f, 1350f}};
        for(int tier = 0; tier < 3; tier++){
            while(count[tier] < 4){
                count[tier]++;
                float ang = Mathf.random(Mathf.PI * 2f);
                float dist = Mathf.random(bands[tier][0], bands[tier][1]);
                Unit unit = UnitTypes.orbitalFragment.create(Team.crux);
                unit.set(
                    Mathf.clamp(cx + Mathf.cos(ang) * dist, 64f, world.unitWidth() - 64f),
                    Mathf.clamp(cy + Mathf.sin(ang) * dist, 64f, world.unitHeight() - 64f));
                unit.add();
                Units.notifyUnitSpawn(unit);
            }
        }
    }

    /** Fragment mined: pays out the petronio of the band it was orbiting in, into the sector core. */
    private static void dropFragment(Unit unit, orbital.world.blocks.storage.CoreBlock.CoreBuild core){
        float cx = world.unitWidth() / 2f, cy = world.unitHeight() / 2f;
        int tier = fragmentTier(unit.dst(cx, cy));
        Item item = tier == 0 ? Items.petronioRed : tier == 1 ? Items.petronioGreen : Items.petronioYellow;
        int amount = tier == 0 ? 14 : tier == 1 ? 11 : 8;
        if(unstableDay()) amount *= 2;
        int space = core.storageCapacity - core.items.get(item);
        if(space <= 0) return;
        amount = Math.min(amount, space);
        core.items.add(item, amount);
        if(ui != null){
            var icon = item.uiIcon;
            ui.showIconToast(icon == null ? Icon.ok : new TextureRegionDrawable(icon),
                "Fragmento orbital: +" + amount + " " + fragmentTierNames[tier], 4f);
        }
    }

    /**
     * Per-frame Gargantua gameplay tick (registered from the space env renderer): player-team
     * flying units fight a 1/r² pull toward the hole, and a 6-minute dive timer starts at the
     * core shelf — on expiry everything in the core is refined and banked to the global
     * inventory and the player is pulled out to the planet map.
     */
    public static void tickRun(){
        if(state.rules == null || state.rules.sector == null || state.rules.sector.planet != Planets.gargantua || state.isMenu()) return;
        var core = state.rules.defaultTeam.core();
        if(core == null || player == null || player.unit() == null) return;

        float cx = world.unitWidth() / 2f, cy = world.unitHeight() / 2f;

        if(!state.isPaused()){
            float gravityScale = (1f - 0.12f * anchorLevel()) * (unstableDay() ? 2f : 1f);
            for(Unit unit : Groups.unit){
                if(unit.team != state.rules.defaultTeam || !unit.isFlying()) continue;
                float dx = cx - unit.x, dy = cy - unit.y;
                float d2 = dx * dx + dy * dy;
                if(d2 < 1f) continue;
                float d = Mathf.sqrt(d2);
                //equilibrium inward drift is accel/drag (~0.04): keep it below the slowest unit
                //speeds at the core shelf (r=440 -> ~0.37 u/tick), only becoming inescapable
                //deep inside the shadow (r<250)
                float accel = Math.min(0.3f, 2500f / d2) * gravityScale;
                unit.vel.add(dx / d * accel * Time.delta, dy / d * accel * Time.delta);
            }
            int tank = tankLevel();
            if(tank > 0 && player.unit().health < player.unit().maxHealth()){
                player.unit().heal(0.02f * tank * Time.delta);
            }

            //orbital fragments ride their orbit: constant tangent velocity around the hole
            for(Unit unit : Groups.unit){
                if(unit.type != UnitTypes.orbitalFragment) continue;
                float dx = unit.x - cx, dy = unit.y - cy;
                float d = Mathf.sqrt(dx * dx + dy * dy);
                if(d < 1f) continue;
                float sp = fragmentSpeed * (unstableDay() ? 1.4f : 1f);
                unit.vel.set(-dy / d * sp, dx / d * sp);
                unit.rotation = Mathf.atan2(dy, dx) * Mathf.radDeg + 90f;
            }
            maintainFragments(cx, cy);
        }

        Unit playerUnit = player.unit();
        long now = System.currentTimeMillis();
        if(!runActive){
            if(playerUnit.dst(core.x, core.y) < 120f){
                runActive = true;
                runStartMs = now;
                runMinDist = Float.MAX_VALUE;
                registerDiveDay();
                if(ui != null){
                    String msg = "Mergulho iniciado: 6:00 — colete petrônio nos anéis e volte ao núcleo";
                    if(unstableDay()) msg += " | SINGULARIDADE INSTÁVEL: gravidade e Ecos ×2 hoje!";
                    int best = bestDepth();
                    if(best != Integer.MAX_VALUE) msg += " | Recorde de profundidade: " + best;
                    ui.showIconToast(Icon.ok, msg, 5f);
                }
            }
            return;
        }

        runMinDist = Math.min(runMinDist, playerUnit.dst(cx, cy));

        if(now - runStartMs >= diveMillis){
            runActive = false;
            bankRun(core);
            var sector = state.rules.sector;
            Core.app.post(() -> {
                logic.reset();
                ui.planet.viewPlanet(Planets.gargantua, false);
                ui.planet.show();
                ui.planet.selectSector(sector);
            });
        }
    }

    /** Drains the sector core into the global inventory, refining petronio like an expedition. */
    private static void bankRun(orbital.world.blocks.storage.CoreBlock.CoreBuild core){
        updateDepthRecord();
        if(core.items.total() <= 0) return;
        ItemSeq collected = new ItemSeq();
        collected.add(core.items);
        core.items.clear();
        ItemSeq refined = ExpeditionClock.refinePetronio(collected);
        //collector upgrade: bonus copies of everything banked
        int collector = collectorLevel();
        if(collector > 0){
            ItemSeq bonus = new ItemSeq();
            for(var stack : refined) bonus.add(stack.item, (int)(stack.amount * 0.08f * collector));
            refined.add(bonus);
        }
        //daily streak bonus: extra echoes per consecutive dive day (doubled while unstable)
        int streak = streakLevel();
        if(streak > 0){
            int bonus = streakEchoBonus(streak, unstableDay());
            if(bonus > 0) refined.add(Items.eclipseEcho, bonus);
        }
        GlobalInventory.add(refined);
        if(ui != null) ui.showIconToast(Icon.ok, "Extração concluída: " + GlobalInventory.format(refined), 5f);
        buyUpgrades();
    }

    //region eclipse echoes & dive upgrades (phase 2)

    private static final String anchorKey = "bh-anchor", collectorKey = "bh-collector", tankKey = "bh-tank";
    public static final int maxUpgradeLevel = 5;
    private static final String[] upgradeNames = {"Âncora Gravitacional", "Coletor Magnético", "Tanque do Vazio"};
    private static final String[] upgradeKeys = {anchorKey, collectorKey, tankKey};

    public static int anchorLevel(){ return Core.settings.getInt(anchorKey, 0); }
    public static int collectorLevel(){ return Core.settings.getInt(collectorKey, 0); }
    public static int tankLevel(){ return Core.settings.getInt(tankKey, 0); }

    /** Echo cost of going from {@code level} to {@code level + 1}. */
    public static int upgradeCost(int level){
        return 4 * (level + 1) * (level + 1);
    }

    /** Eclipse Herald kill: drops echoes into the sector core. Orbital fragment kill: pays band petronio. */
    public static void onUnitDestroyed(UnitDestroyEvent event){
        Unit unit = event.unit;
        if(unit == null) return;
        boolean fragment = unit.type == UnitTypes.orbitalFragment;
        if(!fragment && !unit.type.name.contains("eclipse-herald")) return;
        if(state.rules == null || state.rules.sector == null || state.rules.sector.planet != Planets.gargantua) return;
        var core = state.rules.defaultTeam.core();
        if(core == null) return;
        if(fragment){
            dropFragment(unit, core);
            return;
        }
        int amount = Math.max(2, Math.min(8, Math.round(unit.type.hitSize / 3f)));
        if(unstableDay()) amount *= 2;
        int space = core.storageCapacity - core.items.get(Items.eclipseEcho);
        if(space <= 0) return;
        amount = Math.min(amount, space);
        core.items.add(Items.eclipseEcho, amount);
        if(ui != null){
            var icon = Items.eclipseEcho.uiIcon;
            ui.showIconToast(icon == null ? Icon.ok : new TextureRegionDrawable(icon),
                "Eco do Eclipse +" + amount, 3f);
        }
    }

    /** Spends banked echoes on the cheapest available upgrade level, repeatedly. */
    private static void buyUpgrades(){
        for(int iter = 0; iter < 30; iter++){
            int best = -1, bestCost = Integer.MAX_VALUE;
            for(int i = 0; i < upgradeKeys.length; i++){
                int lvl = Core.settings.getInt(upgradeKeys[i], 0);
                if(lvl >= maxUpgradeLevel) continue;
                int cost = upgradeCost(lvl);
                if(cost < bestCost){
                    bestCost = cost;
                    best = i;
                }
            }
            if(best < 0 || GlobalInventory.items().get(Items.eclipseEcho) < bestCost) return;
            GlobalInventory.items().remove(Items.eclipseEcho, bestCost);
            int next = Core.settings.getInt(upgradeKeys[best], 0) + 1;
            Core.settings.put(upgradeKeys[best], next);
            GlobalInventory.save();
            if(ui != null){
                var icon = Items.eclipseEcho.uiIcon;
                ui.showIconToast(icon == null ? Icon.ok : new TextureRegionDrawable(icon),
                    upgradeNames[best] + " aprimorado (nível " + next + ")", 4f);
            }
        }
    }

    //region daily streak, unstable singularity & depth record (phase 3)

    private static final String streakKey = "bh-streak", lastDayKey = "bh-last-day", bestDepthKey = "bh-best-depth";
    private static float runMinDist = Float.MAX_VALUE;

    public static long epochDay(){
        return System.currentTimeMillis() / 86_400_000L;
    }

    /** The unstable singularity hits roughly one day per week (deterministic, same for everyone). */
    public static boolean unstableOn(long epochDay){
        return epochDay % 7L == 5L;
    }

    public static boolean unstableDay(){
        return unstableOn(epochDay());
    }

    /** Streak after diving today: same day keeps it, yesterday extends it, any gap restarts at 1. */
    public static int nextStreak(int streak, long lastDay, long today){
        if(lastDay == today) return streak;
        if(lastDay == today - 1) return streak + 1;
        return 1;
    }

    /** Extra echoes banked per streak day, capped at a week; doubled while the singularity is unstable. */
    public static int streakEchoBonus(int streak, boolean unstable){
        return Math.min(streak, 7) * (unstable ? 2 : 1);
    }

    public static int streakLevel(){
        return Core.settings.getInt(streakKey, 0);
    }

    /** Closest approach to the centre ever banked, in world units (Integer.MAX_VALUE = never dived). */
    public static int bestDepth(){
        return Core.settings.getInt(bestDepthKey, Integer.MAX_VALUE);
    }

    private static void registerDiveDay(){
        long today = epochDay();
        long last = Core.settings.getLong(lastDayKey, -1L);
        Core.settings.put(streakKey, nextStreak(streakLevel(), last, today));
        Core.settings.put(lastDayKey, today);
    }

    private static void updateDepthRecord(){
        if(runMinDist == Float.MAX_VALUE) return;
        int d = (int)runMinDist;
        if(d < bestDepth()){
            Core.settings.put(bestDepthKey, d);
            if(ui != null) ui.showIconToast(Icon.ok, "Novo recorde de profundidade: " + d + " do centro", 5f);
        }
    }

    //endregion

    //endregion

    private void drawDisk(float cx, float cy, float inner, float outer, float angle, float t, boolean far, boolean lensed){
        int rings = 24;
        float cosA = Mathf.cos(angle), sinA = Mathf.sin(angle);
        for(int i = 0; i < rings; i++){
            float fr = i / (float)(rings - 1);
            float r = inner * Mathf.pow(outer / inner, fr);
            int segs = Math.max(14, Math.min(64, (int)(r / 9f)));
            float omega = 0.9f * Mathf.pow(inner / r, 1.5f);
            float wdt = Mathf.lerp(7f, 2f, fr);
            Color base = diskColor(fr);
            int layers = fr < 0.5f ? 3 : 1;
            for(int li = 0; li < layers; li++){
                float layerOff = layers == 1 ? 0f : (li - 1) * r * 0.014f;
                float layerAlpha = layers == 1 || li == 1 ? 1f : 0.42f;
                float layerWidth = layers == 1 || li == 1 ? wdt : wdt * 0.65f;
                for(int s = 0; s < segs; s++){
                    float a0 = (s + t * omega) / segs * Mathf.PI * 2f;
                    float step = Mathf.PI * 2f / segs;
                    float a1 = a0 + step;
                    //overlap the segment end into the next one: velocity-stretched streaks
                    float a1x = a1 + step * 0.55f;
                    float ex0 = Mathf.cos(a0) * r, ey0 = Mathf.sin(a0) * r * diskTilt + layerOff;
                    float ex1 = Mathf.cos(a1x) * r, ey1 = Mathf.sin(a1x) * r * diskTilt + layerOff;
                    //the disk's local +y half passes behind the shadow
                    if(far != (ey0 - layerOff > 0f)) continue;
                    //outer disk breaks into streaks
                    float hash = Mathf.randomSeed(i * 733 + s * 37, 0f, 1f);
                    if(hash < fr * 0.42f) continue;

                    float x0 = ex0 * cosA - ey0 * sinA + cx, y0 = ex0 * sinA + ey0 * cosA + cy;
                    float x1 = ex1 * cosA - ey1 * sinA + cx, y1 = ex1 * sinA + ey1 * cosA + cy;
                    if(lensed){
                        y0 = cy - shadowRadius * 1.03f - (y0 - cy) * 0.35f;
                        y1 = cy - shadowRadius * 1.03f - (y1 - cy) * 0.35f;
                    }
                    //co-rotating turbulence: pattern fixed in the rotating frame, animated in z
                    float turb = Mathf.clamp(0.7f + 0.55f * Simplex.noise3d(11, 3, 0.55, 0.9,
                        Mathf.cos(a0 * 2.3f), Mathf.sin(a0 * 2.3f), t * 0.25f + fr * 4f), 0.15f, 1.3f);
                    //doppler: approaching limb (left) brighter and whiter, receding limb dimmer and redder
                    float doppler = Mathf.clamp(0.78f - 0.45f * Mathf.cos(a0), 0.32f, 1.22f);
                    float flick = 0.85f + 0.3f * Mathf.sin(t * 3f + i * 1.7f + s * 0.9f);
                    float alpha = (1f - fr * 0.68f) * doppler * flick * turb * layerAlpha * (lensed ? 0.55f : 1f);
                    Tmp.c1.set(base).lerp(Color.white, Math.max(0f, doppler - 0.8f) * 0.8f).a(alpha);
                    if(doppler < 0.55f) Tmp.c1.lerp(ringOuter, (0.55f - doppler) * 0.9f);
                    if(lensed) Tmp.c1.lerp(ringCool, 0.35f);
                    Draw.color(Tmp.c1);
                    Lines.stroke(layerWidth * (0.75f + 0.35f * turb));
                    Lines.line(x0, y0, x1, y1);
                }
            }
        }
    }

    /** Jets as accelerating particle streaks along the polar axis, stretched by their own speed. */
    private void drawJets(float cx, float cy, float angle, float t){
        float axisX = -Mathf.sin(angle), axisY = Mathf.cos(angle);
        float len = shadowRadius * 6.5f * (0.9f + 0.1f * Mathf.sin(t * 1.7f));
        for(int side = -1; side <= 1; side += 2){
            //faint continuous core under the particles
            Draw.color(jetColor.r, jetColor.g, jetColor.b, 0.03f);
            Lines.stroke(shadowRadius * 0.08f);
            Lines.line(cx + axisX * shadowRadius * 1.1f * side, cy + axisY * shadowRadius * 1.1f * side,
                cx + axisX * len * side, cy + axisY * len * side);

            for(int i = 0; i < 36; i++){
                float seed = Mathf.randomSeed(i * 37 + side * 7 + 3, 0f, 1f);
                float praw = seed * 5.3f + t * (0.045f + 0.05f * seed);
                float q = praw - (int)praw;
                //quadratic position: constant acceleration away from the poles
                float dist = shadowRadius * 1.2f + len * q * q;
                float trail = 26f + 150f * q;
                float a0 = dist - trail * 0.15f, a1 = dist + trail * 0.85f;
                Tmp.c1.set(jetColor).lerp(Color.white, (1f - q) * 0.35f).a((1f - q) * 0.33f);
                Draw.color(Tmp.c1);
                Lines.stroke(shadowRadius * 0.05f * (1f - q * 0.6f));
                Lines.line(cx + axisX * a0 * side, cy + axisY * a0 * side, cx + axisX * a1 * side, cy + axisY * a1 * side);
            }
        }
    }

    /** Inner-disk material in free fall: radial acceleration inward, streak drawn along its own velocity. */
    private void drawPlunge(float cx, float cy, float inner, float angle, float t){
        float cosA = Mathf.cos(angle), sinA = Mathf.sin(angle);
        float rIn = shadowRadius * 1.03f;
        for(int i = 0; i < 150; i++){
            float seed = Mathf.randomSeed(i * 911 + 7, 0f, 1f);
            float rate = 0.05f * (0.6f + seed * 0.9f);
            float x0 = 0f, y0 = 0f, x1 = 0f, y1 = 0f;
            boolean behind = false;
            for(int k = 0; k < 2; k++){
                float tt = t - k * 0.045f;
                float praw = seed * 9.7f + tt * rate;
                float q = praw - (int)praw;
                //pow 1.7: slow drift far out, accelerating plunge near the shadow
                float r = Mathf.lerp(inner * 1.15f, rIn, Mathf.pow(q, 1.7f));
                float omega = 0.9f * Mathf.pow(inner / r, 1.5f);
                float th = seed * Mathf.PI * 2f + tt * omega * 2.2f;
                float ex = Mathf.cos(th) * r, ey = Mathf.sin(th) * r * diskTilt;
                if(ey > 0f) behind = true;
                if(k == 0){
                    x0 = ex * cosA - ey * sinA + cx;
                    y0 = ex * sinA + ey * cosA + cy;
                }else{
                    x1 = ex * cosA - ey * sinA + cx;
                    y1 = ex * sinA + ey * cosA + cy;
                }
            }
            if(behind) continue;
            float praw = seed * 9.7f + t * rate;
            float q = praw - (int)praw;
            Tmp.c1.set(1f, 0.75f, 0.4f).lerp(Color.white, q * q).a((1f - q) * 0.8f);
            Draw.color(Tmp.c1);
            Lines.stroke(1.5f + 3.5f * q);
            Lines.line(x1, y1, x0, y0);
        }
    }

    private Color diskColor(float fr){
        if(fr < 0.35f) return Tmp.c2.set(ringHot).lerp(ringMid, fr / 0.35f);
        if(fr < 0.75f) return Tmp.c2.set(ringMid).lerp(ringCool, (fr - 0.35f) / 0.4f);
        return Tmp.c2.set(ringCool).lerp(ringOuter, (fr - 0.75f) / 0.25f);
    }
}

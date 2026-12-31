package orbital.graphics.g3d;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.Fx;
import orbital.entities.bullet.*;
import orbital.game.moba.*;
import orbital.game.moba.MobaShots.Kind;
import orbital.graphics.*;
import orbital.type.*;
import orbital.world.Block;
import orbital.world.blocks.defense.turrets.ItemTurret;
import java.util.HashMap;
import java.util.Map;
import static orbital.Vars.*;

/**
 * 2D-style overlay for the shots in flight in the MOBA sector.
 *
 * <p>Every shot is drawn the way the original 2D game draws the projectile of its real
 * {@code BulletType} (from {@code UnitTypes.java} / {@code Blocks.java}), in screen pixels over the
 * 3D scene: the same atlas sprites (front/back colour, shrink, size), {@code Lines} bolts, the
 * {@code LaserBulletType} / {@code ContinuousLaserBulletType} layered beams with their flame-front
 * ellipses, rail streaks, lightning arcs, slag orbs, trails and the Mace flame puffs. The bullet
 * definition is read from the content by unit/weapon name, so sizes and colours are the 2D ones;
 * the rules engine only decides where each shot is.</p>
 */
public final class MobaShots2D{
    private MobaShots2D(){
    }

    /** Screen-space geometry of one shot, recorded by {@link MobaSceneRenderer} for the frame. */
    public static final class Shot{
        public int id;
        public boolean tower;
        public String unit;
        public int tier;
        public MobaShots.Style style;
        /** Pixels per 2D world unit at the shot (8 units = one tile). */
        public float k;
        /** Screen position of the projectile head. */
        public float x, y;
        /** Screen position of the muzzle. */
        public float sx, sy;
        /** Screen direction of travel of the shot, in degrees. */
        public float ang;
        /** Flight progress 0..1 and age in seconds. */
        public float fin, time, total;
        /** Shooter entity id (-1 when unknown) and screen position of the aim point. */
        public int srcId = -1;
        public float ax, ay;
    }

    /** Persistent beam: continuous lasers stay lit while firing, pulse lasers for their 2D lifetime. */
    private static final class BeamFx{
        BulletType type;
        boolean pulse;
        int shotId = -1;
        float sx, sy, ex, ey, k, age;
        /** Seconds a continuous beam stays lit after the last projectile (learned from the attack interval). */
        float hold = contHold, lastSeen = -1f;
        boolean active;
    }

    /** Tapered trail of a shot, sampled in screen pixels (the 2D {@code Trail}). */
    private static final class ShotTrail{
        final FloatSeq pts = new FloatSeq();

        void add(float x, float y, int max){
            pts.add(x, y);
            int limit = Math.max(2, max) * 2;
            if(pts.size > limit) pts.removeRange(0, pts.size - limit - 1);
        }

        void draw(Color color, float widthPx){
            int n = pts.size / 2;
            if(n < 2 || widthPx <= 0.01f) return;
            float[] a = pts.items;
            Draw.color(color);
            for(int i = 0; i < n - 1; i++){
                float x1 = a[i * 2], y1 = a[i * 2 + 1], x2 = a[(i + 1) * 2], y2 = a[(i + 1) * 2 + 1];
                float dx = x2 - x1, dy = y2 - y1, len = (float)Math.hypot(dx, dy);
                if(len < 1e-3f) continue;
                float nx = -dy / len, ny = dx / len;
                float h1 = widthPx * (i / (float)n), h2 = widthPx * ((i + 1) / (float)n);
                Fill.quad(
                    x1 + nx * h1, y1 + ny * h1,
                    x1 - nx * h1, y1 - ny * h1,
                    x2 - nx * h2, y2 - ny * h2,
                    x2 + nx * h2, y2 + ny * h2);
            }
            Draw.reset();
        }
    }

    /** Rail streak (Locus lineEffect / Foreshadow instTrail): full line while active, then fades. */
    private static final class RailFx{
        final Color color = new Color(1f, 1f, 1f, 1f);
        int id;
        float sx, sy, ex, ey, k, age;
        boolean sparks, active;
    }

    private static final float railLife = 0.34f;
    /** How long a continuous beam stays lit after the last projectile, fading out (bridges the attack interval). */
    private static final float contHold = 0.45f;
    private static final int maxLightningPoints = 12;

    private static final Map<String, BulletType> unitBullets = new HashMap<>();
    private static final BulletType[] towerBullets = new BulletType[4];
    private static final IntMap<ShotTrail> trails = new IntMap<>();
    private static final IntMap<RailFx> rails = new IntMap<>();
    private static final IntMap<BeamFx> beams = new IntMap<>();
    private static final IntSet seen = new IntSet();
    private static final IntSeq removeList = new IntSeq();
    private static final Color tint = new Color();
    private static final float[] lx = new float[maxLightningPoints], ly = new float[maxLightningPoints];

    /** Draws every shot of the frame in pixel space (identity transform, after the 3D pass). */
    public static void draw(Seq<Shot> shots, float clock){
        float dt = Core.graphics == null ? 0.016f : Mathf.clamp(Core.graphics.getDeltaTime(), 0f, 0.1f);
        Draw.reset();
        seen.clear();

        for(int i = 0; i < shots.size; i++){
            Shot v = shots.get(i);
            seen.add(v.id);
            BulletType type = bulletFor(v);
            ShotTrail trail = null;
            if(type instanceof BasicBulletType b && b.trailLength > 0){
                trail = trails.get(v.id);
                if(trail == null){
                    trail = new ShotTrail();
                    trails.put(v.id, trail);
                }
                trail.add(v.x, v.y, b.trailLength);
            }
            if(type instanceof RailBulletType rail){
                RailFx rf = rails.get(v.id);
                if(rf == null){
                    rf = new RailFx();
                    rf.id = v.id;
                    boolean sparks = rail.lineEffect != null && rail.lineEffect != Fx.none;
                    Color c = sparks ? rail.hitColor : rail.trailColor;
                    rf.color.set(c == null ? Color.white : c);
                    rf.sparks = sparks;
                    rails.put(v.id, rf);
                }
                rf.sx = v.sx;
                rf.sy = v.sy;
                rf.ex = v.x;
                rf.ey = v.y;
                rf.k = v.k;
                rf.age = 0f;
                rf.active = true;
                continue;
            }
            if(type instanceof ContinuousLaserBulletType || type instanceof LaserBulletType){
                int key = v.srcId >= 0 ? v.srcId : -v.id;
                BeamFx bf = beams.get(key);
                if(bf == null || bf.type != type){
                    bf = new BeamFx();
                    bf.type = type;
                    bf.pulse = type instanceof LaserBulletType;
                    beams.put(key, bf);
                }
                if(bf.pulse){
                    if(bf.shotId != v.id){
                        bf.shotId = v.id;
                        bf.age = 0f;
                    }
                }else{
                    //hold the beam until the next shot (attack interval), like a held trigger in 2D
                    if(bf.lastSeen >= 0f){
                        float interval = clock - bf.lastSeen;
                        if(interval > 0.2f && interval < 4f) bf.hold = Math.max(contHold, interval * 1.15f);
                    }
                    bf.lastSeen = clock;
                    bf.age = 0f;
                }
                bf.sx = v.sx;
                bf.sy = v.sy;
                bf.ex = v.ax != 0f || v.ay != 0f ? v.ax : v.x;
                bf.ey = v.ax != 0f || v.ay != 0f ? v.ay : v.y;
                bf.k = v.k;
                bf.active = true;
                continue;
            }
            drawShot(v, type, trail, clock);
        }

        //persistent beams: continuous while the shooter keeps firing, pulse for the 2D lifetime
        removeList.clear();
        for(IntMap.Entry<BeamFx> en : beams.entries()){
            BeamFx bf = en.value;
            float life = bf.pulse ? Math.max(0.15f, bf.type.lifetime / 60f) : bf.hold;
            float alpha = bf.pulse ? 1f : Mathf.clamp((life - bf.age) / Math.max(0.18f, life * 0.35f), 0f, 1f);
            if(alpha > 0.01f){
                if(bf.type instanceof LaserBulletType laser){
                    drawLaser(laser, bf.sx, bf.sy, bf.ex, bf.ey, bf.k, Mathf.clamp(bf.age / life), alpha);
                }else if(bf.type instanceof ContinuousLaserBulletType cont){
                    drawContinuous(cont, bf.sx, bf.sy, bf.ex, bf.ey, bf.k, clock, alpha);
                }
            }
            if(bf.pulse){
                bf.age += dt;
            }else if(!bf.active){
                bf.age += dt;
            }
            bf.active = false;
            if(bf.age > life) removeList.add(en.key);
        }
        for(int i = 0; i < removeList.size; i++) beams.remove(removeList.get(i));

        //rail streaks: follow the shot, then fade where they ended
        removeList.clear();
        for(IntMap.Entry<RailFx> en : rails.entries()){
            RailFx rf = en.value;
            drawRail(rf);
            if(!rf.active) rf.age += dt;
            rf.active = false;
            if(rf.age > railLife) removeList.add(en.key);
        }
        for(int i = 0; i < removeList.size; i++) rails.remove(removeList.get(i));

        //drop trails of shots that are already gone
        removeList.clear();
        for(IntMap.Entry<ShotTrail> en : trails.entries()) if(!seen.contains(en.key)) removeList.add(en.key);
        for(int i = 0; i < removeList.size; i++) trails.remove(removeList.get(i));

        Draw.reset();
    }

    // ---- real 2D bullet definitions ------------------------------------------------------------

    private static BulletType bulletFor(Shot v){
        if(v.tower) return towerBullet(Mathf.clamp(v.tier, 1, 3));
        return unitBullet(v.unit);
    }

    private static BulletType towerBullet(int tier){
        if(towerBullets[tier] != null) return towerBullets[tier];
        String blockName = tier >= 3 ? "foreshadow" : tier == 2 ? "spectre" : "swarmer";
        String ammoName = tier >= 3 ? "surge-alloy" : tier == 2 ? "thorium" : "blast-compound";
        BulletType out = null;
        Block block = content.block(blockName);
        if(block instanceof ItemTurret turret){
            Item item = content.item(ammoName);
            if(item != null) out = turret.ammoTypes.get(item);
            if(out == null){
                for(BulletType bt : turret.ammoTypes.values()){
                    out = bt;
                    break;
                }
            }
        }
        towerBullets[tier] = out;
        return out;
    }

    private static BulletType unitBullet(String name){
        if(name == null) return null;
        if(unitBullets.containsKey(name)) return unitBullets.get(name);
        BulletType out = null;
        UnitType type = content.unit(name);
        if(type != null && type.weapons.size > 0){
            //same main weapon the 3D scene fires from (largest weapon sprite in the unit catalogue)
            String main = null;
            GroundUnits3D.Unit unit = GroundUnits3D.get(name);
            if(unit != null){
                GroundUnits3D.Weapon best = null;
                for(GroundUnits3D.Weapon w : unit.weapons){
                    if(best == null || w.w * w.h > best.w * best.h) best = w;
                }
                if(best != null) main = best.sprite;
            }
            BulletType matched = null;
            if(main != null){
                for(Weapon w : type.weapons){
                    if(main.equals(w.name)){
                        matched = w.bullet;
                        break;
                    }
                }
            }
            if(matched != null && hasShotLook(matched)){
                out = matched;
            }else{
                //main sprite is a support weapon (Cleroi point defence): the real gun is the strongest visible one
                BulletType best = null;
                float bestDamage = -1f;
                for(Weapon w : type.weapons){
                    if(hasShotLook(w.bullet) && w.bullet.damage > bestDamage){
                        bestDamage = w.bullet.damage;
                        best = w.bullet;
                    }
                }
                out = best != null ? best : (matched != null ? matched : type.weapons.peek().bullet);
            }
        }
        unitBullets.put(name, out);
        return out;
    }

    private static boolean hasShotLook(BulletType bt){
        return bt instanceof BasicBulletType || bt instanceof LaserBulletType || bt instanceof ContinuousLaserBulletType
            || bt instanceof LiquidBulletType || bt instanceof RailBulletType || bt instanceof LightningBulletType
            || bt instanceof ShrapnelBulletType || bt instanceof SapBulletType;
    }

    // ---- dispatch ------------------------------------------------------------------------------

    private static void drawShot(Shot v, BulletType type, ShotTrail trail, float clock){
        if(type instanceof LaserBulletType laser){
            drawLaser(laser, v.sx, v.sy, v.x, v.y, v.k, v.fin, 1f);
        }else if(type instanceof ContinuousLaserBulletType beam){
            drawContinuous(beam, v.sx, v.sy, v.x, v.y, v.k, clock, 1f);
        }else if(type instanceof ShrapnelBulletType shrapnel){
            drawShrapnel(shrapnel, v);
        }else if(type instanceof LaserBoltBulletType bolt){
            drawBasic(bolt, v, trail);
            drawLaserBoltLines(bolt, v);
        }else if(type instanceof BasicBulletType basic){
            drawBasic(basic, v, trail);
        }else if(type instanceof LiquidBulletType liquid){
            drawLiquid(liquid, v);
        }else if(type instanceof LightningBulletType lightning){
            drawLightning(lightning, v);
        }else{
            //plain BulletType: Mace flamethrower and Crawler detonation have no bullet sprite in 2D
            MobaShots.Style st = v.style;
            if(st != null && st.kind == Kind.flame){
                drawFlame(v);
            }else{
                drawBurst(v, st);
            }
        }
    }

    // ---- 2D draw recipes -----------------------------------------------------------------------

    /** BasicBulletType.draw: back sprite, front sprite, shrink over life, size in 2D units. */
    private static void drawBasic(BasicBulletType b, Shot v, ShotTrail trail){
        float fout = 1f - v.fin, k = v.k;
        if(trail != null && b.trailLength > 0) trail.draw(b.trailColor, b.trailWidth * k);
        float shrink = b.shrinkInterp.apply(fout);
        float h = b.height * ((1f - b.shrinkY) + b.shrinkY * shrink) * k;
        float w = b.width * ((1f - b.shrinkX) + b.shrinkX * shrink) * k;
        float spin = b.spin != 0f ? Mathf.randomSeed(v.id, 360f) + v.time * 60f * b.spin : 0f;
        float rot = v.ang + 90f - spin - b.rotationOffset;
        if(b.backRegion != null && b.backRegion.found()){
            Draw.color(b.backColor);
            Draw.rect(b.backRegion, v.x, v.y, w, h, rot);
        }
        if(b.frontRegion != null && b.frontRegion.found()){
            Draw.color(b.frontColor);
            Draw.rect(b.frontRegion, v.x, v.y, w, h, rot);
        }
        Draw.reset();
    }

    /** LaserBoltBulletType.draw: the sprite plus the back/front Lines bolt along the shot. */
    private static void drawLaserBoltLines(LaserBoltBulletType lb, Shot v){
        float k = v.k;
        Draw.color(lb.backColor);
        Lines.stroke(lb.width * k);
        Lines.lineAngleCenter(v.x, v.y, v.ang, lb.height * k);
        Draw.color(lb.frontColor);
        Lines.lineAngleCenter(v.x, v.y, v.ang, lb.height * k / 2f);
        Draw.reset();
    }

    /** LaserBulletType.draw (Corvus): layered line + tip triangle + core circles + side wings. */
    private static void drawLaser(LaserBulletType l, float sx, float sy, float ex, float ey, float k, float fin, float alpha){
        float fout = 1f - fin;
        float dx = ex - sx, dy = ey - sy;
        float dist = (float)Math.hypot(dx, dy);
        if(dist < 0.5f) return;
        float ang = (float)Math.toDegrees(Math.atan2(dy, dx));
        float realLength = Math.min(l.length * k, dist);
        float baseLen = realLength * Mathf.curve(fin, 0f, 0.2f);
        float cwidth = l.width * k, compound = 1f;
        float cs = Mathf.cosDeg(ang), sn = Mathf.sinDeg(ang);

        Lines.lineAngle(sx, sy, ang, baseLen);
        for(Color color : l.colors){
            Draw.color(color.r, color.g, color.b, color.a * alpha);
            cwidth *= l.lengthFalloff;
            Lines.stroke(cwidth * fout);
            Lines.lineAngle(sx, sy, ang, baseLen, false);
            Drawf.tri(sx + cs * baseLen, sy + sn * baseLen, Lines.getStroke(), cwidth * 2f + l.width * k / 2f, ang);
            Fill.circle(sx, sy, cwidth * fout);
            for(int i : Mathf.signs){
                Drawf.tri(sx, sy, l.sideWidth * fout * cwidth, l.sideLength * k * compound, ang + l.sideAngle * i);
            }
            compound *= l.lengthFalloff;
        }
        Draw.reset();
    }

    /** ContinuousLaserBulletType.draw (Vela): layered line with back/front flame-front ellipses. */
    private static void drawContinuous(ContinuousLaserBulletType c, float sx, float sy, float ex, float ey, float k, float clock, float alpha){
        float dx = ex - sx, dy = ey - sy;
        float dist = (float)Math.hypot(dx, dy);
        if(dist < 0.5f) return;
        float ang = (float)Math.toDegrees(Math.atan2(dy, dx));
        float realLength = Math.min(c.length * k, dist);
        float cs = Mathf.cosDeg(ang), sn = Mathf.sinDeg(ang);
        float pulse = 1f + Mathf.absin(clock, 1f, 0.1f);
        float osc = Mathf.absin(clock, c.oscScl, c.oscMag);

        for(int i = 0; i < c.colors.length; i++){
            Color color = c.colors[i];
            Draw.color(color.r * pulse, color.g * pulse, color.b * pulse, color.a * alpha);
            float colorFin = i / (float)(c.colors.length - 1);
            float baseStroke = Mathf.lerp(c.strokeFrom, c.strokeTo, colorFin);
            float stroke = (c.width * k + osc * k) * baseStroke;
            float ellipseLenScl = Mathf.lerp(1f - i / (float)c.colors.length, 1f, c.pointyScaling);
            float frontStart = Math.max(0f, realLength - c.frontLength * k);

            Lines.stroke(stroke);
            Lines.lineAngle(sx, sy, ang, frontStart, false);
            Drawf.flameFront(sx, sy, c.divisions, ang + 180f, c.backLength * k, stroke / 2f);
            Drawf.flameFront(sx + cs * frontStart, sy + sn * frontStart, c.divisions, ang,
                c.frontLength * k * ellipseLenScl, stroke / 2f);
        }
        Draw.reset();
    }

    /** ShrapnelBulletType.draw (Toxopid shotgun): serrated fan + main cone. */
    private static void drawShrapnel(ShrapnelBulletType s, Shot v){
        float k = v.k, fout = 1f - v.fin;
        float dx = v.x - v.sx, dy = v.y - v.sy;
        float dist = (float)Math.hypot(dx, dy);
        if(dist < 0.5f) return;
        float ang = (float)Math.toDegrees(Math.atan2(dy, dx));
        float realLength = Math.min(s.length * k, dist);
        float cs = Mathf.cosDeg(ang), sn = Mathf.sinDeg(ang);

        Draw.color(s.fromColor, s.toColor, v.fin);
        int count = Math.min(s.serrations, (int)(s.serrations * realLength / (s.length * k)));
        for(int i = 0; i < count; i++){
            float px = v.sx + cs * i * s.serrationSpacing * k;
            float py = v.sy + sn * i * s.serrationSpacing * k;
            float sl = Mathf.clamp(fout - s.serrationFadeOffset) * (s.serrationSpaceOffset - i * s.serrationLenScl) * k;
            Drawf.tri(px, py, s.serrationWidth * k, sl, ang + 90f);
            Drawf.tri(px, py, s.serrationWidth * k, sl, ang - 90f);
        }
        Drawf.tri(v.sx, v.sy, s.width * k * fout, realLength + 4f * k, ang);
        Drawf.tri(v.sx, v.sy, s.width * k * fout, 10f * k, ang + 180f);
        Draw.reset();
    }

    /** LiquidBulletType.draw (Atrax): slag orb circle. */
    private static void drawLiquid(LiquidBulletType liquid, Shot v){
        if(liquid.liquid == null) return;
        Draw.color(liquid.liquid.color, Color.white, (1f - v.fin) / 100f);
        Fill.circle(v.x, v.y, liquid.orbSize * v.k);
        Draw.reset();
    }

    /** LightningBulletType (Pulsar): jagged electric arc from the muzzle to the head. */
    private static void drawLightning(LightningBulletType lightning, Shot v){
        float sx = v.sx, sy = v.sy, ex = v.x, ey = v.y;
        float dx = ex - sx, dy = ey - sy, len = (float)Math.hypot(dx, dy);
        if(len < 0.5f) return;
        float nx = -dy / len, ny = dx / len;
        int seg = 9;
        long seed = v.id * 131L + (long)(v.time * 40f);
        float amp = len * 0.07f + v.k * 1.2f;
        lx[0] = sx;
        ly[0] = sy;
        for(int i = 1; i < seg; i++){
            float t = i / (float)seg;
            float off = Mathf.randomSeed(seed + i * 7L, -1f, 1f) * amp * Mathf.sin(t * Mathf.pi);
            lx[i] = sx + dx * t + nx * off;
            ly[i] = sy + dy * t + ny * off;
        }
        lx[seg] = ex;
        ly[seg] = ey;
        float stroke = Math.max(1.6f, v.k * 0.75f);
        Color c = lightning.lightningColor == null ? Color.white : lightning.lightningColor;
        Draw.color(c.r, c.g, c.b, 1f);
        Lines.stroke(stroke);
        for(int i = 0; i < seg; i++) Lines.line(lx[i], ly[i], lx[i + 1], ly[i + 1]);
        for(int i = 1; i < seg; i++) Fill.circle(lx[i], ly[i], stroke * 0.5f);
        Draw.color(1f, 1f, 1f, 1f);
        Lines.stroke(stroke * 0.42f);
        for(int i = 0; i < seg; i++) Lines.line(lx[i], ly[i], lx[i + 1], ly[i + 1]);
        Draw.reset();
    }

    /** Mace flamethrower: the 2D {@code Fx.shootSmallFlame} puffs (light to dark flame circles). */
    private static void drawFlame(Shot v){
        float dx = v.x - v.sx, dy = v.y - v.sy, k = v.k;
        float ang = (float)Math.toDegrees(Math.atan2(dy, dx));
        float nx = -Mathf.sinDeg(ang), ny = Mathf.cosDeg(ang);
        int puffs = 7;
        for(int i = 0; i < puffs; i++){
            float t = i / (float)(puffs - 1);
            float jitter = Mathf.randomSeed(v.id * 13L + i * 7L + (long)(v.time * 30f), -1f, 1f);
            float px = v.sx + dx * t + nx * jitter * k * (0.35f + t * 0.9f);
            float py = v.sy + dy * t + ny * jitter * k * (0.35f + t * 0.9f);
            float r = k * (0.9f + 1.9f * t) * (0.85f + 0.15f * Mathf.sin(v.time * 30f + i));
            tint.set(Pal.lightFlame).lerp(Pal.darkFlame, t * 0.85f);
            Draw.color(tint.r, tint.g, tint.b, Mathf.lerp(0.95f, 0.55f, t));
            Fill.circle(px, py, r);
        }
        Draw.reset();
    }

    /** Crawler detonation / unknown shot: two-tone burst orb in the 2D shot colours. */
    private static void drawBurst(Shot v, MobaShots.Style st){
        if(st == null){
            Draw.color(1f, 1f, 1f, 0.9f);
            Fill.circle(v.x, v.y, v.k * 1.2f);
        }else{
            float pulse = 0.85f + 0.15f * Mathf.sin(v.time * 26f + v.id);
            Draw.color(st.r, st.g, st.b, 0.9f);
            Fill.circle(v.x, v.y, v.k * 2.2f * pulse);
            Draw.color(st.fr, st.fg, st.fb, 1f);
            Fill.circle(v.x, v.y, v.k * 1.05f * pulse);
        }
        Draw.reset();
    }

    /** 2D rail flash: Locus {@code lineEffect} sparks or Foreshadow {@code instTrail} dotted beam. */
    private static void drawRail(RailFx r){
        float k = Math.max(0.01f, r.k);
        float fout = r.active ? 1f : 1f - Mathf.clamp(r.age / railLife);
        if(fout <= 0f) return;
        float dx = r.ex - r.sx, dy = r.ey - r.sy, len = (float)Math.hypot(dx, dy);
        if(len < 0.5f) return;
        float nx = -dy / len, ny = dx / len, ang = (float)Math.toDegrees(Math.atan2(dy, dx));
        Color c = r.color;

        if(r.sparks){
            Draw.color(c.r, c.g, c.b, fout * 0.85f);
            Lines.stroke(k * 2.4f * fout);
            Lines.line(r.sx, r.sy, r.ex, r.ey);
            Draw.color(1f, 1f, 1f, fout);
            Lines.stroke(k * 1.2f * fout + 0.6f);
            Lines.line(r.sx, r.sy, r.ex, r.ey);
            Draw.color(c);
            Lines.stroke(k * 0.9f);
            for(int i = 0; i < 7; i++){
                float t = Mathf.randomSeed(r.id * 31L + i, 0.08f, 0.92f);
                float sl = k * Mathf.randomSeed(r.id * 17L + i, 0.5f, 1f) * (0.3f + 20f * fout * fout);
                float off = Mathf.randomSeed(r.id * 7L + i, -1f, 1f) * k * 1.2f;
                float px = r.sx + dx * t + nx * off, py = r.sy + dy * t + ny * off;
                Lines.lineAngleCenter(px, py, ang + Mathf.randomSeed(r.id * 53L + i, -12f, 12f), sl);
            }
        }else{
            Draw.color(c.r, c.g, c.b, fout * 0.55f);
            Lines.stroke(k * 2.0f * fout);
            Lines.line(r.sx, r.sy, r.ex, r.ey);
            Draw.color(1f, 1f, 1f, fout * 0.95f);
            Lines.stroke(k * 0.7f * fout + 0.4f);
            Lines.line(r.sx, r.sy, r.ex, r.ey);
            float space = Math.max(6f, 20f * k);
            int count = (int)(len / space);
            float size = k * 2.4f * fout + 1f, core = size * 0.45f;
            for(int i = 0; i <= count; i++){
                float t = count == 0 ? 0.5f : i / (float)count;
                float px = r.sx + dx * t, py = r.sy + dy * t;
                Draw.color(c.r, c.g, c.b, fout);
                Fill.crect(px - size / 2f, py - size / 2f, size, size);
                Draw.color(1f, 1f, 1f, fout);
                Fill.crect(px - core / 2f, py - core / 2f, core, core);
            }
        }
        Draw.reset();
    }
}

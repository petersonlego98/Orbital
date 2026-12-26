package orbital.graphics.g3d;

import arc.graphics.*;
import arc.graphics.g3d.*;
import arc.math.*;
import arc.math.geom.*;
import orbital.graphics.g3d.GroundUnits3D.*;

/**
 * Draws a ground unit from its faithful parts ({@link GroundUnits3D}) with the same layout as the
 * 2D {@code UnitType.draw}/{@code Weapon.draw}: body, base, legs/treads and weapons, each part a
 * sprite extruded into an unlit model. All local lengths are sprite pixels; the transform carries
 * the world placement and the scale (world units per sprite pixel, 1/4 for the 2D game size).
 *
 * <p>Pose: standing still (the {@code resetLegs} pose for legged units, baseRotation for weapons).
 * {@link #draw(Camera3D, Unit, Mat3D, float, float, float)} additionally aims the rotating weapons.</p>
 *
 * <p>Two looks: the parts above (faithful sprites extruded, weapons can aim) and the whole-unit
 * model improved in Tripo 3D ({@link #drawModel}), a single unlit mesh with the palette restored
 * plus a black outline hull. The standing draw {@link #draw(Camera3D, Unit, Mat3D)} uses the
 * improved model when the unit has one.</p>
 */
public class GroundUnitRenderer{
    private static final int maxLegs = 8;
    private static final Color white = new Color(1f, 1f, 1f, 1f), black = new Color(0f, 0f, 0f, 1f);
    private final Color tint = new Color(1f, 1f, 1f, 1f);

    private final Mat3D part = new Mat3D();
    private final Vec3 start = new Vec3(), end = new Vec3(), axis = new Vec3();
    // pose de repouso das pernas, em px de sprite
    private final float[] anchorX = new float[maxLegs], anchorZ = new float[maxLegs];
    private final float[] jointX = new float[maxLegs], jointZ = new float[maxLegs];
    private final float[] footX = new float[maxLegs], footZ = new float[maxLegs];
    private final float[] baseStartX = new float[maxLegs], baseStartZ = new float[maxLegs];
    private final float[] footYaw = new float[maxLegs];

    /**
     * Places a unit in the world. {@code rotation} is the game angle (0 = +X, counter-clockwise);
     * {@code pixelScale} is world units per sprite pixel (use {@code 1f / GroundUnits3D.spriteScale}
     * for the 2D game size).
     */
    public static void place(Mat3D out, float x, float y, float z, float rotation, float pixelScale){
        out.setToTranslation(x, y, z).rotate(Vec3.Y, rotation - 90f).scale(pixelScale, pixelScale, pixelScale);
    }

    /** Standing pose: the improved whole-unit model when the unit has one, otherwise the parts. */
    public void draw(Camera3D cam, Unit unit, Mat3D transform){
        drawModel(cam, unit, transform);
    }

    /**
     * Draws the unit from its single improved model ({@link Unit#tripo}): the body with the restored
     * palette texture plus the black outline hull. The mesh is baked in the standing pose, so
     * weapons do not aim and legs do not articulate; for that use
     * {@link #draw(Camera3D, Unit, Mat3D, float, float, float)}. Units without the model fall back
     * to the parts.
     */
    public void drawModel(Camera3D cam, Unit unit, Mat3D transform){
        Tripo m = unit.tripo;
        if(m == null){
            draw(cam, unit, transform, 0f, 0f, 0f);
            return;
        }
        float s = m.size();
        // the model is centred; the ground is the bottom of the body, half its height below it
        part.set(transform).translate(0f, height(m) * 0.5f, 0f).scale(s, s, s);
        // body double-sided (the Tripo remesh has inconsistent winding); the outline is the
        // inverted shell, so with backface culling only the rim past the body silhouette survives
        boolean cull = Gl.isEnabled(Gl.cullFace);
        int face = Gl.getInt(Gl.cullFaceMode);
        Gl.disable(Gl.cullFace);
        Models3D.unit3d(m.model).render(cam, part, white, 0f, white, 0f);
        Gl.enable(Gl.cullFace);
        Gl.cullFace(Gl.back);
        Models3D.unit3dOutline(m.outline).render(cam, part, black, 0f, white, 0f);
        Gl.cullFace(face);
        if(!cull) Gl.disable(Gl.cullFace);
    }

    /**
     * @param aimYaw weapon rotation relative to the hull, in game degrees (0 = forward); only
     * weapons with {@code rotate = true} follow it
     * @param aimBlend 0 keeps the baseRotation, 1 uses {@code aimYaw}
     * @param recoil backward kick, in sprite pixels, applied along each weapon's aim
     */
    public void draw(Camera3D cam, Unit unit, Mat3D transform, float aimYaw, float aimBlend, float recoil){
        draw(cam, unit, transform, aimYaw, aimBlend, recoil, 0f, 0f);
    }

    /**
     * Draws an articulated ground unit following the 2D procedural architecture of {@code UnitType.draw}:
     * mirrored sine-driven mech legs, rolling treads with independent aiming turret on tanks, and
     * alternating stepping/IK legs on spider walkers.
     *
     * @param walkPhase accumulated step phase in radians (proportional to distance walked)
     * @param moving 0 stopped, 1 walking (smoothed)
     */
    public void draw(Camera3D cam, Unit unit, Mat3D transform, float aimYaw, float aimBlend, float recoil, float walkPhase, float moving){
        switch(unit.kind){
            case "mech" -> drawMech(cam, unit, transform, aimYaw, aimBlend, recoil, walkPhase, moving);
            case "legs" -> drawLegs(cam, unit, transform, aimYaw, aimBlend, recoil, walkPhase, moving);
            case "tank" -> drawTank(cam, unit, transform, aimYaw, aimBlend, recoil, walkPhase, moving);
            case "hover" -> drawHover(cam, unit, transform, aimYaw, aimBlend, recoil);
            case "crawl" -> drawCrawl(cam, unit, transform, walkPhase, moving);
            default -> drawHover(cam, unit, transform, aimYaw, aimBlend, recoil);
        }
    }

    // ---- kinds -------------------------------------------------------------------------------

    private void drawMech(Camera3D cam, Unit u, Mat3D transform, float aimYaw, float aimBlend, float recoil, float walkPhase, float moving){
        float y = 0f;
        float sin = Mathf.sin(walkPhase) * moving;
        float absSin = Math.abs(sin);
        if(u.leg != null){
            float legSize = u.leg.size();
            float strideZ = legSize * 0.24f;
            float liftY = height(u.leg) * 0.45f;
            float sideX = u.base != null ? u.base.w * 0.16f : legSize * 0.14f;
            //left leg (front when sin > 0) and right leg (opposite phase, mirrored)
            drawMechLeg(cam, u.leg, transform, -sideX, y, -sin * strideZ, Math.max(0f, sin) * liftY, 1f + sin * 0.22f, sin < 0f ? 1f + sin * 0.28f : 1f, false);
            drawMechLeg(cam, u.leg, transform, sideX, y + height(u.leg) * 0.02f, sin * strideZ, Math.max(0f, -sin) * liftY, 1f - sin * 0.22f, sin > 0f ? 1f - sin * 0.28f : 1f, true);
            y += height(u.leg) + absSin * liftY * 0.25f;
        }
        float bodySwayX = sin * (u.body != null ? u.body.w * 0.03f : 0f);
        if(u.base != null){
            drawPart(cam, u.base, transform, bodySwayX * 0.5f, y, 0f, 0f, false);
            y += height(u.base);
        }
        if(u.body != null){
            drawPart(cam, u.body, transform, bodySwayX, y, 0f, sin * 2.4f, false);
            y += height(u.body);
        }
        drawWeapons(cam, u, transform, y, aimYaw, aimBlend, recoil);
    }

    private void drawMechLeg(Camera3D cam, Part leg, Mat3D transform, float x, float y, float z, float lift, float zStretch, float shade, boolean flip){
        float s = leg.size();
        part.set(transform).translate(x, y + lift, z).scale(s * (flip ? -1f : 1f), s, s * zStretch);
        tint.set(shade, shade, shade, 1f);
        Models3D.unit(leg.model).render(cam, part, tint, 0f, white, 0f);
    }

    private void drawTank(Camera3D cam, Unit u, Mat3D transform, float aimYaw, float aimBlend, float recoil, float walkPhase, float moving){
        float y = 0f;
        if(u.treads != null){
            //emulates the 18-frame rolling tread cycle with distance-linked vibration and subtle shading
            int frame = (int)(Math.abs(walkPhase) * 2.86f) % 18;
            float pulse = 0.90f + 0.10f * Mathf.sin(frame * (Mathf.pi * 2f / 18f)) * moving;
            float jitterZ = Mathf.sin(walkPhase * 4f) * 0.35f * moving;
            float s = u.treads.size();
            part.set(transform).translate(0f, y, jitterZ).scale(s, s, s);
            tint.set(pulse, pulse, pulse, 1f);
            Models3D.unit(u.treads.model).render(cam, part, tint, 0f, white, 0f);
            y += height(u.treads);
        }
        if(u.body != null){
            float rumbleY = Math.abs(Mathf.sin(walkPhase * 3f)) * 0.2f * moving;
            drawPart(cam, u.body, transform, 0f, y + rumbleY, 0f, 0f, false);
            y += height(u.body) + rumbleY;
        }
        drawWeapons(cam, u, transform, y, aimYaw, aimBlend, recoil);
    }

    private void drawHover(Camera3D cam, Unit u, Mat3D transform, float aimYaw, float aimBlend, float recoil){
        float y = 0f;
        if(u.body != null){
            drawPart(cam, u.body, transform, 0f, y, 0f, 0f, false);
            y += height(u.body);
        }
        drawWeapons(cam, u, transform, y, aimYaw, aimBlend, recoil);
    }

    private void drawCrawl(Camera3D cam, Unit u, Mat3D transform, float walkPhase, float moving){
        int n = u.segments.size;
        float spacing = u.segmentSpacing * GroundUnits3D.spriteScale;
        for(int i = 0; i < n; i++){
            // head (index 0) forward, the rest trailing behind with a travelling sine wave
            float z = (i - (n - 1) / 2f) * spacing;
            float wave = Mathf.sin(walkPhase - i * 0.85f) * moving;
            drawPart(cam, u.segments.get(i), transform, wave * spacing * 0.16f, 0f, z, wave * 8f, false);
        }
    }

    private void drawLegs(Camera3D cam, Unit u, Mat3D transform, float aimYaw, float aimBlend, float recoil, float walkPhase, float moving){
        poseLegs(u);
        float hFoot = u.foot != null ? height(u.foot) : 0f;
        float hLeg = u.leg != null ? height(u.leg) : 0f;
        float hLegBase = u.legBase != null ? height(u.legBase) : 0f;
        float hJoint = u.joint != null ? height(u.joint) : 0f;
        float hJointBase = u.jointBase != null ? height(u.jointBase) : 0f;

        float yFoot = 0f;
        float yLeg = hFoot * 0.5f;
        float yLegBase = yLeg + hLeg * 0.25f;
        float yJoint = yLegBase + hLegBase * 0.25f;
        float yJointBase = yJoint + hJoint * 0.25f;
        float yBase = yJointBase + hJointBase * 0.25f;
        float yBody = yBase + (u.base != null ? height(u.base) : 0f);
        float yWeapons = yBody + (u.body != null ? height(u.body) : 0f);

        int n = Math.min(u.legCount, maxLegs);
        float stride = Math.max(4f, u.legLength * GroundUnits3D.spriteScale * 0.34f);
        float liftAmp = Math.max(2f, u.legLength * GroundUnits3D.spriteScale * 0.18f);

        //apply alternating tripod/diagonal step cycle to each foot and knee joint
        for(int i = 0; i < n; i++){
            float group = (i & 1) == 0 ? 0f : Mathf.pi;
            float lp = walkPhase + group + (i / 2) * 0.35f;
            float stepZ = Mathf.sin(lp) * stride * moving;
            float lift = Math.max(0f, Mathf.cos(lp)) * liftAmp * moving;
            footZ[i] += stepZ;
            jointZ[i] += stepZ * 0.52f;
            baseStartZ[i] += stepZ * 0.52f;

            if(u.foot != null) drawPart(cam, u.foot, transform, footX[i], yFoot + lift, footZ[i], footYaw[i] + Mathf.sin(lp) * 8f * moving, false);
            if(u.leg != null) drawBone(cam, u.leg, transform, anchorX[i], yLeg + lift * 0.45f, anchorZ[i], jointX[i], jointZ[i]);
            if(u.legBase != null) drawBone(cam, u.legBase, transform, jointX[i], yLegBase + lift * 0.65f, jointZ[i], footX[i], footZ[i]);
            if(u.joint != null) drawPart(cam, u.joint, transform, jointX[i], yJoint + lift * 0.65f, jointZ[i], 0f, false);
            if(u.jointBase != null) drawPart(cam, u.jointBase, transform, anchorX[i], yJointBase, anchorZ[i], 0f, false);
        }
        if(u.base != null) drawPart(cam, u.base, transform, 0f, yBase, 0f, 0f, false);
        if(u.body != null) drawPart(cam, u.body, transform, 0f, yBody, 0f, 0f, false);
        drawWeapons(cam, u, transform, yWeapons, aimYaw, aimBlend, recoil);
    }

    // ---- weapons -----------------------------------------------------------------------------

    private void drawWeapons(Camera3D cam, Unit u, Mat3D transform, float y, float aimYaw, float aimBlend, float recoil){
        for(Weapon w : u.weapons){
            float local = w.rotate ? Mathf.lerp(w.baseRotation, aimYaw, Mathf.clamp(aimBlend)) : w.baseRotation;
            // UnitType.init mirrors weapons: x -> -x, baseRotation -> -baseRotation, sprite flipped
            drawWeapon(cam, w, transform, w.x, y, -w.y, local, false, recoil);
            if(w.mirror) drawWeapon(cam, w, transform, -w.x, y, -w.y, -local, true, recoil);
        }
    }

    private void drawWeapon(Camera3D cam, Weapon w, Mat3D transform, float x, float y, float z, float yaw, boolean flip, float recoil){
        // recoil pushes the weapon backwards along its own forward axis (local +Z after yaw)
        float rx = x + Mathf.sinDeg(yaw) * recoil, rz = z + Mathf.cosDeg(yaw) * recoil;
        part.set(transform).translate(rx, y, rz).rotate(Vec3.Y, yaw);
        float s = w.size();
        part.scale(s * (flip ? -1f : 1f), s, s);
        Models3D.unit(w.model).render(cam, part, white, 0f, white, 0f);
    }

    // ---- parts -------------------------------------------------------------------------------

    private void drawPart(Camera3D cam, Part p, Mat3D transform, float x, float y, float z, float yaw, boolean flip){
        part.set(transform).translate(x, y, z).rotate(Vec3.Y, yaw);
        float s = p.size();
        part.scale(s * (flip ? -1f : 1f), s, s);
        Models3D.unit(p.model).render(cam, part, white, 0f, white, 0f);
    }

    /**
     * Stretches a leg sprite between two points, as the 2D {@code Lines.line(region, ...)} does:
     * the sprite X axis runs along the segment and its height becomes the segment width.
     */
    private void drawBone(Camera3D cam, Part p, Mat3D transform, float x1, float y1, float z1, float x2, float z2){
        start.set(x1, y1, z1);
        end.set(x2, y1, z2);
        axis.set(end).sub(start);
        float length = axis.len();
        if(length < 0.001f) return;
        float yaw = Mathf.atan2(-axis.z, axis.x) * Mathf.radDeg;
        // the model is normalised by its longest side (size): X spans w/size, Z spans h/size.
        // stretch X to the segment length and keep Z at the sprite height, as the 2D stroke does.
        float size = p.size();
        part.set(transform).translate(start.x + axis.x * 0.5f, y1, start.z + axis.z * 0.5f)
            .rotate(Vec3.Y, yaw)
            .scale(length * size / p.w, size, size);
        Models3D.unit(p.model).render(cam, part, white, 0f, white, 0f);
    }

    /** Height of a part in sprite pixels: the model's longest side is 1, its vertical extent is 2 * extent.y. */
    private static float height(Part p){
        return 2f * Models3D.unit(p.model).extent.y * p.size();
    }

    /** Height of the whole-unit model in sprite pixels: same rule as {@link #height(Part)}. */
    private static float height(Tripo m){
        return 2f * Models3D.unit3d(m.model).extent.y * m.size();
    }

    // ---- leg pose (LegsComp.resetLegs, baseRotation = 0) ---------------------------------------

    private void poseLegs(Unit u){
        int n = Math.min(u.legCount, maxLegs);
        float baseRotation = 0f;
        for(int i = 0; i < n; i++){
            float def = baseRotation + 360f / n * i + (360f / n) / 2f;
            // legOffset: trns(defaultLegAngle, legBaseOffset), straightened by baseLegStraightness
            float ox = Mathf.cosDeg(def) * u.legBaseOffset, oy = Mathf.sinDeg(def) * u.legBaseOffset;
            if(u.legStraightness > 0f){
                float a = def - baseRotation;
                float sx = Mathf.cosDeg(a) * u.legBaseOffset, sy = Mathf.sinDeg(a) * u.legBaseOffset;
                sy = (sy >= 0f ? 1f : -1f) * u.legBaseOffset * u.legStraightLength;
                float c = Mathf.cosDeg(baseRotation), s = Mathf.sinDeg(baseRotation);
                float rx = sx * c - sy * s, ry = sx * s + sy * c;
                ox = Mathf.lerp(ox, rx, u.baseLegStraightness);
                oy = Mathf.lerp(oy, ry, u.baseLegStraightness);
            }
            float dst = def;
            if(u.legStraightness > 0f){
                float target = (i >= n / 2 ? -90f : 90f) + baseRotation;
                dst = Mathf.slerp(def, target, u.legStraightness);
            }
            float jx = ox + Mathf.cosDeg(dst) * u.legLength * 0.5f, jy = oy + Mathf.sinDeg(dst) * u.legLength * 0.5f;
            float bx = ox + Mathf.cosDeg(dst) * u.legLength, by = oy + Mathf.sinDeg(dst) * u.legLength;
            // v1 = (base - joint).inv().setLength(legExtension)
            float dx = bx - jx, dy = by - jy, len = Mathf.len(dx, dy);
            float vx = 0f, vy = 0f;
            if(len > 0.0001f){
                vx = -dx / len * u.legExtension;
                vy = -dy / len * u.legExtension;
            }
            anchorX[i] = -oy * GroundUnits3D.spriteScale;
            anchorZ[i] = -ox * GroundUnits3D.spriteScale;
            jointX[i] = -jy * GroundUnits3D.spriteScale;
            jointZ[i] = -jx * GroundUnits3D.spriteScale;
            footX[i] = -by * GroundUnits3D.spriteScale;
            footZ[i] = -bx * GroundUnits3D.spriteScale;
            baseStartX[i] = -(jy + vy) * GroundUnits3D.spriteScale;
            baseStartZ[i] = -(jx + vx) * GroundUnits3D.spriteScale;
            footYaw[i] = Mathf.atan2(by - oy, bx - ox) * Mathf.radDeg;
        }
    }
}

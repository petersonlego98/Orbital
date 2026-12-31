package orbital.input;

import arc.math.geom.*;
import orbital.gen.*;
import orbital.ui.*;

import static orbital.Vars.*;

/** Touch controls for Android devices running the desktop layout. */
public final class BattleRoyaleSticks{
    public final Vec2 move = new Vec2(), aim = new Vec2();
    public boolean aiming;

    public AnalogStick widget(boolean right){
        return new AnalogStick(right ? aim : move, () -> {
            if(right) aiming = engaged(aim);
        });
    }

    public void reset(){
        aim.setZero();
        move.setZero();
        aiming = false;
    }

    public static boolean engaged(Vec2 direction){
        return direction.len2() >= 0.15f * 0.15f;
    }

    public static void fire(Unit unit, Vec2 direction, boolean boosted){
        float distance = Math.max(unit.range(), 80f);
        player.shooting = !boosted;
        unit.aim(player.mouseX = unit.x + direction.x * distance,
            player.mouseY = unit.y + direction.y * distance, true);
        unit.lookAt(player.mouseX, player.mouseY);
    }
}

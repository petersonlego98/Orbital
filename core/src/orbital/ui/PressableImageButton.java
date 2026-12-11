package orbital.ui;

import arc.math.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.Scl;

/**
 * Image button with a physical press feel: while held it sinks a few pixels and slightly
 * compresses around its centre, then springs back on release. The offset is render-only
 * (applied for one draw and restored), so table layout is never disturbed.
 */
public class PressableImageButton extends ImageButton{
    private float pressAmount;

    public PressableImageButton(Drawable image, ImageButtonStyle style){
        super(image, style);
    }

    @Override
    public void act(float delta){
        super.act(delta);
        float target = isPressed() ? 1f : 0f;
        pressAmount += (target - pressAmount) * Math.min(1f, delta * 22f);
        if(Math.abs(target - pressAmount) < 0.001f) pressAmount = target;
    }

    @Override
    public void draw(){
        if(pressAmount <= 0.001f){
            super.draw();
            return;
        }
        float oldX = x, oldY = y;
        float oldOriginX = originX, oldOriginY = originY;
        float oldScaleX = scaleX, oldScaleY = scaleY;

        setOrigin(getWidth() / 2f, getHeight() / 2f);
        setScale(1f - 0.04f * pressAmount, 1f - 0.06f * pressAmount);
        setPosition(oldX, oldY - 3f * Scl.scl() * pressAmount);
        super.draw();

        setPosition(oldX, oldY);
        setScale(oldScaleX, oldScaleY);
        setOrigin(oldOriginX, oldOriginY);
    }
}

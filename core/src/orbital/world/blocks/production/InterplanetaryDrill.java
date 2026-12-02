package orbital.world.blocks.production;

import arc.audio.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.util.*;
import orbital.annotations.Annotations.*;
import orbital.content.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.world.meta.*;

import static orbital.Vars.*;

/**
 * Interplanetary drill. Keeps the planetary scan of {@link PlanetDrill} and brings back the idle
 * animation, light and charge/lightning sounds of the old interplanetary accelerator.
 */
public class InterplanetaryDrill extends PlanetDrill{
    public @Load(value = "@-launch-arrow", fallback = "launch-arrow") TextureRegion arrowRegion;

    public Sound lightningSound = new RandomSound(Sounds.acceleratorLightning1, Sounds.acceleratorLightning2, Sounds.shootArc);
    public float lightningSoundVolume = 0.85f;
    public Sound chargeSound = Sounds.acceleratorCharge;
    public Sound constructSound = Sounds.acceleratorConstruct;

    public float ringSpeed = 1f;

    public InterplanetaryDrill(String name){
        super(name);
        emitLight = true;
        lightRadius = 70f;
        lightColor = Pal.accent;
    }

    public class InterplanetaryDrillBuild extends PlanetDrillBuild{
        public float heat;

        @Override
        public void updateTile(){
            super.updateTile();
            heat = Mathf.lerpDelta(heat, efficiency, 0.05f);
        }

        @Override
        public void draw(){
            super.draw();

            //pulsing arrows spiralling around the drill, inherited from the accelerator
            Draw.color(Tmp.c1.set(Pal.darkMetal).lerp(team.color, heat), Pal.darkMetal,
                Mathf.absin(Time.time * ringSpeed, 10f, 1f));
            for(int l = 0; l < 4; l++){
                float length = 7f + l * 5f;
                for(int i = 0; i < 4; i++){
                    float rot = i * 90f + 45f;
                    Draw.rect(arrowRegion, x + Angles.trnsx(rot, length), y + Angles.trnsy(rot, length), rot + 180f);
                }
            }
            Draw.reset();
        }

        @Override
        public void drawLight(){
            Drawf.light(x, y, lightRadius, lightColor, heat);
        }

        @Override
        public void performScan(){
            super.performScan();

            chargeSound.at(this);
            constructSound.at(this);
            lightningSound.at(this, 1f + Mathf.range(0.1f), lightningSoundVolume);
        }
    }
}

package orbital.world.blocks.production;

import arc.*;
import arc.audio.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.util.*;
import orbital.content.*;
import orbital.entities.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.logic.*;
import orbital.maps.generators.StarGenerator;
import orbital.world.*;
import orbital.world.draw.*;

import static orbital.Vars.*;

/** Impact-reactor-style refinery: slowly charges golden-hot, then each cycle burns 10 petronio into its constituent ores with an eruption burst. */
public class PetronioRefinery extends GenericCrafter{
    public final int timerUse = timers++;
    public float warmupSpeed = 0.001f;
    public float itemDuration = 140f;
    /** Slag pumped per second when built over a slag pool, matching its slag consumption. */
    public float slagDrawRate = 0.5f;
    /** Hydrogen/nitrogen drawn per second from a star's atmosphere, matching their consumption. */
    public float gasDrawRate = 0.1f;
    public float drillShake = 4f;
    public Sound drillSound = Sounds.drillImpact;
    public float drillSoundVolume = 0.6f, drillSoundPitchRand = 0.1f;

    public PetronioRefinery(String name){
        super(name);
        hasPower = true;
        hasLiquids = true;
        liquidCapacity = 80f;
        //slag pools are deep liquid: allow building right on top of them
        placeableLiquid = true;
        lightRadius = 115f;
        emitLight = true;

        DrawPlasma plasma = new DrawPlasma();
        plasma.plasma1 = Color.valueOf("ffd76b");
        plasma.plasma2 = Color.valueOf("b87922");
        drawer = new DrawMulti(new DrawRegion("-bottom"), plasma, new DrawDefault());
    }

    public class PetronioRefineryBuild extends GenericCrafterBuild{

        @Override
        public void updateTile(){
            //draw slag from under the footprint every frame (delta, not edelta: edelta is 0 while stopped)
            for(Tile other : tile.getLinkedTiles(tempTiles)){
                if(other.floor().liquidDrop == Liquids.slag){
                    liquids.add(Liquids.slag, Math.min(liquidCapacity - liquids.get(Liquids.slag), slagDrawRate * delta() / 60f));
                    break;
                }
            }
            //in a star sector the hydrogen/nitrogen come straight from the star around it
            if(state.getSector() != null && StarGenerator.is(state.getSector().planet)){
                liquids.add(Liquids.hydrogen, Math.min(liquidCapacity - liquids.get(Liquids.hydrogen), gasDrawRate * delta() / 60f));
                liquids.add(Liquids.nitrogen, Math.min(liquidCapacity - liquids.get(Liquids.nitrogen), gasDrawRate * delta() / 60f));
            }
            //efficiency already accounts for the power consumer (and is 1 when cheating);
            //the reactor's extra grid-status gate would freeze warmup at 0 off-grid
            if(efficiency >= 0.9999f){
                warmup = Mathf.lerpDelta(warmup, 1f, warmupSpeed * timeScale);
                if(Mathf.equal(warmup, 1f, 0.001f)){
                    warmup = 1f;
                }

                if(timer(timerUse, itemDuration / timeScale)){
                    if(wasVisible){
                        Effect.shake(drillShake, drillShake, this);
                        drillSound.at(x, y, 1f + Mathf.range(drillSoundPitchRand), drillSoundVolume);
                    }
                    craft();
                }
            }else{
                warmup = Mathf.lerpDelta(warmup, 0f, 0.01f);
            }

            progress = warmup;
            totalProgress += warmup * Time.delta;

            dumpOutputs();
        }

        @Override
        public float ambientVolume(){
            return warmup;
        }

        @Override
        public double sense(LAccess sensor){
            if(sensor == LAccess.heat) return warmup;
            return super.sense(sensor);
        }
    }
}

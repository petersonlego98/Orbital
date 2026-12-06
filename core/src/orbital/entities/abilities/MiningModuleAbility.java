package orbital.entities.abilities;

import arc.math.Mathf;
import orbital.gen.Sounds;
import orbital.gen.Unit;
import orbital.world.Block;
import orbital.world.Tile;
import orbital.world.blocks.production.*;

import static orbital.Vars.*;

/**
 * Dorsal mining drill.
 *
 * <p>Every player hull already mines the hardest ore ({@code applyUniversalMining}), so the
 * drill's tier is not a gate here - it is the measure of how good the module is. A mounted drill
 * adds its speed to the carrier's laser, mines the whole footprint of the real block and extends
 * the mining range; the values come from the actual block, exactly the way other support modules
 * copy their block's stats.</p>
 *
 * <p>While the laser actually cuts, the module also plays the block's own feedback: the drilling
 * dust and the block's ambient sound (its sprite animation is drawn by {@code UnitType}).</p>
 *
 * <p>One module per hull: the category is exclusive, so the bonuses are applied directly by
 * {@code MinerComp} through the live support mounts rather than by a per-tick field.</p>
 */
public class MiningModuleAbility extends Ability{
    /** The mounted drill block; its fields drive every effect. */
    public final Block block;
    /** Multiplier applied to the unit's mining rate; 1 when no drill is mounted. */
    public final float speedMultiplier;
    /** Extra world units added to the unit's mining range. */
    public final float rangeBonus;
    /** Tier of the mounted drill block. */
    public final int tier;
    /** Footprint of the mounted drill, in tiles per side; the laser mines this whole area. */
    public final int size;

    public MiningModuleAbility(Block block){
        this.block = block;
        int blockTier = 1;
        if(block instanceof Drill drill){
            blockTier = drill.tier;
        }else if(block instanceof BeamDrill beam){
            blockTier = beam.tier;
        }
        this.tier = Math.max(1, blockTier);
        this.size = Math.max(1, block.size);
        //tier 2 (mechanical) gives 1.6x speed and +16 range; tier 7 (eruption) gives 3.1x/+56
        this.speedMultiplier = 1f + this.tier * 0.3f;
        this.rangeBonus = this.tier * 8f;
    }

    /** Drilling dust and the block's ambient sound, only while the laser actually cuts. */
    @Override
    public void update(Unit unit){
        //beam bores (plasma bore) stay silent here: their beam sound is already the unit's mine beam
        if(!(block instanceof Drill drill)) return;
        Tile tile = unit.mineTile();
        if(tile == null || !unit.mining()) return;

        //same dust as DrillBuild.updateTile, over the mined tile
        if(Mathf.chanceDelta(drill.updateEffectChance)){
            drill.updateEffect.at(tile.worldx() + Mathf.range(drill.size * 2f),
                tile.worldy() + Mathf.range(drill.size * 2f));
        }
        //same ambient loop as the block, scaled by its footprint like Building.ambientVolume;
        //headless tests never install a controller, so skip the sound when there is none
        if(control != null && drill.ambientSound != Sounds.none){
            control.sound.loop(drill.ambientSound, unit, drill.ambientSoundVolume * drill.size * drill.size / 4f);
        }
    }
}

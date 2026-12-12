package orbital.entities.comp;

import arc.math.*;
import arc.struct.*;
import arc.util.*;
import orbital.annotations.Annotations.*;
import orbital.content.*;
import orbital.entities.Effect;
import orbital.engine.world.OreReserves;
import orbital.gen.*;
import orbital.input.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.production.*;

import static orbital.Vars.*;

@Component
abstract class MinerComp implements Itemsc, Posc, Teamc, Rotc, Drawc{
    @Import float x, y, rotation, hitSize;
    @Import UnitType type;

    transient float mineTimer;
    @Nullable @SyncLocal Tile mineTile;
    private final Seq<Tile> tempTiles = new Seq<>();

    public boolean canMine(@Nullable Item item){
        if(item == null) return false;
        return type.mineTier >= item.hardness;
    }

    public boolean offloadImmediately(){
        return this.<Unit>self().isPlayer();
    }

    boolean mining(){
        return mineTile != null && !this.<Unit>self().activelyBuilding();
    }

    public @Nullable Item getMineResult(@Nullable Tile tile){
        if(tile == null) return null;
        Item result;
        if(type.mineFloor && tile.block() == Blocks.air){
            result = tile.drop();
        }else if(type.mineWalls){
            result = tile.wallDrop();
        }else{
            return null;
        }

        return canMine(result) ? result : null;
    }

    public boolean validMine(Tile tile, boolean checkDst){
        if(tile == null) return false;

        //a mounted drill extends the mining reach; the AI queries unit.validMine() too, so
        //this single check keeps targeting and the actual mining consistent
        if(checkDst && !within(tile.worldx(), tile.worldy(), type.mineRange + this.<Unit>self().miningRangeBonus())){
            return false;
        }

        return getMineResult(tile) != null;
    }

    public boolean validMine(Tile tile){
        return validMine(tile, true);
    }

    public boolean canMine(){
        return type.mineSpeed * state.rules.unitMineSpeed(team()) > 0 && type.mineTier >= 0;
    }

    @Override
    public void update(){
        if(mineTile == null) return;

        Building core = closestCore();
        Item item = getMineResult(mineTile);

        if(core != null && item != null && !acceptsItem(item) && within(core, mineTransferRange) && !offloadImmediately()){
            int accepted = core.acceptStack(item(), stack().amount, this);
            if(accepted > 0){
                Call.transferItemTo(self(), item(), accepted,
                mineTile.worldx() + Mathf.range(tilesize / 2f),
                mineTile.worldy() + Mathf.range(tilesize / 2f), core);
                clearItem();
            }
        }

        if((!net.client() || isLocal()) && !validMine(mineTile, false)){
            mineTile = null;
            mineTimer = 0f;
        }else if(mining() && item != null && validMine(mineTile)){
            //a mounted drill makes the laser work like the drill block: it mines the whole
            //footprint, counting ore tiles the same way DrillBuild.countOre does
            Block drill = this.<Unit>self().miningDrill();
            int area = 1;
            if(drill != null){
                tempTiles.clear();
                mineTile.getLinkedTilesAs(drill, tempTiles);
                area = 0;
                for(Tile other : tempTiles){
                    if(getMineResult(other) == item) area++;
                }
                area = Mathf.clamp(area, 1, drill.size * drill.size);
            }

            //drill speed attributes add to the laser speed instead of multiplying it
            float rate = Time.delta * (type.mineSpeed + this.<Unit>self().miningSpeedBonus())
                * state.rules.unitMineSpeed(team());
            mineTimer += rate * area;

            if(Mathf.chance(0.035f * rate)){
                Fx.unitMine.at(mineTile.worldx() + Mathf.range(2f), mineTile.worldy() + Mathf.range(2f), 0f, item.color);
            }

            float delay = 50f + (type.mineHardnessScaling ? item.hardness*15f : 15f);
            if(mineTimer >= delay){
                int produced = Math.min((int)(mineTimer / delay), 64);
                mineTimer %= delay;

                //Deposits are finite; clients leave the reserve to the authoritative simulation.
                if(!net.client() && mineTile.overlay().itemDrop != null){
                    int taken = drill != null ? OreReserves.consume(tempTiles, item, produced) : OreReserves.consume(mineTile, produced);
                    produced = Math.min(produced, taken);
                }

                //the mounted drill reacts like DrillBuild at cycle completion: its own burst
                //effect in the item colour, and the impact drills also shake and thump
                if(!headless && drill instanceof Drill d){
                    d.drillEffect.at(mineTile.worldx() + Mathf.range(d.drillEffectRnd),
                        mineTile.worldy() + Mathf.range(d.drillEffectRnd), item.color);
                    if(drill instanceof BurstDrill b){
                        Effect.shake(b.shake, b.shake, mineTile);
                        b.drillSound.at(mineTile.worldx(), mineTile.worldy(),
                            1f + Mathf.range(b.drillSoundPitchRand), b.drillSoundVolume);
                    }
                }

                if(state.rules.sector != null && team() == state.rules.defaultTeam){
                    state.rules.sector.info.handleProduction(item, produced);
                    //price the cut by the grade the unit carries right after it: the value is a
                    //sector ledger, so the physical count in the core stays a plain number
                    if(!net.client()){
                        state.rules.sector.info.handleOreValue(item, produced, OreTier.of(stack().amount + produced));
                    }
                }

                if(core != null && within(core, mineTransferRange) && core.acceptStack(item, produced, this) == produced && offloadImmediately()){
                    //add item to inventory before it is transferred
                    if(item() == item && !net.client()) addItem(item, produced);
                    Call.transferItemTo(self(), item, produced,
                    mineTile.worldx() + Mathf.range(tilesize / 2f),
                    mineTile.worldy() + Mathf.range(tilesize / 2f), core);
                }else if(acceptsItem(item)){
                    //this is clientside, since items are synced anyway
                    for(int i = 0; i < produced; i++){
                        InputHandler.transferItemToUnit(item,
                        mineTile.worldx() + Mathf.range(tilesize / 2f),
                        mineTile.worldy() + Mathf.range(tilesize / 2f),
                        this);
                    }
                }else{
                    mineTile = null;
                    mineTimer = 0f;
                }
            }

            if(!headless){
                control.sound.loop(type.mineSound, this, type.mineSoundVolume);
            }
        }
    }
}

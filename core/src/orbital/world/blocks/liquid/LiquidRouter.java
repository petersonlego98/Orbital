package orbital.world.blocks.liquid;

import arc.*;
import arc.graphics.g2d.*;
import arc.util.*;
import arc.util.io.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.blocks.storage.*;
import orbital.world.blocks.storage.CoreBlock.*;
import orbital.world.modules.*;

import static orbital.Vars.*;

public class LiquidRouter extends LiquidBlock{
    public float liquidPadding = 0f;
    /** If true, this block joins an adjacent core: it raises the core's liquid capacity and shares its liquids. */
    public boolean coreMerge = false;

    public LiquidRouter(String name){
        super(name);
        solid = true;
        noUpdateDisabled = true;
        canOverdrive = false;
        floating = true;
    }

    @Override
    public void setBars(){
        super.setBars();

        //uses the building's capacity, which is the core's total when linked
        addBar("liquid", (LiquidRouterBuild entity) -> new Bar(
            () -> entity.liquids.currentAmount() <= 0.001f ? Core.bundle.get("bar.liquid") : entity.liquids.current().localizedName,
            () -> entity.liquids.current().barColor(),
            () -> entity.liquids.currentAmount() / entity.liquidCapacity()
        ));
    }

    @Override
    public void drawPlace(int x, int y, int rotation, boolean valid){
        super.drawPlace(x, y, rotation, valid);

        if(coreMerge) CoreBlock.drawCoreLinkHint(this, x, y, valid);
    }

    @Override
    public TextureRegion[] icons(){
        return new TextureRegion[]{bottomRegion, region};
    }

    public class LiquidRouterBuild extends LiquidBuild{
        /** Core whose liquids this block shares, or null when it stores liquids on its own. */
        public @Nullable CoreBuild linkedCore;
        /** Whether this block's own liquids are added to the core when it links. False when the loaded contents are a copy of the core's. */
        public boolean mergeOnLink = true;
        /** Rotating start index so every stored liquid gets a turn at the outputs. */
        protected int liquidDump;

        /** Joins the core: its own liquids are merged once, then the core's module is shared. */
        public void linkToCore(CoreBuild core){
            if(linkedCore == null && mergeOnLink && liquids != null && core.liquids != null && liquids != core.liquids){
                LiquidModule own = liquids;
                own.each((liquid, amount) -> core.liquids.add(liquid, amount));
            }
            mergeOnLink = false;
            linkedCore = core;
            liquids = core.liquids;
        }

        /** Leaves the core, keeping {@code share} as its own contents. */
        public void unlinkFromCore(LiquidModule share){
            linkedCore = null;
            liquids = share;
            mergeOnLink = true;
        }

        @Override
        public void onProximityUpdate(){
            super.onProximityUpdate();
            if(!((LiquidRouter)block).coreMerge && linkedCore == null) return;
            CoreBuild core = linkedCore != null && linkedCore.isValid() ? linkedCore : null;
            if(core == null){
                for(Building other : proximity){
                    if(other instanceof CoreBuild c && c.team == team){
                        core = c;
                        break;
                    }
                    if(other instanceof LiquidRouterBuild r && r.linkedCore != null && r.linkedCore.team == team && r.linkedCore.isValid()){
                        core = r.linkedCore;
                        break;
                    }
                }
            }
            if(core != null) core.onProximityUpdate();
        }

        @Override
        public void updateTile(){
            if(linkedCore != null){
                dumpCoreLiquids();
            }else{
                dumpLiquid(liquids.current());
            }
        }

        /**
         * A tank linked to the core is the core's liquid outlet: it fills neighbours up to their own capacity,
         * instead of equalizing pressure against the (much larger) core, and offers every stored liquid in turn.
         */
        protected void dumpCoreLiquids(){
            int count = content.liquids().size;
            if(count == 0) return;
            liquidDump = (liquidDump + 1) % count;
            int dump = cdump;

            for(int i = 0; i < proximity.size; i++){
                incrementDump(proximity.size);
                Building next = proximity.get((i + dump) % proximity.size);

                for(int j = 0; j < count; j++){
                    Liquid liquid = content.liquid((j + liquidDump) % count);
                    float stored = liquids.get(liquid);
                    if(stored <= 0.0001f) continue;

                    Building other = next.getLiquidDestination(this, liquid);
                    if(other == null || other.team != team || !other.block.hasLiquids || other.liquids == null || other.liquids == liquids) continue;
                    if(!other.acceptLiquid(this, liquid)) continue;

                    float flow = Math.min(stored, other.liquidCapacity() - other.liquids.get(liquid));
                    if(flow > 0.0001f){
                        other.handleLiquid(this, liquid, flow);
                        liquids.remove(liquid, flow);
                        break;
                    }
                }
            }
        }

        @Override
        public float liquidCapacity(){
            return linkedCore != null ? linkedCore.liquidCapacity() : super.liquidCapacity();
        }

        @Override
        public void setLevel(int nextLevel){
            super.setLevel(nextLevel);
            if(linkedCore != null) linkedCore.onProximityUpdate();
        }

        @Override
        public void draw(){
            Draw.rect(bottomRegion, x, y);

            if(liquids.currentAmount() > 0.001f){
                drawTiledFrames(size, x, y, liquidPadding, liquids.current(), liquids.currentAmount() / liquidCapacity());
            }

            Draw.rect(region, x, y);
        }

        @Override
        public void drawSelect(){
            if(linkedCore != null){
                linkedCore.drawSelect();
            }
        }

        @Override
        public boolean acceptLiquid(Building source, Liquid liquid){
            if(linkedCore != null) return linkedCore.acceptLiquid(source, liquid);
            return (liquids.current() == liquid || liquids.currentAmount() < 0.2f);
        }

        @Override
        public void handleLiquid(Building source, Liquid liquid, float amount){
            if(linkedCore != null){
                linkedCore.handleLiquid(source, liquid, amount);
            }else{
                super.handleLiquid(source, liquid, amount);
            }
        }

        @Override
        public boolean canPickup(){
            return linkedCore == null && super.canPickup();
        }

        @Override
        public void onDeconstructed(@Nullable Unit builder){
            //the liquid belongs to the core; do not spill a copy of it on the ground
            if(linkedCore == null) super.onDeconstructed(builder);
        }

        @Override
        public void onDestroyed(){
            //only this tank's share of the core's liquid is lost and splashes or explodes
            if(linkedCore != null) unlinkFromCore(takeCoreShare());
            super.onDestroyed();
        }

        @Override
        public void onRemoved(){
            if(linkedCore != null){
                //the core recomputes its capacity once this block leaves its proximity
                linkedCore = null;
                liquids = new LiquidModule();
            }
            super.onRemoved();
        }

        @Override
        public void changeTeam(Team next, boolean updatePower){
            //a captured tank leaves the old team's core with its share of the liquid
            if(linkedCore != null && team != next) unlinkFromCore(takeCoreShare());
            super.changeTeam(next, updatePower);
        }

        /** Removes this block's capacity share of every liquid from the linked core and returns it. */
        public LiquidModule takeCoreShare(){
            CoreBuild core = linkedCore;
            LiquidModule share = new LiquidModule();
            if(core == null || core.liquids == null) return share;

            float fraction = Math.min(CoreBlock.liquidCapacityOf(this) / Math.max(core.liquidStorageCapacity, 0.0001f), 1f);
            for(Liquid liquid : content.liquids()){
                float amount = core.liquids.get(liquid) * fraction;
                if(amount > 0f){
                    share.add(liquid, amount);
                    core.liquids.remove(liquid, amount);
                }
            }
            return share;
        }

        @Override
        public byte version(){
            return 1;
        }

        @Override
        public void write(Writes write){
            super.write(write);
            //revision 1: whether the written liquids are the core's shared contents (not this block's own)
            write.bool(linkedCore != null);
        }

        @Override
        public void read(Reads read, byte revision){
            super.read(read, revision);
            //revision 0 predates core linking for liquids, so whatever was stored is this block's own
            mergeOnLink = revision < 1 || !read.bool();
        }
    }
}

package orbital.world.blocks.storage;

import arc.math.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.logic.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.storage.CoreBlock.*;
import orbital.world.meta.*;

import static orbital.Vars.*;

public class StorageBlock extends Block{
    public boolean coreMerge = true;

    public StorageBlock(String name){
        super(name);
        hasItems = true;
        solid = true;
        update = false;
        sync = true;
        destructible = true;
        separateItemCapacity = true;
        group = BlockGroup.transportation;
        flags = EnumSet.of(BlockFlag.storage);
        allowResupply = true;
        envEnabled = Env.any;
        drawCached = true;
        drawDynamic = false;
    }

    @Override
    public boolean outputsItems(){
        return false;
    }

    @Override
    public void drawPlace(int x, int y, int rotation, boolean valid){
        super.drawPlace(x, y, rotation, valid);

        //cores draw their own placement text; plain storages say when they will join the core
        if(coreMerge && !(this instanceof CoreBlock)) CoreBlock.drawCoreLinkHint(this, x, y, valid);
    }

    public static void incinerateEffect(Building self, Building source){
        if(Mathf.chance(0.3)){
            Tile edge = Edges.getFacingEdge(source, self);
            Tile edge2 = Edges.getFacingEdge(self, source);
            if(edge != null && edge2 != null && self.wasVisible){
                Fx.coreBurn.at((edge.worldx() + edge2.worldx())/2f, (edge.worldy() + edge2.worldy())/2f);
            }
        }
    }

    public class StorageBuild extends Building{
        public @Nullable Building linkedCore;

        @Override
        public boolean acceptItem(Building source, Item item){
            return linkedCore != null ? linkedCore.acceptItem(source, item) : items.get(item) < getMaximumAccepted(item);
        }

        @Override
        public boolean canUnload(){
            return linkedCore == null ? super.canUnload() : linkedCore.canUnload();
        }

        @Override
        public void handleItem(Building source, Item item){
            if(linkedCore != null){
                if(linkedCore.items.get(item) >= ((CoreBuild)linkedCore).storageCapacity){
                    incinerateEffect(this, source);
                }
                ((CoreBuild)linkedCore).noEffect = true;
                linkedCore.handleItem(source, item);
            }else{
                super.handleItem(source, item);
            }
        }

        @Override
        public void itemTaken(Item item){
            if(linkedCore != null){
                linkedCore.itemTaken(item);
            }
        }

        @Override
        public int removeStack(Item item, int amount){
            int result = super.removeStack(item, amount);

            if(linkedCore != null && team == state.rules.defaultTeam && state.isCampaign()){
                state.rules.sector.info.handleCoreItem(item, -result);
            }

            return result;
        }

        @Override
        public int getMaximumAccepted(Item item){
            return linkedCore != null
                ? linkedCore.getMaximumAccepted(item)
                : Mathf.round(itemCapacity * BuildingLevels.capacityMultiplier(level));
        }

        @Override
        public void onProximityUpdate(){
            super.onProximityUpdate();
            if(!((StorageBlock)block).coreMerge && linkedCore == null) return;
            CoreBuild core = linkedCore instanceof CoreBuild c && c.isValid() ? c : null;
            if(core == null){
                for(Building other : proximity){
                    if(other instanceof CoreBuild c && c.team == team){
                        core = c;
                        break;
                    }
                    if(other instanceof StorageBuild s && s.linkedCore instanceof CoreBuild c && c.team == team && c.isValid()){
                        core = c;
                        break;
                    }
                }
            }
            if(core != null) core.onProximityUpdate();
        }

        @Override
        public void setLevel(int nextLevel){
            super.setLevel(nextLevel);
            //a linked storage's level raises the shared core capacity
            if(linkedCore != null) linkedCore.onProximityUpdate();
        }

        @Override
        public int explosionItemCap(){
            //when linked to a core, containers/vaults are made significantly less explosive.
            return linkedCore != null ? Math.min(itemCapacity/60, 6) : itemCapacity;
        }

        @Override
        public void drawSelect(){
            if(linkedCore != null){
                linkedCore.drawSelect();
            }
        }

        @Override
        public double sense(LAccess sensor){
            if(sensor == LAccess.itemCapacity && linkedCore != null) return linkedCore.sense(sensor);
            return super.sense(sensor);
        }

        @Override
        public void overwrote(Seq<Building> previous){
            //only add prev items when core is not linked
            if(linkedCore == null){
                for(Building other : previous){
                    if(other.items != null && other.items != items && !(other instanceof StorageBuild b && b.linkedCore != null)){
                        items.add(other.items);
                    }
                }

                items.each((i, a) -> items.set(i, Math.min(a, itemCapacity)));
            }
        }

        @Override
        public boolean canPickup(){
            return linkedCore == null;
        }

        @Override
        public boolean allowDeposit(){
            return linkedCore != null || super.allowDeposit();
        }
    }
}

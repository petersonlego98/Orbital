package orbital.world.blocks.campaign;

import arc.*;
import arc.Graphics.*;
import arc.Graphics.Cursor.*;
import arc.audio.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import arc.util.io.*;
import orbital.annotations.Annotations.*;
import orbital.content.*;
import orbital.entities.*;
import orbital.game.EventType.*;
import orbital.game.BuildingLevels;
import orbital.game.ExpeditionClock;
import orbital.game.GlobalInventory;
import orbital.game.LaunchPadProgression;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.graphics.g3d.SectorFlight;
import orbital.io.*;
import orbital.logic.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.ui.dialogs.LaunchCargoDialog;
import orbital.world.*;
import orbital.world.blocks.liquid.*;
import orbital.world.blocks.storage.CoreBlock.*;
import orbital.world.meta.*;

import static orbital.Vars.*;

public class LaunchPad extends Block{
    /** Time between launches. */
    public float launchTime = 1f;
    public float launchSoundPitchRand = 0.1f;
    public Sound launchSound = Sounds.padLaunch;

    public @Load("@-light") TextureRegion lightRegion;
    public @Load(value = "@-pod", fallback = "launchpod") TextureRegion podRegion;
    public @Load(value = "@-preview", fallback = "@") TextureRegion previewRegion;
    public Color lightColor = Color.valueOf("eab678");
    /** Blue and silver hull for the launched ship; null keeps the default white hull. */
    public @Nullable Color rocketTint;
    public boolean acceptMultipleItems = false;

    public float lightStep = 1f;
    public int lightSteps = 3;

    public float liquidPad = 2f;
    public @Nullable Liquid drawLiquid;
    public Color bottomColor = Pal.darkerMetal;

    /** Send-amount multiplier reached at the maximum level. */
    public static final float sendMaxMultiplier = 189f;

    /** Compounded growth of the send amount per level so the max level reaches the multiplier. */
    public static final float sendGrowth = (float)Math.pow(sendMaxMultiplier, 1.0 / (BuildingLevels.maxLevel - 1));

    /** @return whether this pad uses the exponential send bonus (the transport copies). */
    public boolean hasSendBonus(){
        return this == Blocks.intersectorTerminal || this == Blocks.exportMatrix;
    }

    /** @return send-amount multiplier at {@code level}; grows exponentially. */
    public static float sendMultiplier(int level){
        return (float)Math.pow(sendGrowth, BuildingLevels.clamp(level) - 1);
    }

    /** @return send amount bonus at {@code level}, in percent. */
    public static int sendBonus(int level){
        return Mathf.round((sendMultiplier(level) - 1f) * 100f);
    }

    public LaunchPad(String name){
        super(name);
        hasItems = true;
        solid = true;
        update = true;
        configurable = true;
        flags = EnumSet.of(BlockFlag.launchPad);
    }

    @Override
    public void setStats(){
        super.setStats();

        stats.add(Stat.launchTime, launchTime / 60f, StatUnit.seconds);
    }

    @Override
    public void displayExtra(Table table){
        if(!hasSendBonus()) return;

        int level = StatValues.statLevel;
        int capacity = Mathf.round(itemCapacity * sendMultiplier(level));
        int bonus = sendBonus(level);

        table.row();
        table.table(inset -> {
            inset.left();
            inset.add("[lightgray]" + Core.bundle.format("launch.capacity.bonus", capacity, bonus) + "[]").left().fontScale(0.7f);
            if(StatValues.statGainPercent != null){
                float percent = StatValues.statGainPercent.get(Stat.itemCapacity);
                if(percent > 0f){
                    inset.add("[lime]+" + Strings.autoFixed(percent, 1) + "%").left().padLeft(6f).fontScale(0.7f);
                }
            }else if(StatValues.statGain != null){
                float gain = StatValues.statGain.get(Stat.itemCapacity);
                if(gain > 0f){
                    inset.add("[lime]+" + Mathf.round(gain)).left().padLeft(6f).fontScale(0.7f);
                }
            }
        }).fillX().padLeft(10f);
    }

    @Override
    public void setBars(){
        super.setBars();

        addBar("items", entity -> new Bar(() -> Core.bundle.format("bar.items", entity.items.total()), () -> Pal.items, () -> (float)entity.items.total() / Math.max(1, ((LaunchPadBuild)entity).sendCapacity())));
        addBar("progress", (LaunchPadBuild build) -> new Bar(() -> Core.bundle.get("bar.launchcooldown"), () -> Pal.ammo, () -> Mathf.clamp(build.launchCounter / launchTime)));
    }

    @Override
    public boolean outputsItems(){
        return false;
    }

    @Override
    public TextureRegion[] icons(){
        return new TextureRegion[]{previewRegion};
    }

    public class LaunchPadBuild extends Building{
        public float launchCounter;
        /** Cargo chosen by the player for the next launch; empty means the pad launches a full buffer. */
        public final ItemSeq cargo = new ItemSeq();
        /** Whether the pad reloads and sends the chosen cargo again after every launch. */
        public boolean autoSend;
        /** Resource and amount reloaded from the core by the automatic send. */
        public final ItemSeq autoCargo = new ItemSeq();

        /** @return whether a cargo was chosen for the next launch. */
        public boolean hasCargo(){
            return cargo.total > 0;
        }

        @Override
        public int scaledItemCapacity(){
            float mult = block instanceof LaunchPad pad && pad.hasSendBonus()
                ? sendMultiplier(level) : BuildingLevels.capacityMultiplier(level);
            return block == null ? 0 : Mathf.round(block.itemCapacity * mult);
        }

        /** @return item capacity of this pad after its level bonus. */
        public int sendCapacity(){
            return scaledItemCapacity();
        }

        /** @return the send amount bonus from the pad level, in percent. */
        public int sendBonus(){
            return block instanceof LaunchPad pad && pad.hasSendBonus()
                ? LaunchPad.sendBonus(level) : Mathf.round((BuildingLevels.capacityMultiplier(level) - 1f) * 100f);
        }

        /** @return how many items the pad waits for before launching: the chosen cargo or a full buffer. */
        public int launchThreshold(){
            int capacity = sendCapacity();
            if(cargo.total > 0) return Math.min(cargo.total, capacity);
            if(autoSend && autoCargo.total > 0) return Math.min(autoCargo.total, capacity);
            return capacity;
        }

        /** Sets the automatic send recipe; an empty recipe turns the automatic send off. */
        public void setAutoSend(boolean enabled, @Nullable ItemSeq recipe){
            autoSend = enabled && recipe != null && recipe.total > 0;
            autoCargo.clear();
            if(!autoSend) return;
            int capacity = sendCapacity();
            recipe.each((item, amount) -> {
                if(item == null || amount <= 0 || autoCargo.total >= capacity) return;
                int kept = Math.min(amount, capacity - autoCargo.total);
                if(kept > 0) autoCargo.add(item, kept);
            });
            if(autoCargo.total <= 0) autoSend = false;
        }

        /** @return whether the sector has a destination other than itself. */
        public boolean hasDestination(){
            Sector dest = state.rules.sector == null ? null : state.rules.sector.info.destination;
            return dest != null && dest != state.rules.sector;
        }

        /** @return the free cargo room, discounting the cargo already loaded in the buffer. */
        public int cargoRoom(){
            int other = Math.max(0, items.total() - cargo.total);
            return Math.max(0, sendCapacity() - other);
        }

        /**
         * Applies the chosen cargo to this pad: takes the difference from the sector core (or gives
         * back what was dropped) and keeps the load in the pad buffer for the next launch.
         * @return the cargo actually loaded, limited by stock, capacity and the pad's item rules.
         */
        public ItemSeq applyCargo(ItemSeq chosen){
            if(!state.isCampaign() || net.client() || !hasDestination()) return new ItemSeq();

            CoreBuild core = state.rules.defaultTeam.core();
            if(core == null) return new ItemSeq();

            int room = cargoRoom();
            ItemSeq target = new ItemSeq();
            if(chosen != null){
                for(ItemStack stack : chosen){
                    if(stack == null || stack.item == null || stack.amount <= 0) continue;
                    if(!acceptMultipleItems && target.total > 0) break;
                    int amount = Math.min(stack.amount, room - target.total);
                    if(amount > 0) target.add(stack.item, amount);
                }
            }

            ItemSeq result = new ItemSeq();
            target.each((item, amount) -> {
                int already = cargo.get(item);
                int need = Math.max(0, amount - already);
                int took = 0;
                if(need > 0){
                    int before = core.items.total();
                    core.items.remove(item, need);
                    took = before - core.items.total();
                    if(took > 0) state.rules.sector.info.handleCoreItem(item, -took);
                }
                int kept = Math.min(amount, already + took);
                if(kept > 0) result.add(item, kept);
            });

            //anything dropped from the cargo goes back to the core
            cargo.each((item, amount) -> {
                int give = Math.max(0, amount - result.get(item));
                if(give > 0){
                    core.items.add(item, give);
                    state.rules.sector.info.handleCoreItem(item, give);
                }
            });

            if(cargo.total > 0) items.remove(cargo);
            if(result.total > 0) items.add(result);
            cargo.clear();
            result.each(cargo::add);

            return result.copy();
        }

        @Override
        public void placed(){
            super.placed();
            //building the pad already opens the expedition destinations for its level
            LaunchPadProgression.completed(this);
        }

        @Override
        public void setLevel(int nextLevel){
            super.setLevel(nextLevel);
            if(isAdded()) LaunchPadProgression.completed(this);
        }

        @Override
        public Cursor getCursor(){
            return !state.isCampaign() || net.client() ? SystemCursor.arrow : super.getCursor();
        }

        @Override
        public boolean shouldConsume(){
            //TODO add launch costs, maybe legacy version
            return launchCounter < launchTime;
        }

        @Override
        public double sense(LAccess sensor){
            if(sensor == LAccess.progress) return Mathf.clamp(launchCounter / launchTime);
            return super.sense(sensor);
        }

        @Override
        public void draw(){
            if(hasLiquids && drawLiquid != null){
                Draw.color(bottomColor);
                Fill.square(x, y, size * tilesize/2f - liquidPad);
                Draw.color();
                LiquidBlock.drawTiledFrames(block.size, x, y, liquidPad, liquidPad, liquidPad, liquidPad, drawLiquid, liquids.get(drawLiquid) / liquidCapacity);
            }

            super.draw();

            if(lightRegion.found()){
                Draw.color(lightColor);
                float progress = Math.min((float)items.total() / Math.max(1, sendCapacity()), launchCounter / launchTime);

                for(int i = 0; i < 4; i++){
                    for(int j = 0; j < lightSteps; j++){
                        float alpha = Mathf.curve(progress, (float)j / lightSteps, (j+1f) / lightSteps);
                        float offset = -(j - 1f) * lightStep;

                        Draw.color(Pal.metalGrayDark, lightColor, alpha);
                        Draw.rect(lightRegion, x + Geometry.d8edge(i).x * offset, y + Geometry.d8edge(i).y * offset, i * 90);
                    }
                }

                Draw.reset();
            }

            Drawf.shadow(x, y, size * tilesize);
            Draw.rect(podRegion, x, y);

            Draw.reset();
        }

        @Override
        public boolean acceptItem(Building source, Item item){
            //a chosen cargo reserves the buffer until it launches
            if(cargo.total > 0 || (autoSend && autoCargo.total > 0)) return false;
            return items.total() < sendCapacity() && (acceptMultipleItems || items.total() == 0 || items.first() == item);
        }

        @Override
        public void updateTile(){
            //automatic send: reload the chosen cargo from the core after each launch
            if(autoSend && autoCargo.total > 0 && cargo.total <= 0 && items.total() <= 0){
                applyCargo(autoCargo);
            }

            int threshold = launchThreshold();

            //increment launchCounter then launch when the buffer reaches the threshold and base conditions are met
            if((launchCounter += edelta()) >= launchTime && items.total() >= threshold){
                boolean manual = cargo.total > 0;
                //if there are item requirements, use those.
                consume();
                launchSound.at(x, y, 1f + Mathf.range(launchSoundPitchRand));
                LaunchPayload entity = LaunchPayload.create();
                items.each((item, amount) -> entity.stacks.add(new ItemStack(item, amount)));
                entity.manual = manual;
                entity.set(this);
                entity.lifetime(190f);
                entity.team(team);
                entity.hullTint = rocketTint;
                entity.add();
                Fx.launchPod.at(this);
                items.clear();
                cargo.clear();
                Effect.shake(3f, 3f, this);
                launchCounter = 0f;
            }
        }

        @Override
        public void display(Table table){
            super.display(table);

            if(!state.isCampaign() || net.client() || team != player.team()) return;

            if(block == Blocks.launchPad){
                table.row();
                table.add("Destino: Expedição (Gier)").pad(4).wrap().width(200f).left();
                return;
            }

            table.row();
            table.label(() -> {
                Sector current = state.rules.sector;
                Sector dest = current == null ? null : current.info.destination;

                if(dest == null || dest == current) return Core.bundle.format("launch.destination", Core.bundle.get("sectors.nonelaunch"));
                String name = dest.planet == current.planet ? dest.name() : dest.planet.localizedName + " • " + dest.name();
                return Core.bundle.format("launch.destination", "[accent]" + name);
            }).pad(4).wrap().width(200f).left();
            if(block == Blocks.intersectorTerminal || block == Blocks.exportMatrix){
                table.row();
                table.label(() -> Core.bundle.format("launch.capacity.bonus", sendCapacity(), sendBonus()))
                    .color(Color.lightGray).pad(4).wrap().width(200f).left();
            }
            table.row();
            table.label(() -> cargo.total > 0
                ? Core.bundle.format("launch.cargo.line", GlobalInventory.format(cargo))
                : Core.bundle.get("launch.cargo.auto")).color(Color.lightGray).pad(4).wrap().width(200f).left();
            if(autoSend && autoCargo.total > 0){
                table.row();
                table.label(() -> Core.bundle.format("launch.auto.line", GlobalInventory.format(autoCargo)))
                    .color(Color.lightGray).pad(4).wrap().width(200f).left();
            }
        }

        @Override
        public boolean shouldShowConfigure(Player player){
            return state.isCampaign();
        }

        @Override
        public void buildConfiguration(Table table){
            if(!state.isCampaign() || net.client()){
                deselect();
                return;
            }

            //the expedition has its own menu inside the sector; it never opens the star map
            boolean transport = block == Blocks.intersectorTerminal || block == Blocks.exportMatrix;
            table.button(transport ? "@launch.send" : "Expedição", Icon.upOpen, Styles.cleart, () -> {
                deselect();
                if(transport){
                    new orbital.ui.dialogs.ResourceTransferDialog(this).show();
                }else{
                    new orbital.ui.dialogs.ExpeditionMenuDialog(this).show();
                }
            }).size(170f, 44f);
        }

        @Override
        public byte version(){
            return 3;
        }

        @Override
        public void write(Writes write){
            super.write(write);
            write.f(launchCounter);
            int stacks = 0;
            for(ItemStack ignored : cargo) stacks++;
            write.i(stacks);
            cargo.each((item, amount) -> {
                TypeIO.writeItem(write, item);
                write.i(amount);
            });
            write.bool(autoSend);
            int autoStacks = 0;
            for(ItemStack ignored : autoCargo) autoStacks++;
            write.i(autoStacks);
            autoCargo.each((item, amount) -> {
                TypeIO.writeItem(write, item);
                write.i(amount);
            });
        }

        @Override
        public void read(Reads read, byte revision){
            super.read(read, revision);
            if(revision >= 1){
                launchCounter = read.f();
            }
            if(revision >= 2){
                cargo.clear();
                int count = read.i();
                for(int i = 0; i < count; i++){
                    Item item = TypeIO.readItem(read);
                    int amount = read.i();
                    if(item != null && amount > 0) cargo.add(item, amount);
                }
            }
            if(revision >= 3){
                autoSend = read.bool();
                autoCargo.clear();
                int count = read.i();
                for(int i = 0; i < count; i++){
                    Item item = TypeIO.readItem(read);
                    int amount = read.i();
                    if(item != null && amount > 0) autoCargo.add(item, amount);
                }
                if(autoCargo.total <= 0) autoSend = false;
            }
        }
    }

    @EntityDef(LaunchPayloadc.class)
    @Component(base = true)
    static abstract class LaunchPayloadComp implements Drawc, Timedc, Teamc{
        @Import float x,y;
        /** Whether this payload carries a cargo chosen by the player, delivered straight to the destination. */
        boolean manual;
        /** Hull tint of the ship, matching the pad colour; null for the default white hull. */
        @Nullable Color hullTint;

        Seq<ItemStack> stacks = new Seq<>();

        @Override
        public void draw(){
            SectorFlight.draw(x, y, fin(), false, 0.82f, id(), hullTint);
        }

        @Override
        public void remove(){
            if(!state.isCampaign() || net.client()) return;

            Sector destsec = state.rules.sector.info.destination;

            //actually launch the items upon removal
            if(team() == state.rules.defaultTeam && destsec != null && destsec != state.rules.sector){
                ItemSeq dest = new ItemSeq();

                for(ItemStack stack : stacks){
                    dest.add(stack);

                    //chosen cargo is delivered once, straight to the destination; it must not feed
                    //the abstract export rate or the destination would receive it again on a turn
                    if(!manual){
                        state.rules.sector.info.handleItemExport(stack);
                    }
                    Events.fire(new LaunchItemEvent(stack));
                }

                //same-planet delivery is abstract in normal mode; interplanetary has no such
                //system, so the physical payload delivers it directly; chosen cargo always delivers
                if(manual || state.getPlanet().campaignRules.legacyLaunchPads || destsec.planet != state.rules.sector.planet){
                    destsec.addItems(dest);
                }
            }
        }
    }
}

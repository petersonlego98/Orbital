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
import orbital.game.ExpeditionClock;
import orbital.game.LaunchPadProgression;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.graphics.g3d.SectorFlight;
import orbital.logic.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.*;
import orbital.world.blocks.liquid.*;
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
    public boolean acceptMultipleItems = false;

    public float lightStep = 1f;
    public int lightSteps = 3;

    public float liquidPad = 2f;
    public @Nullable Liquid drawLiquid;
    public Color bottomColor = Pal.darkerMetal;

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
    public void setBars(){
        super.setBars();

        addBar("items", entity -> new Bar(() -> Core.bundle.format("bar.items", entity.items.total()), () -> Pal.items, () -> (float)entity.items.total() / itemCapacity));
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
                float progress = Math.min((float)items.total() / itemCapacity, launchCounter / launchTime);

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
            return items.total() < itemCapacity && (acceptMultipleItems || items.total() == 0 || items.first() == item);
        }

        @Override
        public void updateTile(){

            //increment launchCounter then launch when full and base conditions are met
            if((launchCounter += edelta()) >= launchTime && items.total() >= itemCapacity){
                //if there are item requirements, use those.
                consume();
                launchSound.at(x, y, 1f + Mathf.range(launchSoundPitchRand));
                LaunchPayload entity = LaunchPayload.create();
                items.each((item, amount) -> entity.stacks.add(new ItemStack(item, amount)));
                entity.set(this);
                entity.lifetime(190f);
                entity.team(team);
                entity.add();
                Fx.launchPod.at(this);
                items.clear();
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
                Sector dest = state.rules.sector == null ? null : state.rules.sector.info.destination;

                return Core.bundle.format("launch.destination",
                    dest == null || !dest.hasBase() ? Core.bundle.get("sectors.nonelaunch") :
                    "[accent]" + dest.name());
            }).pad(4).wrap().width(200f).left();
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

            if(block == Blocks.launchPad){
                //the legacy pad is the expedition launcher: it sends the unit and core to Gier
                //instead of picking an item destination sector
                table.button("Expedição", Icon.upOpen, Styles.cleart, () -> {
                    deselect();
                    ExpeditionClock.launchExpedition(state.rules.sector);
                }).size(150f, 44f);
                return;
            }

            table.button(Icon.upOpen, Styles.cleari, () -> {
                ui.planet.showSelect(state.rules.sector, other -> {
                    if(state.isCampaign() && other.planet == state.rules.sector.planet){
                        var prev = state.rules.sector.info.destination;
                        state.rules.sector.info.destination = other;
                        if(prev != null){
                            prev.info.refreshImportRates(state.getPlanet());
                        }
                    }
                });
                deselect();
            }).size(40f);

            //both pads are called "Expedição" in the build menu, so the advanced one launches the
            //expedition as well instead of looking like it does nothing
            table.button("Expedição", Icon.upOpen, Styles.cleart, () -> {
                deselect();
                ExpeditionClock.launchExpedition(state.rules.sector);
            }).size(150f, 44f).padLeft(4f);
        }

        @Override
        public byte version(){
            return 1;
        }

        @Override
        public void write(Writes write){
            super.write(write);
            write.f(launchCounter);
        }

        @Override
        public void read(Reads read, byte revision){
            super.read(read, revision);
            if(revision >= 1){
                launchCounter = read.f();
            }
        }
    }

    @EntityDef(LaunchPayloadc.class)
    @Component(base = true)
    static abstract class LaunchPayloadComp implements Drawc, Timedc, Teamc{
        @Import float x,y;

        Seq<ItemStack> stacks = new Seq<>();

        @Override
        public void draw(){
            SectorFlight.draw(x, y, fin(), false, 0.82f, id());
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

                    //update export statistics
                    state.rules.sector.info.handleItemExport(stack);
                    Events.fire(new LaunchItemEvent(stack));
                }

                if(state.getPlanet().campaignRules.legacyLaunchPads){
                    destsec.addItems(dest);
                }
            }
        }
    }
}

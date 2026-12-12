package orbital.world.blocks.production;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.Mathf;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.TextButton;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.Nullable;
import arc.util.io.*;
import orbital.annotations.Annotations.*;
import orbital.ctype.*;
import orbital.engine.world.OreReserves;
import orbital.engine.world.SectorResources;

import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.Bar;
import orbital.ui.Styles;
import orbital.world.*;
import orbital.world.blocks.defense.Radar;
import orbital.world.meta.*;

import static orbital.Vars.*;

/**
 * A planetary drill: once powered, it gradually uncovers the whole sector and scans it for natural
 * resources. When the scan completes it records which ores and liquids exist in the sector and
 * shows them in its configuration panel, and reveals the terrain through the normal fog system.
 */
public class PlanetDrill extends Radar{
    /** Seconds for a full planetary scan (the Radar discoveryTime is reused for fog growth). */
    public float scanTime = 60f * 25f;

    public PlanetDrill(String name){
        super(name);
        //The sector is large; a huge fog radius uncovers it as progress grows.
        fogRadius = 2048;
        configurable = true;
        consumesPower = true;
        //update/solid and the hasFogRadius flag are inherited from Radar.
    }

    public class PlanetDrillBuild extends RadarBuild{
        /** Resources discovered by the completed scan. */
        public Seq<Item> foundItems = new Seq<>();
        public Seq<Liquid> foundLiquids = new Seq<>();
        public boolean scanned = false;
        /** Player toggle from the configuration popup: while off, no scan progress and no recharge. */
        public boolean active = true;

        @Override
        public byte version(){
            return 1;
        }

        @Override
        public void updateTile(){
            if(!active) return;
            super.updateTile();

            //When the radar fog growth finishes, perform the resource scan once.
            if(!scanned && progress >= 1f && efficiency > 0f){
                performScan();
            }
        }

        @Override
        public void draw(){
            //static sprite like the old accelerator: the Radar parent spins this region
            //by rotateSpeed * totalProgress, which made the whole drill slowly rotate
            Draw.rect(baseRegion, x, y);
            Draw.rect(region, x, y);
            //this block has no -glow sprite: drawing the missing region shows the pink
            //placeholder ("oh no"), above all while inactive, so only draw a real glow
            if(glowRegion != null && glowRegion.found()){
                Drawf.additive(glowRegion, glowColor, glowColor.a * (1f - glowMag + Mathf.absin(glowScl, glowMag)), x, y, 0f, Layer.blockAdditive);
            }
        }

        /** Label of the activate/deactivate toggle in the configuration popup. */
        public String drillToggleText(){
            String state = drillStateText();
            return state != null ? state : Core.bundle.get(active ? "planetdrill.deactivate" : "planetdrill.activate");
        }

        /** Toggle label for a special state (e.g. cooldown in subclasses); null uses the default activate/deactivate label. */
        public String drillStateText(){
            return null;
        }

        /** Whether the toggle can be used right now (cooldowns disable it in subclasses). */
        public boolean drillCanToggle(){
            return true;
        }

        /** Handles a click on the toggle button. */
        public void drillToggle(){
            active = !active;
            onDrillToggled();
        }

        /** Runs after the toggle flips {@link #active} (e.g. restart timers in subclasses). */
        public void onDrillToggled(){
        }

        /** Green amount shown beside a revealed resource: the sector total for the plain drill. */
        public int revealValue(Item item){
            return OreReserves.remaining(SectorResources.get().ores(item), item);
        }

        /** Extra status rows under the toggle (activation/cooldown bars in subclasses). */
        public void addDrillStatus(Table content){
        }

        public void performScan(){
            scanned = true;
            foundItems.clear();
            foundLiquids.clear();

            SectorResources resources = SectorResources.get();
            for(Item item : content.items()){
                if(resources.has(item) && resources.ores(item).size > 0) foundItems.add(item);
            }
            for(Liquid liquid : content.liquids()){
                if(resources.has(liquid) && resources.liquids(liquid).size > 0) foundLiquids.add(liquid);
            }

            //Reveal this team's fog once the scan is done (deterministic, safe in multiplayer).
            fogControl.forceUpdate(team, this);

            if(player != null && team == player.team() && ui != null && ui.hudfrag != null){
                ui.hudfrag.showToast(Icon.terrain,
                    Core.bundle.format("planetdrill.found", foundItems.size + foundLiquids.size));
            }
        }

        @Override
        public void buildConfiguration(Table table){
            table.clear();
            //the config fragment clears the background before calling this: put a panel back
            //so the list stays readable over bright terrain
            table.background(Tex.button);
            table.margin(10f);
            table.left().top();

            //everything drill-related lives in one nested column: rows added straight to this
            //table share columns with the fragment's level/upgrade rows below, which split the
            //icon and name columns apart (wide title in column 0, names stranded in column 1)
            Table content = new Table().left();

            //the fragment only rebuilds this on open, so the label refreshes per frame
            TextButton toggle = new TextButton("", Styles.flatt);
            toggle.update(() -> {
                toggle.setText(drillToggleText());
                toggle.setDisabled(!drillCanToggle());
            });
            toggle.clicked(this::drillToggle);
            content.add(toggle).left().growX().height(40f).padBottom(6f).row();

            addDrillStatus(content);

            if(!scanned){
                content.add(new Bar(() -> Core.bundle.format("planetdrill.progress",
                    Math.min(100, (int)(progress * 100f))), () -> Pal.accent, () -> progress)).width(240f).height(18f);
                table.add(content).left().row();
                return;
            }

            if(foundItems.isEmpty() && foundLiquids.isEmpty()){
                content.add("@planetdrill.none").left();
                table.add(content).left().row();
                return;
            }

            content.add("@planetdrill.title").left().padBottom(4f).row();

            Table list = new Table().left();
            SectorResources resources = SectorResources.get();
            for(Item item : foundItems){
                list.image(item.uiIcon).size(24f).padRight(6f).left();
                list.add(item.localizedName).left();
                list.add("[green]+" + revealValue(item) + "[]").left().padLeft(6f).row();
            }
            for(Liquid liquid : foundLiquids){
                list.image(liquid.uiIcon).size(24f).padRight(6f).left();
                list.add(liquid.localizedName).left();
                list.add("[green]+" + resources.liquids(liquid).size + "[]").left().padLeft(6f).row();
            }
            content.add(new ScrollPane(list)).left().maxHeight(260f);

            table.add(content).left().row();
        }

        @Override
        public boolean shouldShowConfigure(@Nullable orbital.gen.Player player){
            return true;
        }

        @Override
        public void write(Writes write){
            super.write(write);
            write.bool(scanned);
            write.i(foundItems.size);
            for(Item item : foundItems) write.s((short)item.id);
            write.i(foundLiquids.size);
            for(Liquid liquid : foundLiquids) write.s((short)liquid.id);
            write.bool(active);
        }

        @Override
        public void read(Reads read, byte revision){
            super.read(read, revision);
            scanned = read.bool();
            int n = read.i();
            foundItems.clear();
            for(int i = 0; i < n; i++) foundItems.add(content.items().get(read.s()));
            int m = read.i();
            foundLiquids.clear();
            for(int i = 0; i < m; i++) foundLiquids.add(content.liquids().get(read.s()));
            if(revision >= 1) active = read.bool();
        }
    }

}

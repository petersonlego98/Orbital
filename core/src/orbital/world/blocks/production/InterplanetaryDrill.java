package orbital.world.blocks.production;

import arc.Core;
import arc.audio.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.scene.ui.layout.Table;
import arc.math.*;
import arc.struct.Seq;
import arc.util.*;
import arc.util.io.*;
import orbital.annotations.Annotations.*;
import orbital.core.NetClient;
import orbital.content.*;
import orbital.engine.world.OreReserves;
import orbital.engine.world.SectorResources;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.Item;
import orbital.type.ItemRarity;
import orbital.world.blocks.environment.OreBlock;
import orbital.ui.Bar;
import orbital.world.Tile;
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

    /** Radius (in tiles) around the drill whose finite deposits it slowly reactivates. */
    public int rechargeRadius = 14;
    /** Seconds between reactivation ticks while powered. */
    public float rechargeInterval = 10f;
    /** Items restored per deposit tile on each tick (times the drill level), up to the deposit's fresh reserve. */
    public int rechargeAmount = 10;
    /** Seconds a single activation keeps generating resources before it switches itself off. */
    public float activeDuration = 30f;
    /** Seconds the drill must rest after a full activation before it can be used again (12h). */
    public float cooldownDuration = 12f * 3600f;

    public InterplanetaryDrill(String name){
        super(name);
        emitLight = true;
        lightRadius = 70f;
        lightColor = Pal.accent;
    }

    public int restoration(int level){
        return rechargeAmount * Math.max(1, level) + DrillMilestones.bonus(level);
    }

    /** @return the restoration shown in the info for the level being previewed. */
    public int previewRestoration(){
        return restoration(StatValues.statLevel);
    }

    @Override
    public void setStats(){
        super.setStats();

        //the restoration curve is not a multiplier, so the value comes from the level being previewed
        stats.add(Stat.recharge, previewRestoration(), StatUnit.items);
    }

    public class InterplanetaryDrillBuild extends PlanetDrillBuild{
        public float heat;
        public float rechargeTimer;
        /** Seconds of powered operation; drives the rotating squares/arrow ring like the old accelerator. */
        public float time;
        public boolean notifiedFull;
        /** Seconds left in the current activation run (only counts down while powered). */
        public float activeTimer;
        /** Wall-clock deadline (epoch millis) when the drill can be activated again; 0 means ready. Real time, so it also runs while the game is closed. */
        public long cooldownEndsAt;

        /** @return seconds left before the drill can be activated again, from the wall-clock deadline. */
        public float cooldownSeconds(){
            return cooldownEndsAt <= 0 ? 0f : Math.max(0f, (cooldownEndsAt - System.currentTimeMillis()) / 1000f);
        }

        @Override
        public byte version(){
            return 5;
        }

        @Override
        public String drillStateText(){
            float cooldown = cooldownSeconds();
            //bundle "@" placeholders do not substitute before a unit letter, so append the number here
            if(cooldown > 0f) return Core.bundle.get("planetdrill.cooldown") + " " + (int)Math.ceil(cooldown / 3600f) + "h";
            if(active) return Core.bundle.get("planetdrill.running") + " " + (int)Math.ceil(activeTimer) + "s";
            return null;
        }

        @Override
        public boolean drillCanToggle(){
            return cooldownSeconds() <= 0f;
        }

        @Override
        public void onDrillToggled(){
            if(active && activeTimer <= 0f) activeTimer = activeDuration;
        }

        @Override
        public int revealValue(Item item){
            //what one recharge cycle can actually add, limited by the real free space of the deposits
            int target = restoration(level);
            int space = OreReserves.space(orbital.engine.world.SectorResources.get().ores(item), item);
            return Math.min(target, space);
        }

        @Override
        public void addDrillStatus(Table content){
            if(cooldownEndsAt > 0){
                content.add(new Bar(() -> "",
                    () -> Pal.accent, () -> cooldownDuration <= 0 ? 0 : 1f - cooldownSeconds() / cooldownDuration)).growX().height(18f).padBottom(6f).row();
            }else if(active){
                content.add(new Bar(() -> "",
                    () -> Pal.accent, () -> activeDuration <= 0 ? 0 : activeTimer / activeDuration)).growX().height(18f).padBottom(6f).row();
            }
        }

        @Override
        public void updateTile(){
            super.updateTile();
            heat = Mathf.lerpDelta(heat, active ? efficiency : 0f, 0.05f);
            time += edelta();

            float seconds = Time.delta / 60f;

            if(active && cooldownSeconds() > 0f){
                //inconsistent state (e.g. old save): a cooling drill cannot run
                active = false;
            }

            if(active && efficiency > 0f){
                if(activeTimer <= 0f) activeTimer = activeDuration;
                activeTimer -= seconds;
                if(activeTimer <= 0f){
                    activeTimer = 0f;
                    active = false;
                    cooldownEndsAt = System.currentTimeMillis() + (long)(cooldownDuration * 1000f);
                }

                rechargeTimer += edelta();
                if(rechargeTimer >= rechargeInterval){
                    rechargeTimer %= rechargeInterval;
                    rechargeNearby();
                }
            }else if(cooldownEndsAt > 0 && cooldownSeconds() <= 0f){
                //finished while playing or while the game was closed: tell the player both ways
                cooldownEndsAt = 0;
                notifiedFull = false;
                if(player != null && team == player.team() && ui != null && ui.hudfrag != null){
                    ui.hudfrag.showToast(Icon.terrain, Core.bundle.get("planetdrill.ready"));
                }
                platform.notifyDrillReady();
            }
        }

        /**
         * Tops up the finite reserves of every deposit near the drill, like a star harvester,
         * and seeds one new deposit on an open tile in range. The restored amount grows with
         * the drill's level, up to each deposit's fresh reserve; deposits under buildings are
         * never touched. @return items restored plus the fresh reserve of the seeded deposit
         */
        /** Signature ores of the current body, or null on Quatia (and unknown bodies), where anything may seed. */
        private orbital.world.Block[] signatureOres(){
            if(state.rules.sector == null) return null;
            orbital.type.Planet planet = state.rules.sector.planet;
            if(planet == Planets.qatia) return null;
            if(planet instanceof ExpeditionWorld world) return world.biome.ores;
            if(planet == Planets.lumen) return WorldBiome.frost.ores;
            if(planet == Planets.gargantua) return WorldBiome.dusk.ores;
            if(planet == Planets.krios0) return WorldBiome.magma.ores;
            if(planet == Planets.gier) return WorldBiome.ash.ores;
            return null;
        }

        public int rechargeNearby(){
            int rad = rechargeRadius;
            int amount = restoration(level);
            int restored = 0;
            Seq<Tile> openTiles = new Seq<>();
            for(int x = tileX() - rad; x <= tileX() + rad; x++){
                for(int y = tileY() - rad; y <= tileY() + rad; y++){
                    if(!world.tiles.in(x, y)) continue;
                    Tile tile = world.tile(x, y);
                    if(tile.build != null) continue;
                    if(tile.overlay().itemDrop == null) openTiles.add(tile);
                    restored += OreReserves.restore(tile, amount);
                }
            }

            //seeding changes the world, so only the server (or singleplayer) may do it
            if(openTiles.size > 0 && (net == null || !net.client())){
                ItemRarity rarity = ItemRarity.common;
                //Rarity chances are weights; the chosen tier then picks uniformly among its ores.
                float totalWeight = 0f;
                for(ItemRarity tier : ItemRarity.values()) totalWeight += tier.generationChance();
                float roll = Mathf.random(totalWeight);
                for(ItemRarity tier : ItemRarity.values()){
                    roll -= tier.generationChance();
                    if(roll <= 0f){
                        rarity = tier;
                        break;
                    }
                }

                ItemRarity selectedRarity = rarity;
                //outside Quatia the drill only seeds what this body is made of: the biome's
                //signature ores (petronio included in every signature)
                orbital.world.Block[] signature = signatureOres();
                Seq<OreBlock> ores = content.blocks().select(block ->
                    block instanceof OreBlock && block.itemDrop != null &&
                    block.itemDrop.hardness > 0 && ItemRarity.of(block.itemDrop) == selectedRarity &&
                    (signature == null || java.util.Arrays.asList(signature).contains(block))).map(block -> (OreBlock)block);
                if(ores.size == 0 && signature != null){
                    //no signature ore in the rolled rarity tier: any signature ore will do
                    ores = content.blocks().select(block ->
                        block instanceof OreBlock && java.util.Arrays.asList(signature).contains(block)).map(block -> (OreBlock)block);
                }
                if(ores.size > 0){
                    OreBlock ore = ores.random();
                    Tile target = openTiles.random();
                    OreReserves.setReserve(target, ore, rarity.reserve(), rarity.reserve());
                    if(net != null && net.server()) target.setOverlayNet(ore);
                    SectorResources.invalidate();
                    NetClient.effect(Fx.placeBlock, target.worldx(), target.worldy(), 0f, ore.mapColor);
                    restored += rarity.reserve();
                }
            }

            if(restored > 0){
                notifiedFull = false;
            }else if(active && efficiency > 0f && !notifiedFull){
                notifiedFull = true;
                if(player != null && team == player.team() && ui != null && ui.hudfrag != null){
                    ui.hudfrag.showToast(Icon.cancel, Core.bundle.get("planetdrill.full"));
                }
            }
            return restored;
        }

        @Override
        public void write(Writes write){
            super.write(write);
            write.f(rechargeTimer);
            write.f(activeTimer);
            write.l(cooldownEndsAt);
        }

        @Override
        public void read(Reads read, byte revision){
            super.read(read, revision);
            if(revision >= 2) rechargeTimer = read.f();
            if(revision >= 4){
                activeTimer = read.f();
                if(revision >= 5){
                    cooldownEndsAt = read.l();
                }else{
                    //v4 stored remaining seconds: convert to a wall-clock deadline
                    float cooldown = read.f();
                    cooldownEndsAt = cooldown > 0f ? System.currentTimeMillis() + (long)(cooldown * 1000f) : 0;
                }
            }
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

            DrillMilestones.draw(x, y, level);

            //counter-rotating squares and orbiting arrow ring, like the old accelerator
            if(heat < 0.0001f) return;

            float rad = size * tilesize / 2f * 0.74f;

            Draw.z(Layer.bullet - 0.0001f);
            Lines.stroke(1.75f * heat, Pal.accent);
            Lines.square(x, y, rad * 1.22f, 45f);
            Lines.stroke(3f * heat, Pal.accent);
            Lines.square(x, y, rad, 45f + time / 2f);
            Lines.square(x, y, rad, 45f - time / 2f);

            Draw.color(team.color);
            Draw.alpha(Mathf.clamp(heat * 3f));

            for(int i = 0; i < 4; i++){
                float rot = i * 90f + 45f + (-time / 3f) % 360f;
                float length = 26f * heat;
                Draw.rect(arrowRegion, x + Angles.trnsx(rot, length), y + Angles.trnsy(rot, length), rot + 180f);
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

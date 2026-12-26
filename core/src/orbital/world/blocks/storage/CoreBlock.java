package orbital.world.blocks.storage;

import arc.*;
import arc.audio.*;
import arc.func.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.scene.actions.*;
import arc.scene.event.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import arc.util.io.*;
import orbital.*;
import orbital.annotations.Annotations.*;
import orbital.content.*;
import orbital.core.*;
import orbital.ctype.*;
import orbital.entities.*;
import orbital.game.EventType.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.io.*;
import orbital.logic.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.*;
import orbital.world.blocks.*;
import orbital.world.blocks.liquid.LiquidRouter.*;
import orbital.world.blocks.liquid.*;
import orbital.world.meta.*;
import orbital.world.modules.*;

import static orbital.Vars.*;

public class CoreBlock extends StorageBlock{
    public static final float cloudScaling = 1700f, cfinScl = -2f, cfinOffset = 0.3f, calphaFinOffset = 0.25f, cloudAlpha = 0.81f;
    public static final float[] cloudAlphas = {0, 0.5f, 1f, 0.1f, 0, 0f};

    /** Players whose first core-spawned unit of this sector is still waiting to be taken over manually. */
    private static final ObjectMap<Player, Unit> awaitingFirstControl = new ObjectMap<>();
    /** Players who have controlled a unit at least once since the sector loaded. */
    private static final ObjectSet<Player> controlledOnce = new ObjectSet<>();

    static{
        Events.on(WorldLoadEvent.class, e -> {
            awaitingFirstControl.clear();
            controlledOnce.clear();
        });
    }

    /** @return whether the next spawn for this player should stay AI-controlled (first unit of the sector). */
    public static boolean shouldSpawnUncontrolled(Player player){
        return player != null && player.unit() == null && !controlledOnce.contains(player);
    }

    /** Marks the player's fresh spawn as waiting for a manual takeover. */
    public static void noteUncontrolledSpawn(Player player, Unit unit){
        if(player != null) awaitingFirstControl.put(player, unit);
    }

    /** @return true while the player's first unit waits to be taken over manually. */
    public static boolean awaitingFirstControl(Player player){
        Unit unit = player == null ? null : awaitingFirstControl.get(player);
        if(unit == null) return false;
        if(unit.isValid() && unit.team == player.team() && !unit.isPlayer()) return true;
        awaitingFirstControl.remove(player);
        return false;
    }

    /** Keep only the initial hull alive while its owner is waiting for manual control. */
    public static boolean waitingForPilot(Unit unit){
        Player owner = awaitingFirstControl.findKey(unit, true);
        return owner != null && owner.isAdded() && awaitingFirstControl(owner);
    }

    /** Records that the player has taken control of a unit (possession or controlled spawn). */
    public static void firstControlTaken(Player player){
        if(player == null) return;
        awaitingFirstControl.remove(player);
        controlledOnce.add(player);
    }

    //hacky way to pass item modules between methods
    private static ItemModule nextItems;
    private static LiquidModule nextLiquids;
    public static final float[] thrusterSizes = {0f, 0f, 0f, 0f, 0.3f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 0f};

    public @Load(value = "@-thruster1", fallback = "clear-effect") TextureRegion thruster1; //top right
    public @Load(value = "@-thruster2", fallback = "clear-effect") TextureRegion thruster2; //bot left
    public float thrusterLength = 14f/4f, thrusterOffset = 0f;
    public boolean isFirstTier;
    /** If false, players can't respawn at this core. */
    public boolean allowSpawn = true;
    /** If true, this core type requires a core zone to upgrade. */
    public boolean requiresCoreZone;
    public boolean incinerateNonBuildable = false;

    public UnitType unitType = UnitTypes.alpha;
    public float landDuration = 160f;
    public Music landMusic = Musics.land;
    public float launchSoundVolume = 1f, landSoundVolume = 1f;
    public Sound launchSound = Sounds.coreLaunch;
    public Sound landSound = Sounds.coreLand;
    public Effect launchEffect = Fx.launch;

    public Interp landZoomInterp = Interp.pow3;
    public float landZoomFrom = 0.02f, landZoomTo = 4f;

    public float captureInvicibility = 60f * 15f;

    public CoreBlock(String name){
        super(name);

        solid = true;
        update = true;
        hasItems = true;
        //cores store liquids too; liquid containers/tanks placed next to them add capacity
        hasLiquids = true;
        liquidCapacity = 1000f;
        alwaysAllowDeposit = true;
        priority = TargetPriority.core;
        flags = EnumSet.of(BlockFlag.core);
        unitCapModifier = 10;
        sync = false; //core items are synced elsewhere
        drawDisabled = false;
        canOverdrive = false;
        commandable = true;
        envEnabled |= Env.space;
        drawCached = false;
        drawDynamic = true;
        allowedInPayloads = false;

        //support everything
        replaceable = false;
        destroySound = Sounds.explosionCore;
        destroySoundVolume = 1.6f;
    }

    @Remote(called = Loc.server)
    public static void playerSpawn(Tile tile, Player player){
        if(player == null || tile == null || !(tile.build instanceof CoreBuild core)) return;

        UnitType spawnType = ((CoreBlock)core.block).unitType;
        if(core.wasVisible){
            Fx.spawn.at(core);
        }

        player.set(core);

        if(!net.client()){
            Unit unit = spawnType.create(tile.team());
            //reset reload so that the player can't shoot immediately
            for(var mount : unit.mounts){
                mount.reload = mount.weapon.reload;
            }
            unit.set(core);
            unit.rotation(90f);
            unit.impulse(0f, 3f);
            unit.spawnedByCore(true);
            if(shouldSpawnUncontrolled(player)){
                //first unit of the sector: spawned AI-guarded at the core, taken over manually via the HUD
                noteUncontrolledSpawn(player, unit);
            }else{
                unit.controller(player);
            }
            unit.add();
        }

        if(state.isCampaign() && player == Vars.player){
            spawnType.unlock();
        }
    }

    @Override
    public void setStats(){
        super.setStats();

        stats.add(Stat.unitType, table -> {
            table.row();
            table.table(Styles.grayPanel, b -> {
                b.image(unitType.uiIcon).size(40).pad(10f).left().scaling(Scaling.fit);
                b.table(info -> {
                    info.add(unitType.localizedName).left();
                    if(Core.settings.getBool("console")){
                        info.row();
                        info.add(unitType.name).left().color(Color.lightGray);
                    }
                });
                b.button("?", Styles.flatBordert, () -> ui.content.show(unitType)).size(40f).pad(10).right().grow().visible(() -> unitType.unlockedNow());
            }).growX().pad(5).row();
        });
    }

    @Override
    public void setBars(){
        super.setBars();

        addBar("capacity", (CoreBuild e) -> new Bar(
            () -> Core.bundle.format("bar.capacity", UI.formatAmount(e.storageCapacity)),
            () -> Pal.items,
            () -> e.items.total() / ((float)e.storageCapacity * content.items().count(UnlockableContent::unlockedNow))
        ));

        //the shared liquid storage, measured against the capacity of the core and its linked tanks
        addBar("liquid", (CoreBuild e) -> new Bar(
            () -> e.liquids.currentAmount() <= 0.001f ? Core.bundle.get("bar.liquid") :
                e.liquids.current().localizedName + " " + UI.formatAmount((long)e.liquids.currentAmount()) + "/" + UI.formatAmount((long)e.liquidStorageCapacity),
            () -> e.liquids.current().barColor(),
            () -> e.liquids.currentAmount() / Math.max(e.liquidStorageCapacity, 0.0001f)
        ));
    }

    /** @return the item capacity a core or linked storage contributes, including its building level. */
    public static int itemCapacityOf(Building build){
        return Mathf.round(build.block.itemCapacity * BuildingLevels.capacityMultiplier(build.level));
    }

    /** @return the liquid capacity a core or linked tank contributes, including its building level. */
    public static float liquidCapacityOf(Building build){
        return build.block.liquidCapacity * BuildingLevels.capacityMultiplier(build.level);
    }

    /** @return whether {@code build} is a liquid storage that joins (or already joined) {@code core}. */
    public static boolean ownsLiquid(Building core, Building build){
        return build instanceof LiquidRouterBuild r && ((LiquidRouter)r.block).coreMerge && r.team == core.team && (r.linkedCore == core || r.linkedCore == null);
    }

    /** @return the first core of {@code team} touching a {@code block} placed at x, y, or null. */
    public static @Nullable CoreBuild adjacentCore(Block block, int x, int y, Team team){
        for(Point2 edge : Edges.getEdges(block.size)){
            Building other = world.build(x + edge.x, y + edge.y);
            if(other instanceof CoreBuild core && core.team == team) return core;
        }
        return null;
    }

    /** Placement hint for storages that join an adjacent core: outlines the core and says so. */
    public static void drawCoreLinkHint(Block block, int x, int y, boolean valid){
        if(player == null) return;
        CoreBuild core = adjacentCore(block, x, y, player.team());
        if(core == null) return;

        Drawf.selected(core, Pal.accent);
        block.drawPlaceText(Core.bundle.get(block.hasLiquids ? "storage.corelink.liquid" : "storage.corelink.items"), x, y, valid);
    }

    @Override
    public void init(){
        //assign to update clipSize internally
        lightRadius = 30f + 20f * size;
        fogRadius = Math.max(fogRadius, (int)(lightRadius / 8f * 3f) + 13);
        emitLight = true;

        super.init();
    }

    @Override
    public void postInit(){
        super.postInit();

        //sync shown planets with unit spawned
        unitType.shownPlanets.addAll(shownPlanets);
    }

    @Override
    public boolean canBreak(Tile tile){
        //always keep at least 1 core to not lose the save
        return state.isEditor() || (state.rules.coreBuildAndConfig && tile.block() instanceof CoreBlock && state.teams.cores(tile.team()).size > 1);
    }

    @Override
    public boolean canReplace(Block other){
        //coreblocks can upgrade smaller cores
        return super.canReplace(other) || (other instanceof CoreBlock && size >= other.size && other != this);
    }

    @Override
    public boolean canPlaceOn(Tile tile, Team team, int rotation){
        if(tile == null) return false;
        //in the editor or with gamerule, you can place them anywhere for convenience
        if(state.isEditor() || state.rules.coreBuildAndConfig) return true;

        CoreBuild core = team.core();

        //special floor upon which cores can be placed
        tile.getLinkedTilesAs(this, tempTiles);
        if(!tempTiles.contains(o -> !o.floor().allowCorePlacement || o.block() instanceof CoreBlock)){
            return true;
        }

        //must have all requirements
        if(core == null || (!state.rules.infiniteResources && !core.items.has(requirements, state.rules.buildCostMultiplier))) return false;

        return tile.block() instanceof CoreBlock && size > tile.block().size && (!requiresCoreZone || tempTiles.allMatch(o -> o.floor().allowCorePlacement));
    }

    @Override
    public void placeBegan(Tile tile, Block previous, Unit builder){
        //finish placement immediately when a block is replaced.
        if(previous instanceof CoreBlock){
            tile.setBlock(this, tile.team());
            tile.block().placeEffect.at(tile, tile.block().size);
            Fx.upgradeCore.at(tile.drawx(), tile.drawy(), 0f, tile.block());
            Fx.upgradeCoreBloom.at(tile, tile.block().size);

            //set up the correct items
            if(nextItems != null){
                //force-set the total items
                if(tile.team().core() != null){
                    tile.team().core().items.set(nextItems);
                }

                nextItems = null;
            }

            //same for liquids: linked tanks were handed shares when the old core was removed and merged them back
            if(nextLiquids != null){
                CoreBuild core = tile.team().core();
                if(core != null && core.liquids != null){
                    core.liquids.clear();
                    nextLiquids.each(core.liquids::add);
                    core.clampLiquids();
                }

                nextLiquids = null;
            }

            Events.fire(new BlockBuildEndEvent(tile, builder, tile.team(), false, null));
        }
    }

    @Override
    public void beforePlaceBegan(Tile tile, Block previous){
        if(tile.build instanceof CoreBuild){
            //right before placing, create a "destination" item array which is all the previous items minus core requirements
            ItemModule items = tile.build.items.copy();
            if(!state.rules.infiniteResources){
                items.remove(ItemStack.mult(requirements, state.rules.buildCostMultiplier));
            }

            nextItems = items;

            if(tile.build.liquids != null){
                LiquidModule liquids = new LiquidModule();
                tile.build.liquids.each(liquids::add);
                nextLiquids = liquids;
            }
        }
    }

    @Override
    public void drawPlace(int x, int y, int rotation, boolean valid){
        if(world.tile(x, y) == null) return;

        if(!canPlaceOn(world.tile(x, y), player.team(), rotation)){

            drawPlaceText(Core.bundle.get(
                isFirstTier ?
                    //TODO better message
                    "bar.corefloor" :
                    (player.team().core() != null && player.team().core().items.has(requirements, state.rules.buildCostMultiplier)) || state.rules.infiniteResources ?
                    "bar.corereq" :
                    "bar.noresources"
            ), x, y, valid);
        }
    }

    public class CoreBuild extends Building implements LaunchAnimator{
        public int storageCapacity;
        /** Maximum amount of each liquid, shared by every core of the team and the liquid storages linked to them. */
        public float liquidStorageCapacity;
        public boolean noEffect = false;
        public Team lastDamage = Team.derelict;
        public float iframes = -1f;
        public float thrusterTime = 0f;
        public @Nullable Vec2 commandPos;
        /** All item/liquid storages reachable from this core through adjacent storage blocks. */
        public final transient Seq<StorageBuild> linkedItemStorages = new Seq<>(false);
        public final transient Seq<LiquidRouterBuild> linkedLiquidStorages = new Seq<>(false);

        protected float cloudSeed, landParticleTimer;

        @Override
        public boolean isCommandable(){
            return team != state.rules.defaultTeam && state.rules.editor;
        }

        @Override
        public Vec2 getCommandPosition(){
            return commandPos;
        }

        @Override
        public void onCommand(Vec2 target){
            commandPos = target;
        }

        @Override
        public boolean canUnload(){
            return block.unloadable && state.rules.allowCoreUnloaders;
        }

        @Override
        public void buildConfiguration(Table table){
            //the unified popup also carries status, inventory and evolution for the core, so when
            //the team rule is off only the team buttons are left out: closing the popup here
            //(deselect) made it flash open and shut on every tap on the Núcleo
            if(!state.rules.coreBuildAndConfig || (team == state.rules.defaultTeam && team.cores().size == 1)){
                return;
            }

            ButtonGroup<ImageButton> group = new ButtonGroup<>();
            group.setMinCheckCount(0);
            Table cont = new Table();
            cont.defaults().size(32f);

            int i = 0;
            for(Team team : Team.baseTeams){
                ImageButton button = cont.button(Tex.whiteui, Styles.clearTogglei, 24f, () -> {
                }).group(group).get();
                button.changed(() -> {
                    if(button.isChecked()){
                        configure(team.id);
                    }
                });
                button.getStyle().imageUpColor = team.color;
                button.update(() -> button.setChecked(this.team == team));

                if(i++ % 3 == 2){
                    cont.row();
                }
            }

            ScrollPane pane = new ScrollPane(cont, Styles.smallPane);
            pane.setScrollingDisabled(true, false);
            pane.setOverscroll(false, false);
            table.add(pane).maxHeight(Scl.scl(40f * 2f)).left();
            table.row();
        }

        @Override
        public void configured(@Nullable Unit builder, @Nullable Object value){
            super.configured(builder, value);
            if(!state.rules.coreBuildAndConfig || !(value instanceof Integer)) return;

            Team next = Team.get((int)value);
            if(builder != null && builder.isPlayer()){
                builder.team(next);
                builder.getPlayer().team(next);
            }
            changeTeam(next);
        }

        @Override
        public boolean shouldHideConfigure(Player player){
            //the unified building popup also carries status, inventory and evolution for the core;
            //team configuration is simply left out by buildConfiguration() when the rule is off
            return false;
        }

        @Override
        public void draw(){
            //draw thrusters when just landed
            if(thrusterTime > 0){
                float frame = thrusterTime;

                Draw.alpha(1f);
                drawThrusters(frame);
                Draw.rect(block.region, x, y);
                Draw.alpha(Interp.pow4In.apply(frame));
                drawThrusters(frame);
                Draw.reset();

                drawTeamTop();
            }else{
                super.draw();
            }
        }

        @Override
        public float launchDuration(){
            return landDuration;
        }

        @Override
        public Music landMusic(){
            return landMusic;
        }

        @Override
        public void beginLaunch(boolean launching){
            cloudSeed = Mathf.random(1f);
            if(launching){
                Fx.coreLaunchConstruct.at(x, y, size);
            }

            if(!headless){
                (launching ? launchSound : landSound).at(Core.camera.position, 1f, (launching ? launchSoundVolume : landSoundVolume));
                // Add fade-in and fade-out foreground when landing or launching.
                if(renderer.isLaunching()){
                    float margin = 30f;

                    Image image = new Image();
                    image.color.a = 0f;
                    image.touchable = Touchable.disabled;
                    image.setFillParent(true);
                    image.actions(Actions.delay((launchDuration() - margin) / 60f), Actions.fadeIn(margin / 60f, Interp.pow2In), Actions.delay(6f / 60f), Actions.remove());
                    image.update(() -> {
                        image.toFront();
                        ui.loadfrag.toFront();
                        if(state.isMenu()){
                            image.remove();
                        }
                    });
                    Core.scene.add(image);
                }else{
                    Image image = new Image();
                    image.color.a = 1f;
                    image.touchable = Touchable.disabled;
                    image.setFillParent(true);
                    image.actions(Actions.fadeOut(35f / 60f), Actions.remove());
                    image.update(() -> {
                        image.toFront();
                        ui.loadfrag.toFront();
                        if(state.isMenu()){
                            image.remove();
                        }
                    });
                    Core.scene.add(image);

                    Time.run(launchDuration(), () -> {
                        launchEffect.at(this);
                        Effect.shake(5f, 5f, this);
                        thrusterTime = 1f;

                        if(state.isCampaign() && Vars.showSectorLandInfo && (state.rules.sector.preset == null || state.rules.sector.preset.showSectorLandInfo)){
                            ui.announce("[accent]" + state.rules.sector.name() + "\n" +
                                (state.rules.sector.info.resources.any() ? "[lightgray]" + Core.bundle.get("sectors.resources") + "[white] " +
                                    state.rules.sector.info.resources.toString(" ", UnlockableContent::emoji) : ""), 5);
                        }
                    });
                }
            }
        }

        @Override
        public void endLaunch(){}

        @Override
        public void drawLaunch(){
            var clouds = Core.assets.get("sprites/clouds.png", Texture.class);

            float fin = renderer.getLandTimeIn();
            float cameraScl = renderer.getDisplayScale();

            float fout = 1f - fin;
            float scl = Scl.scl(4f) / cameraScl;
            float pfin = Interp.pow3Out.apply(fin), pf = Interp.pow2In.apply(fout);

            //draw particles
            Draw.color(Pal.lightTrail);
            Angles.randLenVectors(1, pfin, 100, 800f * scl * pfin, (ax, ay, ffin, ffout) -> {
                Lines.stroke(scl * ffin * pf * 3f);
                Lines.lineAngle(x + ax, y + ay, Mathf.angle(ax, ay), (ffin * 20 + 1f) * scl);
            });
            Draw.color();

            drawLanding(x, y);

            Draw.color();
            Draw.mixcol(Color.white, Interp.pow5In.apply(fout));

            //accent tint indicating that the core was just constructed
            if(renderer.isLaunching()){
                float f = Mathf.clamp(1f - fout * 12f);
                if(f > 0.001f){
                    Draw.mixcol(Pal.accent, f);
                }
            }

            //draw clouds
            if(state.rules.cloudColor.a > 0.0001f){
                float scaling = cloudScaling;
                float sscl = Math.max(1f + Mathf.clamp(fin + cfinOffset) * cfinScl, 0f) * cameraScl;

                Tmp.tr1.set(clouds);
                Tmp.tr1.set(
                    (Core.camera.position.x - Core.camera.width/2f * sscl) / scaling,
                    (Core.camera.position.y - Core.camera.height/2f * sscl) / scaling,
                    (Core.camera.position.x + Core.camera.width/2f * sscl) / scaling,
                    (Core.camera.position.y + Core.camera.height/2f * sscl) / scaling);

                Tmp.tr1.scroll(10f * cloudSeed, 10f * cloudSeed);

                Draw.alpha(Mathf.sample(cloudAlphas, fin + calphaFinOffset) * cloudAlpha);
                Draw.mixcol(state.rules.cloudColor, state.rules.cloudColor.a);
                Draw.rect(Tmp.tr1, Core.camera.position.x, Core.camera.position.y, Core.camera.width, Core.camera.height);
                Draw.reset();
            }
        }

        public void drawLanding(float x, float y){
            float fin = renderer.getLandTimeIn();
            float fout = 1f - fin;

            float scl = Scl.scl(4f) / renderer.getDisplayScale();
            float shake = 0f;
            float s = region.width * region.scl() * scl * 3.6f * Interp.pow2Out.apply(fout);
            float rotation = Interp.pow2In.apply(fout) * 135f;
            x += Mathf.range(shake);
            y += Mathf.range(shake);
            float thrustOpen = 0.25f;
            float thrusterFrame = fin >= thrustOpen ? 1f : fin / thrustOpen;
            float thrusterSize = Mathf.sample(thrusterSizes, fin);

            //when launching, thrusters stay out the entire time.
            if(renderer.isLaunching()){
                Interp i = Interp.pow2Out;
                thrusterFrame = i.apply(Mathf.clamp(fout*13f));
                thrusterSize = i.apply(Mathf.clamp(fout*9f));
            }

            Draw.color(Pal.lightTrail);
            //TODO spikier heat
            Draw.rect("circle-shadow", x, y, s, s);

            Draw.scl(scl);

            //draw thruster flame
            float strength = (1f + (size - 3)/2.5f) * scl * thrusterSize * (0.95f + Mathf.absin(2f, 0.1f));
            float offset = (size - 3) * 3f * scl;

            for(int i = 0; i < 4; i++){
                Tmp.v1.trns(i * 90 + rotation, 1f);

                Tmp.v1.setLength((size * tilesize/2f + 1f)*scl + strength*2f + offset);
                Draw.color(team.color);
                Fill.circle(Tmp.v1.x + x, Tmp.v1.y + y, 6f * strength);

                Tmp.v1.setLength((size * tilesize/2f + 1f)*scl + strength*0.5f + offset);
                Draw.color(Color.white);
                Fill.circle(Tmp.v1.x + x, Tmp.v1.y + y, 3.5f * strength);
            }

            drawLandingThrusters(x, y, rotation, thrusterFrame);

            Drawf.spinSprite(region, x, y, rotation);

            Draw.alpha(Interp.pow4In.apply(thrusterFrame));
            drawLandingThrusters(x, y, rotation, thrusterFrame);
            Draw.alpha(1f);

            if(teamRegions[team.id] == teamRegion) Draw.color(team.color);

            Drawf.spinSprite(teamRegions[team.id], x, y, rotation);

            Draw.color();
            Draw.scl();
            Draw.reset();
        }

        protected void drawLandingThrusters(float x, float y, float rotation, float frame){
            float length = thrusterLength * (frame - 1f) - 1f/4f;
            float alpha = Draw.getColorAlpha();

            //two passes for consistent lighting
            for(int j = 0; j < 2; j++){
                for(int i = 0; i < 4; i++){
                    var reg = i >= 2 ? thruster2 : thruster1;
                    float rot = (i * 90) + rotation % 90f;
                    Tmp.v1.trns(rot, length * Draw.xscl);

                    //second pass applies extra layer of shading
                    if(j == 1){
                        Tmp.v1.rotate(-90f);
                        Draw.alpha((rotation % 90f) / 90f * alpha);
                        rot -= 90f;
                        Draw.rect(reg, x + Tmp.v1.x, y + Tmp.v1.y, rot);
                    }else{
                        Draw.alpha(alpha);
                        Draw.rect(reg, x + Tmp.v1.x, y + Tmp.v1.y, rot);
                    }
                }
            }
            Draw.alpha(1f);
        }

        public void drawThrusters(float frame){
            float length = thrusterLength * (frame - 1f) - 1f/4f;
            for(int i = 0; i < 4; i++){
                var reg = i >= 2 ? thruster2 : thruster1;
                float dx = Geometry.d4x[i] * length, dy = Geometry.d4y[i] * length;
                Draw.rect(reg, x + dx, y + dy, i * 90);
            }
        }

        @Override
        public void damage(@Nullable Team source, float damage){
            if(iframes > 0) return;

            if(source != null && source != team){
                lastDamage = source;
            }
            super.damage(source, damage);
        }

        @Override
        public void created(){
            super.created();
            block.configurable = state.rules.coreBuildAndConfig;

            Events.fire(new CoreChangeEvent(this));
        }

        @Override
        public void changeTeam(Team next){
            if(this.team == next) return;

            onRemoved();

            super.changeTeam(next);

            onProximityUpdate();

            Events.fire(new CoreChangeEvent(this));
        }

        @Override
        public double sense(LAccess sensor){
            if(sensor == LAccess.itemCapacity) return storageCapacity;
            if(sensor == LAccess.maxUnits) return Units.getCap(team);
            return super.sense(sensor);
        }

        @Override
        public double sense(Content content){
            if(content instanceof UnitType type) return team.data().countType(type);
            return super.sense(content);
        }

        @Override
        public boolean canControlSelect(Unit player){
            return player.isPlayer();
        }

        @Override
        public void onControlSelect(Unit unit){
            if(!unit.isPlayer() || !allowSpawn) return;
            Player player = unit.getPlayer();

            Fx.spawn.at(player);
            if(net.client() && player == Vars.player){
                control.input.controlledType = null;
            }

            player.clearUnit();
            player.deathTimer = Player.deathDelay + 1f;
            requestSpawn(player);
        }

        public void requestSpawn(Player player){
            //do not try to respawn in unsupported environments at all
            if(!unitType.supportsEnv(state.rules.env) || !allowSpawn) return;

            Call.playerSpawn(tile, player);
        }

        @Override
        public void updateTile(){
            block.configurable = state.rules.coreBuildAndConfig;
            iframes -= Time.delta;
            thrusterTime -= Time.delta/90f;
        }

        /** @return Camera zoom while landing or launching. May optionally do other things such as setting camera position to itself. */
        @Override
        public float zoomLaunch(){
            Core.camera.position.set(this);
            return landZoomInterp.apply(Scl.scl(landZoomFrom), Scl.scl(landZoomTo), renderer.getLandTimeIn());
        }

        @Override
        public void updateLaunch(){
            float in = renderer.getLandTimeIn() * launchDuration();
            float tsize = Mathf.sample(thrusterSizes, (in + 35f) / launchDuration());

            landParticleTimer += tsize * Time.delta;
            if(landParticleTimer >= 1f){
                tile.getLinkedTiles(t -> {
                    if(Mathf.chance(0.4f)){
                        Fx.coreLandDust.at(t.worldx(), t.worldy(), angleTo(t.worldx(), t.worldy()) + Mathf.range(30f), Tmp.c1.set(t.floor().mapColor).mul(1.5f + Mathf.range(0.15f)));
                    }
                });

                landParticleTimer = 0f;
            }
        }

        @Override
        public void onDestroyed(){
            if(state.rules.coreCapture){
                //just create an explosion, no fire. this prevents immediate recapture
                Damage.dynamicExplosion(x, y, 0, 0, 0, tilesize * block.size / 2f, state.rules.damageExplosions);
                Fx.commandSend.at(x, y, 140f);

                //make sure the sound still plays
                if(!headless){
                    playDestroySound();
                }
            }else{
                //like items (explosionItemCap), only the core's own share of the stored liquid explodes
                LiquidModule stored = liquids;
                if(stored != null){
                    float cap = liquidCapacityOf(this);
                    LiquidModule capped = new LiquidModule();
                    stored.each((liquid, amount) -> capped.add(liquid, Math.min(amount, cap)));
                    liquids = capped;
                }
                super.onDestroyed();
                liquids = stored;
            }

            Effect.shockwaveDust(x, y, 40f + block.size * tilesize, 0.5f);
            Fx.coreExplosion.at(x, y, team.color);

            //add a spawn to the map for future reference - waves should be disabled, so it shouldn't matter
            if(state.isCampaign() && team == state.rules.waveTeam && team.cores().size <= 1 && spawner.getSpawns().size == 0 && state.rules.sector.planet.enemyCoreSpawnReplace){
                //do not recache
                tile.setOverlayQuiet(Blocks.spawn);

                if(!spawner.getSpawns().contains(tile)){
                    spawner.getSpawns().add(tile);
                }
            }

            Events.fire(new CoreChangeEvent(this));
        }

        @Override
        public void playDestroySound(){
            if(team.data().cores.size <= 1 && player != null && player.team() == team && state.rules.canGameOver){
                //play at full volume when doing a game over
                block.destroySound.play(block.destroySoundVolume * Core.audio.sfxVolume, Mathf.random(block.destroyPitchMin, block.destroyPitchMax), 0f);
            }else{
                super.playDestroySound();
            }
        }

        @Override
        public void afterDestroyed(){
            super.afterDestroyed();
            if(state.rules.coreCapture){
                if(!net.client()){
                    tile.setBlock(block, lastDamage);

                    //core is invincible for several seconds to prevent recapture
                    ((CoreBuild)tile.build).iframes = captureInvicibility;

                    if(net.server()){
                        //delay so clients don't destroy it afterwards
                        Time.run(0f, () -> {
                            tile.setNet(block, lastDamage, 0);
                        });
                    }
                }
            }
        }

        @Override
        public void drawLight(){
            Drawf.light(x, y, lightRadius, Pal.accent, 0.65f + Mathf.absin(20f, 0.1f));
        }

        @Override
        public boolean acceptItem(Building source, Item item){
            return state.rules.coreIncinerates || items.get(item) < getMaximumAccepted(item);
        }

        @Override
        public int getMaximumAccepted(Item item){
            //storageCapacity already includes the level bonus of the cores and linked storages
            return state.rules.coreIncinerates ? Integer.MAX_VALUE/2 : storageCapacity;
        }

        @Override
        public float liquidCapacity(){
            return liquidStorageCapacity;
        }

        @Override
        public boolean acceptLiquid(Building source, Liquid liquid){
            //linked tanks share this module; never move liquid from it into itself
            return liquids != null && (source == null || source.liquids != liquids) && liquids.get(liquid) < liquidStorageCapacity - 0.001f;
        }

        @Override
        public void handleLiquid(Building source, Liquid liquid, float amount){
            liquids.add(liquid, Math.max(Math.min(amount, liquidStorageCapacity - liquids.get(liquid)), 0f));
        }

        @Override
        public void onDeconstructed(@Nullable Unit builder){
            //stored liquid is shared with the other cores and linked tanks; do not spill a copy of it
        }

        @Override
        public void setLevel(int nextLevel){
            super.setLevel(nextLevel);
            //the level changes this core's item and liquid capacity
            if(tile != null && tile.build == this) onProximityUpdate();
        }

        /** Caps every stored liquid at the current shared capacity. */
        public void clampLiquids(){
            if(liquids == null) return;
            for(Liquid liquid : content.liquids()){
                if(liquids.get(liquid) > liquidStorageCapacity){
                    liquids.remove(liquid, liquids.get(liquid) - liquidStorageCapacity);
                }
            }
        }

        private boolean itemLinkable(CoreBuild core, Building other){
            if(!(other instanceof StorageBuild s) || !((StorageBlock)s.block).coreMerge || s.team != core.team) return false;
            return s.linkedCore == null || !s.linkedCore.isValid() || s.linkedCore == core;
        }

        private boolean liquidLinkable(CoreBuild core, Building other){
            if(!(other instanceof LiquidRouterBuild r) || !((LiquidRouter)r.block).coreMerge || r.team != core.team) return false;
            return r.linkedCore == null || !r.linkedCore.isValid() || r.linkedCore == core;
        }

        private void detachItemStorage(StorageBuild storage, CoreBuild oldCore){
            int cap = itemCapacityOf(storage);
            float share = cap / (float)Math.max(1, oldCore.storageCapacity);
            ItemModule own = new ItemModule();
            for(Item item : content.items()){
                int amount = (int)Math.min(cap, Math.floor(items.get(item) * share));
                if(amount > 0){
                    own.set(item, amount);
                    items.remove(item, amount);
                }
            }
            storage.linkedCore = null;
            storage.items = own;
        }

        /**
         * Links every storage chain reachable from a core (direct or through adjacent storages),
         * recomputes the shared capacities and detaches copies that lost their path.
         */
        private void relinkStorages(){
            var cores = state.teams.cores(team);
            ObjectSet<Building> seenItems = new ObjectSet<>(), seenLiquids = new ObjectSet<>();
            ObjectSet<Building> previousItems = new ObjectSet<>(), previousLiquids = new ObjectSet<>();
            for(CoreBuild c : cores){
                previousItems.addAll(c.linkedItemStorages);
                previousLiquids.addAll(c.linkedLiquidStorages);
                c.linkedItemStorages.clear();
                c.linkedLiquidStorages.clear();
            }

            Seq<Building> queue = new Seq<>();
            for(CoreBuild c : cores){
                for(Building other : c.proximity){
                    if(itemLinkable(c, other) && seenItems.add(other)) queue.add(other);
                }
                for(int qi = 0; qi < queue.size; qi++){
                    StorageBuild storage = (StorageBuild)queue.get(qi);
                    c.linkedItemStorages.add(storage);
                    storage.linkedCore = c;
                    storage.items = c.items;
                    for(Building near : storage.proximity){
                        if(itemLinkable(c, near) && seenItems.add(near)) queue.add(near);
                    }
                }
                queue.clear();

                for(Building other : c.proximity){
                    if(liquidLinkable(c, other) && seenLiquids.add(other)) queue.add(other);
                }
                for(int qi = 0; qi < queue.size; qi++){
                    LiquidRouterBuild tank = (LiquidRouterBuild)queue.get(qi);
                    c.linkedLiquidStorages.add(tank);
                    tank.linkToCore(c);
                    for(Building near : tank.proximity){
                        if(liquidLinkable(c, near) && seenLiquids.add(near)) queue.add(near);
                    }
                }
                queue.clear();
            }

            for(Building old : previousItems){
                if(seenItems.contains(old) || !(old instanceof StorageBuild storage) || !storage.isValid()) continue;
                if(storage.linkedCore instanceof CoreBuild oldCore && oldCore.team == team){
                    detachItemStorage(storage, oldCore);
                }
            }
            for(Building old : previousLiquids){
                if(seenLiquids.contains(old) || !(old instanceof LiquidRouterBuild tank) || !tank.isValid()) continue;
                if(tank.linkedCore != null && tank.linkedCore.team == team){
                    tank.unlinkFromCore(tank.takeCoreShare());
                }
            }

            int totalItems = 0;
            float totalLiquids = 0f;
            for(CoreBuild c : cores){
                totalItems += itemCapacityOf(c);
                for(StorageBuild storage : c.linkedItemStorages) totalItems += itemCapacityOf(storage);
                totalLiquids += liquidCapacityOf(c);
                for(LiquidRouterBuild tank : c.linkedLiquidStorages) totalLiquids += liquidCapacityOf(tank);
            }
            for(CoreBuild c : cores){
                c.storageCapacity = totalItems;
                c.liquidStorageCapacity = totalLiquids;
            }
        }

        @Override
        public void onProximityUpdate(){
            super.onProximityUpdate();

            for(Building other : state.teams.cores(team)){
                if(other.tile != tile){
                    this.items = other.items;
                    if(other.liquids != null) this.liquids = other.liquids;
                }
            }
            state.teams.registerCore(this);
            for(CoreBuild other : state.teams.cores(team)){
                other.items = items;
                if(liquids != null && other.liquids != null) other.liquids = liquids;
            }

            //capacities include the building level of the cores and of every linked storage in the chain
            relinkStorages();
            int maxItems = 0;
            float maxLiquids = 0f;
            for(CoreBuild c : state.teams.cores(team)){
                maxItems = Math.max(maxItems, c.storageCapacity);
                maxLiquids = Math.max(maxLiquids, c.liquidStorageCapacity);
            }
            storageCapacity = maxItems;
            liquidStorageCapacity = maxLiquids;

            if(!world.isGenerating()){
                for(Item item : content.items()){
                    items.set(item, Math.min(items.get(item), storageCapacity));
                }
            }

            for(CoreBuild other : state.teams.cores(team)){
                other.storageCapacity = storageCapacity;
                other.liquidStorageCapacity = liquidStorageCapacity;
            }

            if(!world.isGenerating()){
                for(CoreBuild other : state.teams.cores(team)) other.clampLiquids();
            }
        }

        @Override
        public void handleStack(Item item, int amount, Teamc source){
            boolean incinerate = incinerateNonBuildable && !item.buildable;
            int realAmount = incinerate ? 0 : Math.min(amount, storageCapacity - items.get(item));
            super.handleStack(item, realAmount, source);

            if(team == state.rules.defaultTeam && state.isCampaign()){
                if(!incinerate){
                    state.rules.sector.info.handleCoreItem(item, amount);
                }

                if(realAmount == 0 && wasVisible){
                    Fx.coreBurn.at(x, y);
                }
            }
        }

        @Override
        public int removeStack(Item item, int amount){
            int result = super.removeStack(item, amount);

            if(team == state.rules.defaultTeam && state.isCampaign()){
                state.rules.sector.info.handleCoreItem(item, -result);
            }

            return result;
        }

        @Override
        public void drawSelect(){
            //do not draw a pointless single outline when there's no storage
            if(team.cores().size <= 1 && linkedItemStorages.isEmpty() && linkedLiquidStorages.isEmpty()
                && !proximity.contains(this::isLinkedStorage)) return;

            Lines.stroke(1f, Pal.accent);
            Cons<Building> outline = b -> {
                for(int i = 0; i < 4; i++){
                    Point2 p = Geometry.d8edge[i];
                    float offset = -Math.max(b.block.size - 1, 0) / 2f * tilesize;
                    Draw.rect("block-select", b.x + offset * p.x, b.y + offset * p.y, i * 90);
                }
            };
            team.cores().each(core -> {
                outline.get(core);
                for(StorageBuild storage : core.linkedItemStorages) outline.get(storage);
                for(LiquidRouterBuild tank : core.linkedLiquidStorages) outline.get(tank);
            });
            Draw.reset();
        }

        public boolean owns(Building tile){
            return owns(this, tile);
        }

        public boolean owns(Building core, Building tile){
            return tile instanceof StorageBuild b && ((StorageBlock)b.block).coreMerge && b.team == core.team && (b.linkedCore == core || b.linkedCore == null);
        }

        /** @return whether {@code other} shares this core's items or liquids (outlined when the core is selected). */
        public boolean isLinkedStorage(Building other){
            return other.items == items || (other instanceof LiquidRouterBuild r && r.linkedCore != null && r.linkedCore.team == team);
        }

        @Override
        public void damage(float amount){
            if(player != null && team == player.team() && control != null){
                Vars.control.lastDamagedCore = this;
                Events.fire(Trigger.teamCoreDamage);
            }
            super.damage(amount);
        }

        @Override
        public void onRemoved(){
            ObjectSet<StorageBuild> detachItems = new ObjectSet<>();
            for(StorageBuild storage : linkedItemStorages){
                if(storage != null && storage.isValid() && storage.linkedCore == this) detachItems.add(storage);
            }
            for(Building e : proximity){
                if(e instanceof StorageBuild storage && storage.linkedCore == this && storage.isValid()) detachItems.add(storage);
            }
            int totalCapacity = 0;
            for(StorageBuild storage : detachItems) totalCapacity += itemCapacityOf(storage);
            for(StorageBuild ent : detachItems){
                ent.linkedCore = null;
                ent.items = new ItemModule();
                for(Item item : content.items()){
                    int amount = totalCapacity <= 0 ? 0 : (int)Math.min(ent.block.itemCapacity,
                        items.get(item) * (float)itemCapacityOf(ent) / totalCapacity);
                    if(amount > 0){
                        ent.items.set(item, amount);
                        items.remove(item, amount);
                    }
                }
            }
            linkedItemStorages.clear();

            unlinkLiquidStorages();
            linkedLiquidStorages.clear();

            state.teams.unregisterCore(this);

            for(CoreBuild other : state.teams.cores(team)){
                other.onProximityUpdate();
            }
        }

        /**
         * Hands each tank linked to this core its share of the liquid. When other cores remain, the share is taken
         * out of the team's storage so nothing is duplicated; otherwise the tanks keep what this core held.
         */
        void unlinkLiquidStorages(){
            if(liquids == null) return;

            boolean othersRemain = state.teams.cores(team).contains(c -> c != this);
            ObjectSet<LiquidRouterBuild> tanks = new ObjectSet<>();
            for(LiquidRouterBuild r : linkedLiquidStorages){
                if(r != null && r.isValid() && r.linkedCore == this) tanks.add(r);
            }
            for(Building other : proximity){
                if(other instanceof LiquidRouterBuild r && r.linkedCore == this) tanks.add(r);
            }
            float tankCapacity = 0f;
            for(LiquidRouterBuild r : tanks) tankCapacity += liquidCapacityOf(r);
            if(tankCapacity <= 0f) return;

            float[] stored = new float[content.liquids().size];
            for(Liquid liquid : content.liquids()) stored[liquid.id] = liquids.get(liquid);
            float total = othersRemain ? Math.max(liquidStorageCapacity, tankCapacity) : tankCapacity;

            for(LiquidRouterBuild r : tanks){
                float cap = liquidCapacityOf(r);
                LiquidModule share = new LiquidModule();
                for(Liquid liquid : content.liquids()){
                    float amount = Math.min(cap, stored[liquid.id] * cap / total);
                    if(amount > 0f){
                        share.add(liquid, amount);
                        if(othersRemain) liquids.remove(liquid, amount);
                    }
                }
                r.unlinkFromCore(share);
            }
        }

        @Override
        public void placed(){
            super.placed();
            state.teams.registerCore(this);
        }

        @Override
        public void itemTaken(Item item){
            if(state.isCampaign() && team == state.rules.defaultTeam){
                //update item taken amount
                state.rules.sector.info.handleCoreItem(item, -1);
            }
        }

        @Override
        public void handleItem(Building source, Item item){
            boolean incinerate = incinerateNonBuildable && !item.buildable;

            if(team == state.rules.defaultTeam){
                state.stats.coreItemCount.increment(item);
            }

            if(net.server() || !net.active()){
                if(team == state.rules.defaultTeam && state.isCampaign() && !incinerate){
                    state.rules.sector.info.handleCoreItem(item, 1);
                }

                if(items.get(item) >= storageCapacity || incinerate){
                    //create item incineration effect at random intervals
                    if(!noEffect){
                        incinerateEffect(this, source);
                    }
                    noEffect = false;
                }else{
                    super.handleItem(source, item);
                    if(state.isCampaign() && team == state.rules.defaultTeam && source != null &&
                        source.team == team && (source.block.category == Category.distribution ||
                        source.block instanceof orbital.world.blocks.production.Drill)){
                        Events.fire(orbital.game.EventType.FunnelEvent.automation);
                    }
                }
            }else if(((state.rules.coreIncinerates && items.get(item) >= storageCapacity) || incinerate) && !noEffect){
                //create item incineration effect at random intervals
                incinerateEffect(this, source);
                noEffect = false;
            }
        }

        @Override
        public byte version(){
            return 1;
        }

        @Override
        public void write(Writes write){
            super.write(write);
            TypeIO.writeVecNullable(write, commandPos);
        }

        @Override
        public void read(Reads read, byte revision){
            super.read(read, revision);
            if(revision >= 1){
                commandPos = TypeIO.readVecNullable(read);
            }
        }
    }
}

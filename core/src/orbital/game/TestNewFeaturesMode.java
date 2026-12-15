package orbital.game;

import arc.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.Nullable;
import arc.util.noise.*;
import orbital.content.*;
import orbital.entities.*;
import orbital.entities.units.*;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.input.FixedCameraControl;
import orbital.input.TestFeaturesMoveControl;
import orbital.maps.*;
import orbital.type.*;
import orbital.type.unit.ErekirUnitType;
import orbital.ui.dialogs.ModuleTestSetupDialog;
import orbital.world.*;
import orbital.world.blocks.environment.*;
import orbital.world.blocks.logic.LogicBlock;

import java.util.Calendar;

import static orbital.Vars.*;

/** Isolated, fixed-map environment used to validate aerial modules against waves of air units. */
public final class TestNewFeaturesMode{
    public static final String rulesName = "test-new-features";
    /** Purpose-built 4-player sector: 256 tiles, one quadrant (128x128) per player. */
    public static final int mapSize = 256;

    /** One quadrant per player: its core team and the ores it owns in its own 128x128 territory. */
    private record PlayerZone(Team team, Block[] ores){}

    /** Four isolated players, each with a separate team and its own starter deposits. */
    private static final PlayerZone[] zones = {
        new PlayerZone(Team.sharded, new Block[]{Blocks.oreCopper, Blocks.oreLead, Blocks.oreCoal, Blocks.oreTitanium, Blocks.oreThorium}),
        new PlayerZone(Team.crux, new Block[]{Blocks.oreCopper, Blocks.oreLead, Blocks.oreCoal, Blocks.oreTitanium, Blocks.oreThorium}),
        new PlayerZone(Team.malis, new Block[]{Blocks.oreCopper, Blocks.oreLead, Blocks.oreCoal, Blocks.oreTitanium, Blocks.oreThorium}),
        new PlayerZone(Team.green, new Block[]{Blocks.oreCopper, Blocks.oreLead, Blocks.oreCoal, Blocks.oreTitanium, Blocks.oreThorium})
    };

    /** @return the team of each player's core in the 4-player test sector, in quadrant order. */
    public static Team[] sectorTeams(){
        Team[] result = new Team[zones.length];
        for(int i = 0; i < zones.length; i++) result[i] = zones[i].team();
        return result;
    }

    /** @return the tile position of each player's core in the 4-player test sector. */
    public static arc.math.geom.Point2[] sectorCoreCells(){
        int quarter = mapSize / 2;
        arc.math.geom.Point2[] result = new arc.math.geom.Point2[zones.length];
        for(int i = 0; i < zones.length; i++){
            int cx = (i % 2 == 0) ? quarter / 2 : quarter + quarter / 2;
            int cy = (i < 2) ? quarter / 2 : quarter + quarter / 2;
            result[i] = new arc.math.geom.Point2(cx, cy);
        }
        return result;
    }

    private static Map testMap;
    private static boolean initializeMono;
    private static boolean listenerInstalled;
    private static boolean saveListenerInstalled;
    private static @Nullable ModuleTestSetupDialog setupDialog;

    /** Air unit chosen in the setup menu, or null before a choice is made. */
    public static @Nullable UnitType selectedType;
    /** Panel toggle: the controlled unit keeps firing (manual shooting) while on. */
    public static boolean testShoot;
    /** True while the setup menu is still open; waves stay disabled until it closes. */
    public static boolean setupOpen;


    private TestNewFeaturesMode(){
    }

    public static boolean active(){
        return state != null && state.rules != null && rulesName.equals(state.rules.modeName);
    }






    /**
     * @return whether the build menu offers this block in the test mode. The test map is a
     * showcase of both planets, so every visible, placeable block is available regardless of
     * research unlocks or the environment bits of the current planet.
     */
    public static boolean blockAvailable(Block block){
        //no environmentBuildable() here: the showcase map is on Qatia, while the blocks belong
        //to Serpulo/Erekir tech trees. isOnPlanet(qatia) is false for both, which would empty
        //the whole catalog. Build.validPlaceIgnoreUnits has the matching test-mode bypass.
        return block != null && block.isVisible() && block.placeablePlayer;
    }

    /** Starts a fresh, non-persistent test session on the built-in flat map. */
    public static void start(){
        if(testMap == null){
            testMap = new Map(StringMap.of(
                "name", Core.bundle.get("mode.testfeatures.map", "Teste Novos Recursos"),
                "author", "Orbital"
            ));
            testMap.width = mapSize;
            testMap.height = mapSize;
            world.addMapLoader(testMap, () -> {
                state.map = testMap;
                world.loadGenerator(mapSize, mapSize, tiles -> {
                    tiles.fill();
                    generateFourPlayerSector(tiles);
                });
            });
        }

        if(!listenerInstalled){
            Events.run(Trigger.newGame, () -> {
                orbital.engine.world.SectorResources.invalidate();
                spawnInitialMono();
            });
            listenerInstalled = true;
        }

        Rules rules = Gamemode.testFeatures.apply(new Rules());
        rules.planet = Planets.qatia;
        rules.waves = false;
        rules.waveTimer = false;
        rules.loadout = resourceLoadout();
        //buildings cost nothing in the showcase. This is team-scoped on purpose: the global
        //flag would also give unlimited build range and turn the mode into sandbox.
        applyFreeBuild(rules);
        //the "keep buildings running" toggle is team-scoped cheat mode: producers, power and
        //turrets keep their efficiency up without a local supply chain. It only applies here.
        rules.teams.get(rules.defaultTeam).cheat = TestFeaturePrefs.alwaysActiveEnabled();
        //unit creation is free, but the normal unit cap still applies
        rules.disableUnitCap = false;

        //A saved configuration resumes its setup; a fresh visit starts at the wizard again.
        boolean restoring = NovidadesSave.exists();

        //the fixed-camera tools stay hidden here; drop any pending order from a previous session
        FixedCameraControl.clear();
        TestFeaturesMoveControl.clear();
        testShoot = false;
        if(!restoring){
            selectedType = null;
            setupOpen = true;
            WaveSetup.wavesStarted = false;
            EnemyBuildTool.enemyBlock = null;
            EnemyBuildTool.enemyRemoving = false;
            EnemyBuildTool.playerBuildBlock = null;
        }else{
            //the saved values are applied by NovidadesSave.apply() once the world exists, so the
            //transient state of the previous session must not leak into the restored one.
            setupOpen = false;
            WaveSetup.wavesStarted = false;
            EnemyBuildTool.enemyBlock = null;
            EnemyBuildTool.enemyRemoving = false;
            EnemyBuildTool.playerBuildBlock = null;
        }
        //a stress battle from a previous session must never leak into a fresh one
        TestEnginePhase.reset();

        //the tutorial belongs to this round, not to the save: replay the four hints on every
        //fresh visit so a player testing a different combination sees the explanations again
        if(!restoring && ui != null && ui.hints != null) ui.hints.resetModuleHints();

        //Persist the configuration whenever the player leaves the mode for the menu.
        if(!saveListenerInstalled){
            saveListenerInstalled = true;
            Events.on(StateChangeEvent.class, e -> {
                if(e.to == orbital.core.GameState.State.menu && active()) NovidadesSave.save();
            });
        }

        //The engine self-test is a multi-second benchmark that drives all 7 workers at once. Even
        //off the render thread it starves the game and feels like a freeze on entry, so it is now
        //opt-in: -Dorbital.enginevalidation=1. Tests call EngineValidation directly and are
        //unaffected.
        if(System.getProperty("orbital.enginevalidation") != null) runEngineValidationInBackground();

        initializeMono = true;
        //createSave = false: this is a disposable test session, it must never touch the save list
        control.playMap(testMap, rules, false, false);
    }

    /** Runs the heavy engine self-test off the render thread; logs the report when it completes. */
    private static void runEngineValidationInBackground(){
        arc.util.Threads.daemon(() -> {
            try{
                String summary = orbital.engine.validation.EngineValidation.run().summary();
                Core.app.post(() -> arc.util.Log.info("[engine-validation]\n@\n", summary));
            }catch(Throwable t){
                Core.app.post(() -> arc.util.Log.err("Engine validation failed: @", t));
            }
        });
    }

    /**
     * Regenerates the test sector as four isolated player territories in a 2x2 layout. Each player
     * owns exactly one core (on its own team) and its own ore deposits inside its 128x128 quadrant.
     * Nothing is shared: the automatic builder only mines ore inside its team's territory and only
     * pulls items from that team's core.
     */
    public static void generateFourPlayerSector(Tiles tiles){
        int size = tiles.width;
        arc.math.geom.Point2[] cells = sectorCoreCells();
        Rand rand = new Rand(SandboxTerrain.showcaseSeed);

        //Natural base terrain: the same noise-blended biomes as the showcase, so grass gives way
        //to dirt, stone, forest and desert with soft, organic borders instead of flat green.
        SandboxTerrain.paintBiomes(tiles);

        //Lakes and rivers cut through the terrain with wobbly, noise-shaped shores.
        SandboxTerrain.placeLiquidBodies(tiles, rand);

        //For each player, carve a clear home area and lay its own starter deposits in organic
        //clusters. Deposits stay inside the territory but no longer look like perfect circles.
        for(int i = 0; i < zones.length; i++){
            PlayerZone zone = zones[i];
            int cx = cells[i].x, cy = cells[i].y;

            //A guaranteed flat, buildable clearing around the core and its first chains.
            for(int x = cx - 30; x <= cx + 30; x++){
                for(int y = cy - 30; y <= cy + 30; y++){
                    if(!tiles.in(x, y) || !Mathf.within(x, y, cx, cy, 28f)) continue;
                    Tile tile = tiles.getn(x, y);
                    tile.setBlock(Blocks.air);
                    tile.setOverlay(Blocks.air);
                    if(tile.floor().isLiquid) tile.setFloor(Blocks.grass.asFloor());
                }
            }

            //Each player gets the same starter palette, as irregular deposits near the core.
            SandboxTerrain.placeOwnedDeposit(tiles, rand, zone.ores[0], cx - 20, cy + 10, 11);
            SandboxTerrain.placeOwnedDeposit(tiles, rand, zone.ores[1], cx + 21, cy + 9, 11);
            SandboxTerrain.placeOwnedDeposit(tiles, rand, zone.ores[2], cx + 19, cy - 19, 10);
            SandboxTerrain.placeOwnedDeposit(tiles, rand, zone.ores[3], cx - 19, cy - 18, 9);
            SandboxTerrain.placeOwnedDeposit(tiles, rand, zone.ores[4], cx, cy - 27, 9);

            //A small lake near each core, shaped by the same organic blob routine, so pumps and
            //liquid chains can be tested locally without a square pool.
            SandboxTerrain.paintFloorBlob(tiles, cx + 26, cy - 27, 7,
                (Floor)Blocks.water, (Floor)Blocks.water, SandboxTerrain.showcaseSeed + 300 + i);

            //One core per player, on that player's team.
            tiles.getn(cx, cy).setBlock(Blocks.coreShard, zone.team);
        }

        //Space-scan example in the player quadrant: micro-processor + logic monitor beside the
        //core, with a scan already receiving (see docs/ESCANEAMENTO_ESPACIAL.md). Fields are set
        //directly because the monitor check runs against the live build index, which is not
        //populated yet while the map is being generated.
        Tile scanTile = tiles.getn(cells[0].x + 4, cells[0].y + 2);
        scanTile.setBlock(Blocks.microProcessor, zones[0].team);
        tiles.getn(cells[0].x + 7, cells[0].y + 2).setBlock(Blocks.logicDisplay, zones[0].team);
        if(scanTile.build instanceof LogicBlock.LogicBuild logic){
            logic.scanStartMillis = System.currentTimeMillis();
        }

        //Props disabled while profiling GPU cost on integrated graphics.

        //Air-wave entry markers on the map edges (kept for the wave tools).
        int center = size / 2;
        int edge = 3;
        tiles.getn(center, edge).setOverlay(Blocks.spawn);
        tiles.getn(center, size - edge - 1).setOverlay(Blocks.spawn);
        tiles.getn(edge, center).setOverlay(Blocks.spawn);
        tiles.getn(size - edge - 1, center).setOverlay(Blocks.spawn);

        //The ore layout just changed; drop any cached sector inventory.
        orbital.engine.world.SectorResources.invalidate();
        arc.util.Log.info("[test-sector] 4-player natural sector @x@ generated: 4 cores on teams @",
            size, size, java.util.Arrays.toString(sectorTeams()));
    }



    private static void spawnInitialMono(){
        if(!initializeMono || !active()) return;
        initializeMono = false;

        //A restored session supplies its own hull; do not overwrite it with a fresh Mono.
        if(NovidadesSave.exists()){
            Core.app.post(() -> {
                if(NovidadesSave.apply()) return;
                //the stored configuration cannot be used (it points to a hull that no longer
                //exists, or the file is broken): fall back to a fresh session instead of
                //leaving the player without a ship.
                selectedType = null;
                setupOpen = true;
                WaveSetup.wavesStarted = false;
                spawnMono();
            });
            return;
        }

        spawnMono();
    }

    /** Spawns the default Mono hull and opens the setup menu. */
    private static void spawnMono(){
        player.team(Team.sharded);
        //The player owns the top-left quadrant; spawn on its core, not on the boundary between
        //the four territories.
        int quarter = mapSize / 2;
        float sx = (quarter / 2f) * tilesize, sy = (quarter / 2f) * tilesize;
        Unit mono = UnitTypes.mono.spawn(Team.sharded, sx, sy);
        if(orbital.world.blocks.storage.CoreBlock.shouldSpawnUncontrolled(player)){
            //first unit of the session: AI-guarded at the spawn point until the player takes over via the HUD bar
            orbital.world.blocks.storage.CoreBlock.noteUncontrolledSpawn(player, mono);
        }else{
            player.unit(mono);
        }
        player.set(mono);
        Core.camera.position.set(mono);
        selectedType = UnitTypes.mono;

        //the setup menu is the way into the environment: choose the hull, install modules,
        //then let the air waves start. Nothing is persisted, so it must be shown every start.
        //With the hull not yet taken over, the menu waits until the player controls it.
        Core.app.post(() -> {
            if(!active() || !setupOpen || player.unit() != mono) return;
            openSetup();
        });
    }

    /** Reopens the setup menu, unless the defense has already started. */
    public static void openSetup(){
        if(!active() || WaveSetup.wavesStarted) return;
        if(setupDialog == null) setupDialog = new ModuleTestSetupDialog();
        setupDialog.openSetup();
    }

    /** Makes construction free for the player's team without changing the mode or build range. */
    public static void applyFreeBuild(Rules rules){
        if(rules == null) return;
        rules.teams.get(rules.defaultTeam).infiniteResources = true;
    }

    /** @return the resources of both planets, one stack of each visible item. */
    public static Seq<ItemStack> resourceLoadout(){
        Seq<Item> items = new Seq<>();
        for(Item item : Items.serpuloItems){
            if(!item.isHidden() && !items.contains(item)) items.add(item);
        }
        for(Item item : Items.erekirItems){
            if(!item.isHidden() && !items.contains(item)) items.add(item);
        }

        Seq<ItemStack> stacks = new Seq<>();
        for(Item item : items){
            //play() caps every stack at the core's storage capacity, so a large amount simply
            //means "fill this resource to the brim"
            stacks.add(new ItemStack(item, 9999));
        }
        return stacks;
    }

    /** @return the player unit, or null when it is missing or dead. */
    public static @Nullable Unit playerUnit(){
        return player == null || player.dead() || player.unit() == null ? null : player.unit();
    }

    /**
     * @return how many parts are fitted on the player's ship, counting mounted turrets, armour
     * plates and support parts. Used by the tutorial hints to notice the player's first part.
     */
    public static int mountedCount(){
        Unit unit = playerUnit();
        if(unit == null) return 0;

        int count = unit.mountedTurrets() + (unit.wallMounts == null ? 0 : unit.wallMounts.length);
        if(unit.supportMounts != null){
            for(SupportMount mount : unit.supportMounts){
                if(mount != null && mount.block != null) count++;
            }
        }
        return count;
    }

    /**
     * Replaces the current player hull with the chosen air unit, keeping its position.
     * Modules installed on the previous hull are intentionally not transferred: the setup
     * menu asks for the modules only after this choice.
     */
    public static boolean selectUnit(UnitType type){
        //the terminus broodmother is hidden boss content, but the showcase lets the player try it
        if(!active() || type == null || !type.flying || (type.isHidden() && type != UnitTypes.terminusBroodmother)) return false;

        player.team(Team.sharded);
        Unit previous = playerUnit();
        float x = previous == null ? world.unitWidth() / 2f : previous.x;
        float y = previous == null ? world.unitHeight() / 2f : previous.y;

        if(previous != null && previous.type == type){
            selectedType = type;
            return true;
        }

        Unit unit = type.spawn(Team.sharded, x, y);
        player.unit(unit);
        player.set(unit);
        //a walk ordered for the previous hull must not pull the replacement across the map
        TestFeaturesMoveControl.clear();
        if(previous != null && previous != unit) previous.remove();
        Core.camera.position.set(unit);

        selectedType = type;
        return true;
    }




    /**
     * Takes direct control of the given unit (for example the terminus broodmother spawned from
     * the catalogue), so the player can fly and shoot with it. Unlike {@link #selectUnit}, the
     * previous hull is not removed: it keeps flying on its own AI, and taking control back works
     * the same way in reverse.
     */
    public static boolean takeControl(@Nullable Unit target){
        if(!active() || target == null || target.dead || target.type.internal || target == player.unit()) return false;

        Unit previous = player.unit();
        //the showcase is a sandbox: a captured boss fights for the player from here on
        if(target.team() != player.team()) target.team(player.team());
        player.unit(target);
        player.set(target);
        if(previous != null && previous != target) previous.resetController();
        TestFeaturesMoveControl.clear();
        Core.camera.position.set(target);
        selectedType = target.type;
        return true;
    }



    /** Spawns an aerial unit beside the player's unit, without taking control of it. */
    public static boolean spawn(UnitType type){
        if(!active() || type == null || !type.flying || (type.isHidden() && type != UnitTypes.terminusBroodmother)) return false;
        if(!Units.canCreate(player.team(), type)) return false;

        Unit source = player.unit();
        if(source == null || source.dead) return false;

        float distance = source.hitSize / 2f + type.hitSize / 2f + tilesize * 2f;
        float angle = Mathf.random(360f);
        float x = Mathf.clamp(source.x + Angles.trnsx(angle, distance), type.hitSize, world.unitWidth() - type.hitSize);
        float y = Mathf.clamp(source.y + Angles.trnsy(angle, distance), type.hitSize, world.unitHeight() - type.hitSize);

        type.spawn(player.team(), x, y, source.rotation);
        return true;
    }

    /** @return every aerial unit in the content list, regardless of unlock state. The hidden terminus broodmother is included so the boss can be tested here. */
    public static Seq<UnitType> aerialTypes(){
        Seq<UnitType> result = content.units().select(type -> type.flying && (!type.isHidden() || type == UnitTypes.terminusBroodmother));
        result.sort((a, b) -> a.localizedName.compareToIgnoreCase(b.localizedName));
        return result;
    }













}

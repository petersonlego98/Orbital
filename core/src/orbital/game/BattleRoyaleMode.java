package orbital.game;

import arc.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import arc.util.noise.*;
import orbital.content.*;

import java.io.IOException;
import java.util.Arrays;
import orbital.entities.units.WeaponMount;
import orbital.game.Rules.TeamRule;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.graphics.LootRenderer;
import orbital.maps.*;
import orbital.type.*;
import orbital.ui.dialogs.*;
import orbital.world.*;
import orbital.world.blocks.environment.*;

import static orbital.Vars.*;

/**
 * Battle Royale Multiplayer: a coreless sector split into one region per player. A player count
 * from 1 to 8 is chosen before the match; each number is one participant, not one team. Empty
 * slots can be filled by the combat AI. Vanilla core victory is disabled and the last living
 * player wins.
 */
public final class BattleRoyaleMode{
    /** Name used by the Gamemode preset / rules.modeName. */
    public static final String rulesName = "battle-royale";
    /** Size of the 8x8 brand grid; the actual layout fits the chosen player count. */
    public static final int grid = 8;
    /** Number of players participating, and of spawn regions. */
    public static int teams = 8;
    /** Size of one cell, in tiles. */
    public static final int cellSize = 64;
    /**
     * One player's pocket keeps the 8-player dimensions (2x4 cells). Fewer players therefore get
     * a smaller sector instead of the same 512x512 arena spread over fewer regions.
     */
    public static final int pocketWidth = cellSize * 2, pocketHeight = cellSize * 4;
    /** Regions are laid out to fit the chosen player count. */
    public static int regionColumns = 4, regionRows = 2;

    /** @return sector width in tiles for the current player count. */
    public static int mapWidth(){
        return regionColumns * pocketWidth;
    }

    /** @return sector height in tiles for the current player count. */
    public static int mapHeight(){
        return regionRows * pocketHeight;
    }
    /** Each player starts with one hull; modules are collected from the floor. */
    public static final int squadSize = 1;
    /** Whether empty player slots are driven by the combat AI. */
    public static boolean fillWithBots = true;
    /** Region layout indexed by player count (1..8). */
    private static final int[][] regionLayouts = {
        {1, 1}, {2, 1}, {3, 1}, {2, 2}, {3, 2}, {3, 2}, {4, 2}, {4, 2}
    };

    /** Selects the player count before a match starts. */
    public static void setPlayers(int count){
        int n = Mathf.clamp(count, 1, 8);
        teams = n;
        regionColumns = regionLayouts[n - 1][0];
        regionRows = regionLayouts[n - 1][1];
    }

    /** The teams in the battle; index 0 is the player's team. */
    private static final Team[] battleTeams = {
        Team.sharded, Team.crux, Team.malis, Team.green,
        Team.blue, Team.neoplastic, Team.get(7), Team.get(8)
    };

    private static Map battleMap;
    private static boolean listenerInstalled;
    private static final int showcaseSeed = 20261120;

    /** The pre-battle loadout wizard is open while the player picks one hull and its modules. */
    private static boolean setupOpen;
    /** Set once the player leaves the wizard; the last team with living units then wins. */
    private static boolean battleStarted;
    private static BattleRoyaleSetupDialog setupDialog;

    private BattleRoyaleMode(){
    }

    /** @return the team assigned to a given grid cell (kept for map-table compatibility). */
    public static Team teamForCell(int row, int col){
        return battleTeams[(row * grid + col) % teams];
    }

    /** @return the competing players' teams, index 0 being the local player's. */
    public static Team[] teams(){
        return Arrays.copyOf(battleTeams, teams);
    }

    /** @return the centre of a team's spawn region, in world coordinates. */
    public static float[] regionCenter(int index){
        int col = index % regionColumns, row = index / regionColumns;
        return new float[]{
            (col * pocketWidth + pocketWidth / 2f) * tilesize,
            (row * pocketHeight + pocketHeight / 2f) * tilesize
        };
    }

    /**
     * Rules for the local 1-player + 7-AI showcase. Multiplayer matches pass {@code false} so all
     * eight teams are controlled by humans.
     */
    public static void applyRules(Rules rules){
        applyRules(rules, fillWithBots);
    }

    /** @param aiTeams whether the seven non-player teams should be driven by the combat AI. */
    public static void applyRules(Rules rules, boolean aiTeams){
        rules.modeName = rulesName;
        //attackMode keeps non-default teams flagged as AI, which gives their units the built-in
        //combat controller. The core-based victory check is replaced by checkVictory() below.
        rules.attackMode = true;
        rules.waves = false;
        rules.waveTimer = false;
        rules.pvp = false;
        rules.defaultTeam = Team.sharded;
        rules.enemyCoreBuildRadius = 600f;
        rules.buildCostMultiplier = 1f;
        rules.unitCostMultiplier = 1f;
        //There is no core to raise the cap, so squads need an unlimited cap.
        rules.disableUnitCap = true;
        rules.canGameOver = false;
        //no possession: every pilot fights only its own hull in the 8x8 arena
        rules.possessionAllowed = false;

        //In multiplayer every slot is human; pvp also makes Team.isAI() false for all teams.
        if(!aiTeams){
            rules.pvp = true;
            for(Team team : teams()){
                TeamRule rule = rules.teams.get(team);
                rule.rtsAi = false;
                rule.infiniteResources = false;
                rule.aiCoreSpawn = false;
            }
            return;
        }

        //AI squads use the ordinary combat controller, which attacks nearby enemies without
        //needing buildings. RTS AI needs cores/buildings to find targets, so it stays off.
        for(Team team : teams()){
            TeamRule rule = rules.teams.get(team);
            rule.rtsAi = false;
            rule.aiCoreSpawn = false;
            if(team != Team.sharded) rule.infiniteResources = true;
        }
    }

    /** @return the shared coreless map, registering its generator once. */
    public static Map map(){
        if(battleMap == null){
            battleMap = new Map(StringMap.of(
                "name", Core.bundle.get("mode.battleRoyale.map", "Battle Royale Multiplayer"),
                "author", "Orbital"
            ));
            world.addMapLoader(battleMap, () -> {
                state.map = battleMap;
                world.loadGenerator(mapWidth(), mapHeight(), tiles -> {
                    tiles.fill();
                    generate(tiles);
                });
            });
        }
        //the shared Map object is reused across matches, so its size follows the current count
        battleMap.width = mapWidth();
        battleMap.height = mapHeight();
        return battleMap;
    }

    /** Installs the new-game spawn hook and the unit-based victory check. */
    public static void installListener(){
        if(!listenerInstalled){
            Events.run(Trigger.newGame, BattleRoyaleMode::onNewGame);
            Events.run(Trigger.update, BattleRoyaleMode::checkVictory);
            Events.run(Trigger.update, BattleRoyaleLoot::update);
            Events.run(Trigger.draw, LootRenderer::draw);
            //The host hands each joining player a hull of their own team; clients never spawn.
            Events.on(PlayerJoin.class, e -> {
                if(active() && net.server() && battleStarted) assignPlayerUnit(e.player);
            });
            listenerInstalled = true;
        }
    }

    /**
     * Authoritative start used by the dedicated server (host-br): spawns every squad and the loot,
     * marks the match live and hands a hull to whoever is already connected. Joining players are
     * served by the PlayerJoin hook. No Cloudflare or other relay is involved - plain ArcNet.
     */
    public static void startServerMatch(){
        installListener();
        setupOpen = false;
        battleStarted = true;
        spawnSquads();
        BattleRoyaleLoot.reset();
        BattleRoyaleLoot.spawn();
        for(Player p : Groups.player){
            assignPlayerUnit(p);
        }
        Log.info("[battle-royale] server match started: @ squads, no cores", teams);
    }

    /** @return the index of a battle team, or 0 when unknown. */
    public static int teamIndex(Team team){
        for(int i = 0; i < battleTeams.length; i++){
            if(battleTeams[i] == team) return i;
        }
        return 0;
    }

    /** Gives a player a living hull of their own team, spawning one at the region if needed. */
    public static void assignPlayerUnit(Player p){
        if(p == null || p.team() == null) return;
        Unit pick = null;
        for(Unit u : Groups.unit){
            if(u.team == p.team() && !u.dead()){
                pick = u;
                break;
            }
        }
        if(pick == null){
            float[] c = regionCenter(teamIndex(p.team()));
            pick = UnitTypes.mono.spawn(p.team(), c[0], c[1]);
            stripRemovable(pick);
        }
        p.unit(pick);
        p.set(pick);
    }

    /** Starts a fresh battle-royale match from the menu, opening the loadout wizard after loading. */
    public static void start(){
        Map map = map();
        installListener();

        setupOpen = true;
        battleStarted = false;
        Rules rules = Gamemode.battleRoyale.apply(new Rules());
        control.playMap(map, rules, false, false);
    }

    /**
     * Starts a hosted battle-royale match for real players.
     *
     * <p>The local player opens the server and the match goes live as soon as the map loads,
     * without the loadout wizard: the players that join through the EOS lobby land straight
     * in the fight. The player count is the one chosen in the setup dialog.</p>
     *
     * @param players how many humans take part (1..8)
     * @param port    the port opened for the plain TCP fallback connection
     */
    public static void startHostedMatch(int players, int port){
        setPlayers(players);
        fillWithBots = false;
        installListener();

        //no wizard here: the fight is live as soon as the map loads
        setupOpen = false;
        battleStarted = false;

        Rules rules = Gamemode.battleRoyale.apply(new Rules());
        applyRules(rules, false);

        try{
            net.host(port);
            if(player != null) player.admin = true;
        }catch(IOException e){
            Log.err("[battle-royale] could not open the server: @", Strings.getSimpleMessage(e));
            return;
        }

        control.playMap(map(), rules, false, false);
    }

    private static void onNewGame(){
        if(!active()) return;

        Log.info("[battle-royale] @ players, @x@ tile sector (@x@ pockets)",
            teams, mapWidth(), mapHeight(), regionColumns, regionRows);

        //Hosted matches have no local wizard: the fight is live as soon as the map loads.
        if(!setupOpen) battleStarted = true;

        //Only the authority (single-player or host) spawns squads; clients receive them synced.
        if(!net.client()){
            spawnSquads();
            if(!setupOpen){
                BattleRoyaleLoot.reset();
                BattleRoyaleLoot.spawn();
            }
        }

        //Position the local player in its OWN team's region (single-player, joining client or host).
        //The dedicated server has no local player, so it is skipped.
        if(player != null){
            float[] center = regionCenter(teamIndex(player.team()));
            player.set(center[0], center[1]);
            Core.camera.position.set(center[0], center[1]);
            if(!net.client() && !setupOpen) assignPlayerUnit(player);
        }

        if(setupOpen && !net.client()){
            Core.app.post(() -> {
                if(!setupOpen || !active()) return;
                openSetup();
            });
        }
    }

    /** Spawns one squad per team, clustered inside the team's region. */
    private static void spawnSquads(){
        for(int i = 0; i < teams; i++){
            Team team = battleTeams[i];
            float[] centre = regionCenter(i);
            //AI squads need dorsal anchors so they can collect every support category too.
            //Antumbra carries all eight anchors and, unlike quell/quad, targets flying units.
            UnitType type = i == 0 ? UnitTypes.mono : UnitTypes.antumbra;

            for(int k = 0; k < squadSize; k++){
                float offset = k == 0 ? 0f : 9f * tilesize;
                float angle = k * 360f / squadSize;
                Unit unit = type.spawn(team,
                    centre[0] + Angles.trnsx(angle, offset),
                    centre[1] + Angles.trnsy(angle, offset));
                stripRemovable(unit);
            }
        }
        Log.info("[battle-royale] @ squads of @ units spawned, no cores", teams, squadSize);
    }

    /**
     * A battle-royale hull starts with its fixed armament only. Every removable dorsal module -
     * including content-defined ones such as the Mono's Duo - must be picked up from the floor.
     */
    private static void stripRemovable(Unit unit){
        if(unit == null || unit.mounts == null) return;
        Seq<Weapon> removable = new Seq<>();
        for(WeaponMount mount : unit.mounts){
            if(mount != null && mount.weapon != null && mount.weapon.removable) removable.add(mount.weapon);
        }
        for(Weapon weapon : removable) unit.removeWeapon(weapon);
    }

    /**
     * Core-based victory is disabled for this mode (Rules.canGameOver = false), so decide the winner
     * here: the last team with living units wins.
     */
    private static void checkVictory(){
        if(!active() || !battleStarted || state.gameOver || net.client()) return;

        if(teams <= 1) return; //a solo match has no "last player standing" to decide

        Team last = null;
        int alive = 0;
        for(Team team : teams()){
            Teams.TeamData data = team.data();
            if(data == null || data.units == null || data.units.size == 0) continue;
            alive++;
            last = team;
        }

        //Only one survivor ends the match. Zero means every squad is still being created
        //(or was wiped out simultaneously), so the fight simply continues.
        if(alive == 1){
            claimDailyReward();
            Events.fire(new GameOverEvent(last));
            state.gameOver = true;
        }
    }

    /**
     * The first finished battle royale of the day pays a guaranteed income, win or lose
     * (Dark Nebula's Blue Star rule); later matches that day pay nothing extra.
     */
    private static void claimDailyReward(){
        String today = java.time.LocalDate.now().toString();
        if(today.equals(Core.settings.getString("br-daily-reward-date", ""))) return;

        Core.settings.put("br-daily-reward-date", today);
        Core.settings.forceSave();

        ItemSeq reward = new ItemSeq();
        reward.add(Items.copper, 200);
        reward.add(Items.titanium, 100);
        GlobalInventory.add(reward);
        if(ui != null) ui.showInfoToast(Core.bundle.format("br.daily.reward", GlobalInventory.format(reward)), 6f);
    }

    /** @return true while a battle-royale map is loaded. */
    public static boolean active(){
        return state != null && state.rules != null && rulesName.equals(state.rules.modeName);
    }

    /** @return the unit the player currently controls, or null. */
    public static Unit playerUnit(){
        return player == null ? null : player.unit();
    }

    /**
     * Replaces the player's hull with exactly one chosen airframe. Modules are intentionally not
     * carried over: the player fits them again on the new hull in step 2.
     */
    public static boolean selectUnit(UnitType type){
        if(!active() || type == null || !type.flying || type.isHidden()) return false;

        Unit previous = playerUnit();
        Team team = player.team();
        if(team == null) return false;

        float x = previous == null ? player.x : previous.x;
        float y = previous == null ? player.y : previous.y;
        Unit unit = type.spawn(team, x, y);
        stripRemovable(unit);
        player.unit(unit);
        player.set(unit);
        if(previous != null && previous != unit) previous.remove();
        Core.camera.position.set(unit);
        return true;
    }

    /** Opens the three-step loadout wizard after the map has loaded. */
    public static void openSetup(){
        if(!active() || !setupOpen || battleStarted) return;
        if(setupDialog == null) setupDialog = new BattleRoyaleSetupDialog();
        setupDialog.openSetup();
    }

    /** Leaves the wizard and starts the match. Last team with living units wins. */
    public static boolean beginBattle(){
        if(!active() || playerUnit() == null) return false;
        setupOpen = false;
        battleStarted = true;
        if(!net.client()){
            BattleRoyaleLoot.reset();
            BattleRoyaleLoot.spawn();
        }
        return true;
    }

    /** @return true once the loadout wizard is closed and the fight is live. */
    public static boolean battleStarted(){
        return battleStarted && active();
    }

    /** Generates a battle-scarred terrain and one open pocket per team region; the map has no cores. */
    public static void generate(Tiles tiles){
        Rand rand = new Rand(showcaseSeed);

        //scorched ground, impact craters and broken plating make the sector read as a battlefield
        for(Tile tile : tiles){
            double n = Simplex.noise2d(showcaseSeed, 3, 0.55, 1f / 90f, tile.x, tile.y);
            double blast = Simplex.noise2d(showcaseSeed + 1, 4, 0.5f, 1f / 26f, tile.x, tile.y);
            Floor floor = blast > 0.3f ? Blocks.craters.asFloor()
                : blast < -0.3f ? Blocks.charr.asFloor()
                : n > 0.2f ? Blocks.metalFloorDamaged.asFloor()
                : Blocks.basalt.asFloor();
            tile.setFloor(floor);
            tile.setBlock(Blocks.air);
            tile.setOverlay(Blocks.air);
        }

        //clear a pocket and scatter starter ore in each team's region
        for(int i = 0; i < teams; i++){
            float[] centre = regionCenter(i);
            int cx = (int)(centre[0] / tilesize), cy = (int)(centre[1] / tilesize);

            //rubble from the fighting; the spawn pocket below clears anything that lands inside it
            for(int k = 0; k < 12; k++){
                int rx = cx + rand.random(-pocketWidth / 2, pocketWidth / 2 - 1);
                int ry = cy + rand.random(-pocketHeight / 2, pocketHeight / 2 - 1);
                if(tiles.in(rx, ry)) tiles.getn(rx, ry).setBlock(Blocks.boulder);
            }

            for(int y = cy - 12; y <= cy + 12; y++){
                for(int x = cx - 12; x <= cx + 12; x++){
                    if(!tiles.in(x, y) || !Mathf.within(x, y, cx, cy, 12f)) continue;
                    Tile t = tiles.getn(x, y);
                    t.setBlock(Blocks.air);
                    t.setOverlay(Blocks.air);
                    if(t.floor().isLiquid) t.setFloor(Blocks.grass.asFloor());
                }
            }

            Block[] ores = {
                Blocks.oreCopper, Blocks.oreLead, Blocks.oreCoal, Blocks.oreTitanium, Blocks.oreThorium,
                Blocks.oreGraphite, Blocks.oreSilicon, Blocks.oreMetaglass, Blocks.orePlastanium,
                Blocks.orePhaseFabric, Blocks.oreSurgeAlloy, Blocks.orePyratite, Blocks.oreBlastCompound,
                Blocks.oreOxide, Blocks.oreCarbide, Blocks.oreSporePod, Blocks.orePetronio,
                Blocks.oreBeryllium, Blocks.oreTungsten, Blocks.oreScrap, Blocks.oreCrystalThorium
            };
            //rarer minerals are less likely to be picked for a region
            Seq<Block> weighted = new Seq<>();
            for(Block ore : ores){
                int weight = switch(ItemRarity.of(ore)){
                    case common -> 3;
                    case rare -> 2;
                    case legendary -> 1;
                };
                for(int w = 0; w < weight; w++) weighted.add(ore);
            }
            for(int k = 0; k < 5; k++){
                int ox = cx + rand.random(-11, 11), oy = cy + rand.random(-11, 11);
                Block ore = weighted.random(rand);
                for(int y = oy - 3; y <= oy + 3; y++){
                    for(int x = ox - 3; x <= ox + 3; x++){
                        if(tiles.in(x, y) && Mathf.within(x, y, ox, oy, 3f)){
                            tiles.getn(x, y).setOverlay(ore);
                        }
                    }
                }
            }
        }

        orbital.engine.world.SectorResources.invalidate();
        Log.info("[battle-royale] @ team regions generated, no cores", teams);
    }
}

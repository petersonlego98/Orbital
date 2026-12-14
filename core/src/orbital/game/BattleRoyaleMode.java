package orbital.game;

import arc.*;
import arc.func.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import arc.util.noise.*;
import orbital.content.*;

import java.io.IOException;
import java.util.Arrays;
import orbital.ai.types.FlyingAI;
import orbital.entities.abilities.Ability;
import orbital.entities.units.StatusEntry;
import orbital.entities.units.WeaponMount;
import orbital.game.Rules.TeamRule;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.graphics.LootRenderer;
import orbital.maps.*;
import orbital.net.NetConnection;
import orbital.net.online.BattleRoyaleTeamAssigner;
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

    /** The eight distinct team colours, in the order used by matches with bots. */
    private static final Team[] defaultTeams = {
        Team.sharded, Team.crux, Team.malis, Team.green,
        Team.blue, Team.neoplastic, Team.get(7), Team.get(8)
    };
    /**
     * The teams in the battle by slot; index 0 is the local player's (the host's) team. A hosted
     * match shuffles this so every player gets a random colour; clients receive the order through
     * {@link BattleRoyaleLootNet#battleRoyaleState}.
     */
    private static final Team[] battleTeams = defaultTeams.clone();

    /**
     * Speed of every unit in this mode relative to its type. Applied as a dynamic status, which
     * travels with the unit sync, so host and clients simulate the same speed.
     */
    public static final float unitSpeedMultiplier = 1.5f;
    /**
     * Damage divisor of the shared hull: oct's 24000 health then lasts like the antumbra's 7200,
     * the hull this mode used before, so drop weapons of tier 3 or lower can finish a match.
     */
    private static final float hullHealthMultiplier = 7200f / 24000f;
    private static final Ability[] noAbilities = {};
    /** Ticks between the last player joining a hosted match and the start of the battle. */
    private static final float countdownDuration = 5f * 60f;
    /** A hosted match stays frozen until every slot has a loaded player and the countdown ended. */
    private static boolean startLocked;
    private static int missingPlayers;
    /** Ticks left in the start countdown; only counts down once nobody is missing. */
    private static float countdownTimer;
    private static float releaseTimer;
    private static int sentMissing = -1, sentCountdown = -1;

    private static Map battleMap;
    private static boolean listenerInstalled;
    private static final int showcaseSeed = 20261120;

    /** The pre-battle loadout wizard is open while the player picks one hull and its modules. */
    private static boolean setupOpen;
    /** Set once the player leaves the wizard; the last team with living units then wins. */
    private static boolean battleStarted;
    private static BattleRoyaleSetupDialog setupDialog;
    /** Port of a hosted match whose server opens once its map has loaded, or -1. */
    private static int pendingHostPort = -1;
    private static @Nullable Runnable pendingHosted;
    private static @Nullable Cons<String> pendingHostFailed;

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

    /**
     * @return the hull every player and bot flies: the one with the most module positions.
     * TurretLoadouts gives oct 5 turret/plate slots plus 9 support anchors on 3 positions;
     * antumbra and eclipse have 3 slots plus 9 anchors, quad and disrupt 2 plus 9.
     */
    public static UnitType hull(){
        return UnitTypes.oct;
    }

    /** Gives every slot of a new hosted match a random colour; slot 0 stays the host's. */
    private static void shuffleTeams(){
        System.arraycopy(defaultTeams, 0, battleTeams, 0, defaultTeams.length);
        Rand rand = new Rand(System.nanoTime());
        for(int i = battleTeams.length - 1; i > 0; i--){
            int j = rand.random(i);
            Team swap = battleTeams[i];
            battleTeams[i] = battleTeams[j];
            battleTeams[j] = swap;
        }
    }

    /** @return true while a hosted match waits for players to join. Valid on clients too. */
    public static boolean waitingForPlayers(){
        return startLocked() && missingPlayers > 0;
    }

    /** @return how many players a hosted match still waits for, or 0. */
    public static int missingPlayers(){
        return waitingForPlayers() ? missingPlayers : 0;
    }

    /** @return whole seconds left before a full hosted match starts, or 0 when not counting down. */
    public static int countdownSeconds(){
        return startLocked() && missingPlayers == 0 ? Math.max(Mathf.ceil(countdownTimer / 60f), 1) : 0;
    }

    /**
     * @return true until the battle of a hosted match has started: the server stays paused, and
     * nobody moves, fires or collects modules (host included). Valid on clients too.
     */
    public static boolean startLocked(){
        return startLocked && active();
    }

    /** Freezes a match of real players (rules.pvp) until all of them are in; bot matches start at once. */
    private static void lockStart(){
        startLocked = state.rules.pvp;
        missingPlayers = teams;
        countdownTimer = countdownDuration;
        releaseTimer = 0f;
        sentMissing = sentCountdown = -1;
    }

    /** Host: tracks who is in, frees the slots of players who left and runs the start countdown. */
    private static void updateStart(){
        if(!active() || net.client() || !startLocked) return;
        //the server opens right after the map loads; nobody can be counted before that
        if(!net.server()) return;

        //Time.delta does not advance while the server is paused, so use the frame time
        float delta = Core.graphics == null ? Time.delta : Math.min(Core.graphics.getDeltaTime() * 60f, 10f);
        releaseTimer -= delta;
        if(releaseTimer <= 0f){
            releaseTimer = 30f;
            BattleRoyaleTeamAssigner.releaseIf(BattleRoyaleMode::slotAbandoned);
        }

        missingPlayers = Math.max(teams - presentPlayers(), 0);
        if(missingPlayers > 0){
            countdownTimer = countdownDuration;
        }else{
            countdownTimer -= delta;
            if(countdownTimer <= 0f){
                countdownTimer = 0f;
                startLocked = false;
                announceStart();
            }
        }
        sendState();
    }

    /** @return true when the slot's player is neither the host nor a live connection. */
    private static boolean slotAbandoned(String uuid){
        if(player != null && uuid.equals(player.uuid())) return false;
        for(NetConnection con : net.getConnections()){
            if(!con.hasDisconnected && uuid.equals(con.uuid)) return false;
        }
        return true;
    }

    /** @return how many slots have a player that finished loading the match. */
    private static int presentPlayers(){
        int mask = 0;
        for(Player p : Groups.player){
            //a joining player counts once its world has loaded (connectConfirm)
            if(p.con != null && (!p.con.hasConnected || p.con.hasDisconnected)) continue;
            for(int i = 0; i < teams; i++){
                if(battleTeams[i] == p.team()) mask |= 1 << i;
            }
        }
        return Integer.bitCount(mask);
    }

    /** @return the team id of every slot, as sent to the clients. */
    private static byte[] teamOrder(){
        byte[] order = new byte[battleTeams.length];
        for(int i = 0; i < battleTeams.length; i++) order[i] = (byte)battleTeams[i].id;
        return order;
    }

    /** Host: sends the slot order and the start lock to every client when it changed. */
    private static void sendState(){
        if(!net.server()) return;
        int missing = missingPlayers(), seconds = countdownSeconds();
        if(missing == sentMissing && seconds == sentCountdown) return;
        sentMissing = missing;
        sentCountdown = seconds;
        Call.battleRoyaleState(teams, teamOrder(), missing, seconds);
    }

    /** Client: the host's slot order and start lock ({@link BattleRoyaleLootNet#battleRoyaleState}). */
    public static void applyState(int players, byte[] order, int missing, int countdown){
        if(!net.client()) return;
        setPlayers(players);
        if(order != null){
            for(int i = 0; i < order.length && i < battleTeams.length; i++) battleTeams[i] = Team.get(order[i] & 0xff);
        }
        boolean wasLocked = startLocked;
        missingPlayers = Math.max(missing, 0);
        countdownTimer = Math.max(countdown, 0) * 60f;
        startLocked = missingPlayers > 0 || countdownTimer > 0f;
        if(wasLocked && !startLocked) announceStart();
    }

    private static void announceStart(){
        if(ui != null && player != null) ui.showInfoToast(Core.bundle.get("mode.battleRoyale.start.go"), 3f);
    }

    /**
     * Every unit of the mode moves {@link #unitSpeedMultiplier} times faster, and the shared hull
     * loses its own shield and repair field and takes damage like the antumbra it replaced.
     */
    private static void applySpeed(){
        if(!active()) return;
        boolean client = net.client();
        for(Unit unit : Groups.unit){
            if(unit.dead) continue;
            if(unit.type == hull() && unit.abilities.length > 0){
                //abilities are not synced, and every client sync rebuilds them from the type,
                //so they are stripped on every peer; the shield value itself is synced
                unit.abilities = noAbilities;
                if(!client) unit.shield = 0f;
            }
            //the dynamic status travels with the unit sync. On a client, applyDynamicStatus() would
            //add a second entry to a unit fresh from a snapshot, whose 'applied' bits are still empty
            if(client) continue;
            StatusEntry entry = unit.applyDynamicStatus();
            if(entry.speedMultiplier != unitSpeedMultiplier) entry.speedMultiplier = unitSpeedMultiplier;
            float health = unit.type == hull() ? hullHealthMultiplier : 1f;
            if(entry.healthMultiplier != health) entry.healthMultiplier = health;
        }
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
        //slot 0 is the local player's; a hosted match shuffles it, a bot match keeps sharded
        rules.defaultTeam = battleTeams[0];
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
        //first-match "tap here" coach; no-op on headless servers
        BattleRoyaleTutorial.install();
        if(!listenerInstalled){
            Events.run(Trigger.newGame, BattleRoyaleMode::onNewGame);
            Events.run(Trigger.update, BattleRoyaleMode::updateStart);
            Events.run(Trigger.update, BattleRoyaleMode::applySpeed);
            Events.run(Trigger.update, BattleRoyaleMode::checkVictory);
            Events.run(Trigger.update, BattleRoyaleLoot::update);
            Events.run(Trigger.draw, LootRenderer::draw);
            //The host hands each joining player a hull of their own team; clients never spawn.
            Events.on(PlayerJoin.class, e -> {
                if(active() && net.server() && battleStarted) assignPlayerUnit(e.player);
                //a player joining mid-match gets the current floor right away, not at the next resync
                if(active() && net.server()) BattleRoyaleLoot.sendSnapshot(e.player);
                //the slot colours and the start lock are not part of the world data
                if(active() && net.server() && e.player.con != null){
                    Call.battleRoyaleState(e.player.con, teams, teamOrder(), missingPlayers(), countdownSeconds());
                }
            });
            //A joining client loads the world from the network, which never fires Trigger.newGame;
            //the host's match is already live, so the client must not keep a stale local flag.
            Events.on(WorldLoadEvent.class, e -> {
                if(net.client() && active()){
                    setupOpen = false;
                    battleStarted = true;
                    //the host sends the real lock right after this player joins
                    startLocked = false;
                    missingPlayers = 0;
                    countdownTimer = 0f;
                }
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
        lockStart();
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
            //never hand over a hull another player (e.g. the host) is already flying
            if(u.team == p.team() && !u.dead() && (!u.isPlayer() || u.getPlayer() == p)){
                pick = u;
                break;
            }
        }
        if(pick == null){
            float[] c = regionCenter(teamIndex(p.team()));
            pick = hull().spawn(p.team(), c[0], c[1]);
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
        //a previous hosted match shuffled the colours; the local player is slot 0 (sharded) again
        System.arraycopy(defaultTeams, 0, battleTeams, 0, defaultTeams.length);
        pendingHostPort = -1;
        pendingHosted = null;
        pendingHostFailed = null;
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
        startHostedMatch(players, port, null, null);
    }

    /**
     * Same as {@link #startHostedMatch(int, int)}, reporting whether the server opened.
     *
     * <p>The server opens only after the map has loaded: a server open while the game is still
     * in the menu is closed again by {@code NetServer.update}.</p>
     *
     * @param hosted called once the server is open and the match is live
     * @param failed called with the reason when the server could not be opened
     */
    public static void startHostedMatch(int players, int port, @Nullable Runnable hosted, @Nullable Cons<String> failed){
        setPlayers(players);
        fillWithBots = false;
        //before the rules: they are written for the teams of the first slots
        shuffleTeams();
        installListener();

        //no wizard here: the fight is live as soon as the map loads
        setupOpen = false;
        battleStarted = false;
        //slots of a previous hosted match in this session must not leak into the new one
        BattleRoyaleTeamAssigner.reset();

        Rules rules = Gamemode.battleRoyale.apply(new Rules());
        applyRules(rules, false);

        pendingHostPort = port;
        pendingHosted = hosted;
        pendingHostFailed = failed;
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
            //a match of real players stays frozen until everyone is in (see updateStart)
            lockStart();
            //PlayEvent picked a team by the generic rules; the local player always flies slot 0
            if(player != null) player.team(battleTeams[0]);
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

        openPendingServer();

        if(setupOpen && !net.client()){
            Core.app.post(() -> {
                if(!setupOpen || !active()) return;
                openSetup();
            });
        }
    }

    /** Opens the server of a hosted match now that its map is loaded and the game is playing. */
    private static void openPendingServer(){
        if(pendingHostPort < 0) return;
        int port = pendingHostPort;
        Runnable hosted = pendingHosted;
        Cons<String> failed = pendingHostFailed;
        pendingHostPort = -1;
        pendingHosted = null;
        pendingHostFailed = null;

        try{
            net.host(port);
        }catch(IOException e){
            String message = Strings.getSimpleMessage(e);
            Log.err("[battle-royale] could not open the server: @", message);
            //the map is already loaded: without a server this would be a live match against inert squads
            battleStarted = false;
            Core.app.post(() -> {
                logic.reset();
                if(failed != null) failed.get(message);
            });
            return;
        }

        if(player != null){
            player.admin = true;
            if(player.team() == null) player.team(battleTeams[0]);
            //the host flies the first slot: joining players must get another team and hull
            BattleRoyaleTeamAssigner.reserve(player.uuid(), player.team());
        }
        if(hosted != null) hosted.run();
    }

    /** Spawns one squad per team, clustered inside the team's region. */
    private static void spawnSquads(){
        for(int i = 0; i < teams; i++){
            Team team = battleTeams[i];
            float[] centre = regionCenter(i);
            //every player and bot flies the same hull, the one with the most module positions
            UnitType type = hull();

            for(int k = 0; k < squadSize; k++){
                float offset = k == 0 ? 0f : 9f * tilesize;
                float angle = k * 360f / squadSize;
                Unit unit = type.spawn(team,
                    centre[0] + Angles.trnsx(angle, offset),
                    centre[1] + Angles.trnsy(angle, offset));
                stripRemovable(unit);
                if(team.isAI()){
                    //oct's own controller (DefenderAI) never attacks, and its hull has no native
                    //weapon; the bot never flies to a drop either, so it starts with one module
                    unit.controller(new BotAI());
                    BattleRoyaleLoot.armBot(unit);
                }
            }
        }
        Log.info("[battle-royale] @ squads of @ units spawned, no cores", teams, squadSize);
    }

    /**
     * Bot controller. FlyingAI only aims, fires and moves when unit.hasWeapons(), which reads the
     * type's native weapons; the shared hull has none, so this one works off the mounted modules.
     */
    private static class BotAI extends FlyingAI{
        @Override
        public void updateTargeting(){
            if(unit.hasMountedGun()) updateWeapons();
        }

        @Override
        public void updateMovement(){
            Teamc chase = target != null ? target : nearestEnemy();
            if(chase == null) return;
            moveTo(chase, Math.max(moduleRange() * 0.8f, unit.hitSize));
            unit.lookAt(chase);
        }

        @Override
        public Teamc findMainTarget(float x, float y, float range, boolean air, boolean ground){
            //the hull's own range is only its mining range; the modules reach further
            return target(x, y, Math.max(range, moduleRange()), air, ground);
        }

        private float moduleRange(){
            float range = 0f;
            for(WeaponMount mount : unit.mounts){
                if(!mount.weapon.noAttack) range = Math.max(range, mount.weapon.range());
            }
            return range;
        }

        /** @return the closest living enemy anywhere, so an idle bot hunts instead of hovering. */
        private @Nullable Unit nearestEnemy(){
            Unit closest = null;
            float best = Float.MAX_VALUE;
            for(Unit other : Groups.unit){
                if(other.team == unit.team || other.dead) continue;
                float dst = other.dst2(unit);
                if(dst < best){
                    best = dst;
                    closest = other;
                }
            }
            return closest;
        }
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
        if(!battleStarted() || state.gameOver || net.client()) return;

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

    /**
     * @return true when ore mining and item logistics are switched off. Only the battle royale
     * does this; modeName is synced, so host and clients agree without a new rule field.
     */
    public static boolean miningDisabled(){
        return active();
    }

    /** @return true for drop kinds that never appear in this mode: drills and item logistics. */
    public static boolean excludedKind(@Nullable ModuleDropKind kind){
        return kind == ModuleDropKind.mining || kind == ModuleDropKind.transport;
    }

    /**
     * {@link UnitType#hasNativeSupport} as this mode sees it. {@link #applySpeed} strips the
     * shared hull's own shield and repair field, so in a match they must not keep claiming the
     * force and repair categories: otherwise the hull could neither keep its native effect nor
     * mount the module that replaces it. Outside the mode this is the type's own answer.
     */
    public static boolean nativeSupport(@Nullable UnitType type, @Nullable SupportModuleCategory category){
        if(type == null) return false;
        if(type == hull() && active()) return false;
        return type.hasNativeSupport(category);
    }

    /** @return the unit the player currently controls, or null. */
    public static Unit playerUnit(){
        return player == null ? null : player.unit();
    }

    /**
     * Gives the player the mode's hull. Every player flies {@link #hull()}, so the wizard's pick
     * only confirms it; a player already flying it keeps the unit spawned with the squads.
     */
    public static boolean selectUnit(UnitType picked){
        if(!active() || picked == null) return false;
        UnitType type = hull();

        Unit previous = playerUnit();
        Team team = player.team();
        if(team == null) return false;
        if(previous != null && !previous.dead && previous.type == type) return true;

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

    /**
     * @return true once the loadout wizard is closed and the fight is live. False while a hosted
     * match waits for its players ({@link #startLocked()}): no pickups, loot timers or victory.
     */
    public static boolean battleStarted(){
        return battleStarted && active() && !startLocked;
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

        //clear a pocket in each team's region; no ore, since mining is off in this mode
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
        }

        orbital.engine.world.SectorResources.invalidate();
        Log.info("[battle-royale] @ team regions generated, no cores", teams);
    }
}

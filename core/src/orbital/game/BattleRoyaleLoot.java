package orbital.game;

import arc.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import orbital.content.*;
import orbital.entities.units.*;
import orbital.gen.*;
import orbital.gen.Unit;
import orbital.graphics.*;
import orbital.type.*;
import orbital.world.*;

import static orbital.Vars.*;

/**
 * Ground loot of the 8x8 battle royale: the registry of dropped modules.
 *
 * <p>Drops are neutral: the player installs one by clicking it, and every AI squad scans for a
 * compatible module nearby.</p>
 *
 * <p><b>Authority:</b> the host owns the loot. It spawns the modules, lets the AI squads collect
 * them and replicates the list to every client. A client never spawns or removes loot on its own:
 * it asks the host, which validates the request and broadcasts the pickup or the drop to every
 * client ({@link BattleRoyaleLootNet}). Without this rule each client generated its own loot and
 * every player saw a different match.</p>
 */
public final class BattleRoyaleLoot{
    /** Gap between periodic modules at the start of the fight. Time.delta counts ticks, 60 per second. */
    private static final float periodicStart = 20f * 60f;
    /** Shortest gap between periodic modules, reached after {@link #periodicRamp} of fight. */
    private static final float periodicMin = 6f * 60f;
    private static final float periodicRamp = 5f * 60f * 60f;
    /** How far from a living hull a periodic module lands, in tiles: close enough to be seen. */
    private static final float nearMin = 6f, nearMax = 22f;
    /** Ticks of live fight in this match; drives the periodic gap. */
    private static float matchTime;
    /**
     * How often the host re-sends the full loot snapshot as a safety net. Pickups and drops travel
     * as small event packets right away, so this only repairs a client that missed something.
     */
    private static final float syncInterval = 10f * 60f;
    /** How long a client waits for the host to confirm a pickup before giving up. */
    private static final float pickupTimeout = 4f * 60f;
    /** Extra reach the host grants a client request: the client's position reaches it with latency. */
    private static final float networkSlack = 2f * tilesize;
    /** Fresh sequence per match: initial loot is no longer identical on every run. */
    private static Rand random = new Rand(1);
    private static float spawnTimer = periodicStart;
    private static float syncTimer = syncInterval;
    /** The loot changed and the clients need a new snapshot. */
    private static boolean dirty = true;
    /** The pickup a client asked the host for and is still waiting for. */
    private static int pendingPickup = -1;
    private static float pendingTimer;
    /** World units a unit must be within to install a clicked module. */
    public static final float pickupRange = 32f;

    /**
     * Every region gets one repair, one boost, one weapon and one rotating extra category. Drills
     * and item logistics are off in this mode (see {@link BattleRoyaleMode#excludedKind}), so their
     * former slots carry combat modules instead.
     */
    private static final ModuleDropKind[][] pattern = {
        {ModuleDropKind.repair, ModuleDropKind.overdrive, ModuleDropKind.weapon, ModuleDropKind.weapon},
        {ModuleDropKind.repair, ModuleDropKind.force, ModuleDropKind.weapon, ModuleDropKind.unitRepair},
        {ModuleDropKind.repair, ModuleDropKind.overdrive, ModuleDropKind.weapon, ModuleDropKind.tractor},
        {ModuleDropKind.repair, ModuleDropKind.force, ModuleDropKind.weapon, ModuleDropKind.pointDefense},
        {ModuleDropKind.repair, ModuleDropKind.overdrive, ModuleDropKind.weapon, ModuleDropKind.liquid},
        {ModuleDropKind.repair, ModuleDropKind.force, ModuleDropKind.weapon, ModuleDropKind.pointDefense},
        {ModuleDropKind.repair, ModuleDropKind.overdrive, ModuleDropKind.weapon, ModuleDropKind.armor},
        {ModuleDropKind.repair, ModuleDropKind.force, ModuleDropKind.weapon, ModuleDropKind.weapon},
    };
    /** Kinds the periodic spawn picks from: every kind except the ones this mode leaves out. */
    private static final ModuleDropKind[] randomKinds = Structs.filter(ModuleDropKind.class, ModuleDropKind.values(),
        kind -> !BattleRoyaleMode.excludedKind(kind));

    private static final Seq<DroppedModule> drops = new Seq<>();
    private static final ObjectFloatMap<Unit> aiCooldown = new ObjectFloatMap<>();
    private static int nextId = 1;

    private BattleRoyaleLoot(){
    }

    /** @return the live list of drops; only the renderer and the hit-test should iterate it. */
    public static Seq<DroppedModule> all(){
        return drops;
    }

    /** Clears every drop and the AI timers. Called when a match is loaded. */
    public static void reset(){
        drops.clear();
        aiCooldown.clear();
        nextId = 1;
        random = new Rand((int)(System.nanoTime() & 0x7fffffff));
        spawnTimer = periodicStart;
        matchTime = 0f;
        syncTimer = syncInterval;
        dirty = true;
        pendingPickup = -1;
        pendingTimer = 0f;
        failedLoadouts.clear();
        lastPilotState = "";
        pilotStateTimer = 0f;
        LootRenderer.clearInspection();
    }

    /** @return true when this peer owns the loot: the host or a single player game. */
    public static boolean authority(){
        return !net.client();
    }

    /** Scatters four modules inside each of the eight cleared team pockets, randomly per match. */
    public static void spawn(){
        spawn(random);
    }

    /** Same spawn with an explicit sequence, useful for deterministic tests. */
    public static void spawn(Rand rand){
        if(!BattleRoyaleMode.active() || !drops.isEmpty() || world.tiles == null) return;

        for(int i = 0; i < BattleRoyaleMode.teams().length; i++){
            ModuleDropKind[] kinds = pattern[i % pattern.length];
            float[] centre = BattleRoyaleMode.regionCenter(i);
            for(ModuleDropKind kind : kinds){
                DroppedModule drop = create(kind, centre[0], centre[1], rand);
                if(drop != null){
                    drop.id = nextId++;
                    drops.add(drop);
                }
            }
        }
        Log.info("[battle-royale] @ modules dropped on the sector floor", drops.size);
    }

    /** Finds a free spot in the team pocket and builds a drop of the requested kind there. */
    private static @Nullable DroppedModule create(ModuleDropKind kind, float cx, float cy, Rand rand){
        for(int attempt = 0; attempt < 24; attempt++){
            float angle = rand.random(360f), distance = rand.random(3f, 10f) * tilesize;
            float x = cx + Angles.trnsx(angle, distance), y = cy + Angles.trnsy(angle, distance);
            Tile tile = world.tileWorld(x, y);
            if(tile == null || tile.block() != Blocks.air || tile.floor().isLiquid) continue;

            DroppedModule drop = createAt(kind, x, y, rand);
            if(drop != null) return drop;
        }
        return null;
    }

    /** Builds a drop of a kind at an already chosen free world position. */
    private static @Nullable DroppedModule createAt(ModuleDropKind kind, float x, float y, Rand rand){
        if(BattleRoyaleMode.excludedKind(kind)) return null;
        return switch(kind){
            case weapon -> createWeapon(rand, x, y);
            default -> DroppedModule.fromBlock(blockFor(kind, rand), x, y);
        };
    }

    /**
     * Drops one random module on a free tile near a random living hull, or anywhere in the sector
     * when no such tile is found. Called by {@link #update()} at a gap that shrinks with match time.
     */
    public static void spawnRandomOne(){
        if(!BattleRoyaleMode.active() || world.tiles == null) return;
        ModuleDropKind[] kinds = randomKinds;
        //a module anywhere on a sector of up to 512x512 tiles was almost never seen by anyone
        Unit near = randomHull();

        for(int attempt = 0; attempt < 40; attempt++){
            int tx, ty;
            if(near != null && attempt < 20){
                float angle = random.random(360f), distance = random.random(nearMin, nearMax) * tilesize;
                tx = Math.round((near.x + Angles.trnsx(angle, distance)) / tilesize);
                ty = Math.round((near.y + Angles.trnsy(angle, distance)) / tilesize);
                if(tx < 1 || ty < 1 || tx >= world.width() - 1 || ty >= world.height() - 1) continue;
            }else{
                tx = random.random(1, world.width() - 1);
                ty = random.random(1, world.height() - 1);
            }
            Tile tile = world.tile(tx, ty);
            if(tile == null || tile.block() != Blocks.air || tile.floor().isLiquid) continue;

            float x = tx * tilesize, y = ty * tilesize;
            DroppedModule drop = createAt(kinds[random.random(kinds.length - 1)], x, y, random);
            if(drop == null) continue;
            drop.id = nextId++;
            drops.add(drop);
            dirty = true;
            Fx.spawn.at(x, y);
            return;
        }
    }

    /** @return a random living hull of a competing team, or null. */
    private static @Nullable Unit randomHull(){
        Unit pick = null;
        int seen = 0;
        for(Team team : BattleRoyaleMode.teams()){
            Teams.TeamData data = team.data();
            if(data == null || data.units == null) continue;
            for(Unit unit : data.units){
                if(unit == null || unit.dead) continue;
                //reservoir pick: every hull is equally likely without building a list
                if(random.random(seen++) == 0) pick = unit;
            }
        }
        return pick;
    }

    /** @return the gap before the next periodic module: shrinks from 20 s to 6 s over five minutes. */
    private static float periodicInterval(){
        return Mathf.lerp(periodicStart, periodicMin, Mathf.clamp(matchTime / periodicRamp));
    }

    /** @return the most modules lying on the floor at once, so the snapshot stays one small packet. */
    private static int maxDrops(){
        return 8 + 6 * BattleRoyaleMode.teams;
    }

    /**
     * Mounts one random weapon module on an AI hull. The combat AI never flies to a drop, so a bot
     * on a hull without native weapons would otherwise never fight.
     */
    public static void armBot(Unit unit){
        if(unit == null || world.tiles == null) return;
        for(int attempt = 0; attempt < 8; attempt++){
            DroppedModule weapon = createWeapon(random, unit.x, unit.y);
            if(weapon != null && weapon.install(unit)) return;
        }
    }

    private static @Nullable DroppedModule createWeapon(Rand rand, float x, float y){
        //half the weapon drops are adapted turret blocks, half are native unit weapons
        if(rand.nextBoolean()){
            String[] names = {"duo", "scatter", "hail", "arc", "lancer", "swarmer", "salvo", "ripple"};
            return DroppedModule.fromBlock(content.block(names[rand.random(names.length - 1)]), x, y);
        }

        Seq<WeaponModules.Definition> eligible = new Seq<>();
        for(WeaponModules.Definition definition : WeaponModules.all()){
            if(definition.size <= 2 && definition.tier <= 3 && definition.weapon.region != null) eligible.add(definition);
        }
        if(eligible.isEmpty()) return DroppedModule.fromBlock(content.block("duo"), x, y);
        return DroppedModule.fromDefinition(eligible.random(rand), x, y);
    }

    private static @Nullable Block blockFor(ModuleDropKind kind, Rand rand){
        String[] names = switch(kind){
            case repair -> new String[]{"mender", "mend-projector"};
            case unitRepair -> new String[]{"repair-point", "repair-turret", "unit-repair-tower"};
            case overdrive -> new String[]{"overdrive-projector", "overdrive-dome"};
            case force -> new String[]{"force-projector"};
            case tractor -> new String[]{"parallax"};
            case pointDefense -> new String[]{"segment"};
            case liquid -> new String[]{"wave", "tsunami"};
            case transport -> new String[]{"mass-driver"};
            case mining -> new String[]{"mechanical-drill", "pneumatic-drill", "laser-drill", "blast-drill"};
            case armor -> new String[]{"copper-wall-large", "titanium-wall-large", "plastanium-wall-large", "surge-wall-large"};
            default -> new String[]{"duo"};
        };
        return content.block(names[rand.random(names.length - 1)]);
    }

    /** @return the closest drop within a screen-space radius, or null. */
    public static @Nullable DroppedModule findAt(float x, float y, float radius){
        float best = radius * radius;
        DroppedModule found = null;
        for(DroppedModule drop : drops){
            float distance = Mathf.dst2(x, y, drop.x, drop.y);
            if(distance <= best){
                best = distance;
                found = drop;
            }
        }
        return found;
    }

    /** Removes a drop after a successful install or an AI pickup. */
    public static void remove(DroppedModule drop){
        if(drop == null) return;
        drops.remove(drop);
        LootRenderer.clearInspection(drop);
    }

    /**
     * Removes a mounted module from its unit and leaves it on the floor at the unit's position.
     * A client only asks the host; the module leaves its hull when the host confirms.
     */
    public static void dropSupport(Unit unit, SupportMount mount){
        if(unit == null || mount == null) return;
        if(!authority()){
            requestDrop(DroppedModule.fromSupport(mount, unit.x, unit.y));
            return;
        }
        if(!unit.removeSupportMount(mount)) return;
        leave(unit, DroppedModule.fromSupport(mount, unit.x, unit.y), true);
    }

    /** Removes a wall plate from its unit and leaves it on the floor at the unit's position. */
    public static void dropWall(Unit unit, WallMount mount){
        if(unit == null || mount == null) return;
        if(!authority()){
            requestDrop(DroppedModule.fromWall(mount, unit.x, unit.y));
            return;
        }
        if(!unit.removeWallMount(mount)) return;
        leave(unit, DroppedModule.fromWall(mount, unit.x, unit.y), true);
    }

    /** Removes a weapon module from its unit and leaves it on the floor at the unit's position. */
    public static void dropWeapon(Unit unit, Weapon weapon){
        if(unit == null || weapon == null) return;
        if(!authority()){
            if(weapon.removable) requestDrop(DroppedModule.fromWeapon(weapon, unit.x, unit.y));
            return;
        }
        if(!unit.removeWeapon(weapon)) return;
        leave(unit, DroppedModule.fromWeapon(weapon, unit.x, unit.y), true);
    }

    /** Client side: asks the host to take this module off the player's hull. */
    private static void requestDrop(@Nullable DroppedModule probe){
        if(probe == null) return;
        Call.requestDrop(probe.block, definitionIndex(probe));
    }

    /** Host side: registers a drop that left a hull and tells every client about it. */
    private static void leave(Unit unit, @Nullable DroppedModule drop, boolean notify){
        if(drop == null) return;
        drop.id = nextId++;
        drops.add(drop);
        Fx.select.at(drop.x, drop.y);
        if(notify) toast(Core.bundle.format("module.drop.dropped", drop.name()));
        Call.lootDropped(drop.id, unit, drop.block, definitionIndex(drop), drop.x, drop.y);
    }

    /** Per-frame upkeep: tooltip lifetime, periodic loot and AI collection. */
    public static void update(){
        if(!BattleRoyaleMode.active()) return;

        LootRenderer.tick();
        //no player check: the dedicated server owns the loot too and has no local player
        if(!BattleRoyaleMode.battleStarted()) return;

        if(!authority()){
            //a client only waits for the host to confirm the pickup it asked for
            updatePendingPickup();
            updatePilotState();
            return;
        }

        //Trigger.update also fires while paused, and Time.delta then keeps its last value
        if(state.isPaused()) return;
        matchTime += Time.delta;
        spawnTimer -= Time.delta;
        if(spawnTimer <= 0f){
            spawnTimer = periodicInterval();
            if(drops.size < maxDrops()) spawnRandomOne();
        }
        collectForAi();
        pushSnapshot(false);
    }

    /** Lets the AI squads of the host pick modules off the floor. */
    private static void collectForAi(){
        if(drops.isEmpty()) return;

        for(Team team : BattleRoyaleMode.teams()){
            //in a hosted match every team is human (rules.pvp makes isAI() false): without this
            //the host auto-installed any drop a client's hull flew near and it vanished for all
            if(!team.isAI() || (player != null && team == player.team())) continue;
            Teams.TeamData data = team.data();
            if(data == null || data.units == null) continue;

            for(Unit unit : data.units){
                if(unit == null || unit.dead || unit.isPlayer()) continue;
                float remaining = aiCooldown.get(unit, 0f) - Time.delta;
                if(remaining > 0f){
                    aiCooldown.put(unit, remaining);
                    continue;
                }

                DroppedModule best = null;
                float bestDistance = 28f * 28f;
                for(DroppedModule drop : drops){
                    if(!drop.canInstall(unit)) continue;
                    float distance = Mathf.dst2(unit.x, unit.y, drop.x, drop.y);
                    if(distance < bestDistance){
                        bestDistance = distance;
                        best = drop;
                    }
                }

                if(best != null && best.install(unit)){
                    remove(best);
                    Fx.pickup.at(best.x, best.y);
                    Call.lootPicked(best.id, unit, best.block, definitionIndex(best));
                    aiCooldown.put(unit, (7f + Mathf.random(3f)) * 60f);
                }else{
                    aiCooldown.put(unit, 2f * 60f);
                }
            }
        }
    }

    // ── network replication ─────────────────────────────────────────────────

    /** Marks the loot as changed, so the next push carries a new snapshot. */
    public static void markDirty(){
        dirty = true;
    }

    /**
     * Sends the full loot to every client when it changed (a new spawn) and otherwise only every
     * {@link #syncInterval} ticks. Pickups and drops do not mark it dirty: they travel as their
     * own small event packets.
     *
     * @param force send right away instead of waiting for the sync interval
     */
    private static void pushSnapshot(boolean force){
        if(!net.server()) return;

        syncTimer -= Time.delta;
        if(!force && !dirty && syncTimer > 0f) return;

        syncTimer = syncInterval;
        dirty = false;
        Call.syncLoot(snapshot());
        //the same safety net for what is mounted: a client that missed or failed a pickup, or
        //joined after it, gets every hull's loadout again
        pushLoadouts(null);
    }

    /** Host side: hands the current loot to a player that just joined the match. */
    public static void sendSnapshot(Player target){
        if(!net.server() || target == null || target.con == null) return;
        Call.syncLoot(target.con, snapshot());
    }

    /**
     * @return the loot serialized for the clients, kept compact so a full sector fits in one
     * transport packet: {@code id,blockId,definition,x,y;} per drop, block -1 for weapon modules.
     */
    public static String snapshot(){
        StringBuilder out = new StringBuilder(drops.size * 20);
        for(DroppedModule drop : drops){
            out.append(drop.id).append(',')
                .append(drop.block != null ? drop.block.id : -1).append(',')
                .append(definitionIndex(drop)).append(',')
                .append(Math.round(drop.x)).append(',')
                .append(Math.round(drop.y)).append(';');
        }
        return out.toString();
    }

    /** Rebuilds the loot from a snapshot sent by the host. */
    public static void applySnapshot(String data){
        if(data == null) return;

        Seq<DroppedModule> rebuilt = new Seq<>();
        try{
            for(String entry : data.split(";")){
                if(entry.isEmpty()) continue;
                String[] fields = entry.split(",");
                if(fields.length < 5) continue;
                int id = Integer.parseInt(fields[0]);
                int block = Integer.parseInt(fields[1]);
                int definition = Integer.parseInt(fields[2]);
                float x = Integer.parseInt(fields[3]), y = Integer.parseInt(fields[4]);

                DroppedModule drop = build(block < 0 ? null : content.block(block), definition, x, y);
                if(drop == null) continue;
                drop.id = id;
                rebuilt.add(drop);
            }
        }catch(Throwable e){
            Log.err("@ Failed to read the loot snapshot: @", "[battle-royale]", e.getMessage());
            return;
        }

        drops.clear();
        drops.addAll(rebuilt);
        LootRenderer.clearInspection();
        //the module asked for is gone: someone else got it first
        if(pendingPickup >= 0 && findById(pendingPickup) == null) pendingPickup = -1;
    }

    /** @return a drop rebuilt from what travels over the network, or null when unknown. */
    private static @Nullable DroppedModule build(@Nullable Block block, int definition, float x, float y){
        if(definition >= 0){
            Seq<WeaponModules.Definition> all = WeaponModules.all();
            return definition < all.size ? DroppedModule.fromDefinition(all.get(definition), x, y) : null;
        }
        return DroppedModule.fromBlock(block, x, y);
    }

    /** @return the index of a weapon module definition, or -1 when it is unknown. */
    private static int definitionIndex(WeaponModules.Definition definition){
        return WeaponModules.all().indexOf(definition, true);
    }

    /** @return the definition index of a weapon module drop, or -1 for a block module. */
    private static int definitionIndex(DroppedModule drop){
        return drop.definition == null ? -1 : definitionIndex(drop.definition);
    }

    /**
     * Host side: a client asked to install a drop on its hull. The host checks that the drop
     * exists, that the player's own living unit is close enough and can mount it, installs it on
     * the host's copy of the unit and broadcasts the pickup. A refused request gets a fresh
     * snapshot so the client's view is repaired.
     */
    public static void hostPickup(Player player, int id){
        if(!authority() || player == null || !BattleRoyaleMode.battleStarted()) return;

        Unit unit = player.unit();
        DroppedModule drop = findById(id);
        float reach = pickupRange + networkSlack;
        if(unit == null || unit.dead || drop == null
            || Mathf.dst2(unit.x, unit.y, drop.x, drop.y) > reach * reach
            || !drop.install(unit)){
            sendSnapshot(player);
            //after the snapshot, so the client already knows whether the drop still exists
            if(player.con != null) Call.lootRefused(player.con, id);
            return;
        }

        remove(drop);
        Call.lootPicked(drop.id, unit, drop.block, definitionIndex(drop));
    }

    /**
     * Host side: a client asked to take a module off its hull. The host removes it from the
     * player's own unit (refusing modules that unit does not carry), leaves the drop at the
     * unit's position and broadcasts it.
     */
    public static void hostDrop(Player player, @Nullable Block block, int definition){
        if(!authority() || player == null || !BattleRoyaleMode.battleStarted()) return;

        Unit unit = player.unit();
        if(unit == null || unit.dead) return;
        DroppedModule probe = build(block, definition, unit.x, unit.y);
        if(probe == null || !removeModule(unit, probe)) return;
        leave(unit, probe, false);
    }

    /** Client side: the host installed a drop on a unit; mirror it on the local copy. */
    public static void applyPicked(int id, @Nullable Unit unit, @Nullable Block block, int definition){
        if(authority()) return;

        DroppedModule drop = findById(id);
        if(drop == null) drop = build(block, definition, unit == null ? 0f : unit.x, unit == null ? 0f : unit.y);
        else remove(drop);
        if(pendingPickup == id) pendingPickup = -1;
        if(drop == null){
            Log.warn("@ Pickup @ names a module this client does not know; asking the host for the loadouts", "[battle-royale]", id);
            requestLoadouts();
            return;
        }

        Fx.pickup.at(drop.x, drop.y);
        if(unit == null){
            Log.warn("@ Pickup @ names a unit this client does not have yet; asking the host for the loadouts", "[battle-royale]", id);
            requestLoadouts();
            return;
        }
        if(unit.dead) return;
        //the loadout is not part of the unit sync, so every peer mounts the module on its copy
        if(!drop.install(unit)){
            //the host's copy has it: this copy diverged, so it is rebuilt from the host's loadout
            Log.warn("@ The host installed @ on unit @ but this client could not; asking the host for the loadouts",
                "[battle-royale]", drop.name(), unit.id);
            requestLoadouts();
        }
        //the host's install is the one that counts, so the pilot hears about it either way
        if(player != null && unit == player.unit()){
            toast(Core.bundle.format("module.drop.installed", drop.name()));
        }
    }

    /** Client side: the host refused a pickup; stop waiting and tell the player why. */
    public static void applyRefused(int id){
        if(authority() || pendingPickup != id) return;
        pendingPickup = -1;
        pendingTimer = 0f;

        DroppedModule drop = findById(id);
        Unit unit = player == null ? null : player.unit();
        //a drop that is gone was taken by someone else: the snapshot already removed it
        if(drop == null || unit == null || unit.dead) return;
        boolean fits = drop.canInstall(unit);
        //this copy accepts what the host refused: either distance or a loadout that diverged,
        //so the loadout is checked against the host's
        if(fits) requestLoadouts();
        toast(fits
            ? Core.bundle.get("module.drop.far")
            : Core.bundle.format("module.drop.invalid", drop.name(), drop.reason(unit)));
    }

    /** Client side: the host took a module off a unit and left it on the floor; mirror both. */
    public static void applyDropped(int id, @Nullable Unit unit, @Nullable Block block, int definition, float x, float y){
        if(authority()) return;

        DroppedModule drop = build(block, definition, x, y);
        if(drop == null) return;
        boolean own = unit != null && player != null && unit == player.unit();
        if(unit != null) removeModule(unit, drop);
        if(findById(id) == null){
            drop.id = id;
            drops.add(drop);
        }
        Fx.select.at(x, y);
        if(own) toast(Core.bundle.format("module.drop.dropped", drop.name()));
    }

    /** Removes the module a drop stands for from a unit. @return true when the unit carried it. */
    private static boolean removeModule(Unit unit, DroppedModule module){
        if(module.block != null){
            if(unit.supportMounts != null){
                for(SupportMount mount : unit.supportMounts){
                    if(mount != null && mount.block == module.block) return unit.removeSupportMount(mount);
                }
            }
            if(unit.wallMounts != null){
                for(WallMount mount : unit.wallMounts){
                    if(mount != null && mount.block == module.block) return unit.removeWallMount(mount);
                }
            }
        }
        if(unit.mounts == null) return false;
        for(WeaponMount mount : unit.mounts){
            if(mount == null || mount.weapon == null) continue;
            DroppedModule same = DroppedModule.fromWeapon(mount.weapon, unit.x, unit.y);
            if(same != null && same.block == module.block && same.definition == module.definition){
                return unit.removeWeapon(mount.weapon);
            }
        }
        return false;
    }

    // ── loadout replication ─────────────────────────────────────────────────

    /** Least gap between two loadout requests of this client, in milliseconds. */
    private static final long loadoutRequestGap = 2000L;
    private static long lastLoadoutRequest;
    /** Client side: per unit id, the host loadout whose rebuild last failed here. */
    private static final IntMap<String> failedLoadouts = new IntMap<>();

    /**
     * @return what is mounted on a unit, in mount order: {@code kind,a,b,slot;} per module.
     * {@code t} turret block, {@code d} native weapon definition, {@code g} combined module
     * (group index, mask of the tiers switched on), {@code p} wall plate, {@code s} support
     * block (anchor).
     */
    public static String loadout(@Nullable Unit unit){
        return loadout(unit, true);
    }

    /**
     * @param exact false writes 0 as the active tier of combined modules: that is the pilot's
     * own switch, so it never makes two copies of the same loadout look different
     */
    static String loadout(@Nullable Unit unit, boolean exact){
        StringBuilder out = new StringBuilder();
        if(unit == null) return "";
        if(unit.mounts != null){
            ObjectSet<GroupedWeaponMount> written = new ObjectSet<>();
            for(WeaponMount mount : unit.mounts){
                if(mount == null || mount.weapon == null || !mount.weapon.removable) continue;
                Weapon weapon = mount.weapon;
                if(weapon.groupKey != null){
                    //a combined module is written once, at the first of its tier copies
                    GroupedWeaponMount group = groupOf(unit, mount);
                    if(group == null || !written.add(group)) continue;
                    int index = WeaponModules.groups().indexOf(group.group, true);
                    if(index >= 0) entry(out, 'g', index, exact ? activeMask(group) : 0, group.slot);
                }else if(weapon instanceof TurretWeapon turret){
                    if(turret.turret != null) entry(out, 't', turret.turret.id, -1, weapon.slotIndex);
                }else{
                    DroppedModule module = DroppedModule.fromWeapon(weapon, 0f, 0f);
                    int definition = module == null ? -1 : definitionIndex(module);
                    if(definition >= 0) entry(out, 'd', definition, -1, weapon.slotIndex);
                }
            }
        }
        if(unit.wallMounts != null){
            for(WallMount mount : unit.wallMounts){
                if(mount != null && mount.block != null) entry(out, 'p', mount.block.id, -1, mount.slotIndex);
            }
        }
        if(unit.supportMounts != null){
            for(SupportMount mount : unit.supportMounts){
                if(mount != null && mount.block != null) entry(out, 's', mount.block.id, -1, mount.anchorIndex);
            }
        }
        return out.toString();
    }

    private static void entry(StringBuilder out, char kind, int a, int b, int slot){
        out.append(kind).append(',').append(a).append(',').append(b).append(',').append(slot).append(';');
    }

    private static @Nullable GroupedWeaponMount groupOf(Unit unit, WeaponMount mount){
        if(unit.groupedMounts == null) return null;
        for(GroupedWeaponMount group : unit.groupedMounts){
            if(group == null) continue;
            for(WeaponMount tier : group.tiers){
                if(tier == mount) return group;
            }
        }
        return null;
    }

    /** @return the tiers switched on, bit {@code tier - 1} per tier; 0 when none is. */
    static int activeMask(GroupedWeaponMount group){
        int mask = 0;
        for(int i = 0; i < group.active.length; i++){
            if(group.active[i] && group.tiers[i] != null) mask |= 1 << i;
        }
        return mask;
    }

    /** Switches a combined module's tiers to a mask from {@link #activeMask}; an empty mask changes nothing. */
    private static void applyMask(GroupedWeaponMount group, int mask){
        boolean any = false;
        for(int i = 0; i < group.active.length; i++){
            if(group.tiers[i] != null && (mask & (1 << i)) != 0) any = true;
        }
        //the tier menu never leaves a combined module with every tier off
        if(!any) return;
        for(int i = 0; i < group.active.length; i++){
            group.active[i] = group.tiers[i] != null && (mask & (1 << i)) != 0;
        }
    }

    /** Client side: asks the host for every hull's loadout, at most once per {@link #loadoutRequestGap}. */
    private static void requestLoadouts(){
        if(authority() || !net.client()) return;
        long now = Time.millis();
        if(now - lastLoadoutRequest < loadoutRequestGap) return;
        lastLoadoutRequest = now;
        Call.requestLoadouts();
    }

    /** Host side: a client asked for the loadouts because its copy diverged. */
    public static void hostLoadouts(@Nullable Player player){
        if(!authority() || player == null || player.con == null || !BattleRoyaleMode.active()) return;
        pushLoadouts(player);
    }

    /** Host side: sends the loadout of every hull to one player, or to every client when null. */
    private static void pushLoadouts(@Nullable Player target){
        if(!net.server() || !BattleRoyaleMode.active()) return;
        for(Unit unit : Groups.unit){
            if(unit == null || unit.dead || unit.type != BattleRoyaleMode.hull()) continue;
            String data = loadout(unit);
            if(target == null) Call.syncLoadout(unit, data);
            else if(target.con != null) Call.syncLoadout(target.con, unit, data);
        }
    }

    /**
     * Client side: the host's loadout for one unit. A copy that already matches is left alone;
     * one that diverged loses every runtime module and mounts the host's, in the host's order and
     * slots, so the mount indices the unit sync uses line up again.
     */
    public static void applyLoadout(@Nullable Unit unit, @Nullable String data){
        if(authority() || unit == null || unit.dead || data == null) return;

        Seq<int[]> entries = new Seq<>();
        StringBuilder normalized = new StringBuilder();
        try{
            for(String entry : data.split(";")){
                if(entry.isEmpty()) continue;
                String[] fields = entry.split(",");
                if(fields.length < 4 || fields[0].length() != 1) continue;
                char kind = fields[0].charAt(0);
                int a = Integer.parseInt(fields[1]), b = Integer.parseInt(fields[2]), slot = Integer.parseInt(fields[3]);
                entries.add(new int[]{kind, a, b, slot});
                entry(normalized, kind, a, kind == 'g' ? 0 : b, slot);
            }
        }catch(Throwable e){
            Log.err("@ Failed to read the loadout of unit @: @", "[battle-royale]", unit.id, e.getMessage());
            return;
        }
        if(normalized.toString().equals(loadout(unit, false))){
            failedLoadouts.remove(unit.id);
            return;
        }
        //this exact host loadout already failed to rebuild here: rebuilding it again every push
        //would only keep resetting reload, aim and the pilot's switches without converging
        if(data.equals(failedLoadouts.get(unit.id))) return;

        Log.warn("@ Loadout of unit @ diverged from the host; rebuilding it", "[battle-royale]", unit.id);
        clearLoadout(unit);
        //plates first, then supports on their anchors, then weapons: the slot and anchor checks
        //of plates and supports look at what is already mounted, while a weapon placed in its
        //exact slot does not, so this order rebuilds what the host accepted in any order.
        //Weapons keep their relative order, which is what lines the mount indices up.
        boolean failed = false;
        for(char pass : new char[]{'p', 's', 'w'}){
            for(int[] entry : entries){
                char kind = (char)entry[0];
                boolean weapon = kind != 'p' && kind != 's';
                if(pass == 'w' ? !weapon : kind != pass) continue;
                if(!installEntry(unit, kind, entry[1], entry[2], entry[3])){
                    failed = true;
                    Log.warn("@ Could not rebuild module @ of unit @", "[battle-royale]", kind + "," + entry[1], unit.id);
                }
            }
        }
        if(failed) failedLoadouts.put(unit.id, data);
        else failedLoadouts.remove(unit.id);
    }

    // ── pilot switches ──────────────────────────────────────────────────────

    /** Ticks between two sends of an unchanged pilot state, as a safety net for a lost packet. */
    private static final float pilotStateInterval = 5f * 60f;
    private static String lastPilotState = "";
    private static float pilotStateTimer;

    /**
     * @return the pilot's own module switches on a hull: {@code mounts:flags:groups}, where
     * {@code flags} has one digit per weapon mount in mount order (bit 0 switched off, bit 1
     * aims by itself) and {@code groups} is {@code slot,mask;} per combined module. These are
     * local choices (selection, tier menu, aim mode) that the host, which deals the damage,
     * would otherwise never see.
     */
    public static String pilotState(Unit unit){
        StringBuilder out = new StringBuilder();
        out.append(unit.mounts.length).append(':');
        for(WeaponMount mount : unit.mounts){
            int flags = (unit.disarmedModules.contains(mount.weapon) ? 1 : 0)
                | (unit.autoAimModules.contains(mount.weapon) ? 2 : 0);
            out.append((char)('0' + flags));
        }
        out.append(':');
        for(GroupedWeaponMount group : unit.groupedMounts){
            if(group != null) out.append(group.slot).append(',').append(activeMask(group)).append(';');
        }
        return out.toString();
    }

    /** Client side: sends the local pilot's switches to the host when they change. */
    private static void updatePilotState(){
        if(!net.client() || player == null) return;
        Unit unit = player.unit();
        if(unit == null || unit.dead || unit.type != BattleRoyaleMode.hull()) return;

        String state = pilotState(unit);
        String key = unit.id + "/" + state;
        pilotStateTimer -= Time.delta;
        if(key.equals(lastPilotState) && pilotStateTimer > 0f) return;
        lastPilotState = key;
        pilotStateTimer = pilotStateInterval;
        Call.modulePilotState(state);
    }

    /** Host side: a client's switches for its own hull. */
    public static void hostPilotState(@Nullable Player player, @Nullable String state){
        if(!authority() || player == null || state == null || !BattleRoyaleMode.active()) return;
        Unit unit = player.unit();
        if(unit == null || unit.dead || unit.type != BattleRoyaleMode.hull()) return;
        applyPilotState(unit, state);
    }

    /**
     * Applies switches from {@link #pilotState} to a hull. A state written for a different set
     * of mounts is ignored: the loadout sync has to line the two copies up first.
     *
     * @return whether the state was applied
     */
    public static boolean applyPilotState(Unit unit, String state){
        String[] parts = state.split(":", -1);
        if(parts.length != 3) return false;
        int count;
        try{
            count = Integer.parseInt(parts[0]);
        }catch(NumberFormatException e){
            return false;
        }
        if(count != unit.mounts.length || parts[1].length() != count) return false;
        for(int i = 0; i < count; i++){
            int flags = parts[1].charAt(i) - '0';
            if(flags < 0 || flags > 3) return false;
        }

        unit.disarmedModules.clear();
        unit.autoAimModules.clear();
        Weapon selected = null;
        boolean anyOff = false;
        for(int i = 0; i < count; i++){
            int flags = parts[1].charAt(i) - '0';
            Weapon weapon = unit.mounts[i].weapon;
            //only the hull's dorsal modules can be switched off, as selectModule() does
            if((flags & 1) != 0 && weapon.isTurretMount()){
                unit.disarmedModules.add(weapon);
                anyOff = true;
            }else if(selected == null && weapon.isTurretMount()){
                selected = weapon;
            }
            if((flags & 2) != 0) unit.autoAimModules.add(weapon);
        }
        unit.selectedModule = anyOff ? selected : null;

        for(String entry : parts[2].split(";")){
            if(entry.isEmpty()) continue;
            String[] fields = entry.split(",");
            if(fields.length != 2) continue;
            int slot, mask;
            try{
                slot = Integer.parseInt(fields[0]);
                mask = Integer.parseInt(fields[1]);
            }catch(NumberFormatException e){
                continue;
            }
            for(GroupedWeaponMount group : unit.groupedMounts){
                if(group != null && group.slot == slot) applyMask(group, mask);
            }
        }
        return true;
    }

    /** Takes every runtime module off a unit; native weapons stay. */
    private static void clearLoadout(Unit unit){
        if(unit.groupedMounts != null){
            for(GroupedWeaponMount group : unit.groupedMounts.clone()) unit.removeGroup(group);
        }
        if(unit.mounts != null){
            for(WeaponMount mount : unit.mounts.clone()){
                if(mount != null && mount.weapon != null && mount.weapon.removable) unit.removeWeapon(mount.weapon);
            }
        }
        if(unit.wallMounts != null){
            for(WallMount mount : unit.wallMounts.clone()) unit.removeWallMount(mount);
        }
        if(unit.supportMounts != null){
            for(SupportMount mount : unit.supportMounts.clone()) unit.removeSupportMount(mount);
        }
    }

    private static boolean installEntry(Unit unit, char kind, int a, int b, int slot){
        switch(kind){
            case 'g' -> {
                Seq<WeaponModules.Group> groups = WeaponModules.groups();
                if(a < 0 || a >= groups.size) return false;
                GroupedWeaponMount group = unit.mountGroupAt(groups.get(a), slot);
                if(group != null) applyMask(group, b);
                return group != null;
            }
            case 'd' -> {
                Seq<WeaponModules.Definition> all = WeaponModules.all();
                return a >= 0 && a < all.size && unit.mountWeaponModule(all.get(a), slot) != null;
            }
            case 't' -> {
                return content.block(a) instanceof orbital.world.blocks.defense.turrets.Turret turret
                    && unit.mountTurret(turret, slot) != null;
            }
            case 'p' -> {
                Block block = content.block(a);
                return block != null && unit.mountWallAt(block, slot) != null;
            }
            case 's' -> {
                Block block = content.block(a);
                //the host's anchor; the first free one only when that anchor is refused here
                return block != null && (unit.mountSupportAt(block, slot) != null || unit.mountSupport(block) != null);
            }
            default -> {
                return false;
            }
        }
    }

    /** @return the drop with that id, or null. */
    public static @Nullable DroppedModule findById(int id){
        for(DroppedModule drop : drops){
            if(drop.id == id) return drop;
        }
        return null;
    }

    /**
     * Picks a module up.
     *
     * <p>The host installs it right away and broadcasts the pickup. A client only asks the host:
     * the drop leaves the floor and the module reaches the hull when the host's
     * {@link BattleRoyaleLootNet#lootPicked} arrives.</p>
     */
    public static boolean pickup(Unit unit, DroppedModule drop){
        if(drop == null || unit == null) return false;

        if(authority()){
            if(!drop.install(unit)) return false;
            remove(drop);
            Fx.pickup.at(drop.x, drop.y);
            Call.lootPicked(drop.id, unit, drop.block, definitionIndex(drop));
            toast(Core.bundle.format("module.drop.installed", drop.name()));
            return true;
        }

        //one request in flight: repeated taps while waiting for the host send nothing
        if(pendingPickup == drop.id) return true;
        pendingPickup = drop.id;
        pendingTimer = 0f;
        Call.requestPickup(drop.id);
        return true;
    }

    /** @return the drop the client asked for, kept while the host has not answered yet. */
    private static @Nullable DroppedModule pendingDrop(){
        return pendingPickup < 0 ? null : findById(pendingPickup);
    }

    /** Gives up on a pickup the host never confirmed. */
    private static void updatePendingPickup(){
        if(pendingPickup < 0) return;
        pendingTimer += Time.delta;
        if(pendingTimer < pickupTimeout) return;

        DroppedModule drop = pendingDrop();
        pendingPickup = -1;
        pendingTimer = 0f;
        if(drop != null){
            toast(Core.bundle.format("module.drop.invalid", drop.name(), ""));
        }
    }

    private static void toast(String text){
        if(ui != null) ui.showInfoToast(text, 3f);
    }
}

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
 * it asks the host, which answers with a new snapshot. Without this rule each client generated
 * its own loot and every player saw a different match.</p>
 */
public final class BattleRoyaleLoot{
    /** One new module appears every 30 seconds of match time, anywhere on the sector. */
    private static final float periodicInterval = 30f;
    /** How often the host pushes the loot snapshot to the clients. */
    private static final float syncInterval = 1f;
    /** How long a client waits for the host to confirm a pickup before giving up. */
    private static final float pickupTimeout = 4f;
    /** Fresh sequence per match: initial loot is no longer identical on every run. */
    private static Rand random = new Rand(1);
    private static float spawnTimer = periodicInterval;
    private static float syncTimer = syncInterval;
    /** The loot changed and the clients need a new snapshot. */
    private static boolean dirty = true;
    /** The pickup a client asked the host for and is still waiting for. */
    private static int pendingPickup = -1;
    private static @Nullable Unit pendingUnit;
    private static float pendingTimer;
    /** World units a unit must be within to install a clicked module. */
    public static final float pickupRange = 32f;

    /** Every region gets one repair, one boost, one weapon and one rotating extra category. */
    private static final ModuleDropKind[][] pattern = {
        {ModuleDropKind.repair, ModuleDropKind.overdrive, ModuleDropKind.weapon, ModuleDropKind.weapon},
        {ModuleDropKind.repair, ModuleDropKind.force, ModuleDropKind.weapon, ModuleDropKind.unitRepair},
        {ModuleDropKind.repair, ModuleDropKind.overdrive, ModuleDropKind.weapon, ModuleDropKind.tractor},
        {ModuleDropKind.repair, ModuleDropKind.force, ModuleDropKind.weapon, ModuleDropKind.pointDefense},
        {ModuleDropKind.repair, ModuleDropKind.overdrive, ModuleDropKind.weapon, ModuleDropKind.liquid},
        {ModuleDropKind.repair, ModuleDropKind.force, ModuleDropKind.weapon, ModuleDropKind.transport},
        {ModuleDropKind.repair, ModuleDropKind.overdrive, ModuleDropKind.weapon, ModuleDropKind.armor},
        {ModuleDropKind.repair, ModuleDropKind.force, ModuleDropKind.weapon, ModuleDropKind.mining},
    };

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
        spawnTimer = periodicInterval;
        syncTimer = syncInterval;
        dirty = true;
        pendingPickup = -1;
        pendingUnit = null;
        pendingTimer = 0f;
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
        return switch(kind){
            case weapon -> createWeapon(rand, x, y);
            default -> DroppedModule.fromBlock(blockFor(kind, rand), x, y);
        };
    }

    /**
     * Drops one random module on a random free tile anywhere in the sector. Called every 30
     * seconds of match time by {@link #update()}.
     */
    public static void spawnRandomOne(){
        if(!BattleRoyaleMode.active() || world.tiles == null) return;
        ModuleDropKind[] kinds = ModuleDropKind.values();

        for(int attempt = 0; attempt < 40; attempt++){
            int tx = random.random(1, world.width() - 1);
            int ty = random.random(1, world.height() - 1);
            Tile tile = world.tile(tx, ty);
            if(tile == null || tile.block() != Blocks.air || tile.floor().isLiquid) continue;

            float x = tx * tilesize, y = ty * tilesize;
            DroppedModule drop = createAt(kinds[random.random(kinds.length - 1)], x, y, random);
            if(drop == null) continue;
            drop.id = nextId++;
            drops.add(drop);
            Fx.spawn.at(x, y);
            return;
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

    /** Removes a mounted module from its unit and leaves it on the floor at the unit's position. */
    public static void dropSupport(Unit unit, SupportMount mount){
        if(unit == null || mount == null || !unit.removeSupportMount(mount)) return;
        leave(DroppedModule.fromSupport(mount, unit.x, unit.y));
    }

    /** Removes a wall plate from its unit and leaves it on the floor at the unit's position. */
    public static void dropWall(Unit unit, WallMount mount){
        if(unit == null || mount == null || !unit.removeWallMount(mount)) return;
        leave(DroppedModule.fromWall(mount, unit.x, unit.y));
    }

    /** Removes a weapon module from its unit and leaves it on the floor at the unit's position. */
    public static void dropWeapon(Unit unit, Weapon weapon){
        if(unit == null || weapon == null || !unit.removeWeapon(weapon)) return;
        leave(DroppedModule.fromWeapon(weapon, unit.x, unit.y));
    }

    private static void leave(@Nullable DroppedModule drop){
        if(drop == null) return;
        drop.id = nextId++;
        drops.add(drop);
        Fx.select.at(drop.x, drop.y);
        if(ui != null) ui.showInfoToast(Core.bundle.format("module.drop.dropped", drop.name()), 3f);
    }

    /** Per-frame upkeep: tooltip lifetime, periodic loot and AI collection. */
    public static void update(){
        if(!BattleRoyaleMode.active()) return;

        LootRenderer.tick();
        if(!BattleRoyaleMode.battleStarted() || player == null) return;

        if(!authority()){
            //a client only waits for the host to confirm the pickup it asked for
            updatePendingPickup();
            return;
        }

        spawnTimer -= Time.delta;
        if(spawnTimer <= 0f){
            spawnTimer = periodicInterval;
            spawnRandomOne();
        }
        collectForAi();
        pushSnapshot(false);
    }

    /** Lets the AI squads of the host pick modules off the floor. */
    private static void collectForAi(){
        if(drops.isEmpty()) return;

        for(Team team : BattleRoyaleMode.teams()){
            if(team == player.team()) continue;
            Teams.TeamData data = team.data();
            if(data == null || data.units == null) continue;

            for(Unit unit : data.units){
                if(unit == null || unit.dead) continue;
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
                    aiCooldown.put(unit, 7f + Mathf.random(3f));
                }else{
                    aiCooldown.put(unit, 2f);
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
     * Sends the current loot to the clients.
     *
     * @param force send right away instead of waiting for the sync interval
     */
    private static void pushSnapshot(boolean force){
        if(!net.server()) return;

        syncTimer -= Time.delta;
        if(!force && !dirty && syncTimer > 0f) return;
        if(!force && syncTimer > 0f) return;

        syncTimer = syncInterval;
        dirty = false;
        Call.syncLoot(snapshot());
    }

    /** @return the loot serialized for the clients. */
    public static String snapshot(){
        Jval array = Jval.newArray();
        for(DroppedModule drop : drops){
            Jval item = Jval.newArray();
            item.add(drop.id);
            item.add(drop.kind.ordinal());
            item.add(drop.block != null ? drop.block.name : "");
            item.add(drop.definition != null ? definitionIndex(drop.definition) : -1);
            item.add(drop.x);
            item.add(drop.y);
            array.add(item);
        }
        return array.toString();
    }

    /** Rebuilds the loot from a snapshot sent by the host. */
    public static void applySnapshot(String data){
        if(data == null || data.isEmpty()) return;

        Seq<DroppedModule> rebuilt = new Seq<>();
        try{
            Jval array = Jval.read(data);
            if(!array.isArray()) return;
            for(Jval item : array.asArray()){
                int id = item.asArray().get(0).asInt();
                String blockName = item.asArray().get(2).asString();
                int definition = item.asArray().get(3).asInt();
                float x = item.asArray().get(4).asFloat();
                float y = item.asArray().get(5).asFloat();

                DroppedModule drop = null;
                if(definition >= 0){
                    Seq<WeaponModules.Definition> all = WeaponModules.all();
                    if(definition < all.size) drop = DroppedModule.fromDefinition(all.get(definition), x, y);
                }else if(!blockName.isEmpty()){
                    drop = DroppedModule.fromBlock(content.block(blockName), x, y);
                }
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
        confirmPendingPickup();
    }

    /** @return the index of a weapon module definition, or -1 when it is unknown. */
    private static int definitionIndex(WeaponModules.Definition definition){
        return WeaponModules.all().indexOf(definition, true);
    }

    /** Host side: a client asked for a module; the host removes it and answers with a snapshot. */
    public static void hostPickup(int id){
        if(!authority()) return;
        DroppedModule drop = findById(id);
        if(drop == null) return;
        remove(drop);
        dirty = true;
        pushSnapshot(true);
    }

    /** Host side: a client dropped a module off its hull; the host registers it. */
    public static void hostDrop(String data){
        if(!authority() || data == null || data.isEmpty()) return;

        try{
            Jval array = Jval.read(data);
            if(!array.isArray() || array.asArray().size < 5) return;
            String blockName = array.asArray().get(0).asString();
            int definition = array.asArray().get(1).asInt();
            float x = array.asArray().get(2).asFloat();
            float y = array.asArray().get(3).asFloat();

            DroppedModule drop = null;
            if(definition >= 0){
                Seq<WeaponModules.Definition> all = WeaponModules.all();
                if(definition < all.size) drop = DroppedModule.fromDefinition(all.get(definition), x, y);
            }else if(!blockName.isEmpty()){
                drop = DroppedModule.fromBlock(content.block(blockName), x, y);
            }
            if(drop == null) return;

            drop.id = nextId++;
            drops.add(drop);
            dirty = true;
            pushSnapshot(true);
        }catch(Throwable e){
            Log.err("@ Failed to read the dropped module: @", "[battle-royale]", e.getMessage());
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
     * <p>The host installs it right away. A client asks the host and installs it when the host
     * confirms with a snapshot that no longer contains the module.</p>
     */
    public static boolean pickup(Unit unit, DroppedModule drop){
        if(drop == null || unit == null) return false;

        if(authority()){
            if(!drop.install(unit)) return false;
            remove(drop);
            Fx.pickup.at(drop.x, drop.y);
            dirty = true;
            toast(Core.bundle.format("module.drop.installed", drop.name()));
            return true;
        }

        pendingPickup = drop.id;
        pendingUnit = unit;
        pendingTimer = 0f;
        Call.requestPickup(drop.id);
        return true;
    }

    /** Installs the module the client asked for once the host confirms it. */
    private static void confirmPendingPickup(){
        if(pendingPickup < 0) return;
        if(findById(pendingPickup) != null) return;

        DroppedModule drop = pendingDrop();
        Unit unit = pendingUnit;
        pendingPickup = -1;
        pendingUnit = null;
        if(drop != null && unit != null && !unit.dead){
            drop.install(unit);
            Fx.pickup.at(drop.x, drop.y);
            toast(Core.bundle.format("module.drop.installed", drop.name()));
        }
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
        pendingUnit = null;
        pendingTimer = 0f;
        if(drop != null){
            toast(Core.bundle.format("module.drop.invalid", drop.name(), ""));
        }
    }

    private static void toast(String text){
        if(ui != null) ui.showInfoToast(text, 3f);
    }
}

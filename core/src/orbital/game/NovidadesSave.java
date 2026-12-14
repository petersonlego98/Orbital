package orbital.game;

import arc.Core;
import arc.Events;
import arc.files.Fi;
import arc.graphics.Color;
import arc.util.Log;
import arc.util.serialization.Jval;
import orbital.core.Version;
import orbital.entities.units.SupportMount;
import orbital.entities.units.WallMount;
import orbital.entities.units.WeaponMount;
import orbital.gen.Unit;
import orbital.type.TurretWeapon;
import orbital.type.UnitType;
import orbital.world.Block;
import orbital.world.blocks.defense.turrets.Turret;

import java.nio.charset.StandardCharsets;

import static orbital.Vars.*;

/**
 * Persistent configuration of the "Novidades" module-test session.
 *
 * <p>The sandbox keeps its disposable map (terrain, cores and enemy buildings are regenerated on
 * every visit). What is saved is the part the player actually configures: the air hull, the dorsal
 * modules, the wave phase and the armed test tools.</p>
 *
 * <p>The file lives outside {@code saveDirectory} so it never shows up as a campaign save slot and
 * never mixes with the campaign snapshot. Only the Play Games cloud save carries it.</p>
 *
 * <p><b>Surviving updates.</b> The stored format carries a version marker ({@link #version}) and
 * is read through {@link #migrate}, so a configuration written by an older build is upgraded
 * instead of dropped. A configuration written by a <i>newer</i> build is never applied and never
 * uploaded: this build cannot know what it means, and pushing it to the cloud would break the
 * other devices. The last known good configuration is kept as a backup, so a truncated or
 * corrupted file never costs the player the session.</p>
 */
public final class NovidadesSave{
    private static final String TAG = "[Novidades]";

    /** Current format of the stored configuration. Bump it when the stored fields change. */
    public static final int version = 2;
    /** The first format had no version marker at all. */
    private static final int legacyVersion = 1;

    private NovidadesSave(){
    }

    public static Fi file(){
        return Core.settings.getDataDirectory().child("novidades").child("session.json");
    }

    /** The last configuration known to be good, kept so a broken file never costs the session. */
    public static Fi backupFile(){
        return Core.settings.getDataDirectory().child("novidades").child("session.json.bak");
    }

    /** A configuration this build cannot use, kept aside instead of being thrown away. */
    public static Fi rejectedFile(){
        return Core.settings.getDataDirectory().child("novidades").child("session.json.rejected");
    }

    public static boolean exists(){
        return file().exists() || backupFile().exists();
    }

    /** @return the newest write time among the configuration and its backup. */
    public static long lastModified(){
        return Math.max(file().lastModified(), backupFile().lastModified());
    }

    /**
     * @return the raw bytes of a local configuration this build can use, or null. A file written
     * by a newer build is refused: uploading it would break the older devices.
     */
    public static byte[] read(){
        for(Fi file : new Fi[]{file(), backupFile()}){
            byte[] data = rawBytes(file);
            if(data == null) continue;
            Jval parsed = parse(data);
            if(parsed == null) continue;
            int stored = versionOf(parsed);
            if(stored > version){
                Log.warn("@ Configuration is from a newer build (v@), not using it", TAG, stored);
                continue;
            }
            return data;
        }
        return null;
    }

    /**
     * Writes a configuration that came from somewhere else, such as the Play Games cloud save.
     * The payload is validated as JSON before it replaces the local file, so a broken download
     * can never destroy a working configuration.
     *
     * <p>It does not fire {@link EventType.NovidadesSavedEvent}: the event means "the player
     * changed the session and it must be uploaded", and echoing a download back to the cloud
     * would only create noise.</p>
     *
     * @return whether the file was written.
     */
    public static boolean write(byte[] data){
        if(data == null || data.length == 0) return false;

        Jval parsed = parse(data);
        if(parsed == null){
            Log.err("@ Invalid Novidades configuration, not writing", TAG);
            return false;
        }

        int stored = versionOf(parsed);
        if(stored > version){
            //from a newer build: keep it aside instead of overwriting a usable configuration
            keepRejected(data);
            Log.err("@ Configuration is from a newer build (v@), keeping the local one", TAG, stored);
            return false;
        }

        if(!store(data)) return false;
        if(TestNewFeaturesMode.active()){
            //the running session keeps the configuration it was started with: the file written
            //here is replaced by the session when it ends.
            Log.info("@ Configuration arrived during a running session; the session keeps its own state", TAG);
        }
        return true;
    }

    /** Writes the current session configuration and notifies the cloud-save hook. */
    public static void save(){
        if(!TestNewFeaturesMode.active()) return;

        //A session without a hull cannot be restored: keeping the last good configuration is
        //better than replacing it with something that no longer applies.
        if(TestNewFeaturesMode.selectedType == null){
            Log.warn("@ Session without a hull, keeping the previous configuration", TAG);
            return;
        }

        Jval data = Jval.newObject();
        data.put("version", version);
        data.put("build", Version.build);
        data.put("hull", TestNewFeaturesMode.selectedType.name);
        data.put("waves", WaveSetup.wavesStarted);
        data.put("wave", state.wave);
        data.put("enemyBlock", blockName(EnemyBuildTool.enemyBlock));
        data.put("playerBuildBlock", blockName(EnemyBuildTool.playerBuildBlock));
        data.put("enemyRemoving", EnemyBuildTool.enemyRemoving);
        data.put("enemyTeam", EnemyBuildTool.enemyTeam == null ? 0 : EnemyBuildTool.enemyTeam.id);
        data.put("tint", WallMount.sessionTint == null ? -1 : WallMount.sessionTint.rgba());

        Jval turrets = Jval.newArray();
        Jval supports = Jval.newArray();
        Jval walls = Jval.newArray();
        Unit unit = TestNewFeaturesMode.playerUnit();
        if(unit != null){
            for(WeaponMount mount : unit.mounts){
                if(mount.weapon instanceof TurretWeapon weapon && weapon.removable){
                    Jval entry = Jval.newObject();
                    entry.put("name", weapon.turret.name);
                    entry.put("slot", weapon.slotIndex);
                    turrets.add(entry);
                }
            }
            if(unit.supportMounts != null){
                for(SupportMount mount : unit.supportMounts){
                    if(mount != null && mount.block != null) supports.add(mount.block.name);
                }
            }
            if(unit.wallMounts != null){
                for(WallMount mount : unit.wallMounts){
                    if(mount == null || mount.block == null) continue;
                    Jval entry = Jval.newObject();
                    entry.put("name", mount.block.name);
                    entry.put("slot", mount.slotIndex);
                    walls.add(entry);
                }
            }
        }
        data.put("turrets", turrets);
        data.put("supports", supports);
        data.put("walls", walls);

        byte[] bytes = data.toString().getBytes(StandardCharsets.UTF_8);
        if(store(bytes)) Events.fire(new EventType.NovidadesSavedEvent());
    }

    /**
     * @return the stored configuration upgraded to the current format, or null when there is
     * none this build can use. An older configuration is migrated and written back, so the next
     * build reads it directly.
     */
    public static Jval configuration(){
        Jval data = load();
        if(data == null) return null;

        int stored = versionOf(data);
        if(stored < version){
            migrate(data, stored);
            //write the upgraded configuration back, so the next build reads it directly
            store(data.toString().getBytes(StandardCharsets.UTF_8));
            Log.info("@ Upgraded Novidades configuration from v@ to v@", TAG, stored, version);
        }
        return data;
    }

    /**
     * Reapplies a saved configuration to a freshly started Novidades session.
     *
     * @return whether the configuration was applied. False means the caller must fall back to a
     * fresh session: the file is missing, unreadable, or points to a hull that no longer exists.
     */
    public static boolean apply(){
        if(!TestNewFeaturesMode.active()) return false;

        Jval data = configuration();
        if(data == null) return false;

        try{
            UnitType hull = findUnit(data.getString("hull", ""));
            if(hull == null || !hull.flying){
                Log.warn("@ Stored hull @ does not exist anymore", TAG, data.getString("hull", ""));
                return false;
            }

            //Same top-left core position used by the normal starting hull.
            int quarter = TestNewFeaturesMode.mapSize / 2;
            float sx = (quarter / 2f) * tilesize, sy = (quarter / 2f) * tilesize;
            player.team(Team.sharded);
            Unit unit = hull.spawn(Team.sharded, sx, sy);
            player.unit(unit);
            player.set(unit);
            Core.camera.position.set(unit);

            mountAll(unit, data.get("turrets"), 0);
            mountAll(unit, data.get("walls"), 1);
            Jval supports = data.get("supports");
            if(supports != null && supports.isArray()){
                for(Jval entry : supports.asArray()){
                    Block block = findBlock(entry.asString());
                    if(block != null) unit.mountSupport(block);
                }
            }

            TestNewFeaturesMode.selectedType = hull;
            TestNewFeaturesMode.setupOpen = false;
            WaveSetup.wavesStarted = data.getBool("waves", false);
            EnemyBuildTool.enemyBlock = findBlock(data.getString("enemyBlock", ""));
            EnemyBuildTool.playerBuildBlock = findBlock(data.getString("playerBuildBlock", ""));
            EnemyBuildTool.enemyRemoving = data.getBool("enemyRemoving", false);
            EnemyBuildTool.enemyTeam = Team.get(data.getInt("enemyTeam", Team.crux.id));
            if(data.getInt("tint", -1) >= 0) WallMount.sessionTint = new Color().set(data.getInt("tint", -1));

            if(WaveSetup.wavesStarted){
                WaveSetup.configureWaveRules(state.rules);
                state.wave = data.getInt("wave", 1);
            }

            if(ui != null) ui.showInfo("@novidades.session.restored");
            Log.info("@ Restored saved Novidades hull @ (written by build @)", TAG, hull.name,
                data.getInt("build", 0));
            return true;
        }catch(Throwable e){
            Log.err("@ Could not restore Novidades session: @", TAG, e.getMessage());
            return false;
        }
    }

    /**
     * Brings an older configuration up to the current format. The stored fields did not change
     * between v1 and v2: v2 only adds the version marker. New migrations go here, one per
     * version, so an old configuration is upgraded instead of dropped.
     */
    private static void migrate(Jval data, int from){
        if(from < 2){
            data.put("version", version);
        }
    }

    /** @return the stored configuration, main file first and the backup as a fallback. */
    private static Jval load(){
        for(Fi file : new Fi[]{file(), backupFile()}){
            byte[] data = rawBytes(file);
            if(data == null) continue;
            Jval parsed = parse(data);
            if(parsed == null){
                Log.warn("@ Novidades configuration is broken, trying the backup", TAG);
                continue;
            }
            int stored = versionOf(parsed);
            if(stored > version){
                Log.warn("@ Novidades configuration is from a newer build (v@), trying the backup", TAG, stored);
                continue;
            }
            return parsed;
        }
        return null;
    }

    /** Replaces the local configuration, keeping the previous one as a backup. */
    private static boolean store(byte[] data){
        try{
            Fi file = file();
            file.parent().mkdirs();
            byte[] previous = rawBytes(file);
            //backup first: a crash while writing the main file then leaves a whole backup for load()
            if(previous != null && parse(previous) != null) backupFile().writeBytes(previous);
            file.writeBytes(data);
            Log.info("@ Wrote Novidades configuration (@ bytes)", TAG, data.length);
            return true;
        }catch(Throwable e){
            Log.err("@ Could not write Novidades configuration: @", TAG, e.getMessage());
            return false;
        }
    }

    /** Keeps a configuration this build cannot use, so nothing is lost. */
    private static void keepRejected(byte[] data){
        try{
            Fi file = rejectedFile();
            file.parent().mkdirs();
            file.writeBytes(data);
        }catch(Throwable e){
            Log.err("@ Could not keep the rejected configuration: @", TAG, e.getMessage());
        }
    }

    /** kind 0 = turret slots, kind 1 = wall slots. */
    private static void mountAll(Unit unit, Jval entries, int kind){
        if(entries == null || !entries.isArray()) return;
        for(Jval entry : entries.asArray()){
            Block block = findBlock(entry.getString("name", ""));
            if(block == null){
                //the block is gone from the game: the rest of the configuration still applies
                Log.warn("@ Saved @ @ does not exist anymore", TAG, kind == 0 ? "turret" : "wall",
                    entry.getString("name", ""));
                continue;
            }
            int slot = entry.getInt("slot", -1);
            if(block instanceof Turret turret && kind == 0) unit.mountTurret(turret, slot);
            else if(kind == 1) unit.mountWallAt(block, slot);
        }
    }

    private static byte[] rawBytes(Fi file){
        try{
            if(file == null || !file.exists()) return null;
            return file.readBytes();
        }catch(Throwable e){
            return null;
        }
    }

    private static Jval parse(byte[] data){
        try{
            Jval parsed = Jval.read(new String(data, StandardCharsets.UTF_8));
            return parsed == null || !parsed.isObject() ? null : parsed;
        }catch(Throwable e){
            return null;
        }
    }

    private static int versionOf(Jval data){
        if(data == null || !data.isObject()) return legacyVersion;
        try{
            return data.getInt("version", legacyVersion);
        }catch(Throwable e){
            return legacyVersion;
        }
    }

    private static String blockName(Block block){
        return block == null ? "" : block.name;
    }

    private static Block findBlock(String name){
        if(name == null || name.isEmpty()) return null;
        for(Block block : content.blocks()){
            if(name.equals(block.name)) return block;
        }
        return null;
    }

    private static UnitType findUnit(String name){
        if(name == null || name.isEmpty()) return null;
        for(UnitType type : content.units()){
            if(name.equals(type.name)) return type;
        }
        return null;
    }
}

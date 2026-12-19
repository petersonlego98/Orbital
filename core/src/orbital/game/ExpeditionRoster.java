package orbital.game;

import arc.*;
import arc.math.*;
import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.type.*;

import static orbital.Vars.*;

/**
 * Aerial units chosen for the Gier expedition. Each selected unit type travels once; its
 * snapshot preserves every installed module (turrets, supports, wall plates and supplies)
 * through {@link UnitModulesSave} and materializes the copies near the expedition core.
 */
public final class ExpeditionRoster{
    public static final class Entry{
        public final UnitType type;
        public int count;
        public final @Nullable Unit sample;

        Entry(UnitType type, Unit sample){
            this.type = type;
            this.sample = sample;
            this.count = 1;
        }
    }

    private static final class Snapshot{
        final UnitType type;
        final @Nullable Jval modules;
        final float healthRatio, shield;

        Snapshot(UnitType type, @Nullable Jval modules, float healthRatio, float shield){
            this.type = type;
            this.modules = modules;
            this.healthRatio = healthRatio;
            this.shield = shield;
        }
    }

    private static final Seq<Snapshot> pending = new Seq<>();
    private static boolean prepared, initialized;

    private ExpeditionRoster(){}

    public static void init(){
        if(initialized) return;
        initialized = true;
        Events.on(WorldLoadEvent.class, e -> onWorldLoad());
    }

    /** @return one entry per aerial type currently built and available in the sector. */
    public static Seq<Entry> available(){
        Seq<Entry> out = new Seq<>();
        if(player == null || state == null || !state.isGame() || Groups.unit == null) return out;
        Team team = player.team();
        ObjectMap<UnitType, Entry> byType = new ObjectMap<>();
        for(Unit unit : Groups.unit){
            if(unit == null || unit.dead || !unit.isValid() || unit.team != team || unit.type == null || !unit.type.flying) continue;
            Entry entry = byType.get(unit.type);
            if(entry == null){
                entry = new Entry(unit.type, unit);
                byType.put(unit.type, entry);
                out.add(entry);
            }else{
                entry.count++;
            }
        }
        out.sort(Structs.comparingInt(e -> e.type.id));
        return out;
    }

    /** Captures the chosen unit types before entering Gier; at most one unit of each type. */
    public static void prepareEntry(Seq<UnitType> selected){
        init();
        pending.clear();
        if(player != null && state != null && state.isGame() && Groups.unit != null && selected != null && !selected.isEmpty()){
            Team team = player.team();
            ObjectSet<UnitType> wanted = new ObjectSet<>();
            for(UnitType type : selected) if(type != null) wanted.add(type);
            ObjectSet<UnitType> captured = new ObjectSet<>();
            for(Unit unit : Groups.unit){
                if(unit == null || unit.dead || !unit.isValid() || unit.team != team || unit.type == null || !unit.type.flying) continue;
                if(!wanted.contains(unit.type) || !captured.add(unit.type)) continue;
                pending.add(snapshot(unit));
            }
        }
        prepared = true;
    }

    /** @return whether a menu choice was already captured for the upcoming expedition entry. */
    public static boolean hasPreparedEntry(){
        return prepared;
    }

    public static void discardEntry(){
        pending.clear();
        prepared = false;
    }

    private static Snapshot snapshot(Unit unit){
        Jval modules = null;
        try{
            modules = UnitModulesSave.save(unit);
        }catch(Throwable e){
            Log.err("[expedition] Could not capture the modules of @", unit.type.name, e);
        }
        return new Snapshot(unit.type, modules,
            unit.maxHealth <= 0f ? 1f : unit.health / unit.maxHealth, unit.shield);
    }

    private static void onWorldLoad(){
        if(!prepared) return;
        Sector sector = state == null || state.rules == null ? null : state.rules.sector;
        if(sector == null || !ExpeditionClock.isExpedition(sector)) return;
        prepared = false;
        if(pending.isEmpty()) return;
        Seq<Snapshot> spawn = pending.copy();
        pending.clear();
        if(headless || Core.app == null){
            spawnAll(spawn);
        }else{
            Core.app.post(() -> spawnAll(spawn));
        }
    }

    private static void spawnAll(Seq<Snapshot> snapshots){
        if(state == null || !state.isGame() || !ExpeditionClock.inExpedition() || world == null) return;
        init();
        Team team = state.rules.defaultTeam;
        Building core = team == null ? null : team.core();
        float cx = core != null ? core.x : world.width() * tilesize / 2f;
        float cy = core != null ? core.y : world.height() * tilesize / 2f;
        for(int i = 0; i < snapshots.size; i++){
            Snapshot s = snapshots.get(i);
            float angle = (90f + i * 360f / Math.max(1, snapshots.size)) * Mathf.degRad;
            float radius = (7f + (i / 6) * 3f) * tilesize;
            Unit unit = s.type.spawn(team, cx + Mathf.cos(angle) * radius, cy + Mathf.sin(angle) * radius);
            if(unit == null) continue;
            unit.health = Mathf.clamp(s.healthRatio, 0.05f, 1f) * unit.maxHealth;
            unit.shield = Math.max(0f, s.shield);
            if(s.modules != null){
                try{
                    UnitModulesSave.load(unit, s.modules);
                }catch(Throwable e){
                    Log.err("[expedition] Could not restore the modules of @", s.type.name, e);
                }
            }
            unit.spawnedByCore(false);
        }
    }
}

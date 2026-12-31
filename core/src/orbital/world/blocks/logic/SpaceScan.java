package orbital.world.blocks.logic;

import arc.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.core.World;
import orbital.ctype.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.maps.generators.*;
import orbital.net.online.*;
import orbital.type.*;
import orbital.world.*;

import static orbital.Vars.*;

/**
 * What the micro-processor's space scan finds (see docs/ESCANEAMENTO_ESPACIAL.md): a real sector
 * of the current planet and data read from the game state, never a random draw.
 * The target is one of the nearest sectors the player has not captured yet and can land on
 * (when the map allows none, as on single-player Quatia where only the start sector is open, the
 * nearest uncaptured ones, reported as not landable); repeated scans rotate through them.
 * Values the game cannot know without loading the sector are reported as unknown.
 */
public final class SpaceScan{
    /** Repeated scans rotate through this many nearest candidates, so they vary but stay close. */
    public static final int nearestPool = 6;
    /** Result id of a finished scan that found no uncaptured sector the player can land on. */
    public static final int noTarget = -2;

    /** Resources of generated Quatia sectors; the generator is deterministic per sector, so this never goes stale. */
    private static final arc.struct.ObjectMap<String, Seq<UnlockableContent>> generated = new arc.struct.ObjectMap<>();

    private SpaceScan(){
    }

    /** @return adjacency steps from {@code origin} to every sector of its planet, indexed by sector id; -1 when not connected. */
    public static int[] hops(Sector origin){
        Seq<Sector> sectors = origin.planet.sectors;
        int[] dist = new int[sectors.size];
        java.util.Arrays.fill(dist, -1);
        if(origin.id < 0 || origin.id >= dist.length) return dist;

        int[] queue = new int[sectors.size];
        int head = 0, tail = 0;
        dist[origin.id] = 0;
        queue[tail++] = origin.id;
        while(head < tail){
            Sector sector = sectors.get(queue[head++]);
            for(var tile : sector.tile.tiles){
                Sector next = origin.planet.getSector(tile);
                if(next != null && next.id >= 0 && next.id < dist.length && dist[next.id] < 0){
                    dist[next.id] = dist[sector.id] + 1;
                    queue[tail++] = next.id;
                }
            }
        }
        return dist;
    }

    /**
     * @return whether the star map would let the player land on {@code sector} (the rules of
     * PlanetDialog's look mode: squad and Quatia locks, shields, preset unlocks, landing rules and,
     * off Quatia, a base to launch from).
     */
    public static boolean landable(Sector sector, @Nullable Sector from){
        if(sector.planet.generator == null) return false;
        if(from != null && SquadSectorRegistry.travelBlocked(from, sector)) return false;
        if(!SquadSectorRegistry.quatiaOpen(sector)) return false;
        if(sector.isShielded()) return false;
        if(sector.preset != null && sector.preset.locked() && !sector.hasBase() && sector.preset.techNode != null) return false;

        boolean openPreset = sector.preset != null && sector.preset.requireUnlock;
        if(!openPreset && sector.id != sector.planet.startSector && !sector.planet.generator.allowLanding(sector)) return false;

        //all Quatia sectors are directly habitable; elsewhere a launch needs a base to start from
        if(sector.planet != Planets.qatia && sector != sector.planet.getStartSector() && !sector.hasBase()){
            Sector launcher = from != null && from.planet == sector.planet ? from : null;
            return sector.planet.generator.findLaunchCandidate(sector, launcher) != null;
        }
        return true;
    }

    /**
     * @return the nearest uncaptured sectors the player can land on, or the nearest uncaptured ones
     * when the map allows landing on none; closest first (ties by id), at most {@link #nearestPool}.
     */
    public static Seq<Sector> candidates(Sector origin){
        int[] dist = hops(origin);
        Seq<Sector> out = origin.planet.sectors.select(s -> s != origin && !s.hasBase() && landable(s, origin));
        if(out.isEmpty()) out = origin.planet.sectors.select(s -> s != origin && !s.hasBase());
        //sectors with no adjacency path (single-sector bodies) sort last
        out.sort(Structs.comps(Structs.comparingInt(s -> dist[s.id] < 0 ? Integer.MAX_VALUE : dist[s.id]), Structs.comparingInt(s -> s.id)));
        if(out.size > nearestPool) out.truncate(nearestPool);
        return out;
    }

    /** @return the sector id the {@code count}-th scan from {@code origin} reveals, or {@link #noTarget}. */
    public static int pickTarget(Sector origin, int count){
        Seq<Sector> candidates = candidates(origin);
        if(candidates.isEmpty()) return noTarget;
        return candidates.get(Math.floorMod(count, candidates.size)).id;
    }

    /**
     * @return the sector's ores and liquids, or null when the game cannot know them without loading
     * the sector. Visited sectors keep the list the game recorded when they were loaded; unvisited
     * Quatia sectors are generated off-world with the sector's own generator.
     */
    public static @Nullable Seq<UnlockableContent> resources(Sector sector){
        if(sector.info.resources.any()) return sector.info.resources;
        if(sector.preset == null && sector.squadSeed < 0 && sector.planet.generator instanceof QuatiaPlanetGenerator){
            String key = sector.planet.name + ":" + sector.id;
            Seq<UnlockableContent> known = generated.get(key);
            if(known == null){
                known = generateQuatia(sector, true);
                generated.put(key, known);
            }
            return known;
        }
        return null;
    }

    /**
     * Runs the sector's generator on scratch tiles and collects resources like World.setSectorRules
     * does; {@code visibleOnly} skips the tiles that world darkness hides, as the game does.
     */
    public static Seq<UnlockableContent> generateQuatia(Sector sector, boolean visibleOnly){
        int size = QuatiaSectorGenerator.size;
        Tiles tiles = new Tiles(size, size);
        boolean was = world.isGenerating();
        world.setGenerating(true);
        try{
            //each body scans with its own generator, so signature ores and liquids match the landing
            if(sector.planet.generator instanceof AtlasGenerator atlas) atlas.generateResources(tiles, sector, new WorldParams());
            else if(sector.planet.generator instanceof LunarGenerator lunar) lunar.generateResources(tiles, sector, new WorldParams());
            else new QuatiaSectorGenerator(sector).generateResources(tiles, new WorldParams());
        }finally{
            world.setGenerating(was);
        }

        ObjectSet<UnlockableContent> found = new ObjectSet<>();
        for(int i = 0; i < tiles.width * tiles.height; i++){
            Tile tile = tiles.geti(i);
            if(tile == null || (visibleOnly && dark(sector, tile.x, tile.y, size, size))) continue;
            if(tile.block().isStatic()){
                if(tile.wallDrop() != null) found.add(tile.wallDrop());
                continue;
            }
            if(tile.floor().itemDrop != null) found.add(tile.floor().itemDrop);
            if(tile.overlay().itemDrop != null) found.add(tile.overlay().itemDrop);
            if(tile.floor().liquidDrop != null) found.add(tile.floor().liquidDrop);
        }
        Seq<UnlockableContent> out = found.toSeq();
        out.sort(Structs.comps(Structs.comparing(Content::getContentType), Structs.comparingInt(c -> c.id)));
        return out;
    }

    /** Same cut as World.getDarkness (>= 3) for a generated sector: the map edge and, without a preset, the sector's polygon outline. */
    static boolean dark(Sector sector, int x, int y, int width, int height){
        return World.outsideSectorArea(sector, x, y, width, height);
    }

    /** @return the waves the sector is known to have, or null when unknown. */
    public static @Nullable String waves(Sector sector){
        if(sector.preset != null && sector.preset.captureWave > 0) return Core.bundle.format("scan.result.waves.count", sector.preset.captureWave);
        if(sector.save != null){
            if(!sector.info.waves) return Core.bundle.get("scan.result.waves.none");
            return sector.info.winWave > 0 ? Core.bundle.format("scan.result.waves.count", sector.info.winWave) : Core.bundle.get("scan.result.waves.yes");
        }
        //unvisited procedural Quatia sectors only take the planet's rules
        if(sector.preset == null && sector.planet == Planets.qatia){
            Rules rules = new Rules();
            sector.planet.applyRules(rules);
            return rules.waves ? Core.bundle.get("scan.result.waves.yes") : Core.bundle.get("scan.result.waves.none");
        }
        return null;
    }

    /** @return the scanned player's line: the stored name while that player is still connected. */
    public static String playerLine(String stored){
        if(stored == null || stored.isEmpty()) return Core.bundle.get("scan.none");
        for(Player other : Groups.player){
            if(!other.isLocal() && stored.equals(other.name())) return stored;
        }
        return Core.bundle.format("scan.player.left", stored);
    }

    /** @return the multi-line result of a finished scan, every value read from the game state. */
    public static String report(int targetId, String targetPlayer){
        StringBuilder out = new StringBuilder();
        Sector origin = state.getSector();
        Sector target = origin == null || targetId < 0 || targetId >= origin.planet.sectors.size ? null : origin.planet.sectors.get(targetId);

        if(target == null){
            out.append(Core.bundle.get("scan.result.notarget"));
        }else{
            String name = target.name();
            out.append(Core.bundle.format("scan.result.sector", name.equals(target.id + "") ? name : name + " (" + target.id + ")"));

            int steps = hops(origin)[target.id];
            out.append('\n').append(steps < 0 ? Core.bundle.get("scan.result.distance.unknown") : Core.bundle.format("scan.result.distance", steps));

            Seq<UnlockableContent> resources = resources(target);
            if(resources == null){
                out.append('\n').append(Core.bundle.get("scan.result.resources.unknown"));
            }else if(resources.isEmpty()){
                out.append('\n').append(Core.bundle.get("scan.result.resources.none"));
            }else{
                out.append('\n').append(Core.bundle.format("scan.result.resources", resources.toString(", ", c -> c.emoji() + c.localizedName)));
            }

            out.append('\n').append(Core.bundle.get("sectors.threat")).append(' ').append(target.displayThreat()).append("[]");
            out.append('\n').append(Core.bundle.get(target.hasEnemyBase() ? "scan.result.enemybase.yes" : "scan.result.enemybase.no"));
            String waves = waves(target);
            out.append('\n').append(waves == null ? Core.bundle.get("scan.result.waves.unknown") : Core.bundle.format("scan.result.waves", waves));
            out.append('\n').append(Core.bundle.get(target.hasBase() ? "scan.result.captured" : landable(target, origin) ? "scan.result.landable" : "scan.result.notlandable"));
        }

        out.append('\n').append(Core.bundle.format("scan.player", playerLine(targetPlayer)));
        return out.toString();
    }

    /** @return the scanned sector if it is on the current planet, for the planet map button. */
    public static @Nullable Sector target(int targetId){
        Sector origin = state.getSector();
        return origin == null || targetId < 0 || targetId >= origin.planet.sectors.size ? null : origin.planet.sectors.get(targetId);
    }
}

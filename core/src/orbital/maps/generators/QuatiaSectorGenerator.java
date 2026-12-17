package orbital.maps.generators;

import arc.math.*;
import arc.util.*;
import arc.util.noise.*;
import orbital.content.*;
import orbital.core.World;
import orbital.game.*;
import orbital.type.*;
import orbital.world.*;

import static orbital.Vars.*;

/**
 * Procedural sector generator for Quatia: a green rainforest world crossed by
 * rivers, with lava caverns in the highlands and cryofluid streams on the snowy
 * peaks. Every sector is generated from its own seed, so all 272 sectors are
 * distinct and playable. Fluid density is deliberately moderate to keep the
 * shader cost low on integrated GPUs.
 */
public class QuatiaSectorGenerator implements WorldGenerator{
    /** All Quatia sectors share the same size, independent of the old campaign maps. */
    public static final int size = 160;

    private final int seed;
    private final long squadSeed;
    /** The sector whose visible area bounds the ore; null keeps every deposit, as for scratch maps. */
    private final @Nullable Sector area;
    private Tiles tiles;
    private int width, height;
    private Rand rand;

    public QuatiaSectorGenerator(int seed){
        this(seed, -1, null);
    }

    /** Terrain from {@code seed}, with ore only inside the visible area of {@code area}. */
    public QuatiaSectorGenerator(int seed, Sector area){
        this(seed, -1, area);
    }

    public QuatiaSectorGenerator(Sector sector){
        this(sector.id, sector.squadSeed, sector);
    }

    private QuatiaSectorGenerator(int seed, long squadSeed, @Nullable Sector area){
        this.seed = seed;
        this.squadSeed = squadSeed;
        this.area = area;
    }

    @Override
    public void generate(Tiles tiles, WorldParams params){
        terrain(tiles, params);

        if(squadSeed >= 0){
            squadLayout();
        }else{
            starterCore();
        }
        trimOres();
    }

    /**
     * Paints the same floors, liquids and ores {@link #generate} does, including the starting
     * clearing, but places no core and never touches the loaded world: the space scan reads a
     * sector's real resources this way without landing there. Squad sectors are not supported.
     * The caller must hold {@code world.setGenerating(true)} so the scratch tiles skip renderer
     * and pathfinder updates.
     */
    public void generateResources(Tiles tiles, WorldParams params){
        terrain(tiles, params);
        clearing();
        trimOres();
    }

    /** Strips the ore the sector's darkness hides, after every deposit is placed, so the random sequence and the visible deposits stay as they were. */
    private void trimOres(){
        if(area != null) World.removeOresOutside(tiles, area);
    }

    private void terrain(Tiles tiles, WorldParams params){
        this.tiles = tiles;
        this.width = tiles.width;
        this.height = tiles.height;
        this.rand = new Rand(seed + (int)params.seedOffset);

        //Tiles starts as a null array; create one Tile per cell before painting floors.
        tiles.fill();

        rainforest();
        highlands();
        rivers();
        lavaCaverns();
        cryoStreams();
        shorelines();
        ores();
        greenGround();
    }

    /**
     * Four-quadrant layout for a squad sector: one core, clearing and set of deposits
     * per player. The biome stays Quatia's rainforest; only the ownership changes.
     */
    private void squadLayout(){
        int quarter = size / 2;
        Team[] teams = orbital.net.online.SquadSectorGenerator.teams();
        Block[] deposits = {
            Blocks.oreCopper, Blocks.oreLead, Blocks.oreCoal, Blocks.oreTitanium, Blocks.oreThorium,
            Blocks.oreGraphite, Blocks.oreSilicon, Blocks.oreMetaglass, Blocks.orePlastanium,
            Blocks.orePhaseFabric, Blocks.oreSurgeAlloy, Blocks.orePyratite, Blocks.oreBlastCompound,
            Blocks.oreOxide, Blocks.oreCarbide, Blocks.oreSporePod, Blocks.orePetronio,
            Blocks.oreBeryllium, Blocks.oreTungsten, Blocks.oreScrap, Blocks.oreCrystalThorium,
            Blocks.oreFissileMatter, Blocks.oreDormantCyst
        };

        for(int i = 0; i < 4; i++){
            int cx = (i % 2 == 0) ? quarter / 2 : quarter + quarter / 2;
            int cy = (i < 2) ? quarter / 2 : quarter + quarter / 2;

            //Clean buildable clearing around the core.
            for(int x = cx - 20; x <= cx + 20; x++){
                for(int y = cy - 20; y <= cy + 20; y++){
                    if(!tiles.in(x, y) || !Mathf.within(x, y, cx, cy, 18f)) continue;
                    Tile tile = tiles.getn(x, y);
                    tile.setBlock(Blocks.air);
                    tile.setOverlay(Blocks.air);
                    if(tile.floor().isLiquid) tile.setFloor(Blocks.grass.asFloor());
                }
            }

            //Starter deposits, offset by the squad seed so layouts differ between groups.
            for(int d = 0; d < deposits.length; d++){
                int ox = cx + (d % 2 == 0 ? -12 : 12);
                int oy = cy + (d < 2 ? 8 : -9);
                deposit(cx, cy, ox, oy, deposits[d]);
            }

            tiles.getn(cx, cy).setBlock(Blocks.coreShard, teams[i]);
        }

        //Wave entry markers on the map edges.
        int edge = 3, center = size / 2;
        tiles.getn(center, edge).setOverlay(Blocks.spawn);
        tiles.getn(center, size - edge - 1).setOverlay(Blocks.spawn);
        tiles.getn(edge, center).setOverlay(Blocks.spawn);
        tiles.getn(size - edge - 1, center).setOverlay(Blocks.spawn);
    }

    private void deposit(int cx, int cy, int x, int y, Block ore){
        for(int dx = -6; dx <= 6; dx++){
            for(int dy = -6; dy <= 6; dy++){
                if(!tiles.in(x + dx, y + dy) || !Mathf.within(dx, dy, 0f, 0f, 6f)) continue;
                Tile tile = tiles.getn(x + dx, y + dy);
                if(tile.block() != Blocks.air || tile.floor().isLiquid) continue;
                if(rand.chance(0.9f)) tile.setOverlay(ore);
            }
        }
    }

    /** Green Amazon-like floor covering the whole sector. */
    private void rainforest(){
        for(Tile tile : tiles){
            float n = Simplex.noise2d(seed + 11, 3, 0.55, 1f / 42f, tile.x, tile.y);
            //grass is the green Amazon floor; moss (purple in this fork) is only a rare accent.
            tile.setFloor(n > 0.52f ? Blocks.moss.asFloor() : (n > -0.4f ? Blocks.grass.asFloor() : Blocks.dirt.asFloor()));
        }
    }

    /** Rocky mountains; the tallest peaks become snow fields. */
    private void highlands(){
        for(Tile tile : tiles){
            float m = Simplex.noise2d(seed + 23, 3, 0.6, 1f / 30f, tile.x, tile.y);
            if(m > 0.40f){
                tile.setFloor((m > 0.58f ? Blocks.snow.asFloor() : Blocks.stone.asFloor()));
            }else if(m > 0.33f && rand.chance(0.35f)){
                tile.setFloor(Blocks.basalt.asFloor());
            }
        }
    }

    /** Thin water rivers following ridged noise; moderate coverage. */
    private void rivers(){
        for(Tile tile : tiles){
            if(tile.floor().isLiquid || tile.floor() == Blocks.snow || tile.floor() == Blocks.ice) continue;
            float r = 1f - Math.abs(Simplex.noise2d(seed + 37, 2, 0.6, 1f / 36f, tile.x, tile.y));
            if(r > 0.875f){
                tile.setFloor(r > 0.955f ? Blocks.deepwater.asFloor() : Blocks.water.asFloor());
            }
        }
    }

    /** Lava pockets inside the rocky highlands (slag is this fork's lava block). */
    private void lavaCaverns(){
        for(Tile tile : tiles){
            if(tile.floor() != Blocks.stone && tile.floor() != Blocks.basalt) continue;
            float c = 1f - Math.abs(Simplex.noise2d(seed + 53, 2, 0.7, 1f / 16f, tile.x, tile.y));
            if(c > 0.88f){
                tile.setFloor(rand.chance(0.75f) ? Blocks.slag.asFloor() : Blocks.hotrock.asFloor());
            }
        }
    }

    /** Cryofluid streams running down the snowy peaks. */
    private void cryoStreams(){
        for(Tile tile : tiles){
            if(tile.floor() != Blocks.snow && tile.floor() != Blocks.ice && tile.floor() != Blocks.iceSnow) continue;
            float c = 1f - Math.abs(Simplex.noise2d(seed + 71, 2, 0.7, 1f / 20f, tile.x, tile.y));
            if(c > 0.88f){
                tile.setFloor(Blocks.cryofluid.asFloor());
            }
        }
    }

    /** Soft sand banks where water meets land. */
    private void shorelines(){
        for(Tile tile : tiles){
            if(tile.floor().isLiquid) continue;
            boolean nearWater = false;
            for(int dx = -1; dx <= 1 && !nearWater; dx++){
                for(int dy = -1; dy <= 1; dy++){
                    if(tiles.in(tile.x + dx, tile.y + dy) && tiles.getn(tile.x + dx, tile.y + dy).floor().isLiquid){
                        nearWater = true;
                        break;
                    }
                }
            }
            if(nearWater) tile.setFloor(Blocks.sand.asFloor());
        }
    }

    /** Scattered deposits so every sector can bootstrap a base. */
    private void ores(){
        Block[] deposits = {
            Blocks.oreCopper, Blocks.oreLead, Blocks.oreCoal, Blocks.oreTitanium, Blocks.oreThorium,
            Blocks.oreGraphite, Blocks.oreSilicon, Blocks.oreMetaglass, Blocks.orePlastanium,
            Blocks.orePhaseFabric, Blocks.oreSurgeAlloy, Blocks.orePyratite, Blocks.oreBlastCompound,
            Blocks.oreOxide, Blocks.oreCarbide, Blocks.oreSporePod, Blocks.orePetronio,
            Blocks.oreBeryllium, Blocks.oreTungsten, Blocks.oreScrap, Blocks.oreCrystalThorium,
            Blocks.oreFissileMatter, Blocks.oreDormantCyst
        };
        float[] scales = {30f, 34f, 38f, 44f, 52f, 56f, 60f, 64f, 68f, 72f, 76f, 80f, 84f, 88f, 92f, 96f, 100f, 104f, 108f, 112f, 116f, 120f, 124f, 128f};
        for(int i = 0; i < deposits.length; i++){
            //rarity controls how often a deposit survives the noise test
            ItemRarity rarity = ItemRarity.of(deposits[i]);
            float threshold = rarity.generationThreshold(), chance = rarity.generationChance();
            for(Tile tile : tiles){
                if(tile.floor().isLiquid || tile.floor() == Blocks.snow) continue;
                float n = Simplex.noise2d(seed + 100 + i * 17, 2, 0.7, 1f / scales[i], tile.x, tile.y);
                if(n > threshold && rand.chance(chance)){
                    tile.setOverlay(deposits[i]);
                }
            }
        }
    }

    /** Every solid floor becomes green ground; liquids (rivers, lava, cryofluid) stay as they are. */
    private void greenGround(){
        for(Tile tile : tiles){
            if(!tile.floor().isLiquid) tile.setFloor(Blocks.grass.asFloor());
        }
    }

    /** One clean clearing with a starting core, matching the old campaign rule. */
    private void starterCore(){
        int cx = width / 2, cy = height / 2;
        clearing();

        Schematics.placeLoadout(Loadouts.basicShard, cx, cy);

        Tile core = world.tile(cx, cy);
        if(core == null || core.build == null){
            throw new IllegalStateException("Quatia sector did not place a starting core.");
        }
        core.build.items.add(Items.copper, 300);
        core.build.items.add(Items.lead, 200);
        core.build.items.add(Items.coal, 100);
    }

    /** The grass clearing around the starting core: no ore under or next to it. */
    private void clearing(){
        int cx = width / 2, cy = height / 2;
        for(int x = cx - 14; x <= cx + 14; x++){
            for(int y = cy - 14; y <= cy + 14; y++){
                if(tiles.in(x, y) && Mathf.within(x, y, cx, cy, 14f)){
                    Tile tile = tiles.getn(x, y);
                    tile.setFloor(Blocks.grass.asFloor());
                    tile.setOverlay(Blocks.air);
                }
            }
        }
    }
}

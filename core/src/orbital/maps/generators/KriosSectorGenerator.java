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
 * Procedural sector generator for Krios-0: one map per sector, painted as the tidally
 * locked world it orbits in. The left of the map is the scorched star-facing desert, the
 * right is the ice abyss, and the rocky terminator band through the middle (where the
 * starting core lands) is lit by glowing slag cracks. Enemy waves spawn stellar brood
 * variants instead of the regular air fleet (see SpawnGroup).
 */
public class KriosSectorGenerator implements WorldGenerator{
    /** All Krios sectors share the same size, independent of the planet grid. */
    public static final int size = 160;

    private final int seed;
    /** The sector whose visible area bounds the ore; null keeps every deposit. */
    private final @Nullable Sector area;
    private Tiles tiles;
    private int width, height;
    private Rand rand;

    public KriosSectorGenerator(int seed){
        this.seed = seed;
        this.area = null;
    }

    public KriosSectorGenerator(Sector sector){
        this.seed = sector.id;
        this.area = sector;
    }

    @Override
    public void generate(Tiles tiles, WorldParams params){
        this.tiles = tiles;
        this.width = tiles.width;
        this.height = tiles.height;
        this.rand = new Rand(seed + (int)params.seedOffset);

        tiles.fill();

        zones();
        ores();
        starterCore();
        spawns();
        //strip the ore the sector's darkness hides last, so the random sequence and the visible deposits stay as they were
        if(area != null) World.removeOresOutside(tiles, area);
    }

    /** Desert (star side) to ice abyss (far side), with the rocky terminator band between them. */
    private void zones(){
        for(Tile tile : tiles){
            //the two boundaries wander a little along the map height, so the band is not a straight cut
            float wobble = Simplex.noise2d(seed + 31, 2, 0.6, 1f / 50f, 0, tile.y) * 0.09f;
            float fx = tile.x / (float)width + wobble;
            float n = Simplex.noise2d(seed + 11, 3, 0.55, 1f / 42f, tile.x, tile.y);

            if(fx < 0.36f){
                //scorched desert facing Krios
                tile.setFloor(n > 0.52f ? Blocks.stone.asFloor() : Blocks.sand.asFloor());
                if(n > 0.72f) tile.setFloor(Blocks.hotrock.asFloor());
            }else if(fx > 0.64f){
                //ice abyss: snowfields, frozen lakes and cryofluid streams
                tile.setFloor(n > 0.55f ? Blocks.ice.asFloor() : (n > 0.2f ? Blocks.iceSnow.asFloor() : Blocks.snow.asFloor()));
                float c = 1f - Math.abs(Simplex.noise2d(seed + 71, 2, 0.7, 1f / 20f, tile.x, tile.y));
                if(c > 0.9f) tile.setFloor(Blocks.cryofluid.asFloor());
            }else{
                //terminator band: dark rock with glowing slag cracks and frost creeping in from the ice side
                tile.setFloor(n > 0.4f ? Blocks.basalt.asFloor() : Blocks.stone.asFloor());
                if(fx > 0.56f && n < -0.35f) tile.setFloor(Blocks.snow.asFloor());
                float c = 1f - Math.abs(Simplex.noise2d(seed + 53, 2, 0.7, 1f / 16f, tile.x, tile.y));
                if(c > 0.9f) tile.setFloor(Blocks.slag.asFloor());
            }
        }
    }

    /** Scattered deposits so every sector can bootstrap a base, in the ice too. */
    private void ores(){
        Block[] deposits = {
            Blocks.oreCopper, Blocks.oreLead, Blocks.oreCoal, Blocks.oreTitanium,
            Blocks.oreThorium, Blocks.oreGraphite, Blocks.oreSilicon
        };
        float[] scales = {30f, 34f, 38f, 44f, 52f, 56f, 60f};

        for(int i = 0; i < deposits.length; i++){
            ItemRarity rarity = ItemRarity.of(deposits[i]);
            float threshold = rarity.generationThreshold(), chance = rarity.generationChance();
            for(Tile tile : tiles){
                if(tile.floor().isLiquid) continue;
                float n = Simplex.noise2d(seed + 100 + i * 17, 2, 0.7, 1f / scales[i], tile.x, tile.y);
                if(n > threshold && rand.chance(chance)){
                    tile.setOverlay(deposits[i]);
                }
            }
        }
    }

    /** One clean clearing with a starting core in the terminator band, matching the other campaigns. */
    private void starterCore(){
        int cx = width / 2, cy = height / 2;
        for(int x = cx - 14; x <= cx + 14; x++){
            for(int y = cy - 14; y <= cy + 14; y++){
                if(tiles.in(x, y) && Mathf.within(x, y, cx, cy, 14f)){
                    Tile tile = tiles.getn(x, y);
                    tile.setFloor(Blocks.stone.asFloor());
                    tile.setOverlay(Blocks.air);
                }
            }
        }

        Schematics.placeLoadout(Loadouts.basicShard, cx, cy);

        Tile core = world.tile(cx, cy);
        if(core == null || core.build == null){
            throw new IllegalStateException("Krios sector did not place a starting core.");
        }
        core.build.items.add(Items.copper, 300);
        core.build.items.add(Items.lead, 200);
        core.build.items.add(Items.coal, 100);
    }

    /** Wave entry markers on the map edges. */
    private void spawns(){
        int edge = 3, center = size / 2;
        tiles.getn(center, edge).setOverlay(Blocks.spawn);
        tiles.getn(center, size - edge - 1).setOverlay(Blocks.spawn);
        tiles.getn(edge, center).setOverlay(Blocks.spawn);
        tiles.getn(size - edge - 1, center).setOverlay(Blocks.spawn);
    }
}

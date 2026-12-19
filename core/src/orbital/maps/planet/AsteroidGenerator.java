package orbital.maps.planet;

import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import arc.util.noise.*;
import orbital.content.*;
import orbital.engine.world.OreReserves;
import orbital.game.*;
import orbital.maps.generators.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.environment.*;

import static orbital.Vars.*;

public class AsteroidGenerator extends BlankPlanetGenerator{
    public int min = 20, max = 30, octaves = 2, foct = 3;
    public float radMin = 9f, radMax = 34f, persistence = 0.4f, scale = 30f, mag = 0.46f, thresh = 1f;
    public float fmag = 0.5f, fscl = 50f, fper = 0.6f;
    public float stoneChance = 0f, iceChance = 0f, carbonChance = 0f, berylChance = 0f, ferricChance = 1f;

    public float thoriumScl = 1f, copperScale = 1f, leadScale = 1f, graphiteScale = 1f, berylliumScale = 1f;

    @Nullable Rand rand;
    int seed;

    {
        defaultLoadout = Loadouts.basicNucleus;
    }

    /** Paints one rocky island and returns the rock it is made of. */
    Floor asteroid(int ax, int ay, int radius){
        Floor floor = (
            rand.chance(iceChance) ? Blocks.ice :
            rand.chance(carbonChance) ? Blocks.carbonStone :
            rand.chance(berylChance) ? Blocks.beryllicStone :
            rand.chance(ferricChance) ? Blocks.ferricStone :
            Blocks.stone
        ).asFloor();

        for(int x = ax - radius; x <= ax + radius; x++){
            for(int y = ay - radius; y <= ay + radius; y++){
                if(tiles.in(x, y) &&  Mathf.dst(x, y, ax, ay) / radius + Simplex.noise2d(seed, octaves, persistence, 1f / scale, x, y) * mag < thresh){
                    tiles.getn(x, y).setFloor(floor);
                }
            }
        }
        return floor;
    }

    /** The petronio variant this rock carries: ferric feeds weapons, carbon feeds drills, the rest support. */
    private static Block petronioFor(Floor floor){
        if(floor == Blocks.carbonStone || floor == Blocks.ice) return Blocks.orePetronioYellow;
        if(floor == Blocks.beryllicStone || floor == Blocks.stone || floor == Blocks.craters) return Blocks.orePetronioGreen;
        return Blocks.orePetronioRed;
    }

    @Override
    public void generate(){
        //Gier is rebuilt from scratch on every expedition entry: the rock layout, the minerals and
        //where they sit are drawn anew each time, so the seed must not come from the sector.
        seed = Mathf.random(100000);
        int sx = width/2, sy = height/2;
        rand = new Rand(seed);

        //nothing about this field persists between runs, so drop any leftover sector info
        state.rules.sector.clearInfo();

        //no floor under the field: the void stays empty and only rock islands float in it,
        //with the starfield background texture showing through between them
        Floor background = Blocks.empty.asFloor();

        tiles.eachTile(t -> t.setFloor(background));

        //every island is remembered so its ore can sit in its middle
        Seq<int[]> islands = new Seq<>();
        Seq<Floor> islandRocks = new Seq<>();

        //spawn asteroid
        int spawnRadius = rand.random(30, 50);
        islands.add(new int[]{sx, sy, spawnRadius});
        islandRocks.add(asteroid(sx, sy, spawnRadius));

        int amount = rand.random(min, max);
        for(int i = 0; i < amount; i++){
            int radius = (int)rand.random(radMin, radMax);
            int ax = width / 2, ay = height / 2;

            //keep islands apart so each rock floats on its own in the void
            //(the painted blob can reach ~1.46x its nominal radius, hence the margin factor)
            for(int tries = 0; tries < 16; tries++){
                ax = (int)rand.random(radius, width - radius);
                ay = (int)rand.random(radius, height - radius);
                if(clearOfIslands(ax, ay, radius, islands, 1.5f, 12f)) break;
            }

            islands.add(new int[]{ax, ay, radius});
            islandRocks.add(asteroid(ax, ay, radius));
        }

        //tiny asteroids
        int smalls = rand.random(min, max) * 3;
        for(int i = 0; i < smalls; i++){
            int radius = (int)rand.random(1, 8);
            int ax = width / 2, ay = height / 2;

            for(int tries = 0; tries < 4; tries++){
                ax = (int)rand.random(radius, width - radius);
                ay = (int)rand.random(radius, height - radius);
                if(clearOfIslands(ax, ay, radius, islands, 1.2f, 3f)) break;
            }

            islands.add(new int[]{ax, ay, radius});
            islandRocks.add(asteroid(ax, ay, radius));
        }

        //random noise stone
        pass((x, y) -> {
            if(floor != background){
                if(Ridged.noise2d(seed, x, y, foct, fper, 1f / fscl) - Ridged.noise2d(seed, x, y, 1, 1f, 5f)/2.7f > fmag){
                    floor = Blocks.stone;
                }
            }
        });

        //random craters
        pass((x, y) -> {
            if(floor == Blocks.ferricStone && rand.chance(0.02)) floor = Blocks.ferricCraters;
            if(floor == Blocks.stone && rand.chance(0.02)) floor = Blocks.craters;
        });

        //stone rim along every island contour, broken in places so the rock stays walkable
        pass((x, y) -> {
            Floor rock = floor.asFloor();
            if(rock == background || rock == Blocks.empty || rock == Blocks.space || rock.wall == null) return;

            boolean edge = false;
            int rockNeighbors = 0;
            for(Point2 dir : Geometry.d4){
                int nx = x + dir.x, ny = y + dir.y;
                if(tiles.in(nx, ny)){
                    Floor other = tiles.getn(nx, ny).floor();
                    if(other != background && other != Blocks.empty && other != Blocks.space) rockNeighbors++; else edge = true;
                }else{
                    edge = true;
                }
            }
            //tiny specks stay wall-less; the rim itself is broken in places
            if(edge && rockNeighbors >= 2 && rand.chance(0.8f)) block = rock.wall;
        });

        decoration(0.017f);

        //ore sits in the middle of every asteroid, matching the rock it is made of
        for(int i = 0; i < islands.size; i++){
            int[] island = islands.get(i);
            centerDeposit(island[0], island[1], island[2], islandRocks.get(i), background);
        }

        //the noise pass can detach a small rock speck; seed any island left without ore
        ensureEveryAsteroidHasOre(background);

        int spawnSide = rand.random(3);
        int sizeOffset = width / 2 - 1;
        tiles.getn(sizeOffset * Geometry.d8edge[spawnSide].x + width/2, sizeOffset * Geometry.d8edge[spawnSide].y + height/2).setOverlay(Blocks.spawn);

        Schematics.placeLaunchLoadout(sx, sy);

        //the sky stays deep space: no planet drawn behind the asteroid field, only the starfield texture
        state.rules.backgroundTexture = "sprites/space.png";
        state.rules.backgroundScl = 0.3f; //zoom the starfield in so the stars read at game scale
        state.rules.dragMultiplier = 0.7f; //yes, space actually has 0 drag but true 0% drag is very annoying
        state.rules.borderDarkness = false;
        state.rules.waves = true;

        //TODO maybe make this off by default everywhere
        state.rules.hideSpawns = false;
        //TODO better wavegen, do it by hand even
        state.rules.spawns = Waves.generate(0.5f, rand, false, true, false);
    }

    /** @return whether a candidate island at (ax, ay) keeps the given margin from every placed island. */
    private static boolean clearOfIslands(int ax, int ay, int radius, Seq<int[]> islands, float factor, float gap){
        for(int[] island : islands){
            if(Mathf.dst(ax, ay, island[0], island[1]) < (radius + island[2]) * factor + gap) return false;
        }
        return true;
    }

    /** Places a speckled petronio disc at an asteroid's center, on rock tiles only. */
    private void centerDeposit(int cx, int cy, int radius, Floor rock, Floor background){
        Block ore = petronioFor(rock);

        //bigger islands carry richer deposits: their T grade seeds each tile's finite reserve
        int tier = Mathf.clamp(1 + radius / 8, OreTier.min, OreTier.max);
        int reserve = OreTier.lowerBound(tier);
        int disc = Math.max(1, (int)(radius * 0.22f));
        for(int x = cx - disc; x <= cx + disc; x++){
            for(int y = cy - disc; y <= cy + disc; y++){
                if(!tiles.in(x, y)) continue;
                float dist = Mathf.dst(x, y, cx, cy);
                if(dist > disc) continue;
                //solid core, speckled edge
                if(dist > disc * 0.4f && !rand.chance(0.45f)) continue;

                Tile tile = tiles.getn(x, y);
                if(tile.floor() == background || tile.floor() == Blocks.empty || tile.floor() == Blocks.space || tile.block().solid) continue;
                OreReserves.setReserve(tile, ore, reserve, reserve);
            }
        }
    }

    /** Drops a single ore patch on every connected rock island that the ore passes missed. */
    private void ensureEveryAsteroidHasOre(Floor background){
        boolean[] seen = new boolean[width * height];
        Seq<Tile> queue = new Seq<>();
        int[][] d4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

        for(int y = 0; y < height; y++){
            for(int x = 0; x < width; x++){
                int index = y * width + x;
                if(seen[index]) continue;

                Tile start = tiles.getn(x, y);
                if(start == null || start.floor() == background || start.floor() == Blocks.empty) continue;

                queue.clear();
                queue.add(start);
                seen[index] = true;

                boolean hasOre = false;
                Tile first = null;

                while(queue.size > 0){
                    Tile tile = queue.pop();
                    if(first == null) first = tile;
                    if(tile.overlay() != null && tile.overlay().itemDrop != null) hasOre = true;

                    for(int[] offset : d4){
                        int px = tile.x + offset[0], py = tile.y + offset[1];
                        if(px < 0 || py < 0 || px >= width || py >= height) continue;
                        int next = py * width + px;
                        if(seen[next]) continue;

                        Tile other = tiles.getn(px, py);
                        if(other == null || other.floor() == background || other.floor() == Blocks.empty) continue;
                        seen[next] = true;
                        queue.add(other);
                    }
                }

                if(!hasOre && first != null){
                    int reserve = OreTier.lowerBound(3);
                    OreReserves.setReserve(first, petronioFor(first.floor()), reserve, reserve);
                }
            }
        }
    }

    @Override
    public int getSectorSize(Sector sector){
        return 500;
    }
}

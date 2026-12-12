package orbital.game;

import arc.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.Nullable;
import arc.util.noise.*;
import orbital.content.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.environment.*;

import java.util.Calendar;

import static orbital.Vars.*;

/** Terrain and ore generation for the Novidades test sandbox: paintBiomes/floor helpers, liquid bodies, ore fields and wall ores. */
public final class SandboxTerrain{
    /** Fixed seed for the showcase terrain, so every visit shows the same planet. */
    static final int showcaseSeed = 20261125;
    /** Ground ores shared by the permanent and rotating layers, in generation order. */
    private static final Block[] groundOres = {
        Blocks.oreCopper, Blocks.oreLead, Blocks.oreScrap, Blocks.oreCoal,
        Blocks.oreTitanium, Blocks.oreThorium, Blocks.oreCrystalThorium,
        Blocks.oreBeryllium, Blocks.oreTungsten,
        Blocks.oreGraphite, Blocks.oreSilicon, Blocks.oreMetaglass, Blocks.orePlastanium,
        Blocks.orePhaseFabric, Blocks.oreSurgeAlloy, Blocks.orePyratite, Blocks.oreBlastCompound,
        Blocks.oreOxide, Blocks.oreCarbide, Blocks.oreSporePod, Blocks.orePetronio
    };
    /** Wall ores shared by the permanent and rotating layers, in generation order. */
    private static final Block[] wallOres = {
        Blocks.wallOreThorium, Blocks.wallOreBeryllium, Blocks.wallOreGraphite, Blocks.wallOreTungsten
    };

    /** @return every ore overlay represented in the test map, in stable generation order. */
    public static Block[] oreBlocks(){
        Block[] result = new Block[groundOres.length + wallOres.length];
        System.arraycopy(groundOres, 0, result, 0, groundOres.length);
        System.arraycopy(wallOres, 0, result, groundOres.length, wallOres.length);
        return result;
    }

    /**
     * @return the local calendar date encoded as {@code yyyyMMdd}. The rotating layer is derived
     * from this number, so the same day always produces the same deposits on the same machine.
     */
    public static int dailyOreSeed(){
        Calendar calendar = Calendar.getInstance();
        return dailyOreSeed(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH));
    }

    /** @return the local calendar date encoded as {@code yyyyMMdd}. */
    public static int dailyOreSeed(int year, int month, int day){
        return year * 10000 + month * 100 + day;
    }

    /** Paints only the permanent ore layer; kept separate so its stability can be verified. */
    public static void placeFixedOreLayers(Tiles tiles){
        Rand rand = new Rand(showcaseSeed);
        placeOreFields(tiles, rand);
        placeWallOutcrops(tiles, rand);
        scatterWallOres(tiles, rand);
    }

    /** Paints only the rotating ore layer for one local-date seed. */
    public static void placeDailyOreLayers(Tiles tiles, int seed){
        placeDailyOreFields(tiles, seed);
        scatterDailyWallOres(tiles, seed);
    }

    /** Paints one organic deposit of {@code ore} owned by a single player's territory. */
    static void placeOwnedDeposit(Tiles tiles, Rand rand, Block ore, int cx, int cy, int radius){
        //Owned deposits may sit near the core clearing, so they intentionally ignore isProtected.
        int cap = radius + 5;
        for(int x = cx - cap; x <= cx + cap; x++){
            for(int y = cy - cap; y <= cy + cap; y++){
                if(!tiles.in(x, y)) continue;

                float dx = x - cx, dy = y - cy;
                float dist = Mathf.sqrt(dx * dx + dy * dy);
                float wobble = 1f + 0.26f * (float)Simplex.noise2d(
                    showcaseSeed + 500 + ore.id * 17 + cx + cy, 2, 0.5, 1f / 7f, x, y);
                if(dist > radius * wobble) continue;

                Tile tile = tiles.getn(x, y);
                if(tile.block() != Blocks.air || tile.floor().isLiquid || !tile.floor().hasSurface()) continue;

                float density = 0.94f - 0.5f * (dist / (radius * wobble));
                if(rand.chance(density)) tile.setOverlay(ore);
            }
        }
    }

    /** Paints the base terrain by blending heat, moisture, rock and Erekir-exotic noise fields. */
    static void paintBiomes(Tiles tiles){
        for(Tile tile : tiles){
            double heat = Simplex.noise2d(showcaseSeed, 4, 0.55, 1.0 / 180.0, tile.x, tile.y);
            double moisture = Simplex.noise2d(showcaseSeed + 1, 4, 0.55, 1.0 / 210.0, tile.x, tile.y);
            double detail = Simplex.noise2d(showcaseSeed + 2, 4, 0.5, 1.0 / 34.0, tile.x, tile.y);
            double rocks = Simplex.noise2d(showcaseSeed + 3, 3, 0.5, 1.0 / 70.0, tile.x, tile.y);
            double exotic = Simplex.noise2d(showcaseSeed + 4, 3, 0.5, 1.0 / 55.0, tile.x, tile.y);

            Floor floor;
            if(rocks > 0.38){
                floor = rockyFloor(detail);
            }else if(heat > 0.32){
                floor = volcanicFloor(detail);
            }else if(heat < -0.32){
                floor = frozenFloor(detail);
            }else if(moisture > 0.28){
                floor = lushFloor(detail);
            }else if(moisture < -0.25){
                floor = aridFloor(detail);
            }else{
                floor = temperateFloor(detail);
            }

            //the eastern third carries Erekir's crystal, carbon, ferric, red and arkyic biomes
            if(tile.x > tiles.width * 0.70f && exotic > -0.15){
                floor = erekirFloor(detail, exotic);
            }

            tile.setFloor(floor);
        }
    }

    private static Floor temperateFloor(double d){
        if(d > 0.5) return Blocks.grass.asFloor();
        if(d > 0.1) return Blocks.dirt.asFloor();
        if(d < -0.5) return Blocks.stone.asFloor();
        return Blocks.grass.asFloor();
    }

    private static Floor lushFloor(double d){
        if(d > 0.52) return Blocks.grass.asFloor();
        if(d > 0.12) return Blocks.moss.asFloor();
        if(d < -0.62) return Blocks.mud.asFloor();
        if(d < -0.42) return Blocks.sporeMoss.asFloor();
        return Blocks.dirt.asFloor();
    }

    private static Floor aridFloor(double d){
        if(d > 0.52) return Blocks.darksand.asFloor();
        if(d > 0.12) return Blocks.sand.asFloor();
        if(d < -0.6) return Blocks.yellowStonePlates.asFloor();
        if(d < -0.4) return Blocks.yellowStone.asFloor();
        if(d < -0.1) return Blocks.salt.asFloor();
        return Blocks.dirt.asFloor();
    }

    private static Floor frozenFloor(double d){
        if(d > 0.45) return Blocks.snow.asFloor();
        if(d > -0.1) return Blocks.iceSnow.asFloor();
        if(d < -0.55) return Blocks.redIce.asFloor();
        if(d < -0.25) return Blocks.ice.asFloor();
        return Blocks.snow.asFloor();
    }

    private static Floor volcanicFloor(double d){
        if(d > 0.55) return Blocks.magmarock.asFloor();
        if(d > 0.18) return Blocks.hotrock.asFloor();
        if(d < -0.45) return Blocks.charr.asFloor();
        if(d < -0.1) return Blocks.craters.asFloor();
        return Blocks.basalt.asFloor();
    }

    private static Floor rockyFloor(double d){
        if(d > 0.55) return Blocks.regolith.asFloor();
        if(d > 0.25) return Blocks.dacite.asFloor();
        if(d < -0.55) return Blocks.shale.asFloor();
        if(d < -0.35) return Blocks.roughRhyolite.asFloor();
        if(d < -0.18) return Blocks.rhyolite.asFloor();
        if(d < -0.05) return Blocks.rhyoliteCrater.asFloor();
        return Blocks.stone.asFloor();
    }

    private static Floor erekirFloor(double d, double e){
        if(e > 0.55) return Blocks.crystallineStone.asFloor();
        if(e > 0.34) return Blocks.crystalFloor.asFloor();
        if(e > 0.14) return Blocks.beryllicStone.asFloor();
        if(e > -0.02) return Blocks.carbonStone.asFloor();
        if(e > -0.2) return Blocks.ferricStone.asFloor();
        if(e > -0.34) return Blocks.ferricCraters.asFloor();
        if(e > -0.46) return Blocks.redIce.asFloor();
        if(e > -0.58) return Blocks.redStone.asFloor();
        if(e > -0.7) return Blocks.denseRedStone.asFloor();
        if(d > 0.35) return Blocks.yellowStonePlates.asFloor();
        return Blocks.arkyicStone.asFloor();
    }

    /**
     * A few small water pools only. Animated liquid floors run a shader per tile every frame and
     * were the main GPU cost on integrated graphics (the test sector used to have 44 large lakes of
     * water, oil, slag, cryofluid and arkycite). Small shallow-water pockets still let the player
     * test pumps, at a fraction of the render cost.
     */
    static void placeLiquidBodies(Tiles tiles, Rand rand){
        for(int i = 0; i < 4; i++) placeLake(tiles, rand, Blocks.water.asFloor(), Blocks.water.asFloor(), rand.random(6, 10));
    }

    private static void placeLake(Tiles tiles, Rand rand, Floor center, Floor edge, int radius){
        for(int attempt = 0; attempt < 30; attempt++){
            int cx = rand.random(0, tiles.width - 1), cy = rand.random(0, tiles.height - 1);
            if(isProtected(cx, cy, radius + 8f)) continue;

            boolean painted = false;
            int cap = radius + 6;
            for(int x = cx - cap; x <= cx + cap; x++){
                for(int y = cy - cap; y <= cy + cap; y++){
                    if(!tiles.in(x, y)) continue;

                    float dx = x - cx, dy = y - cy;
                    float dist = Mathf.sqrt(dx * dx + dy * dy);
                    float wobble = 1f + 0.24f * (float)Simplex.noise2d(showcaseSeed + 7, 2, 0.5, 1f / 9f, x, y);
                    if(dist > radius * wobble) continue;

                    Tile tile = tiles.getn(x, y);
                    if(tile.floor().isLiquid || isProtected(x, y, 0f)) continue;

                    tile.setFloor(dist < radius * wobble * 0.62f ? center : edge);
                    painted = true;
                }
            }
            if(painted) return;
        }
    }

    static void paintFloorBlob(Tiles tiles, int cx, int cy, int radius, Floor center, Floor edge, int seed){
        int cap = radius + 5;
        for(int x = cx - cap; x <= cx + cap; x++){
            for(int y = cy - cap; y <= cy + cap; y++){
                if(!tiles.in(x, y)) continue;

                float dx = x - cx, dy = y - cy;
                float dist = Mathf.sqrt(dx * dx + dy * dy);
                float wobble = 1f + 0.22f * (float)Simplex.noise2d(seed, 2, 0.5, 1f / 8f, x, y);
                if(dist > radius * wobble) continue;

                Tile tile = tiles.getn(x, y);
                if(tile.floor().isLiquid || isProtected(x, y, 0f)) continue;

                tile.setFloor(dist < radius * wobble * 0.6f ? center : edge);
            }
        }
    }

    /** Places an organic cluster of every permanent ground ore from both planets. */
    static void placeOreFields(Tiles tiles, Rand rand){
        for(int i = 0; i < groundOres.length; i++){
            int clusters = ItemRarity.of(groundOres[i]).showcaseClusters(false);
            for(int cluster = 0; cluster < clusters; cluster++){
                int cx = rand.random(0, tiles.width - 1), cy = rand.random(0, tiles.height - 1);
                int radius = rand.random(8, 22);
                if(isProtected(cx, cy, radius)) continue;
                paintOreBlob(tiles, rand, cx, cy, radius, groundOres[i], showcaseSeed + 200 + i * 31 + cluster, true);
            }
        }
    }

    /** Adds smaller ground deposits whose centers and density change with the local date. */
    private static void placeDailyOreFields(Tiles tiles, int seed){
        for(int i = 0; i < groundOres.length; i++){
            Rand rand = new Rand(seed + 1000 + i * 31);
            int clusters = ItemRarity.of(groundOres[i]).showcaseClusters(true);
            for(int cluster = 0; cluster < clusters; cluster++){
                int cx = rand.random(0, tiles.width - 1), cy = rand.random(0, tiles.height - 1);
                int radius = rand.random(7, 17);
                if(isProtected(cx, cy, radius)) continue;
                paintOreBlob(tiles, rand, cx, cy, radius, groundOres[i], seed + 200 + i * 31 + cluster, false);
            }
        }
    }

    private static void paintOreBlob(Tiles tiles, Rand rand, int cx, int cy, int radius, Block ore, int seed, boolean overwrite){
        int cap = radius + 5;
        for(int x = cx - cap; x <= cx + cap; x++){
            for(int y = cy - cap; y <= cy + cap; y++){
                if(!tiles.in(x, y)) continue;

                float dx = x - cx, dy = y - cy;
                float dist = Mathf.sqrt(dx * dx + dy * dy);
                float wobble = 1f + 0.26f * (float)Simplex.noise2d(seed, 2, 0.5, 1f / 7f, x, y);
                if(dist > radius * wobble) continue;

                Tile tile = tiles.getn(x, y);
                if(tile.block() != Blocks.air || tile.floor().isLiquid || !tile.floor().hasSurface() || isProtected(x, y, 0f)) continue;
                if(!overwrite && tile.overlay() != Blocks.air) continue;

                //ores are denser at the core of the deposit and fade towards its edge
                float density = 0.94f - 0.5f * (dist / (radius * wobble));
                if(rand.chance(density)) tile.setOverlay(ore);
            }
        }
    }

    /** Grows rocky ridges using each floor's matching wall, so every natural wall appears. */
    static void placeWallOutcrops(Tiles tiles, Rand rand){
        for(Tile tile : tiles){
            if(tile.block() != Blocks.air || tile.floor().isLiquid || isProtected(tile.x, tile.y, 0f)) continue;

            Block wall = wallFor(tile.floor());
            if(wall == null) continue;

            double cluster = Simplex.noise2d(showcaseSeed + 5, 3, 0.5, 1f / 30f, tile.x, tile.y);
            //Thin the rocky ridges: fewer solid walls means fewer sprites and less occlusion work.
            if(cluster > 0.64 && rand.chance(0.5f)){
                if(wall == Blocks.carbonWall && rand.chance(0.2f)) wall = Blocks.graphiticWall;
                tile.setBlock(wall);
            }
        }
    }

    private static @Nullable Block wallFor(Floor floor){
        if(floor == Blocks.stone || floor == Blocks.craters || floor == Blocks.charr) return Blocks.stoneWall;
        if(floor == Blocks.dirt || floor == Blocks.grass) return Blocks.dirtWall;
        if(floor == Blocks.moss || floor == Blocks.sporeMoss) return Blocks.sporeWall;
        if(floor == Blocks.snow || floor == Blocks.ice || floor == Blocks.iceSnow) return Blocks.iceWall;
        if(floor == Blocks.sand || floor == Blocks.darksand) return Blocks.duneWall;
        if(floor == Blocks.dacite) return Blocks.daciteWall;
        if(floor == Blocks.regolith) return Blocks.regolithWall;
        if(floor == Blocks.yellowStone || floor == Blocks.yellowStonePlates) return Blocks.yellowStoneWall;
        if(floor == Blocks.rhyolite || floor == Blocks.roughRhyolite || floor == Blocks.rhyoliteCrater) return Blocks.rhyoliteWall;
        if(floor == Blocks.carbonStone) return Blocks.carbonWall;
        if(floor == Blocks.ferricStone || floor == Blocks.ferricCraters) return Blocks.ferricStoneWall;
        if(floor == Blocks.beryllicStone) return Blocks.beryllicStoneWall;
        if(floor == Blocks.arkyicStone) return Blocks.arkyicWall;
        if(floor == Blocks.crystallineStone || floor == Blocks.crystalFloor) return Blocks.crystallineStoneWall;
        if(floor == Blocks.redIce) return Blocks.redIceWall;
        if(floor == Blocks.redStone || floor == Blocks.denseRedStone) return Blocks.redStoneWall;
        if(floor == Blocks.salt) return Blocks.saltWall;
        if(floor == Blocks.shale) return Blocks.shaleWall;
        if(floor == Blocks.basalt || floor == Blocks.hotrock || floor == Blocks.magmarock) return Blocks.duneWall;
        return null;
    }

    /** Seeds wall ores on exposed ridges: thorium, beryllium, graphite and tungsten. */
    static void scatterWallOres(Tiles tiles, Rand rand){
        for(Tile tile : tiles){
            Block ore = wallOreFor(tile.block());
            if(ore != null && exposed(tiles, tile) && rand.chance(0.16f)){
                tile.setOverlay(ore);
            }
        }
    }

    /** Adds wall ores to exposed ridges that the permanent layer left empty. */
    private static void scatterDailyWallOres(Tiles tiles, int seed){
        Rand rand = new Rand(seed + 500);
        for(Tile tile : tiles){
            if(tile.overlay() != Blocks.air) continue;

            Block ore = wallOreFor(tile.block());
            if(ore != null && exposed(tiles, tile) && rand.chance(0.10f)){
                tile.setOverlay(ore);
            }
        }
    }

    private static @Nullable Block wallOreFor(Block wall){
        if(wall == Blocks.stoneWall || wall == Blocks.daciteWall || wall == Blocks.rhyoliteWall || wall == Blocks.iceWall){
            return Blocks.wallOreThorium;
        }
        if(wall == Blocks.beryllicStoneWall) return Blocks.wallOreBeryllium;
        if(wall == Blocks.carbonWall || wall == Blocks.graphiticWall) return Blocks.wallOreGraphite;
        if(wall == Blocks.redStoneWall || wall == Blocks.crystallineStoneWall) return Blocks.wallOreTungsten;
        return null;
    }

    private static boolean exposed(Tiles tiles, Tile tile){
        for(int i = 0; i < 4; i++){
            Tile other = tiles.get(tile.x + Geometry.d4[i].x, tile.y + Geometry.d4[i].y);
            if(other != null && other.block() == Blocks.air){
                return true;
            }
        }
        return false;
    }

    /** @return whether this position belongs to one of the four cores or an air-wave spawn pad. */
    static boolean isProtected(float x, float y, float padding){
        arc.math.geom.Point2[] cells = TestNewFeaturesMode.sectorCoreCells();
        for(arc.math.geom.Point2 cell : cells){
            if(Mathf.within(x, y, cell.x, cell.y, 30f + padding)) return true;
        }
        float edge = 3f;
        float cx = world.width() / 2f, cy = world.height() / 2f;
        return Mathf.within(x, y, cx, edge, 7f + padding)
            || Mathf.within(x, y, cx, world.height() - edge - 1, 7f + padding)
            || Mathf.within(x, y, edge, cy, 7f + padding)
            || Mathf.within(x, y, world.width() - edge - 1, cy, 7f + padding);
    }

}

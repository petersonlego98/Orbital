package orbital.maps.generators;

import arc.graphics.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.noise.*;
import orbital.content.*;
import orbital.type.*;
import orbital.world.*;

public final class AtlasGenerator extends QuatiaPlanetGenerator{
    private final int seed;
    private final WorldBiome biome;

    public AtlasGenerator(int level, WorldBiome biome){
        seed = level * 137;
        this.biome = biome;
    }

    /**
     * Basics (copper, lead, coal, graphite, silicon) grow everywhere so a landing can always
     * bootstrap; every richer deposit becomes one of the biome's signature ores, chosen by a
     * second noise field so each signature forms its own patches instead of confetti.
     */
    public static Block signatureOre(Block ore, int x, int y, int seed, WorldBiome biome){
        if(ore.itemDrop == null || ore == Blocks.oreCopper || ore == Blocks.oreLead || ore == Blocks.oreCoal ||
            ore == Blocks.oreGraphite || ore == Blocks.oreSilicon) return ore.itemDrop == null ? Blocks.air : ore;
        float n = Simplex.noise2d(seed + 777, 2, 0.6, 0.011, x, y);
        int index = Math.min(biome.ores.length - 1, Math.max(0, (int)((n * 0.5f + 0.5f) * biome.ores.length)));
        return biome.ores[index];
    }

    private Block signatureOre(Block ore, int x, int y, int seed){
        return signatureOre(ore, x, y, seed, biome);
    }

    @Override public boolean allowLanding(Sector sector){
        return LunarContent.open(sector);
    }

    private float noise(Vec3 p){
        return Simplex.noise3d(seed, 4, 0.57, 2.4 + seed % 5 * 0.24, p.x, p.y, p.z);
    }

    @Override public float getHeight(Vec3 p){
        return noise(p) * switch(biome){
            case storm, ocean -> 0.02f;
            case ash, iron -> 0.50f;
            case prism -> 0.36f;
            default -> 0.15f;
        };
    }

    @Override public void getColor(Vec3 p, Color out){
        float n = noise(p);
        float value = switch(biome){
            case storm -> 0.52f + 0.29f * Mathf.sin(28f * p.y + n * 2f) + 0.15f * Mathf.cos(p.y * 76f);
            case magma -> Mathf.clamp(1f - Math.abs(n - 0.49f) * 9f);
            case ocean -> n < 0.6f ? n * 0.65f : 0.87f;
            case prism -> (int)(n * 7f) / 6f;
            case frost, scarlet -> Mathf.clamp(n * 0.78f + Math.abs(p.y) * 0.56f);
            case dusk -> Mathf.clamp(n + p.x * 0.39f);
            default -> Mathf.clamp((n - 0.27f) * 2.2f);
        };
        if(value < 0.5f) out.set(biome.dark).lerp(biome.mid, value * 2f);
        else out.set(biome.mid).lerp(biome.light, value * 2f - 1f);
    }

    @Override public void generate(Tiles tiles, Sector sector, WorldParams params){
        new QuatiaSectorGenerator(seed + sector.id, sector).generate(tiles, params);
        paintBiome(tiles, sector);
    }

    /** Same floors, liquids and signature ores as a landing, without placing a core: for the space scan. */
    public void generateResources(Tiles tiles, Sector sector, WorldParams params){
        new QuatiaSectorGenerator(seed + sector.id, sector).generateResources(tiles, params);
        paintBiome(tiles, sector);
    }

    private void paintBiome(Tiles tiles, Sector sector){
        for(Tile tile : tiles){
            if(tile.build != null) continue;
            Block ore = tile.overlay();
            float n = Simplex.noise2d(seed + sector.id, 4, 0.55, 0.037, tile.x, tile.y);
            Block floor = n > 0.62f ? biome.ridge : n < 0.37f ? biome.basin : biome.base;
            if(Mathf.dst(tile.x, tile.y, tiles.width / 2f, tiles.height / 2f) < 15f ||
                (ore.itemDrop != null && floor.asFloor().isLiquid)) floor = biome.base;
            //deep basins pool the biome's liquid; high ground breathes through steam vents
            boolean centre = Mathf.dst(tile.x, tile.y, tiles.width / 2f, tiles.height / 2f) < 15f;
            if(!centre && biome.liquid != null && n < 0.30f){
                tile.setFloor(biome.liquid.asFloor());
                if(tile.block() != Blocks.air) tile.setBlock(Blocks.air);
                tile.setOverlay(Blocks.air);
                continue;
            }
            if(!centre && biome.vent != null && n > 0.80f && ore.itemDrop == null){
                tile.setFloor(biome.vent.asFloor());
                if(tile.block() != Blocks.air) tile.setBlock(Blocks.air);
                tile.setOverlay(Blocks.air);
                continue;
            }
            tile.setFloor(floor.asFloor());
            if(tile.block() != Blocks.air) tile.setBlock(Blocks.air);
            tile.setOverlay(signatureOre(ore, tile.x, tile.y, seed + sector.id));
        }
    }
}

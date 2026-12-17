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
        for(Tile tile : tiles){
            if(tile.build != null) continue;
            Block ore = tile.overlay();
            float n = Simplex.noise2d(seed + sector.id, 4, 0.55, 0.037, tile.x, tile.y);
            Block floor = n > 0.62f ? biome.ridge : n < 0.37f ? biome.basin : biome.base;
            if(Mathf.dst(tile.x, tile.y, tiles.width / 2f, tiles.height / 2f) < 15f ||
                (ore.itemDrop != null && floor.asFloor().isLiquid)) floor = biome.base;
            tile.setFloor(floor.asFloor());
            if(tile.block() != Blocks.air) tile.setBlock(Blocks.air);
            tile.setOverlay(ore.itemDrop == null ? Blocks.air : ore);
        }
    }
}

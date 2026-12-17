package orbital.maps.generators;

import arc.math.*;
import arc.util.noise.*;
import orbital.content.*;
import orbital.world.meta.*;
import orbital.game.*;
import orbital.graphics.g3d.*;
import orbital.type.*;
import orbital.world.*;

/** The only sector of a star: a station on scorched rock that floats in the corona, with ore on every island. */
public class StarGenerator extends BlankPlanetGenerator{
    public static final int size = 320;

    /** Gives a star its sector. */
    public static void apply(Planet star){
        star.sectors.add(new Sector(star, PlanetGrid.Ptile.empty));
        star.generator = new StarGenerator();
        star.defaultCore = Blocks.coreShard;
        star.defaultEnv = Env.space;
        star.alwaysUnlocked = star.updateLighting = false;
        star.ruleSetter = rules -> {
            rules.waves = false;
            rules.attackMode = false;
            rules.fog = false;
            rules.lighting = false;
        };
    }

    public static boolean is(Planet planet){
        return planet != null && planet.generator instanceof StarGenerator;
    }

    /** A star opens together with the first world of its system; the home star waits for the black hole. */
    public static boolean open(Planet star){
        if(star == Planets.sun) return Planets.gargantua.unlocked();
        return star.children.contains(p -> p.unlocked() || p.children.contains(Planet::unlocked));
    }

    @Override public int getSectorSize(Sector sector){
        return size;
    }

    @Override protected void generate(){
        int seed = sector.planet.name.hashCode() % 10000, middle = size / 2;
        Rand random = new Rand(seed);
        tiles.eachTile(tile -> tile.setFloor(Blocks.empty.asFloor()));

        Block[] ores = {Blocks.oreCopper, Blocks.oreLead, Blocks.oreCoal, Blocks.oreTitanium, Blocks.oreThorium};
        island(seed, middle, middle, 46, null);
        for(int i = 0; i < 18; i++){
            //the first ring stays close enough to be reached with a few bridges
            float angle = i * 137.5f + random.random(20f), far = i < 5 ? random.random(62f, 72f) : random.random(90f, 145f);
            island(seed, middle + (int)(Mathf.cosDeg(angle) * far), middle + (int)(Mathf.sinDeg(angle) * far), random.random(10, 19), ores[i % ores.length]);
        }
        //starting ore on the main island
        for(int i = 0; i < 4; i++){
            ore(seed + i, middle + Mathf.round(Mathf.cosDeg(i * 90f + 45f) * 26f), middle + Mathf.round(Mathf.sinDeg(i * 90f + 45f) * 26f), 7, ores[i]);
        }
        Schematics.placeLaunchLoadout(middle, middle);

        Rules rules = orbital.Vars.state.rules;
        rules.backgroundTexture = "sprites/space.png";
        rules.backgroundScl = 0.3f;
        rules.borderDarkness = false;
    }

    private void island(int seed, int cx, int cy, int radius, Block ore){
        for(int x = cx - radius * 2; x <= cx + radius * 2; x++){
            for(int y = cy - radius * 2; y <= cy + radius * 2; y++){
                if(!tiles.in(x, y) || Mathf.dst(x, y, cx, cy) / radius + Simplex.noise2d(seed, 3, 0.5, 1f / 24f, x, y) * 0.5f > 1.2f) continue;
                float n = Simplex.noise2d(seed + 7, 3, 0.5, 1f / 18f, x, y);
                tiles.getn(x, y).setFloor((n > 0.62f ? Blocks.hotrock : n < 0.36f ? Blocks.redStone : Blocks.carbonStone).asFloor());
            }
        }
        if(ore != null) ore(seed, cx, cy, Math.max(4, radius / 2), ore);
    }

    private void ore(int seed, int cx, int cy, int radius, Block ore){
        for(int x = cx - radius; x <= cx + radius; x++){
            for(int y = cy - radius; y <= cy + radius; y++){
                if(!tiles.in(x, y) || tiles.getn(x, y).floor() == Blocks.empty) continue;
                if(Mathf.dst(x, y, cx, cy) / radius + Simplex.noise2d(seed, 2, 0.5, 0.2, x, y) * 0.5f < 1.1f) tiles.getn(x, y).setOverlay(ore);
            }
        }
    }
}

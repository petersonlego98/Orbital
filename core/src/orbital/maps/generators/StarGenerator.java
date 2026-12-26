package orbital.maps.generators;

import arc.math.*;
import orbital.content.*;
import orbital.world.meta.*;
import orbital.game.*;
import orbital.graphics.g3d.*;
import orbital.type.*;
import orbital.world.*;

/** The only sector of a star: an artificial station deck anchored over the star's own plasma sea. */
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

        //a real star has no crust: a plasma sea (molten slag) all the way to the horizon,
        //with only the artificial station deck at the centre standing above it
        tiles.eachTile(tile -> tile.setFloor(Blocks.slag.asFloor()));

        Block[] stationFloors = {Blocks.metalFloor, Blocks.metalFloor2, Blocks.metalFloor3, Blocks.metalFloor4, Blocks.metalFloor5};
        int stationRad = 30;
        for(int x = middle - stationRad; x <= middle + stationRad; x++){
            for(int y = middle - stationRad; y <= middle + stationRad; y++){
                if(!tiles.in(x, y) || Mathf.dst(x, y, middle, middle) > stationRad) continue;
                int v = Math.abs(x * 73856093 ^ y * 19349663) % stationFloors.length;
                tiles.getn(x, y).setFloor(stationFloors[v].asFloor());
            }
        }

        //plasma prominences venting through the sea
        for(int i = 0; i < 7; i++){
            float angle = random.random(360f), dist = random.random(45f, 140f);
            int vx = middle + (int)(Mathf.cosDeg(angle) * dist), vy = middle + (int)(Mathf.sinDeg(angle) * dist);
            if(tiles.in(vx, vy)) tiles.getn(vx, vy).setBlock(Blocks.basaltVent);
        }

        Schematics.placeLaunchLoadout(middle, middle);

        Rules rules = orbital.Vars.state.rules;
        rules.backgroundTexture = "sprites/space.png";
        rules.backgroundScl = 0.3f;
        rules.borderDarkness = false;
    }
}

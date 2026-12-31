package orbital.content;

import arc.graphics.*;
import orbital.graphics.g3d.*;
import orbital.maps.generators.*;
import orbital.type.*;

public final class LunarContent{
    private LunarContent(){}

    public static boolean open(Sector sector){
        if(sector.planet instanceof ExpeditionWorld world) return sector.id < world.landingCount || sector.hasBase();
        return sector.planet != Planets.lumen || sector.id < 2 || sector.hasBase();
    }

    public static Planet create(Planet parent){
        return new Planet("lumen", parent, 0.42f, 1){{
            generator = new LunarGenerator();
            defaultCore = Blocks.coreShard;
            startSector = 0;
            accessible = visible = drawOrbit = allowLaunchToNumbered = true;
            alwaysUnlocked = hasAtmosphere = false;
            orbitRadius = 2.4f;
            orbitTime = 3700f;
            iconColor = Color.valueOf("91deff");
            meshLoader = () -> new LunarMesh(this, 7, Color.valueOf("97aabf"));
            ruleSetter = rules -> {
                rules.waves = false;
                rules.attackMode = false;
                rules.weather.add(new orbital.type.Weather.WeatherEntry(Weathers.snow));
            };
        }};
    }
}

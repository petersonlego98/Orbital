package orbital.content;

import arc.graphics.*;
import orbital.graphics.g3d.*;
import orbital.maps.generators.*;
import orbital.type.*;

public final class ExpeditionWorld extends Planet{
    public final int level, landingCount;
    public final WorldBiome biome;
    public final WorldStyle style;
    public final boolean moon, rings;

    ExpeditionWorld(int level, String label, WorldBiome biome, Planet host, float size){
        super("atlas-" + level, host, size, 1);
        this.level = level;
        this.biome = biome;
        moon = host.parent != null;
        style = moon ? null : WorldStyle.at(level);
        rings = !moon && (biome == WorldBiome.storm || level % 10 == 0);
        landingCount = moon ? 2 : size < 0.5f ? 1 : 4;
        localizedName = label;
        description = biome.label + " • " + host.localizedName;
        generator = new AtlasGenerator(level, biome);
        defaultCore = Blocks.coreShard;
        accessible = visible = drawOrbit = allowLaunchToNumbered = true;
        alwaysUnlocked = false;
        updateLighting = true;
        lightDstTo = biome.daylight;
        lightColor = Color.white.cpy().lerp(biome.light, 0.35f);
        hasAtmosphere = !moon && size > 0.5f;
        atmosphereColor = (style == null ? biome.mid : style.mid).cpy();
        atmosphereRadIn = 0.02f;
        atmosphereRadOut = 0.17f;
        iconColor = (style == null ? biome.light : style.high).cpy();
        camRadius = 0.2f + radius * 0.35f;
        clipRadius = radius * 2.5f;
        meshLoader = () -> moon ? new LunarMesh(this, level * 137, biome.mid) : new WorldMesh(this, biome);
        defaultEnv = biome.env;
        ruleSetter = rules -> {
            rules.waves = false;
            rules.attackMode = false;
            if(biome.weather != null) rules.weather.add(new orbital.type.Weather.WeatherEntry(biome.weather));
        };
    }
}

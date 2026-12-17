package orbital.content;

import arc.graphics.*;
import arc.math.*;
import orbital.graphics.g3d.*;
import orbital.type.*;

import static orbital.content.WorldBiome.*;

/** Stable campaign keys are independent of display names and translated labels. */
public final class ExpeditionAtlas{
    private static final Planet[] worlds = new Planet[101];

    public static Planet at(int level){
        return worlds[level];
    }

    public static void load(){
        worlds[1] = Planets.krios0;
        worlds[2] = Planets.lumen;
        worlds[3] = Planets.gargantua;
        add(4, "Aster", ash, Planets.sun, 13.7f, 0.34f);
        add(5, "Ferron", iron, Planets.sun, 16.4f, 0.93f);
        add(6, "Nix", frost, worlds[5], 1.72f, 0.38f);
        add(7, "Drax", ash, Planets.sun, 20f, 0.32f);
        add(8, "Selene", prism, Planets.qatia, 3.55f, 0.39f);
        add(9, "Vesta", sandsea, Planets.sun, 22.5f, 0.61f);
        system(10, "Aurora", "ffac59", "Aureon Thalos Evora Kryon Ceres Vulkar Ignis Boreal Glacius Orpheus",
            storm, magma, ocean, prism, ash, magma, iron, frost, frost, dusk);
        system(20, "Helion", "6abaff", "Hélia Alba Zênite Nimbo Cobalto Íris Coral Eólia Mirra Kael",
            ocean, frost, jade, dusk, iron, storm, prism, forest, sandsea, ash);
        system(30, "Solen", "eab45a", "Vaelor Rhea Silex Ágata Duna Orbis Elara Círio Lyra Pólux",
            storm, scarlet, iron, prism, sandsea, jade, ash, ocean, forest, frost);
        system(40, "Rubra", "ff6035", "Caldera Brasa Cinza Ônix Trama Forja Rubi Vórtice Escória Vesper",
            magma, iron, ash, scarlet, prism, storm, magma, dusk, sandsea, frost);
        system(50, "Eidolon", "81ffcf", "Arcádia Relíquia Pórfiro Eixo Íon Obelisco Selo Lacuna Eco Vetor",
            forest, jade, prism, ash, iron, dusk, frost, sandsea, ocean, scarlet);
        system(60, "Umbra", "ac8bff", "Nadir Breu Vazio Ébano Névoa Silente Fria Tundra Eclipse Noctis",
            dusk, ash, frost, iron, scarlet, frost, prism, jade, magma, ocean);
        system(70, "Cígnus", "59ddff", "Vega Halo Pulso Fluxo Radial Safira Azul Sinos Delta Arco",
            jade, ocean, prism, sandsea, frost, storm, dusk, scarlet, ash, iron);
        system(80, "Abismo", "cf75ff", "Horizonte Lente Rastro Fenda Umbriel Quasar Faísca Maré Órbita Véu",
            prism, dusk, ash, magma, jade, scarlet, iron, ocean, frost, sandsea);
        system(90, "Ápice", "ffdc96", "Ítaca Deltares Prisma Éter Farol Empíreo Terraço Origem Semente Aurorae",
            ocean, forest, prism, frost, dusk, storm, sandsea, jade, scarlet, magma);
        add(100, "Nexus", dusk, worlds[90].solarSystem, 23f, 1.32f);
    }

    private static void system(int first, String label, String hue, String names, WorldBiome... biomes){
        Planet star = new Planet("exp-star-" + first, null, 1.65f);
        star.localizedName = label;
        star.accessible = false;
        star.bloom = star.corona = true;
        Color color = Color.valueOf(hue);
        star.lightColor = color.cpy().lerp(Color.white, 0.7f);
        star.atmosphereColor = color;
        star.meshLoader = () -> WorldMesh.star(star, color);
        String[] labels = names.split(" ");
        for(int i = 0; i < 10; i++){
            int group = i < 4 ? 0 : i == 4 ? 4 : i < 7 ? 5 : 7;
            int satellite = i - group;
            float orbit = switch(group){
                case 0 -> 6.5f;
                case 4 -> 11.7f;
                case 5 -> 14.7f;
                default -> 19.3f;
            };
            float size = group == 4 ? 0.38f : group == 7 ? 0.76f : 1.05f;
            if(satellite == 0){
                add(first + i, labels[i], biomes[i], star, orbit, size);
            }else{
                add(first + i, labels[i], biomes[i], worlds[first + group], 1.05f + satellite * 0.93f, 0.29f + 0.04f * satellite);
            }
        }
    }

    private static void add(int level, String label, WorldBiome biome, Planet parent, float orbit, float size){
        ExpeditionWorld p = new ExpeditionWorld(level, label, biome, parent, size);
        worlds[level] = p;
        p.orbitRadius = orbit;
        p.orbitTime = Mathf.pow(orbit, 1.5f) * 1000f;
        parent.updateTotalRadius();
    }
}

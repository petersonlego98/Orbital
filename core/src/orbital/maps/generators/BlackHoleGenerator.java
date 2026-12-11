package orbital.maps.generators;

import arc.math.*;
import arc.struct.*;
import orbital.content.*;
import orbital.entities.Units;
import orbital.game.Team;
import orbital.gen.Unit;
import orbital.type.Sector;
import orbital.type.UnitType;
import orbital.world.*;

/**
 * Gargantua sector: a maximum-size empty-space map with the black hole at its centre, rock
 * islands carrying petronio ore in three depth bands (yellow outer, green mid, red inner),
 * the player's core shelf east of the hole and the Eclipse Herald fleet haunting the disk.
 */
public class BlackHoleGenerator extends BlankPlanetGenerator{
    /** Sector size in tiles: maximum used by this game (Gier uses 500). */
    public static final int size = 1024;

    @Override
    public int getSectorSize(Sector sector){
        return size;
    }

    @Override
    protected void generate(){
        int cx = width / 2, cy = height / 2;

        //empty void: the starfield background shows through everywhere
        tiles.eachTile(t -> t.setFloor(Blocks.empty.asFloor()));

        //distant rock islands, kept clear of the inner disk region around the hole
        for(int i = 0; i < 16; i++){
            float ang = rand.random((float)(Math.PI * 2));
            float dist = rand.random(460f, 900f);
            int ix = Mathf.clamp((int)(cx + Mathf.cos((float)ang) * dist), 40, width - 41);
            int iy = Mathf.clamp((int)(cy + Mathf.sin((float)ang) * dist), 40, height - 41);
            int rad = rand.random(6, 18);
            for(int x = ix - rad; x <= ix + rad; x++){
                for(int y = iy - rad; y <= iy + rad; y++){
                    if(!tiles.in(x, y)) continue;
                    float d = Mathf.dst(x, y, ix, iy) / rad;
                    if(d + rand.random(-0.12f, 0.12f) < 1f){
                        Tile t = tiles.get(x, y);
                        t.setFloor(Blocks.ferricStone.asFloor());
                        if(d > 0.82f && rand.chance(0.35f)) t.setBlock(Blocks.ferricStoneWall);
                    }
                }
            }
        }

        tiles.get(cx, cy).setBlock(Blocks.blackHole);

        //ore islands in three depth bands: deeper rings carry richer petronio
        oreIsland(cx, cy, cx + 55, cy, 115f, 170f, 10, Blocks.orePetronioYellow);
        oreIsland(cx, cy, cx + 55, cy, 68f, 110f, 8, Blocks.orePetronioGreen);
        oreIsland(cx, cy, cx + 55, cy, 36f, 62f, 6, Blocks.orePetronioRed);

        //player core on a small rock shelf inside the disk's outer reach, east of the hole:
        //without a core the sector is lost on entry (no player unit spawns)
        int coreX = cx + 55, coreY = cy;
        for(int x = coreX - 4; x <= coreX + 4; x++){
            for(int y = coreY - 4; y <= coreY + 4; y++){
                if(tiles.in(x, y)) tiles.get(x, y).setFloor(Blocks.ferricStone.asFloor());
            }
        }
        tiles.get(coreX, coreY).setBlock(Blocks.coreShard, Team.sharded);

        //the Eclipse Heralds: one of each variant haunting the disk at seeded orbits
        Seq<UnitType> heralds = Seq.with(
            UnitTypes.flareEclipseHerald, UnitTypes.eclipseEclipseHerald, UnitTypes.horizonEclipseHerald,
            UnitTypes.zenithEclipseHerald, UnitTypes.antumbraEclipseHerald, UnitTypes.avertEclipseHerald,
            UnitTypes.obviateEclipseHerald, UnitTypes.monoEclipseHerald, UnitTypes.polyEclipseHerald,
            UnitTypes.megaEclipseHerald, UnitTypes.evokeEclipseHerald, UnitTypes.inciteEclipseHerald,
            UnitTypes.emanateEclipseHerald, UnitTypes.quellEclipseHerald, UnitTypes.disruptEclipseHerald,
            UnitTypes.quadEclipseHerald, UnitTypes.octEclipseHerald, UnitTypes.alphaEclipseHerald,
            UnitTypes.betaEclipseHerald, UnitTypes.gammaEclipseHerald
        );
        for(UnitType type : heralds){
            spawnHerald(type, cx, cy, rand.random(Mathf.PI * 2f), rand.random(60f, 240f));
        }
        //escorts holding station just east of the hole, near the player's core shelf
        for(int i = 0; i < 6; i++){
            spawnHerald(heralds.get(i), cx, cy, rand.random(-0.9f, 0.9f), rand.random(62f, 85f));
        }

        //orbital fragments: resource asteroids drifting in orbit at the three depth bands
        //tile distances 60-75 (red), 88-112 (green), 130-168 (yellow); the dive loop steers them
        for(int i = 0; i < 4; i++){
            spawnFragment(cx, cy, rand.random(Mathf.PI * 2f), rand.random(60f, 75f));
            spawnFragment(cx, cy, rand.random(Mathf.PI * 2f), rand.random(88f, 112f));
            spawnFragment(cx, cy, rand.random(Mathf.PI * 2f), rand.random(130f, 168f));
        }
    }

    private void spawnFragment(int cx, int cy, float ang, float distTiles){
        int hx = Mathf.clamp((int)(cx + Mathf.cos(ang) * distTiles), 16, width - 17);
        int hy = Mathf.clamp((int)(cy + Mathf.sin(ang) * distTiles), 16, height - 17);
        Unit unit = UnitTypes.orbitalFragment.create(Team.crux);
        Tile spawn = tiles.get(hx, hy);
        unit.set(spawn.worldx(), spawn.worldy());
        unit.rotation = ang * Mathf.radDeg;
        unit.add();
        Units.notifyUnitSpawn(unit);
    }

    /** One rock island in a depth band, its rim walls carrying the band's petronio ore. */
    private void oreIsland(int cx, int cy, int coreX, int coreY, float minDist, float maxDist, int count, Block ore){
        for(int i = 0; i < count; i++){
            float ang = rand.random(Mathf.PI * 2f);
            float dist = rand.random(minDist, maxDist);
            int rad = rand.random(5, 9);
            int ix = Mathf.clamp((int)(cx + Mathf.cos(ang) * dist), rad + 4, width - rad - 5);
            int iy = Mathf.clamp((int)(cy + Mathf.sin(ang) * dist), rad + 4, height - rad - 5);
            if(Mathf.dst(ix, iy, coreX, coreY) < 18f) continue;
            for(int x = ix - rad; x <= ix + rad; x++){
                for(int y = iy - rad; y <= iy + rad; y++){
                    if(!tiles.in(x, y)) continue;
                    float d = Mathf.dst(x, y, ix, iy) / rad;
                    if(d + rand.random(-0.12f, 0.12f) < 1f){
                        Tile t = tiles.get(x, y);
                        t.setFloor(Blocks.ferricStone.asFloor());
                        if(d > 0.72f && rand.chance(0.75f)){
                            t.setBlock(Blocks.ferricStoneWall);
                            if(rand.chance(0.55f)) t.setOverlay(ore);
                        }
                    }
                }
            }
        }
    }

    private void spawnHerald(UnitType type, int cx, int cy, float ang, float dist){
        int hx = Mathf.clamp((int)(cx + Mathf.cos(ang) * dist), 16, width - 17);
        int hy = Mathf.clamp((int)(cy + Mathf.sin(ang) * dist), 16, height - 17);
        Unit unit = type.create(Team.crux);
        Tile spawn = tiles.get(hx, hy);
        unit.set(spawn.worldx(), spawn.worldy());
        unit.rotation = ang * Mathf.radDeg + 90f;
        unit.vel.trns(unit.rotation, type.speed * 0.7f);
        unit.add();
        Units.notifyUnitSpawn(unit);
    }
}

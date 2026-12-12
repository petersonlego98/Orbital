package orbital.maps.generators;

import orbital.type.*;
import orbital.world.*;

/**
 * Planet-level generator for Krios-0. Sector terrain is produced by
 * {@link KriosSectorGenerator}; this class supplies the sector size and landing rules.
 * Preset sectors override the terrain generator with the same class (see SectorPresets).
 */
public class KriosPlanetGenerator extends BlankPlanetGenerator{

    @Override
    public int getSectorSize(Sector sector){
        return KriosSectorGenerator.size;
    }

    /** Every sector of Krios-0 is landable once unlocked, numbered ones included. */
    @Override
    public boolean allowLanding(Sector sector){
        return true;
    }

    @Override
    public void generate(Tiles tiles, Sector sector, WorldParams params){
        new KriosSectorGenerator(sector).generate(tiles, params);
    }
}

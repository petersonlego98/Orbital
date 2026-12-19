package orbital.game;

import orbital.type.Sector;

/** Stable navigation units, independent of the current orbital animation. */
public enum FreightRoute{
    direct, economy, corridor;

    public static final int speed = 10;

    public int distance(Sector from, Sector to){
        int base = from.planet == to.planet
            ? 100 + Math.round(Math.min(2f, from.tile.v.dst(to.tile.v)) * 50f)
            : 300 + Math.min(200, Math.round(Math.abs(from.planet.orbitRadius - to.planet.orbitRadius) * 10f))
                + (from.planet.solarSystem == to.planet.solarSystem ? 0 : 100);
        return switch(this){
            case direct -> base;
            case economy -> (base * 6 + 4) / 5;
            case corridor -> (base * 3 + 3) / 4;
        };
    }

    public static int seconds(int distance){
        return (distance + speed - 1) / speed;
    }

    public int fuel(int distance, int load){
        // Corridor savings are already in the effective distance.
        int rate = this == economy ? 7 : 10;
        return (distance * (1000 + load) * rate + 199999) / 200000;
    }
}

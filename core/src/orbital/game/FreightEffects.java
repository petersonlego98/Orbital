package orbital.game;

import arc.*;
import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import orbital.content.*;
import orbital.entities.Effect;
import orbital.gen.*;
import orbital.graphics.g3d.*;
import orbital.world.*;

import static orbital.Vars.*;

/** Ships leaving, reaching and waiting in the sector the player is in. */
public final class FreightEffects{
    private static final float scale = 0.62f, duration = 210f;
    private static final int most = 4, room = 2;
    //the seed travels in the rotation, so the parked ship stands exactly as it landed
    private static final Effect ship = new Effect(duration, 4000f, e -> SectorFlight.draw(e.x, e.y, e.fin(), Boolean.TRUE.equals(e.data), scale, (int)e.rotation));

    private static float landed;
    private static int landing = -1;

    public static void play(Building base, boolean arriving){
        if(headless || base == null) return;
        Sounds.padLaunch.at(base.x, base.y, arriving ? 0.8f : 1f);
        int spot = arriving ? park(base) : takeOff();
        float x = spot == -1 ? base.x : Point2.x(spot) * tilesize, y = spot == -1 ? base.y : Point2.y(spot) * tilesize;
        if(arriving){
            landing = spot;
            landed = Time.time + duration;
        }else{
            Fx.launchPod.at(x, y);
        }
        ship.at(x, y, seed(spot), arriving);
    }

    private static int seed(int spot){
        return spot == -1 ? 1 : Math.abs(spot * 31) % 997;
    }

    private static @Nullable SectorInfo info(){
        return state.isCampaign() && state.rules.sector != null ? state.rules.sector.info : null;
    }

    /** Takes one ship out of the sector. @return the place it stood at, or -1 */
    public static int takeOff(){
        SectorInfo info = info();
        if(info == null || info.ships == null || info.ships.length == 0) return -1;
        int spot = info.ships[info.ships.length - 1];
        info.ships = java.util.Arrays.copyOf(info.ships, info.ships.length - 1);
        return spot;
    }

    private static int park(Building base){
        SectorInfo info = info();
        if(info == null) return -1;
        int[] ships = info.ships == null ? new int[0] : info.ships;
        //a full yard gives up its oldest ship
        if(ships.length >= most) ships = java.util.Arrays.copyOfRange(ships, 1, ships.length);
        int spot = find(base, ships, -1);
        if(spot == -1) return -1;
        ships = java.util.Arrays.copyOf(ships, ships.length + 1);
        ships[ships.length - 1] = spot;
        info.ships = ships;
        return spot;
    }

    /** Nearest open ground around the core that no building and no other ship takes. */
    private static int find(Building base, int[] ships, int skip){
        for(int ring = base.block.size / 2 + room + 2; ring < 34; ring++){
            for(int i = 0; i < 16; i++){
                int x = base.tileX() + Mathf.round(Mathf.cosDeg(45f + i * 22.5f) * ring), y = base.tileY() + Mathf.round(Mathf.sinDeg(45f + i * 22.5f) * ring);
                if(!open(x, y)) continue;
                boolean taken = false;
                for(int j = 0; j < ships.length; j++) taken |= j != skip && Mathf.dst(x, y, Point2.x(ships[j]), Point2.y(ships[j])) < room * 2 + 2;
                if(!taken) return Point2.pack(x, y);
            }
        }
        return -1;
    }

    private static boolean open(int cx, int cy){
        for(int x = cx - room; x <= cx + room; x++){
            for(int y = cy - room; y <= cy + room; y++){
                Tile tile = world.tile(x, y);
                if(tile == null || tile.build != null || tile.solid() || tile.floor() == Blocks.empty || tile.floor().isDeep()) return false;
            }
        }
        return true;
    }

    /** Draws the ships that stay in the sector; one steps aside when something is built under it. */
    public static void drawParked(){
        SectorInfo info = info();
        if(headless || info == null || state.rules.defaultTeam == null) return;
        Building base = state.rules.defaultTeam.core();
        if(base == null) return;
        //the ship that brought the colony
        if(info.ships == null && park(base) == -1) info.ships = new int[0];
        for(int i = 0; i < info.ships.length; i++){
            int spot = info.ships[i];
            if(spot == landing){
                if(Time.time < landed && landed - Time.time <= duration) continue;
                landing = -1;
            }
            if(!open(Point2.x(spot), Point2.y(spot))){
                int other = find(base, info.ships, i);
                if(other == -1) continue;
                info.ships[i] = spot = other;
            }
            float x = Point2.x(spot) * tilesize, y = Point2.y(spot) * tilesize;
            if(Core.camera.bounds(Tmp.r1).grow(90f).contains(x, y)) SectorFlight.draw(x, y, 1f, true, scale, seed(spot));
        }
    }
}

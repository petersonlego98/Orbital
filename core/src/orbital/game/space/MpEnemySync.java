package orbital.game.space;

import arc.math.*;
import arc.struct.*;
import orbital.game.multiplayer.MpPackets.*;
import orbital.game.space.SpaceBattle.*;

/** Only movement is delayed. Membership, damage and selection follow the newest complete snapshot. */
final class MpEnemySync{
    private final IntMap<Ship> live = new IntMap<>();
    private final IntMap<EnemyState> before = new IntMap<>(), after = new IntMap<>();

    void apply(SpaceBattle battle, Snapshot latest, Snapshot a, Snapshot b, float alpha){
        live.clear();
        before.clear();
        after.clear();
        for(Ship ship : battle.enemies) live.put(ship.enemyId, ship);
        for(EnemyState e : a.enemies) before.put(e.enemyId, e);
        for(EnemyState e : b.enemies) after.put(e.enemyId, e);

        battle.enemies.clear();
        for(EnemyState cur : latest.enemies){
            if(cur.health <= 0f) continue;
            Kind kind = cur.kind == 1 || cur.kind == 3 ? Kind.brood : Kind.drone;
            Ship ship = live.get(cur.enemyId);
            if(ship == null || ship.kind != kind) ship = new Ship(kind);
            ship.enemyId = cur.enemyId;
            battle.enemies.add(ship);
            EnemyState end = after.get(cur.enemyId, cur);
            EnemyState start = before.get(cur.enemyId, end);
            ship.pos.set(Mathf.lerp(start.x, end.x, alpha), Mathf.lerp(start.y, end.y, alpha), Mathf.lerp(start.z, end.z, alpha));
            ship.vel.set(Mathf.lerp(start.vx, end.vx, alpha), Mathf.lerp(start.vy, end.vy, alpha), Mathf.lerp(start.vz, end.vz, alpha));
            ship.yaw = start.yaw + ((end.yaw - start.yaw + 540f) % 360f - 180f) * alpha;
            ship.roll = Mathf.lerp(start.roll, end.roll, alpha);
            ship.zenith = cur.kind == 2;
            ship.health = cur.health;
            ship.flash = cur.flash;
            ship.age = cur.age;
            if(cur.kind == 3) poseBoss(ship, cur, latest.wave);
            else ship.arachnus = null;
        }
        if(battle.focus != null && !battle.enemies.contains(battle.focus, true)){
            battle.focus = null;
            battle.focusLeg = -1;
        }
    }

    private static void poseBoss(Ship ship, EnemyState cur, int wave){
        int scale = Arachnus.multiplier(wave, cur.arachnusIndex);
        if(ship.arachnus == null || ship.arachnus.index != cur.arachnusIndex || ship.arachnus.scale != scale){
            ship.arachnus = new Arachnus(scale, cur.arachnusIndex);
        }
        Arachnus boss = ship.arachnus;
        boss.aim.set(cur.aimX, cur.aimY, cur.aimZ);
        for(int j = 0; j < boss.legs.length; j++) boss.legs[j].health = (cur.legs[j] & 255) * boss.legHealth / 255f;
        boss.pose(ship);
    }
}

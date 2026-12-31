package orbital.game.moba;

import orbital.game.moba.MobaMatch.*;
import java.util.List;

/** The entire file follows the same path around allied structures, even at different speeds. */
final class MobaMinionRoute{
    private MobaMinionRoute(){}

    static float offset(Minion m, float progress, List<Structure> structures){
        float offset = 0f;
        for(int i = 0; i < structures.size(); i++){
            Structure s = structures.get(i);
            if(!s.alive || s.isCore || s.team != m.team || s.lane != m.lane) continue;
            float distance = Math.abs(progress - s.p);
            if(distance >= 13f) continue;
            float ramp = Math.min(1f, (13f - distance) / 9f);
            offset = Math.max(offset, (s.radius + m.radius + 0.25f) * ramp);
        }
        return m.team == 0 ? -offset : offset;
    }

    static boolean detour(MobaMatch game, Minion m, float np, float dt, float offset){
        int lane = (int)m.lane;
        // Fast variants must be able to follow the ramp even when leading the wave.
        float clearance = MobaMatch.lateralLimit(m) + 2 * m.radius;
        float shift = Math.min(Math.abs(offset - m.lateral), Math.max(2.6f, m.effSpeed() * 0.4f) * dt);
        float lateral = m.lateral + Math.copySign(shift, offset - m.lateral);
        float[] next = game.map.walkerPos(lane, np, lateral);
        if(game.blocked(m, next[0], next[1])){
            // Two allies may block each other's sideways return after a fight.
            // Keep moving along the current line when the way ahead is clear.
            Entity obstacle = game.blocker(m, next[0], next[1]);
            if(obstacle instanceof Minion front && front.team == m.team && front.lane == m.lane
                && (front.p - m.p) * (np - m.p) > 0f && Math.abs(front.lateral) + 0.3f < Math.abs(m.lateral)
                && Math.abs(m.lateral) < clearance && Math.abs(offset) >= 2.5f){
                float out = Math.copySign(Math.min(clearance, Math.abs(m.lateral) + 2.6f * dt), m.lateral);
                float[] side = game.map.walkerPos(lane, m.p, out);
                if(!game.blocked(m, side[0], side[1])){
                    m.x = side[0];
                    m.y = side[1];
                    m.lateral = out;
                }
                return false;
            }
            if(shift == 0f) return false;
            float[] straight = game.map.walkerPos(lane, np, m.lateral);
            if(obstacle instanceof Minion other && other.team == m.team && other.lane == m.lane
                && ((m.p - other.p) * (np - m.p) > 0f || (m.p == other.p && m.id < other.id))
                && !game.blocked(m, straight[0], straight[1])){
                next = straight;
                lateral = m.lateral;
            }else{
                if(!(obstacle instanceof Structure)) return false;
                next = game.map.walkerPos(lane, m.p, lateral);
                if(game.blocked(m, next[0], next[1])) return false;
                np = m.p;
            }
        }
        boolean advanced = np != m.p;
        m.lateral = lateral;
        m.p = np;
        m.x = next[0];
        m.y = next[1];
        return advanced;
    }
}

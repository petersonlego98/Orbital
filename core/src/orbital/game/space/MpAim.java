package orbital.game.space;

import orbital.game.multiplayer.MpPackets.Message;
import orbital.game.space.SpaceBattle.*;

/** Maps client selections to live host ships. Damage and weapon range stay on the host. */
final class MpAim{
    private int lastHits, lastFocus, lastLeg = -1;
    private boolean held;

    boolean changed(SpaceBattle battle){
        int id = battle.focus == null ? 0 : battle.focus.enemyId;
        return battle.firing || held || lastFocus != id || lastLeg != battle.focusLeg;
    }

    void capture(SpaceBattle battle, Message input){
        input.firing = held = battle.firing;
        input.focusId = lastFocus = battle.focus == null ? 0 : battle.focus.enemyId;
        input.focusLeg = lastLeg = battle.focusLeg;
        input.sightX = battle.sight.x;
        input.sightY = battle.sight.y;
        input.sightZ = battle.sight.z;
    }

    static Ship find(SpaceBattle battle, int id){
        if(id > 0){
            for(Ship enemy : battle.enemies){
                if(enemy.enemyId == id && !enemy.dead()) return enemy;
            }
        }
        return null;
    }

    static void apply(SpaceBattle battle, RemoteOct oct, Message input){
        oct.firing = input.firing;
        oct.sight.set(input.sightX, input.sightY, input.sightZ);
        oct.focus = find(battle, input.focusId);
        int leg = input.focusLeg;
        oct.focusLeg = oct.focus != null && oct.focus.arachnus != null && leg >= 0 && leg < Arachnus.count
            && oct.focus.arachnus.legs[leg].alive() ? leg : -1;
    }

    void confirm(SpaceBattle battle, int hits){
        if(hits > lastHits){
            battle.hitTime = SpaceBattle.hitDuration;
            lastHits = hits;
        }
    }
}

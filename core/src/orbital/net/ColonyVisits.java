package orbital.net;

import arc.*;
import arc.struct.*;
import orbital.core.GameState.State;
import orbital.game.EventType.*;
import orbital.gen.Player;
import static orbital.Vars.*;

public final class ColonyVisits{
    private static final ObjectSet<Player> collaborators = new ObjectSet<>();
    private static boolean restricted;

    public static boolean canInvite(){
        return state.isCampaign() && net.server() && EosLobbies.ownsCurrentLobby() && !EosLobbies.id().isEmpty();
    }

    public static void install(Administration admins){
        Events.on(PlayerLeave.class, e -> collaborators.remove(e.player));
        Events.on(StateChangeEvent.class, e -> {
            if(e.to == State.menu){
                restricted = false;
                collaborators.clear();
            }
        });
        admins.addActionFilter(action -> !restricted || !state.isCampaign() || action.player.isLocal() ||
            collaborators.contains(action.player) || action.type == Administration.ActionType.pingLocation ||
            action.type == Administration.ActionType.respawn);
    }

    public static boolean enabled(){
        return restricted;
    }

    public static void enable(boolean value){
        if(!net.server() || !state.isCampaign()) return;
        restricted = value;
        if(!value) collaborators.clear();
    }

    public static boolean allowed(Player guest){
        return collaborators.contains(guest);
    }

    public static void allow(Player guest, boolean value){
        if(!restricted || !net.server() || !state.isCampaign()) return;
        if(value) collaborators.add(guest);
        else collaborators.remove(guest);
    }
}

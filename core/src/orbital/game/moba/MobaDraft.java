package orbital.game.moba;

import java.util.*;

/** Explicit choices take precedence. Unchosen players fill the smaller team first. */
final class MobaDraft{
    private final String[] seats = new String[10];

    MobaDraft(){
        Arrays.fill(seats, "");
    }

    void retain(Set<String> members){
        for(int i = 0; i < seats.length; i++) if(!members.contains(seats[i])) seats[i] = "";
    }

    boolean reserve(String id, int at){
        if(id.isEmpty() || at < 0 || at >= seats.length || !seats[at].isEmpty()) return false;
        for(int i = 0; i < seats.length; i++) if(id.equals(seats[i])) seats[i] = "";
        seats[at] = id;
        return true;
    }

    String occupant(int index){ return seats[index]; }

    boolean sync(String[] snapshot){
        Set<String> unique = new HashSet<>();
        for(String id : snapshot) if(!id.isEmpty() && (id.length() > 64 || !unique.add(id))) return false;
        System.arraycopy(snapshot, 0, seats, 0, seats.length);
        return true;
    }

    String[] complete(Set<String> members){
        retain(members);
        String[] result = seats.clone();
        int[] count = new int[2];
        for(int i = 0; i < seats.length; i++) if(!seats[i].isEmpty()) count[i / 5]++;
        for(String id : members){
            if(Arrays.asList(result).contains(id)) continue;
            int team = count[0] <= count[1] ? 0 : 1;
            int pos = 5 * team;
            while(!result[pos].isEmpty()) pos++;
            result[pos] = id;
            count[team]++;
        }
        return result;
    }
}

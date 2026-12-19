package orbital.game;

import orbital.content.Items;
import orbital.type.Item;

/** The three local offers. Resolve content at use time, after the game has loaded. */
public enum LocalContract{
    supply(300, 75, 1440),
    urgent(150, 100, 30),
    research(100, 200, 2880);

    public final int goal, reward, minutes;

    LocalContract(int goal, int reward, int minutes){
        this.goal = goal;
        this.reward = reward;
        this.minutes = minutes;
    }

    public Item input(){
        return switch(this){
            case supply -> Items.copper;
            case urgent -> Items.lead;
            case research -> Items.graphite;
        };
    }

    public Item output(){
        return this == supply ? Items.lead : Items.copper;
    }

    public long duration(){
        return minutes * 60000L;
    }
}

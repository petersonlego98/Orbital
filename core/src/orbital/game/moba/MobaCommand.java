package orbital.game.moba;

/** The session supplies the acting champion separately from the player's input. */
public final class MobaCommand{
    public enum Action{ move, attack, cast, learn, buy, deploy, recall, regen, spell }
    public final Action action;
    public final int index, target;
    public final float x, y;

    public MobaCommand(Action action, int index, int target, float x, float y){
        this.action = action;
        this.index = index;
        this.target = target;
        this.x = x;
        this.y = y;
    }

    public static MobaCommand move(float x, float y){
        return new MobaCommand(Action.move, 0, 0, x, y);
    }

    public static MobaCommand use(Action action, int index, int target){
        return new MobaCommand(action, index, target, 0f, 0f);
    }

    /** Battle spell (dash) towards (x, y); a zero vector dashes towards the enemy core. */
    public static MobaCommand spell(float x, float y){
        return new MobaCommand(Action.spell, 0, 0, x, y);
    }
}

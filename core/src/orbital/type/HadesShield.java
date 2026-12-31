package orbital.type;

import arc.graphics.*;

/** Ship shield identities. The keys also identify equipped modules in saves. */
public enum HadesShield{
    alpha(Color.valueOf("ffb740"), Color.valueOf("fff8dc")),
    impulse(Color.valueOf("ff6424"), Color.valueOf("ffd08a")),
    regenerating(Color.valueOf("4dff86"), Color.valueOf("c8ffd8")),
    omega(Color.valueOf("4f86ff"), Color.valueOf("b8d0ff")),
    blast(Color.valueOf("ff5252"), Color.valueOf("ffc0b0")),
    mirror(Color.valueOf("3ce4ff"), Color.valueOf("ffffff")),
    ally(Color.valueOf("c07bff"), Color.valueOf("ecd6ff")),
    motion(Color.valueOf("ffe23a"), Color.valueOf("fff7b0"));

    public final Color color, accent;

    HadesShield(Color color, Color accent){
        this.color = color;
        this.accent = accent;
    }

    public String blockName(){
        return "force-projector-" + name();
    }
}

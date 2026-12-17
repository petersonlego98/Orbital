package orbital.content;

import arc.graphics.*;

/** Orbital art direction by permanent expedition level. Independent of terrain and save data. */
public final class WorldStyle{
    public final Color low, mid, high;
    public final float frequency, feature, tilt;

    private WorldStyle(String colors, float frequency, float feature, float tilt){
        low = Color.valueOf(colors.substring(0, 6));
        mid = Color.valueOf(colors.substring(7, 13));
        high = Color.valueOf(colors.substring(14));
        this.frequency = frequency;
        this.feature = feature;
        this.tilt = tilt;
    }

    // Feature controls sea level, turbulence or mineral exposure depending on material.
    public static WorldStyle at(int level){
        return switch(level){
            case 4 -> new WorldStyle("15192b 465065 a2a7ac", 1f, .5f, 0f);
            case 5 -> new WorldStyle("342c39 b65e41 f8be73", .83f, .28f, 0f);
            case 7 -> new WorldStyle("1c1116 735349 d5ac86", .62f, .12f, 0f);
            case 9 -> new WorldStyle("663537 e39247 ffe5a2", .82f, .16f, 0f);
            case 10 -> new WorldStyle("633055 de9060 ffedc4", 1f, .5f, -.32f);
            case 14 -> new WorldStyle("272431 888796 e9e6db", 1.34f, .94f, 0f);
            case 15 -> new WorldStyle("131522 562520 ff992b", 1.33f, .22f, 0f);
            case 17 -> new WorldStyle("142e67 509bdf ddfbff", .68f, .15f, 0f);
            case 20 -> new WorldStyle("08224c 12a9b8 b7f5af", 1.36f, .81f, .25f);
            case 24 -> new WorldStyle("111b36 35559f 9eceff", .72f, .7f, 0f);
            case 25 -> new WorldStyle("321857 9161ca ffd6e7", .54f, .93f, .68f);
            case 27 -> new WorldStyle("072e37 2c9359 d6e88e", 1.38f, .42f, 0f);
            case 30 -> new WorldStyle("0a2947 3f9da7 e1fff3", .36f, .24f, -.64f);
            case 34 -> new WorldStyle("522b19 c17c45 f9d993", .83f, .3f, 0f);
            case 35 -> new WorldStyle("05222b 147960 85ffb8", .63f, .19f, 0f);
            case 37 -> new WorldStyle("16134e 4679dd b4a6ff", .66f, .56f, 0f);
            case 40 -> new WorldStyle("250d26 982034 ffc559", .61f, .91f, .42f);
            case 44 -> new WorldStyle("351949 a373ce ffd1fa", 1.4f, .45f, 0f);
            case 45 -> new WorldStyle("400f18 bb3825 ffb557", 1.48f, .72f, -.18f);
            case 47 -> new WorldStyle("0c0a30 4938af 38cfff", .76f, .83f, 0f);
            case 50 -> new WorldStyle("122b49 91a837 fff2a2", .65f, .11f, -.5f);
            case 54 -> new WorldStyle("342c1b 9a7a39 fff3af", 1.3f, .22f, 0f);
            case 55 -> new WorldStyle("200d27 902765 ff7acd", 1.42f, .4f, 0f);
            case 57 -> new WorldStyle("793f45 d6a77f fff3cf", 1.44f, .9f, 0f);
            case 60 -> new WorldStyle("070f21 29385f c8afff", .51f, .14f, .58f);
            case 64 -> new WorldStyle("451b29 a53741 fff4df", .88f, .35f, 0f);
            case 65 -> new WorldStyle("325663 9edbd4 ffffff", 1.45f, .93f, 0f);
            case 67 -> new WorldStyle("1a3446 549987 efffc6", 1.6f, .34f, 0f);
            case 70 -> new WorldStyle("00203e 008ab1 a0fff4", 1.12f, .94f, -.22f);
            case 74 -> new WorldStyle("323b67 8cabdd f4ffff", .56f, .77f, 0f);
            case 75 -> new WorldStyle("091341 3055bf acdbff", .74f, .12f, .33f);
            case 77 -> new WorldStyle("570d26 eb6875 ffe9e3", .66f, .24f, 0f);
            case 80 -> new WorldStyle("220f56 a358de ffc1fa", .91f, .7f, .18f);
            case 84 -> new WorldStyle("101f1b 487d58 b9f9aa", 1.31f, .61f, 0f);
            case 85 -> new WorldStyle("351728 902542 ff945d", 1.36f, .86f, 0f);
            case 87 -> new WorldStyle("032c37 22ab79 e6ff95", 1.7f, .66f, 0f);
            case 90 -> new WorldStyle("062349 528358 ffdb91", .87f, .48f, -.72f);
            case 94 -> new WorldStyle("150e32 6148a2 b3abff", .78f, .52f, 0f);
            case 95 -> new WorldStyle("754c29 e9c68e fffbea", 1.23f, .37f, -.55f);
            case 97 -> new WorldStyle("1b301a 72a22d eaff91", .8f, .62f, 0f);
            case 100 -> new WorldStyle("11112a 425b91 ffe47a", 1.2f, .99f, .73f);
            default -> null;
        };
    }
}

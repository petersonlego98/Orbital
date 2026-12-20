package orbital.game.multiplayer;

import arc.Core;

import java.security.SecureRandom;

/** Each session retains its ID across route changes, even when two processes share settings. */
public final class MpPlayerIdentity{
    private static final SecureRandom random = new SecureRandom();

    private MpPlayerIdentity(){}

    public static long id(){
        return random.nextLong() | 1L;
    }

    public static String name(){
        try{
            if(Core.settings != null){
                String name = Core.settings.getString("name", "");
                if(name != null && !name.trim().isEmpty()) return trim(name.trim());
            }
        }catch(Throwable ignored){}
        return "Oct";
    }

    public static String trim(String raw){
        if(raw == null) return "Oct";
        String clean = raw.trim();
        if(clean.isEmpty()) return "Oct";
        return clean.length() > 20 ? clean.substring(0, 20) : clean;
    }
}

package orbital.game.multiplayer;

import java.security.SecureRandom;
import java.util.Locale;

/** Short readable room code. Ambiguous 0/O and 1/I/L are excluded. */
public final class ShortCode{
    public static final String alphabet = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    public static final int length = 6;
    private static final SecureRandom random = new SecureRandom();

    private ShortCode(){}

    public static String generate(){
        StringBuilder out = new StringBuilder(length);
        for(int i = 0; i < length; i++) out.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return out.toString();
    }

    /** Uppercases and removes separators; returns "" for malformed input. */
    public static String normalize(String raw){
        if(raw == null) return "";
        String clean = raw.trim().toUpperCase(Locale.ROOT).replace("-", "").replace(" ", "");
        if(clean.length() < 5 || clean.length() > 6) return "";
        for(int i = 0; i < clean.length(); i++){
            if(alphabet.indexOf(clean.charAt(i)) < 0) return "";
        }
        return clean;
    }

    public static boolean isValid(String code){
        return !normalize(code).isEmpty();
    }
}

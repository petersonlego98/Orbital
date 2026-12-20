package orbital.game.multiplayer;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Parses and builds both the game's own deep link and the HTTPS App Link reserved for the same rooms. */
public final class InviteLink{
    private InviteLink(){}

    public static String ownLink(String code){
        return MpConfig.linkSchemeBase + ShortCode.normalize(code);
    }

    public static String httpsLink(String code){
        return MpConfig.linkHttpsBase + ShortCode.normalize(code);
    }

    /** @return normalized room code, or "" when the input is not a battle invite (e.g. orbital://host:port game server). */
    public static String parse(String raw){
        if(raw == null) return "";
        String trimmed = raw.trim();
        if(trimmed.isEmpty()) return "";
        try{
            URI uri = new URI(trimmed);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost();
            String path = uri.getPath() == null ? "" : uri.getPath();
            String code = fromQuery(uri.getQuery());

            if("orbital".equals(scheme)){
                //orbital://battle/CODE (host = "battle") or orbital:///battle/CODE
                if("battle".equalsIgnoreCase(host) || "join".equalsIgnoreCase(host)){
                    if(code.isEmpty()) code = lastSegment(path);
                    return ShortCode.normalize(code);
                }
                String combined = host == null ? path : host + path;
                if(combined != null){
                    String normalizedPath = combined.startsWith("/") ? combined.substring(1) : combined;
                    if(normalizedPath.regionMatches(true, 0, "battle/", 0, 7) || normalizedPath.regionMatches(true, 0, "join/", 0, 5)){
                        if(code.isEmpty()) code = lastSegment(normalizedPath);
                        return ShortCode.normalize(code);
                    }
                }
                //Existing orbital://host:port server links are not battle rooms.
                return "";
            }
            if("https".equals(scheme) || "http".equals(scheme)){
                String httpsBase = MpConfig.linkHttpsBase;
                boolean knownHost = host != null && (("orbital.game".equalsIgnoreCase(host)) || matchesConfiguredHost(httpsBase, host, uri.getPort()));
                if(!knownHost) return "";
                String lower = path == null ? "" : path.toLowerCase(Locale.ROOT);
                if(lower.contains("/battle/") || lower.startsWith("/battle")){
                    if(code.isEmpty()) code = lastSegment(path);
                    return ShortCode.normalize(code);
                }
            }
        }catch(Exception ignored){
        }
        return "";
    }

    private static boolean matchesConfiguredHost(String base, String host, int port){
        try{
            URI b = new URI(base);
            if(b.getHost() == null || !b.getHost().equalsIgnoreCase(host)) return false;
            return port == -1 || b.getPort() == -1 || b.getPort() == port;
        }catch(Exception e){
            return false;
        }
    }

    private static String fromQuery(String query){
        if(query == null) return "";
        for(String pair : query.split("&")){
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            if(key.equalsIgnoreCase("code") || key.equalsIgnoreCase("room")){
                String value = eq < 0 ? "" : pair.substring(eq + 1);
                try{
                    return URLDecoder.decode(value, StandardCharsets.UTF_8.name());
                }catch(Exception e){
                    return value;
                }
            }
        }
        return "";
    }

    private static String lastSegment(String path){
        if(path == null) return "";
        String clean = path;
        while(clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        int slash = clean.lastIndexOf('/');
        return slash < 0 ? clean : clean.substring(slash + 1);
    }
}

package orbital.service;

/**
 * Kill switches for the optional external services. Everything is OFF unless the launcher opts in
 * from a local, untracked configuration file.
 *
 * <p>A fresh clone therefore runs fully offline: it never contacts Cloudflare, Supabase or Epic
 * Online Services. The flags are read from system properties so the Android and desktop launchers
 * can set them before the game starts, and so tests can exercise both states.</p>
 */
public final class ServiceFlags{
    private static final String PREFIX = "orbital.service.";

    private ServiceFlags(){
    }

    /** @return whether the Cloudflare Worker API is enabled. */
    public static boolean cloudflare(){
        return enabled("cloudflare");
    }

    /** @return whether the Supabase Edge Functions fallback is enabled. */
    public static boolean supabase(){
        return enabled("supabase");
    }

    /** @return whether Epic Online Services (identity, lobbies and P2P) is enabled. */
    public static boolean eos(){
        return enabled("eos");
    }

    /** @return whether any external service is enabled. */
    public static boolean any(){
        return cloudflare() || supabase() || eos();
    }

    /** Read on every call, so changing the system property takes effect immediately. */
    private static boolean enabled(String name){
        return Boolean.parseBoolean(System.getProperty(PREFIX + name, "false"));
    }
}

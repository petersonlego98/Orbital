package orbital.core;

import orbital.Vars;

import static arc.Core.settings;

/**
 * Persisted interface layout request.
 *
 * <p>By default the launcher decides: ARM devices get the touch layout and x86/x64 devices get the
 * desktop layout. The player can override it under Settings &gt; Advanced Graphics:</p>
 * <ul>
 *     <li>{@link #arm}: touch interface on a vertical screen;</li>
 *     <li>{@link #landscape}: touch interface on a horizontal screen, with its own arrangement;</li>
 *     <li>{@link #x86}: desktop interface on a horizontal screen.</li>
 * </ul>
 *
 * <p>Vertical and horizontal share the touch interface, so switching between them is immediate: the
 * screen rotates and the HUD, menu and dialogs rearrange themselves. Crossing between the touch and
 * the desktop interface rebuilds everything that depends on {@code Vars.mobile} and needs a restart;
 * until then the running layout <b>and</b> its orientation stay as they are, so the player never
 * sees one interface on the other one's screen. Battle Royale stays landscape whatever the layout.</p>
 */
public final class UiLayoutPreference{
    /** Settings key holding the requested layout. */
    public static final String key = "uilayout";
    /** Keep the launcher's ABI detection. */
    public static final String auto = "auto";
    /** Touch interface on a vertical screen, even on desktop or x86 Android. */
    public static final String arm = "arm";
    /** Touch interface arranged for a horizontal screen, even on desktop or x86 Android. */
    public static final String landscape = "landscape";
    /** Force the desktop interface, even on ARM Android. */
    public static final String x86 = "x86";

    /** What the launcher detected, before any request changed the flags. */
    private static boolean detectedDesktop, detectedTestMobile;
    /** Interface built at startup; null until {@link #apply()} runs. */
    private static Boolean runningDesktop;
    /** Last request the running interface could follow without a restart. */
    private static String running = auto;

    private UiLayoutPreference(){
    }

    /** Requested layout, never null. Unknown values normalize to {@link #auto}. */
    public static String get(){
        return normalize(settings == null ? null : settings.getString(key, auto));
    }

    /** Stores a layout value; invalid values normalize to {@link #auto}. */
    public static void set(String value){
        if(settings != null) settings.put(key, normalize(value));
    }

    /** @return true when no explicit layout was chosen. */
    public static boolean isAuto(){
        return auto.equals(get());
    }

    /** @return true when the screen should be landscape for the interface that is running now. */
    public static boolean isLandscape(){
        String value = get();
        if(runningDesktop == null) return isLandscape(value, Vars.desktopUI);
        //a request that waits for the restart must not rotate the screen of the old interface
        if(!requiresRestart(value)) running = value;
        return isLandscape(running, detectedDesktop);
    }

    /** Resolves the screen orientation for a layout value on a device of the given ABI class. */
    public static boolean isLandscape(String value, boolean x86Device){
        String normalized = normalize(value);
        if(arm.equals(normalized)) return false;
        if(x86.equals(normalized) || landscape.equals(normalized)) return true;
        return x86Device;
    }

    /** @return whether a layout value uses the desktop interface on a device of the given ABI class. */
    public static boolean usesDesktop(String value, boolean x86Device){
        String normalized = normalize(value);
        return auto.equals(normalized) ? x86Device : x86.equals(normalized);
    }

    /** @return whether a layout value only takes effect after the game is opened again. */
    public static boolean requiresRestart(String value){
        return runningDesktop != null && usesDesktop(value, detectedDesktop) != runningDesktop;
    }

    /** Maps any stored value onto a known layout, keeping unknown leftovers safe. */
    public static String normalize(String value){
        if(value != null){
            String trimmed = value.trim();
            for(String known : new String[]{arm, landscape, x86}){
                if(trimmed.equalsIgnoreCase(known)) return known;
            }
        }
        return auto;
    }

    /**
     * Applies the stored request to the startup flags. Called from {@link Vars#loadSettings()}
     * after settings are loaded and before {@code Vars.init()} computes {@code mobile}.
     */
    public static void apply(){
        if(runningDesktop == null){
            detectedDesktop = Vars.desktopUI;
            detectedTestMobile = Vars.testMobile;
        }
        String value = get();
        if(arm.equals(value) || landscape.equals(value)){
            Vars.desktopUI = false;
            Vars.testMobile = true;
        }else if(x86.equals(value)){
            Vars.desktopUI = true;
            Vars.testMobile = false;
        }else{
            //auto keeps whatever the launcher detected (including its -testMobile flag)
            Vars.desktopUI = detectedDesktop;
            Vars.testMobile = detectedTestMobile;
        }
        runningDesktop = Vars.desktopUI;
        running = value;
    }
}

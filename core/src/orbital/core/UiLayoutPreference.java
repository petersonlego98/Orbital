package orbital.core;

import orbital.Vars;

import static arc.Core.settings;

/**
 * Persisted interface layout request.
 *
 * <p>By default the launcher decides: ARM devices get the touch layout and x86/x64 devices get the
 * desktop layout. This preference overrides that detection when the player picks {@link #arm} or
 * {@link #x86} under Settings &gt; Advanced Graphics.</p>
 *
 * <p>The value is read in {@link Vars#loadSettings()}, before {@code Vars.mobile} is resolved, and
 * changing it at runtime needs a restart to rebuild the HUD and menu. It also drives the Android
 * screen orientation: {@link #arm} is portrait and {@link #x86} is landscape, whatever the device,
 * while {@link #auto} follows the launcher's ABI detection (ARM portrait, x86 landscape). Battle
 * Royale is the one exception and stays landscape whatever the layout.</p>
 */
public final class UiLayoutPreference{
    /** Settings key holding the requested layout. */
    public static final String key = "uilayout";
    /** Keep the launcher's ABI detection. */
    public static final String auto = "auto";
    /** Force the touch interface, even on desktop or x86 Android. */
    public static final String arm = "arm";
    /** Force the desktop interface, even on ARM Android. */
    public static final String x86 = "x86";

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

    /** @return true when the screen should be landscape for the stored layout request. */
    public static boolean isLandscape(){
        return isLandscape(get(), Vars.desktopUI);
    }

    /** Resolves the screen orientation for a layout value on a device of the given ABI class. */
    public static boolean isLandscape(String value, boolean x86Device){
        String normalized = normalize(value);
        if(arm.equals(normalized)) return false;
        if(x86.equals(normalized)) return true;
        return x86Device;
    }

    /** Maps any stored value onto a known layout, keeping unknown leftovers safe. */
    public static String normalize(String value){
        if(value != null){
            if(value.trim().equalsIgnoreCase(arm)) return arm;
            if(value.trim().equalsIgnoreCase(x86)) return x86;
        }
        return auto;
    }

    /**
     * Applies the stored request to the startup flags. Called from {@link Vars#loadSettings()}
     * after settings are loaded and before {@code Vars.init()} computes {@code mobile}.
     */
    public static void apply(){
        String value = get();
        if(arm.equals(value)){
            Vars.desktopUI = false;
            Vars.testMobile = true;
        }else if(x86.equals(value)){
            Vars.desktopUI = true;
            Vars.testMobile = false;
        }
        //auto keeps whatever the launcher detected (including its -testMobile flag)
    }
}

package orbital.android;

import android.app.Application;
import com.google.android.gms.games.PlayGamesSdk;

/**
 * Application entry point for Orbital on Android.
 *
 * <p>Google Play Games Services v2 requires {@link PlayGamesSdk#initialize} to run in
 * {@link Application#onCreate()} so the SDK's activity lifecycle observers and automatic
 * sign-in state are ready before {@link AndroidLauncher} starts.</p>
 */
public class OrbitalApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        PlayGamesSdk.initialize(this);
    }
}

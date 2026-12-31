package orbital.android;

import android.app.Activity;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.view.View;

/** UI thread only. Wait for a usable network before asking Google for a fresh token. */
final class FounderRecovery implements Runnable{
    private final SharedPreferences prefs;
    private final FounderSession session;
    private final View view;
    private final Runnable recover;

    FounderRecovery(Activity app, View view, Runnable recover){
        this.view = view;
        this.recover = recover;
        prefs = app.getSharedPreferences("founder-login", Activity.MODE_PRIVATE);
        session = new FounderSession(prefs.getBoolean("validated", false));
    }

    void remember(boolean validated){
        prefs.edit().putBoolean("validated", validated).apply();
    }

    boolean pending(){ return session.pending(); }

    void cancel(){
        session.cancel();
        view.removeCallbacks(this);
    }

    public void run(){
        if(!pending()) return;
        boolean online = false;
        try{
            ConnectivityManager cm = view.getContext().getSystemService(ConnectivityManager.class);
            NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
            online = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        }catch(RuntimeException unavailable){
            // Let Credential Manager decide if a credential is available.
            online = true;
        }
        switch(session.next(view.hasWindowFocus(), online)){
            case WAIT: view.postDelayed(this, 2000L); break;
            case RECOVER: recover.run(); break;
            default: break;
        }
    }
}

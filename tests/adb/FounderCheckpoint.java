package orbital.ui.dialogs;

import android.app.Activity;
import android.util.Log;
import arc.*;
import orbital.game.metrics.FunnelTracker;
import orbital.ui.fragments.WelcomeFragment;

public final class FounderCheckpoint{
    public static void run(Activity app){
        if(!"com.orbital.peterson.foundertest".equals(app.getPackageName())) return;
        boolean enabled = app.getIntent().getBooleanExtra("founder", false);
        Core.settings.put(FunnelTracker.preference, enabled);
        FunnelTracker.open();
        Events.run(orbital.game.EventType.Trigger.update, new Runnable(){
            boolean opened;
            public void run(){
                if(opened || WelcomeFragment.showing()) return;
                opened = true;
                if(app.getIntent().hasExtra("review")){
                    ReviewCheckpoint.run(app.getIntent().getStringExtra("review"));
                    return;
                }
                if(app.getIntent().getBooleanExtra("billing", false)){
                    app.runOnUiThread(() -> orbital.android.FounderBilling.open(app));
                    return;
                }
                FounderDialog dialog = new FounderDialog();
                dialog.hidden(() -> Log.i("FounderTest", "closed enabled=" + enabled + " " + FunnelTracker.report()));
                dialog.show();
                Log.i("FounderTest", "opened enabled=" + enabled + " " + FunnelTracker.report());
            }
        });
    }
}

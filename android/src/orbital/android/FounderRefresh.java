package orbital.android;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import arc.Core;
import arc.func.Cons;
import orbital.service.FounderInventory.Status;
import static orbital.graphics.FounderLivery.session;

/** A refresh never opens a Google prompt or retains the original dialog. */
final class FounderRefresh{
    private final Activity app;
    private final String idToken;
    private final int generation = session.reset();
    private Runnable stop;

    FounderRefresh(Activity app, String idToken){
        this.app = app;
        this.idToken = idToken;
    }

    void cancel(){
        if(session.current(generation)) session.reset();
        if(stop != null) stop.run();
    }

    void check(Cons<Status> initial){
        if(!session.current(generation)) return;
        if(app.isFinishing() || app.isDestroyed()){
            cancel();
            return;
        }
        stop = AndroidFounderInventory.runQuery(app, (state, token) -> {
            if(!session.current(generation)) return;
            if(state == Status.unavailable || state == Status.pending){
                complete(initial, state);
                return;
            }
            new Thread(() -> {
                Status status = FounderStatusClient.check(app, idToken, token);
                Core.app.post(() -> complete(initial, status));
            }, "FounderStatus").start();
        });
    }

    private void complete(Cons<Status> initial, Status status){
        if(!session.current(generation)) return;
        session.receive(generation, status);
        if(initial != null) initial.get(status);
        if(status == Status.entitled){
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if(Core.app != null) Core.app.post(() -> check(null));
            }, 60_000L);
        }
    }
}

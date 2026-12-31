package orbital.android;

import android.app.Activity;
import android.os.CancellationSignal;
import androidx.credentials.*;
import androidx.credentials.exceptions.*;
import com.google.android.libraries.identity.googleid.*;
import arc.Core;
import arc.func.Cons;
import orbital.service.FounderInventory.Status;

final class FounderSessionCheck{
    private final Activity app;
    private final Cons<Status> result;
    private final CancellationSignal signal = new CancellationSignal();
    private Runnable stop = () -> {};

    FounderSessionCheck(Activity app, Cons<Status> result){
        this.app = app;
        this.result = result;
    }

    Runnable start(){
        app.runOnUiThread(this::login);
        return () -> {
            signal.cancel();
            stop.run();
        };
    }

    private void login(){
        if(signal.isCanceled()) return;
        try{
            String audience = app.getString(R.string.gpgs_web_client_id);
            if(audience.isEmpty() || !BuildConfig.SERVICE_SUPABASE) throw new IllegalStateException();
            var request = new GetCredentialRequest.Builder()
                .addCredentialOption(new GetSignInWithGoogleOption.Builder(audience).build()).build();
            CredentialManager.create(app).getCredentialAsync(app, request, signal, app::runOnUiThread,
                new CredentialManagerCallback<GetCredentialResponse,GetCredentialException>(){
                    public void onResult(GetCredentialResponse response){
                        try{
                            var c = response.getCredential();
                            if(!GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(c.getType())) throw new IllegalArgumentException();
                            String id = GoogleIdTokenCredential.createFrom(c.getData()).getIdToken();
                            Core.app.post(() -> inventory(id));
                        }catch(Exception error){finish(Status.loginError);}
                    }
                    public void onError(GetCredentialException error){
                        finish(error instanceof GetCredentialCancellationException ? null : Status.loginError);
                    }
                });
        }catch(RuntimeException error){finish(Status.loginError);}
    }

    private void inventory(String id){
        if(signal.isCanceled()) return;
        var refresh = new FounderRefresh(app, id);
        stop = refresh::cancel;
        refresh.check(this::finish);
    }

    private void finish(Status state){
        Core.app.post(() -> {
            if(!signal.isCanceled()){
                android.util.Log.i("FounderInventory","account check " + state);
                result.get(state);
            }
        });
    }
}

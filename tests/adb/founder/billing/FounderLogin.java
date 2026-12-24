package orbital.android;

import android.app.Activity;
import android.os.CancellationSignal;
import androidx.credentials.*;
import androidx.credentials.exceptions.*;
import com.google.android.libraries.identity.googleid.*;
import java.util.function.Consumer;

/** Public OAuth web audience for the isolated test project. Never persist ID tokens. */
final class FounderLogin{
    private static final String audience = "774194875196-nr7dhabrqgsjtgg7st81g35f26vmctfk.apps.googleusercontent.com";
    private final CancellationSignal cancel = new CancellationSignal();

    void close(){
        cancel.cancel();
    }

    void start(Activity app, Consumer<String> success, Consumer<String> failure){
        try{
            var option = new GetSignInWithGoogleOption.Builder(audience).build();
            var request = new GetCredentialRequest.Builder().addCredentialOption(option).build();
            CredentialManager.create(app).getCredentialAsync(app, request, cancel, app::runOnUiThread,
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>(){
                    public void onResult(GetCredentialResponse result){
                        if(cancel.isCanceled()) return;
                        String token;
                        try{
                            var credential = result.getCredential();
                            if(!GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType()))
                                throw new IllegalArgumentException();
                            token = GoogleIdTokenCredential.createFrom(credential.getData()).getIdToken();
                            if(token.trim().isEmpty()) throw new IllegalArgumentException();
                        }catch(Exception invalid){
                            failure.accept("O Google não retornou uma identificação válida.");
                            return;
                        }
                        success.accept(token);
                    }
                    public void onError(GetCredentialException error){
                        if(!cancel.isCanceled()) failure.accept(error instanceof GetCredentialCancellationException
                            ? "Login cancelado." : "Confira a conta de teste e o Google Play Services.");
                    }
                });
        }catch(RuntimeException unavailable){
            failure.accept("Login do Google indisponível neste aparelho.");
        }
    }
}

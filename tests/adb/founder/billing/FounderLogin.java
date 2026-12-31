package orbital.android;

import android.app.Activity;
import android.os.CancellationSignal;
import androidx.credentials.*;
import androidx.credentials.exceptions.*;
import com.google.android.libraries.identity.googleid.*;
import java.util.function.Consumer;

/** Public OAuth web audience for the isolated test project. Never persist ID tokens. */
final class FounderLogin{
    private static final String audience = FounderProbeConfig.audience;
    private final CancellationSignal cancel = new CancellationSignal();

    void close(){
        cancel.cancel();
    }

    static GetCredentialRequest request(boolean recover){
        CredentialOption option = recover
            ? new GetGoogleIdOption.Builder().setServerClientId(audience)
                .setFilterByAuthorizedAccounts(true).setAutoSelectEnabled(true).build()
            : new GetSignInWithGoogleOption.Builder(audience).build();
        return new GetCredentialRequest.Builder().addCredentialOption(option).build();
    }

    void start(Activity app, boolean recover, Consumer<String> success, Consumer<String> failure, Runnable cancelled){
        try{
            var request = request(recover);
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
                        if(cancel.isCanceled()) return;
                        if(error instanceof GetCredentialCancellationException) cancelled.run();
                        else failure.accept("Confira a conta de teste e o Google Play Services.");
                    }
                });
        }catch(RuntimeException unavailable){
            failure.accept("Login do Google indisponível neste aparelho.");
        }
    }
}

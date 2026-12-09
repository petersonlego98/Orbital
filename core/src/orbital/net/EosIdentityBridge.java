package orbital.net;

import arc.*;
import arc.func.*;
import arc.util.*;
import arc.util.Http.*;
import arc.util.serialization.*;

/**
 * Identity bridge between Google Play Games and Epic Online Services.
 *
 * <p>Play Games Services v2 only hands the client a <i>server auth code</i>. EOS Connect needs a
 * Google <b>ID token</b> ({@code EOS_ECT_GOOGLE_ID_TOKEN}), so the code is exchanged by a backend
 * endpoint that holds the OAuth web client secret. The secret must never ship inside the app.</p>
 *
 * <p>All credential fields are filled by the platform at startup (see {@code AndroidLauncher}).
 * When they are empty, {@link #init()} and {@link #signInWithGoogle} are safe no-ops and the game
 * keeps using its normal Play Games / TCP multiplayer paths.</p>
 */
public final class EosIdentityBridge{
    /** EOS_ECT_GOOGLE_ID_TOKEN value from the bundled SDK. */
    public static final int CREDENTIAL_GOOGLE_ID_TOKEN = 12;

    private static final String TAG = "[EOS-Auth]";
    private static final int puidAttempts = 40;

    //Play Games can hand us the auth code before the first frame, while the EOS platform is
    //only created by EosNetProvider on that first frame. The code is single-use, so keep it
    //until the SDK is ready instead of failing permanently.
    private static String pendingAuthCode;
    private static String pendingDisplayName;
    private static @Nullable Cons<String> pendingSuccess;
    private static @Nullable Cons<Throwable> pendingError;

    // Epic Developer Portal credentials — filled at runtime, never hardcoded here.
    public static String productId = "";
    public static String sandboxId = "";
    public static String deploymentId = "";
    public static String clientId = "";
    public static String clientSecret = "";
    public static String productName = "Orbital";

    // Google Cloud "Web application" OAuth client ID used by Play Games for the auth code.
    public static String googleWebClientId = "";
    // Backend endpoint (Cloudflare Worker) that exchanges the auth code for an ID token.
    public static String tokenExchangeUrl = "";

    // The exchanged ID token is also the bearer credential for CloudSync. It lives in memory
    // only: nothing is written to settings or sent anywhere except our own backends.
    private static @Nullable String idToken;
    private static @Nullable Cons<String> idTokenListener;
    private static @Nullable String lastLoginError;

    private EosIdentityBridge(){
    }

    /** Registers a listener notified whenever a fresh Google ID token is available. */
    public static void setIdTokenListener(@Nullable Cons<String> listener){
        idTokenListener = listener;
    }

    /** @return the current ID token, or null before the first successful exchange. */
    public static @Nullable String idToken(){
        return idToken;
    }

    /** @return the reason the last Play Games to EOS login failed, for diagnostics in the UI. */
    public static @Nullable String lastLoginError(){
        return lastLoginError;
    }

    /** Discards the cached token, e.g. when the player signs out. */
    public static void clearIdToken(){
        idToken = null;
    }

    /**
     * Reads the {@code sub} claim of a JWT without verifying its signature. Verification is done
     * by the backends; here we only need the stable Google subject to use as the player id.
     */
    public static @Nullable String jwtSubject(String token){
        try{
            String[] parts = token.split("\\.");
            if(parts.length < 2) return null;
            String json = new String(Base64Coder.decode(unpadBase64Url(parts[1])));
            return Jval.read(json).getString("sub", null);
        }catch(Throwable e){
            return null;
        }
    }

    private static String unpadBase64Url(String value){
        String s = value.replace('-', '+').replace('_', '/');
        int mod = s.length() % 4;
        if(mod == 2) s += "==";
        else if(mod == 3) s += "=";
        return s;
    }

    private static void rememberIdToken(String token){
        idToken = token;
        if(idTokenListener != null){
            String value = token;
            Core.app.post(() -> idTokenListener.get(value));
        }
    }

    /** @return true when every EOS platform value has been supplied. */
    public static boolean configured(){
        //the client secret is optional for a game client: only trusted servers need
        //it, and it must never ship inside the app.
        return !productId.isEmpty() && !sandboxId.isEmpty() && !deploymentId.isEmpty()
            && !clientId.isEmpty();
    }

    /** Initializes the EOS platform. Safe to call even when nothing is configured. */
    public static boolean init(){
        if(!configured()){
            Log.info("@ EOS credentials not configured; skipping EOS platform", TAG);
            return false;
        }
        return EosBridge.init(productId, sandboxId, deploymentId, clientId, clientSecret, productName);
    }

    /**
     * Takes the Play Games server auth code, exchanges it for a Google ID token on the backend and
     * logs the player into EOS Connect with that token.
     */
    public static void signInWithGoogle(String displayName, String authCode,
                                        @Nullable Cons<String> onSuccess, @Nullable Cons<Throwable> onError){
        if(authCode == null || authCode.isEmpty()){
            fail(onError, "Empty Play Games auth code");
            return;
        }
        if(tokenExchangeUrl.isEmpty()){
            fail(onError, "EOS token exchange URL is not configured");
            return;
        }
        if(!EosBridge.isAvailable()){
            if(EosBridge.isLibraryLoaded()){
                //The platform is created later on the game thread. Queue the one-time code so a
                //fast Play Games callback does not lose the login.
                Log.info("@ EOS platform not ready yet; queuing Play Games auth code", TAG);
                pendingAuthCode = authCode;
                pendingDisplayName = displayName;
                pendingSuccess = onSuccess;
                pendingError = onError;
                return;
            }
            //No EOS SDK in this build: the platform is never created, so the queue would hold the
            //single-use code forever. The cloud account only needs the token, and the Connect
            //login below is skipped.
            Log.info("@ EOS SDK not bundled; exchanging the auth code for the cloud account", TAG);
        }

        Jval payload = Jval.newObject();
        payload.put("authCode", authCode);

        Http.post(tokenExchangeUrl, payload.toString())
            .header("Content-Type", "application/json")
            .timeout(8000)
            .error(err -> fail(onError, err.getMessage()))
            .submit(res -> {
                String idToken = "";
                try{
                    idToken = Jval.read(res.getResultAsString()).getString("idToken", "");
                }catch(Throwable e){
                    fail(onError, "Invalid token exchange response: " + e.getMessage());
                    return;
                }
                if(idToken.isEmpty()){
                    fail(onError, "Token exchange returned no idToken");
                    return;
                }

                //CloudSync can authenticate with the same token, independently of EOS login.
                rememberIdToken(idToken);

                if(!EosBridge.isLibraryLoaded()) return;

                //the EOS SDK is single threaded: the login must run on the game thread,
                //same as the tick that drives it.
                final String token = idToken;
                Core.app.post(() -> {
                    EosBridge.nativeConnectLogin(displayName, token, CREDENTIAL_GOOGLE_ID_TOKEN);
                    //the native login callback is asynchronous; poll until Java sees a PUID
                    waitForPuid(onSuccess, onError, 0);
                });
            });
    }

    /**
     * Retries a queued Play Games login once the EOS platform exists.
     * Called from the game thread by {@code EosNetProvider.pollFrame()} after the SDK tick is up.
     */
    public static void flushPending(){
        if(pendingAuthCode == null || !EosBridge.isAvailable()) return;

        String code = pendingAuthCode;
        String name = pendingDisplayName;
        Cons<String> success = pendingSuccess;
        Cons<Throwable> error = pendingError;
        pendingAuthCode = null;
        pendingDisplayName = null;
        pendingSuccess = null;
        pendingError = null;

        signInWithGoogle(name, code, success, error);
    }

    private static void waitForPuid(@Nullable Cons<String> onSuccess, @Nullable Cons<Throwable> onError, int attempt){
        String puid = EosBridge.nativeGetLocalPuid();
        if(puid != null && !puid.isEmpty()){
            Log.info("@ EOS Connect login complete: @", TAG, puid);
            lastLoginError = null;
            if(onSuccess != null) onSuccess.get(puid);
            return;
        }
        if(attempt >= puidAttempts){
            fail(onError, "EOS Connect login timed out");
            return;
        }
        Timer.schedule(() -> waitForPuid(onSuccess, onError, attempt + 1), 0.25f);
    }

    private static void fail(@Nullable Cons<Throwable> onError, String message){
        Log.warn("@ @", TAG, message);
        lastLoginError = message;
        if(onError != null) onError.get(new IllegalStateException(message));
    }
}

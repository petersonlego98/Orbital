package orbital.net;

import arc.*;
import arc.func.*;
import arc.util.*;
import arc.util.Http.*;
import arc.util.serialization.*;
import orbital.Vars;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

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
    /** EOS_CONNECT_USERLOGININFO_DISPLAYNAME_MAX_LENGTH; enforced in UTF-8 bytes, which is never more chars. */
    public static final int displayNameMaxLength = 32;
    //polled every 0.25 s; a first login also creates the Product User, which takes a second round trip
    private static final int loginAttempts = 80;
    /** Token exchange retries after a network/server failure, each with a fresh auth code. */
    private static final int maxExchangeRetries = 4;

    /** A Play Games login waiting for the EOS platform. */
    private static final class PendingLogin{
        final String authCode, displayName;
        final @Nullable Cons<String> onSuccess;
        final @Nullable Cons<Throwable> onError;

        PendingLogin(String authCode, String displayName, @Nullable Cons<String> onSuccess, @Nullable Cons<Throwable> onError){
            this.authCode = authCode;
            this.displayName = displayName;
            this.onSuccess = onSuccess;
            this.onError = onError;
        }
    }

    //Play Games can hand us the auth code before the first frame, while the EOS platform is
    //only created by EosNetProvider on that first frame. The code is single-use, so keep it
    //until the SDK is ready instead of failing permanently. The code arrives on the Android
    //main thread and is drained on the game thread: publish it as one object.
    private static final AtomicReference<PendingLogin> pending = new AtomicReference<>();
    /** True once the platform could not be created (stub library, failed create, not configured). */
    private static volatile boolean platformUnavailable;
    private static final AtomicInteger exchangeRetries = new AtomicInteger();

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

    /** Records a login failure that happened before the token exchange, e.g. a Play Games auth code error. */
    public static void reportLoginError(@Nullable String message){
        lastLoginError = message;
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
        return !productId.isEmpty() && !sandboxId.isEmpty() && !deploymentId.isEmpty()
            && !clientId.isEmpty() && !clientSecret.isEmpty();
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
            if(EosBridge.isLibraryLoaded() && configured() && !platformUnavailable){
                //The platform is created later on the game thread. Queue the one-time code so a
                //fast Play Games callback does not lose the login.
                Log.info("@ EOS platform not ready yet; queuing Play Games auth code", TAG);
                PendingLogin replaced = pending.getAndSet(new PendingLogin(authCode, displayName, onSuccess, onError));
                if(replaced != null && replaced.onError != null){
                    replaced.onError.get(new IllegalStateException("Superseded by a newer Play Games auth code"));
                }
                return;
            }
            //No usable EOS platform (SDK not bundled, stub library, failed create): the queue would
            //hold the single-use code forever. The cloud account only needs the token, and the
            //Connect login below is skipped.
            Log.info("@ EOS platform unavailable; exchanging the auth code for the cloud account only", TAG);
        }

        Jval payload = Jval.newObject();
        payload.put("authCode", authCode);

        Http.post(tokenExchangeUrl, payload.toString())
            .header("Content-Type", "application/json")
            .timeout(8000)
            .error(err -> {
                fail(onError, err.getMessage());
                scheduleExchangeRetry(err);
            })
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
                exchangeRetries.set(0);
                rememberIdToken(idToken);

                //the EOS SDK is single threaded: the login must run on the game thread,
                //same as the tick that drives it.
                final String token = idToken;
                final String name = sanitizeDisplayName(displayName);
                Core.app.post(() -> {
                    if(!EosBridge.isAvailable()) return;
                    EosBridge.nativeConnectLogin(name, token, CREDENTIAL_GOOGLE_ID_TOKEN);
                    //the native login callback is asynchronous; wait for this attempt to finish
                    waitForLogin(onSuccess, onError, 0);
                });
            });
    }

    /**
     * Retries a queued Play Games login once the EOS platform exists, or sends it to the
     * cloud-only exchange once the platform is known to be unavailable.
     * Called from the game thread by {@code EosNetProvider.pollFrame()} on every frame.
     */
    public static void flushPending(){
        if(pending.get() == null || (!EosBridge.isAvailable() && !platformUnavailable)) return;

        PendingLogin login = pending.getAndSet(null);
        if(login != null){
            signInWithGoogle(login.displayName, login.authCode, login.onSuccess, login.onError);
        }
    }

    /** Called by {@code EosNetProvider} after each platform init attempt. */
    public static void setPlatformUnavailable(boolean unavailable){
        platformUnavailable = unavailable;
    }

    /**
     * Asks Play Games for a fresh auth code, which comes back through {@link #signInWithGoogle}.
     * Used when the EOS Connect session is about to expire or was lost: Connect tokens expire,
     * and the Google ID token behind them cannot be reused.
     */
    public static void requestRelogin(){
        Log.info("@ EOS Connect session needs a new login", TAG);
        exchangeRetries.set(0);
        if(Vars.platform != null) Vars.platform.requestCloudAuth();
    }

    /** Network errors, timeouts, 408/429 and 5xx are worth another try; other 4xx are not. */
    private static void scheduleExchangeRetry(Throwable err){
        if(err instanceof HttpStatusException status && status.status != null){
            int code = status.status.code;
            if(code != 408 && code != 429 && code < 500) return;
        }
        int attempt = exchangeRetries.incrementAndGet();
        if(attempt > maxExchangeRetries || Core.app == null || Vars.platform == null) return;

        //the code was single-use: each retry asks Play Games for a new one (silent while signed in)
        float delay = Math.min(60f, 5f * (1 << (attempt - 1))) + ThreadLocalRandom.current().nextFloat() * 2f;
        Log.info("@ Retrying the token exchange in @s (attempt @/@)", TAG, (int)delay, attempt, maxExchangeRetries);
        Timer.schedule(() -> Vars.platform.requestCloudAuth(), delay);
    }

    /**
     * EOS caps the Connect display name at {@link #displayNameMaxLength} and the game name may
     * be longer or carry color markup: strip the markup and control characters, then cut it
     * without splitting a UTF-8 code point.
     */
    public static String sanitizeDisplayName(@Nullable String name){
        String clean = name == null ? "" : Strings.stripColors(name).trim();
        StringBuilder out = new StringBuilder();
        int bytes = 0;
        for(int i = 0; i < clean.length(); ){
            int cp = clean.codePointAt(i);
            i += Character.charCount(cp);
            if(Character.isISOControl(cp)) continue;
            int size = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
            if(bytes + size > displayNameMaxLength) break;
            out.appendCodePoint(cp);
            bytes += size;
        }
        String result = out.toString().trim();
        return result.isEmpty() ? "Orbital" : result;
    }

    private static void waitForLogin(@Nullable Cons<String> onSuccess, @Nullable Cons<Throwable> onError, int attempt){
        if(!EosBridge.isAvailable()){
            fail(onError, "EOS platform went away during login");
            return;
        }
        //the status belongs to this attempt; the PUID of an earlier session may still be cached
        int status = EosBridge.nativeConnectLoginStatus();
        if(status == 2){
            String puid = EosBridge.nativeGetLocalPuid();
            Log.info("@ EOS Connect login complete: @", TAG, puid);
            lastLoginError = null;
            if(onSuccess != null) onSuccess.get(puid);
            return;
        }
        if(status == 3){
            String error = EosBridge.nativeConnectLoginError();
            fail(onError, "EOS Connect login failed: " + (error == null || error.isEmpty() ? "unknown error" : error));
            return;
        }
        if(attempt >= loginAttempts){
            fail(onError, "EOS Connect login timed out");
            return;
        }
        Timer.schedule(() -> waitForLogin(onSuccess, onError, attempt + 1), 0.25f);
    }

    private static void fail(@Nullable Cons<Throwable> onError, String message){
        Log.warn("@ @", TAG, message);
        lastLoginError = message;
        if(onError != null) onError.get(new IllegalStateException(message));
    }
}

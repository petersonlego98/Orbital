package orbital.service;

import arc.*;
import arc.func.*;
import arc.util.*;
import arc.util.Http.*;
import arc.util.serialization.*;
import orbital.*;

/**
 * Lightweight client for persistent player state sync (Cloudflare Workers + Supabase fallback).
 *
 * <p>Designed to stay within free-tier request quotas:
 * <ul>
 *   <li><b>Remote Config:</b> reads a static JSON to allow disabling Cloudflare ({@code forceFallback})
 *       or switching endpoints without shipping a new APK.</li>
 *   <li><b>Automatic Failover:</b> if {@code primaryUrl} returns HTTP 429, 5xx, or times out,
 *       automatically switches to {@code fallbackUrl} for the rest of the session.</li>
 *   <li><b>Reopen Cooldown:</b> avoids re-fetching {@code /bootstrap} when the player quickly
 *       minimizes and reopens the app.</li>
 *   <li><b>Dirty Flag:</b> {@link #syncIfNeeded()} only sends {@code POST /sync} when local state
 *       actually changed.</li>
 * </ul>
 * </p>
 */
public class CloudSyncService{
    private static final String TAG = "[CloudSync]";
    private static final String KEY_LAST_BOOTSTRAP = "cloud-last-bootstrap";
    private static final String KEY_CACHED_STATE = "cloud-cached-state";

    /**
     * Static JSON URL (e.g. GitHub Pages / GitHub Raw) for remote failover control. The Android
     * launcher points this at the published config; desktop builds can opt in with
     * {@code -Dorbital.cloudconfig=<url>}.
     */
    public String remoteConfigUrl = System.getProperty("orbital.cloudconfig", "");
    /** Primary API base URL (e.g. Cloudflare Worker). Filled from remote config by default. */
    public String primaryUrl = System.getProperty("orbital.cloudprimary", "");
    /** Fallback API base URL (e.g. Supabase Edge Functions). Filled from remote config by default. */
    public String fallbackUrl = System.getProperty("orbital.cloudfallback", "");

    /** Minimum interval between /bootstrap calls when reopening the app (default: 5 minutes). */
    public long bootstrapCooldownMs = 5 * 60 * 1000L;
    /**
     * HTTP request timeout in milliseconds. A Supabase free project that was paused after 7 days
     * needs a few seconds to wake up, so 8s was too short for the first request after a pause.
     */
    public int timeoutMs = 15000;

    /** Bearer token and authenticated subject, supplied by the Play Games -> EOS login. */
    public String authToken = "";
    public String playerId = "";
    /** When true, no request is sent until {@link #setAuth(String, String)} has been called. */
    public boolean requireAuth = false;
    /** Called on HTTP 401 so the platform can request a fresh auth code. */
    public @Nullable Runnable onUnauthorized;

    private long lastUnauthorized = 0;

    private boolean configLoaded = false;
    private boolean forceFallback = false;
    private boolean usingFallback = false;
    private boolean dirty = false;
    private boolean syncing = false;

    private Jval cachedState;

    /** @return true if at least one backend URL (primary or fallback) is configured. */
    public boolean isConfigured(){
        return (primaryUrl != null && !primaryUrl.isEmpty())
            || (fallbackUrl != null && !fallbackUrl.isEmpty());
    }

    /** Supplies the Google ID token and its {@code sub} claim. The token is kept in memory only. */
    public void setAuth(String token, String subject){
        this.authToken = token == null ? "" : token;
        this.playerId = subject == null ? "" : subject;
    }

    /** @return true when both the bearer token and the authenticated subject are present. */
    public boolean hasAuth(){
        return !authToken.isEmpty() && !playerId.isEmpty();
    }

    /** Marks local state as modified so the next {@link #syncIfNeeded()} will push changes. */
    public void markDirty(){
        dirty = true;
    }

    public boolean isDirty(){
        return dirty;
    }

    public boolean isUsingFallback(){
        return forceFallback || usingFallback;
    }

    /** Returns the last locally cached player state, or null if none exists yet. */
    public Jval getCachedState(){
        if(cachedState == null){
            String raw = Core.settings.getString(KEY_CACHED_STATE, "");
            if(!raw.isEmpty()){
                try{
                    cachedState = Jval.read(raw);
                }catch(Throwable e){
                    Log.warn("@ Failed to parse cached state: @", TAG, e.getMessage());
                }
            }
        }
        return cachedState;
    }

    /** Updates the local state cache and marks it dirty for the next sync. */
    public void updateLocalState(Jval state){
        if(state == null) return;
        this.cachedState = state;
        Core.settings.put(KEY_CACHED_STATE, state.toString());
        markDirty();
    }

    /**
     * Loads remote config (if configured and not yet loaded) and fetches {@code GET /bootstrap}
     * unless within {@link #bootstrapCooldownMs}.
     */
    public void bootstrap(String playerId, Cons<Jval> onSuccess, Cons<Throwable> onError){
        if(!isConfigured() && (remoteConfigUrl == null || remoteConfigUrl.isEmpty())){
            if(onError != null) onError.get(new IllegalStateException("CloudSyncService URLs are not configured"));
            return;
        }
        if(requireAuth && !hasAuth()){
            if(onError != null) onError.get(new IllegalStateException("CloudSync requires authentication"));
            return;
        }

        if(!configLoaded && remoteConfigUrl != null && !remoteConfigUrl.isEmpty()){
            fetchRemoteConfig(() -> bootstrapInternal(playerId, onSuccess, onError));
        }else{
            bootstrapInternal(playerId, onSuccess, onError);
        }
    }

    private void fetchRemoteConfig(Runnable done){
        Http.get(remoteConfigUrl)
        .timeout(timeoutMs)
        .error(err -> {
            Log.warn("@ Remote config fetch failed, using defaults: @", TAG, err.getMessage());
            configLoaded = true;
            done.run();
        })
        .submit(res -> {
            try{
                Jval cfg = Jval.read(res.getResultAsString());
                String p = cfg.getString("primaryUrl", "");
                String f = cfg.getString("fallbackUrl", "");
                //Only accept HTTPS: the bearer token must never be sent in clear text.
                if(!p.isEmpty() && p.startsWith("https://")) primaryUrl = p;
                //The template placeholder is not a real endpoint: keep the fallback disabled
                //until a project URL is filled in, otherwise failover would waste the session.
                if(!f.isEmpty() && !f.contains("SEU-PROJETO") && f.startsWith("https://")) fallbackUrl = f;
                forceFallback = cfg.getBool("forceFallback", false);
                Log.info("@ Remote config loaded (forceFallback=@)", TAG, forceFallback);
            }catch(Throwable e){
                Log.warn("@ Invalid remote config JSON: @", TAG, e.getMessage());
            }
            configLoaded = true;
            Core.app.post(done);
        });
    }

    private void bootstrapInternal(String playerId, Cons<Jval> onSuccess, Cons<Throwable> onError){
        long now = Time.millis();
        long last = Core.settings.getLong(KEY_LAST_BOOTSTRAP, 0L);
        Jval cached = getCachedState();

        if(cached != null && now - last < bootstrapCooldownMs){
            Log.info("@ Within cooldown (@ms), returning cached state", TAG, now - last);
            if(onSuccess != null) Core.app.post(() -> onSuccess.get(cached));
            return;
        }

        //Both backends ignore any caller-supplied id and use the verified token's sub;
        //do not leak that subject into URLs, logs or proxy histories.
        String endpoint = "/bootstrap";
        requestWithFailover(false, endpoint, null, res -> {
            try{
                Jval state = Jval.read(res.getResultAsString());
                this.cachedState = state;
                Core.settings.put(KEY_CACHED_STATE, state.toString());
                Core.settings.put(KEY_LAST_BOOTSTRAP, Time.millis());
                if(onSuccess != null) Core.app.post(() -> onSuccess.get(state));
            }catch(Throwable e){
                if(onError != null) Core.app.post(() -> onError.get(e));
            }
        }, err -> {
            if(onError != null) Core.app.post(() -> onError.get(err));
        });
    }

    /**
     * Sends {@code POST /sync} only if {@link #markDirty()} was called and no sync is currently running.
     * Safe to call from {@code ClientLauncher.pause()}.
     */
    public void syncIfNeeded(){
        if(!dirty || syncing || !isConfigured()) return;
        if(requireAuth && !hasAuth()) return;
        Jval state = getCachedState();
        if(state == null) return;

        String playerId = !this.playerId.isEmpty() ? this.playerId
            : (Vars.platform != null ? Vars.platform.getUUID() : "");
        if(playerId.isEmpty()) return;

        syncing = true;
        Jval payload = Jval.newObject();
        payload.put("playerId", playerId);
        payload.put("state", state);

        requestWithFailover(true, "/sync", payload.toString(), res -> {
            dirty = false;
            syncing = false;
            Log.info("@ Sync completed (fallback=@)", TAG, isUsingFallback());
        }, err -> {
            syncing = false;
            Log.warn("@ Sync failed (will retry later): @", TAG, err.getMessage());
        });
    }

    private void requestWithFailover(boolean post, String path, String body, Cons<HttpResponse> onOk, Cons<Throwable> onErr){
        String base = activeBaseUrl();
        if(base == null || base.isEmpty()){
            onErr.get(new IllegalStateException("No active backend URL"));
            return;
        }

        sendRequest(post, trimSlash(base) + path, body, onOk, err -> {
            //401 means the token expired, not that the provider is down: ask for a new one and
            //do NOT fail over to the other backend (it would reject it too).
            if(err instanceof HttpStatusException statusEx && statusEx.status.code == 401
                && onUnauthorized != null && Time.millis() - lastUnauthorized > 30_000L){
                lastUnauthorized = Time.millis();
                Core.app.post(onUnauthorized);
            }
            boolean canFailover = !isUsingFallback() && fallbackUrl != null && !fallbackUrl.isEmpty() && shouldFailover(err);
            if(canFailover){
                usingFallback = true;
                Log.warn("@ Primary failed (@), switching to fallback URL", TAG, err.getMessage());
                sendRequest(post, trimSlash(fallbackUrl) + path, body, onOk, onErr);
            }else{
                onErr.get(err);
            }
        });
    }

    private void sendRequest(boolean post, String url, String body, Cons<HttpResponse> onOk, Cons<Throwable> onErr){
        HttpRequest req = post ? Http.post(url, body == null ? "" : body) : Http.get(url);
        if(post){
            req.header("Content-Type", "application/json");
        }
        if(!authToken.isEmpty()){
            req.header("Authorization", "Bearer " + authToken);
        }
        req.timeout(timeoutMs)
            .error(onErr)
            .submit(onOk::get);
    }

    private String activeBaseUrl(){
        if(isUsingFallback() && fallbackUrl != null && !fallbackUrl.isEmpty()){
            return fallbackUrl;
        }
        return primaryUrl;
    }

    private boolean shouldFailover(Throwable err){
        if(err instanceof HttpStatusException statusEx){
            int code = statusEx.status.code;
            //404 also counts: a worker that has not deployed /bootstrap or /sync yet must not
            //silently leave the player without cloud state when a fallback is configured.
            return code == 404 || code == 429 || code >= 500;
        }
        // Network / timeout / DNS error on primary -> failover
        return true;
    }

    private static String trimSlash(String url){
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}

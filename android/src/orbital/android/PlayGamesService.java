package orbital.android;

import android.app.Activity;
import android.content.Intent;
import arc.Core;
import arc.util.Log;
import arc.util.Nullable;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.games.AchievementsClient;
import com.google.android.gms.games.GamesSignInClient;
import com.google.android.gms.games.PlayGames;
import com.google.android.gms.games.PlayGamesSdk;
import orbital.Vars;
import orbital.net.EosIdentityBridge;
import orbital.service.Achievement;
import orbital.service.GameService;
import orbital.service.ServiceFlags;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Google Play Games Services v2 implementation of {@link GameService}.
 *
 * <p>Mirrors the Steam implementation pattern from {@code DesktopLauncher.initSteam()}: the
 * launcher creates an instance and assigns it to {@code Vars.service} before the game finishes
 * loading so that all {@link Achievement} and {@link orbital.service.SStat} events are routed
 * through GPGS.</p>
 *
 * <h3>How it works</h3>
 * <ul>
 *   <li><b>Achievements</b> — mapped from the internal {@code Achievement.name()} to a GPGS
 *       resource ID via {@link #achievementMap}. When an achievement is completed the GPGS client
 *       is called <i>and</i> a local flag is stored so that {@link #isAchieved(String)} returns
 *       instantly without a network round-trip.</li>
 *   <li><b>Stats</b> — GPGS v2 does not expose a user-stats API comparable to Steamworks. Stats
 *       are therefore persisted locally through {@link Core#settings} with the prefix
 *       {@code gpgs-stat-}. This keeps the {@link orbital.service.SStat} enum fully functional:
 *       incremental counters, max-values and achievement thresholds all work exactly as on
 *       Steam.</li>
 * </ul>
 *
 * <h3>Setup checklist</h3>
 * <ol>
 *   <li>Create the game in the <b>Google Play Console → Play Games Services</b>.</li>
 *   <li>Fill in {@link #achievementMap} with the GPGS achievement IDs.</li>
 *   <li>Register the app's signing certificate SHA-1 in the console credentials.</li>
 *   <li>Add tester accounts so the service works before the game is published.</li>
 * </ol>
 */
public class PlayGamesService extends GameService {
    private static final String TAG = "[GPGS]";

    /** Opens an intent and delivers its result through Arc's activity result listeners. */
    public interface UiLauncher{
        void open(Intent intent);
    }

    /** Receives the Play Games server auth code so the platform can log into other services. */
    public interface AuthCodeListener{
        void onCode(String code);
    }

    private final Activity activity;
    private AchievementsClient achievementsClient;
    private @Nullable PlayGamesCloudSave cloudSave;
    private boolean cloudSyncDone;
    private @Nullable UiLauncher uiLauncher;
    private @Nullable AuthCodeListener authCodeListener;
    private volatile boolean authenticated = false;
    private boolean dirty = false;
    private boolean sdkInitialized;
    private boolean silentCheckStarted;
    private @Nullable String lastAuthError;
    /** Overlay to open once an interactive sign-in finishes; cleared on failure. */
    private @Nullable Runnable pendingAfterSignIn;
    /** Callback of an explicit sign-in request (used by the EOS lobby flow). */
    private @Nullable Runnable signInCallback;

    // ── Achievement ID mapping ──────────────────────────────────────────────
    // Maps internal Achievement.name() → GPGS resource ID (CgkI...).
    // Populate after creating achievements in the Google Play Console.
    private static final Map<String, String> achievementMap = new HashMap<>();
    static {
        // ── Combat ──
        // achievementMap.put("kill1kEnemies",           "CgkI...");
        // achievementMap.put("kill100kEnemies",          "CgkI...");
        // achievementMap.put("defeatBoss",               "CgkI...");
        // achievementMap.put("shockWetEnemy",            "CgkI...");
        // achievementMap.put("killEnemyPhaseWall",       "CgkI...");
        // achievementMap.put("killEclipseDuo",           "CgkI...");
        // achievementMap.put("killMassDriver",           "CgkI...");
        // achievementMap.put("suicideBomb",              "CgkI...");
        // achievementMap.put("destroyScatterFlare",      "CgkI...");
        // achievementMap.put("blastFrozenUnit",          "CgkI...");
        // achievementMap.put("shockwaveTowerUse",        "CgkI...");

        // ── Building & Production ──
        // achievementMap.put("place10kBlocks",           "CgkI...");
        // achievementMap.put("destroy1kBlocks",          "CgkI...");
        // achievementMap.put("buildGroundFactory",       "CgkI...");
        // achievementMap.put("buildMeltdownSpectre",     "CgkI...");
        // achievementMap.put("buildOverdriveProjector",  "CgkI...");
        // achievementMap.put("buildMendProjector",       "CgkI...");
        // achievementMap.put("buildWexWater",            "CgkI...");
        // achievementMap.put("chainRouters",             "CgkI...");
        // achievementMap.put("circleConveyor",           "CgkI...");
        // achievementMap.put("allTransportOneMap",       "CgkI...");
        // achievementMap.put("allBlocksSerpulo",         "CgkI...");
        // achievementMap.put("allBlocksErekir",          "CgkI...");
        // achievementMap.put("boostBuildingFloor",       "CgkI...");

        // ── Units ──
        // achievementMap.put("active100Units",           "CgkI...");
        // achievementMap.put("build1000Units",           "CgkI...");
        // achievementMap.put("buildAllUnits",            "CgkI...");
        // achievementMap.put("buildT5",                  "CgkI...");
        // achievementMap.put("pickupT5",                 "CgkI...");
        // achievementMap.put("active10Polys",            "CgkI...");
        // achievementMap.put("boostUnit",                "CgkI...");
        // achievementMap.put("hoverUnitLiquid",          "CgkI...");
        // achievementMap.put("dropUnitsCoreZone",        "CgkI...");

        // ── Campaign & Sectors ──
        // achievementMap.put("completeSerpulo",          "CgkI...");
        // achievementMap.put("completeErekir",           "CgkI...");
        // achievementMap.put("captureAllSectors",        "CgkI...");
        // achievementMap.put("control10Sectors",         "CgkI...");
        // achievementMap.put("captureBackground",        "CgkI...");
        // achievementMap.put("captureNoBlocksBroken",    "CgkI...");
        // achievementMap.put("survive100Waves",          "CgkI...");
        // achievementMap.put("survive10WavesNoBlocks",   "CgkI...");
        // achievementMap.put("defeatAttack5Waves",       "CgkI...");
        // achievementMap.put("nucleusGroundZero",        "CgkI...");

        // ── Resources & Economy ──
        // achievementMap.put("launch100kItems",          "CgkI...");
        // achievementMap.put("produce5kMin",             "CgkI...");
        // achievementMap.put("produce50kMin",            "CgkI...");
        // achievementMap.put("launch30Times",            "CgkI...");
        // achievementMap.put("launchItemPad",            "CgkI...");
        // achievementMap.put("launchCoreSchematic",      "CgkI...");
        // achievementMap.put("drop10kitems",             "CgkI...");
        // achievementMap.put("obtainThorium",            "CgkI...");
        // achievementMap.put("obtainTitanium",           "CgkI...");
        // achievementMap.put("have10mItems",             "CgkI...");
        // achievementMap.put("fillCoreAllCampaign",      "CgkI...");

        // ── Power ──
        // achievementMap.put("powerupImpactReactor",     "CgkI...");
        // achievementMap.put("overheatReactor",          "CgkI...");
        // achievementMap.put("negative10kPower",         "CgkI...");
        // achievementMap.put("positive100kPower",        "CgkI...");
        // achievementMap.put("store1milPower",           "CgkI...");
        // achievementMap.put("blastGenerator",           "CgkI...");
        // achievementMap.put("neoplasiaExplosion",       "CgkI...");
        // achievementMap.put("breakForceProjector",      "CgkI...");
        // achievementMap.put("neoplasmWater",            "CgkI...");

        // ── Research & Tech ──
        // achievementMap.put("researchAll",              "CgkI...");
        // achievementMap.put("researchRouter",           "CgkI...");
        // achievementMap.put("researchLogic",            "CgkI...");

        // ── Multiplayer & Social ──
        // First win in a real online match
        achievementMap.put("winOnline",                "CgkIvJbxjMQWEAIQAQ");
        // achievementMap.put("win10Attack",              "CgkI...");
        // achievementMap.put("win10PvP",                 "CgkI...");
        // achievementMap.put("hostServer10",             "CgkI...");
        // achievementMap.put("joinCommunityServer",      "CgkI...");

        // ── Misc & Fun ──
        // achievementMap.put("becomeRouter",             "CgkI...");
        // achievementMap.put("controlTurret",            "CgkI...");
        // achievementMap.put("useFlameAmmo",             "CgkI...");
        // achievementMap.put("coolTurret",               "CgkI...");
        // achievementMap.put("enablePixelation",         "CgkI...");
        // achievementMap.put("openWiki",                 "CgkI...");
        // achievementMap.put("openConsole",              "CgkI...");
        // achievementMap.put("installMod",               "CgkI...");
        // achievementMap.put("routerLanguage",           "CgkI...");
        // achievementMap.put("make10maps",               "CgkI...");
        // achievementMap.put("downloadMapWorkshop",      "CgkI...");
        // achievementMap.put("publishMap",               "CgkI...");
        // achievementMap.put("dieExclusion",             "CgkI...");
        // achievementMap.put("drown",                    "CgkI...");
        // achievementMap.put("issueAttackCommand",       "CgkI...");
        // achievementMap.put("break100Boulders",         "CgkI...");
        // achievementMap.put("break10000Boulders",       "CgkI...");
        // achievementMap.put("useAnimdustryEmoji",       "CgkI...");
    }

    public PlayGamesService(Activity activity) {
        this.activity = activity;
        //Do not touch the Play Games SDK here: on devices without a tester account the
        //silent check opens a Google resolution overlay that pauses the activity for tens of
        //seconds. The launcher calls startSilentSignIn() after the game has finished loading.
    }

    private void ensureSdkInitialized(){
        if(sdkInitialized) return;
        sdkInitialized = true;
        PlayGamesSdk.initialize(activity.getApplicationContext());
    }

    private void logAuthFailure(String phase, @Nullable Exception error){
        if(error instanceof ApiException){
            ApiException apiEx = (ApiException) error;
            lastAuthError = "statusCode=" + apiEx.getStatusCode() + " (" + apiEx.getMessage() + ")";
            Log.err("@ @ failed (statusCode=@): @", TAG, phase, apiEx.getStatusCode(), apiEx.getMessage());
        }else if(error != null){
            lastAuthError = error.getMessage();
            Log.err("@ @ failed: @", TAG, phase, error.getMessage());
        }else{
            lastAuthError = "isAuthenticated=false (SHA-1/packageName, APP_ID, testadores ou cache)";
            Log.warn("@ @ returned isAuthenticated=false (check SHA-1/packageName, APP_ID, or tester account)", TAG, phase);
        }
    }

    /**
     * Runs the silent authentication check once, after the game is loaded. The check never
     * opens a consent prompt by itself, but Google may show an account resolution overlay;
     * doing it here keeps that overlay away from the loading screen.
     */
    public void startSilentSignIn(){
        if(silentCheckStarted) return;
        silentCheckStarted = true;
        ensureSdkInitialized();

        PlayGames.getGamesSignInClient(activity)
            .isAuthenticated()
            .addOnCompleteListener(task -> {
                boolean ok = task.isSuccessful()
                    && task.getResult() != null && task.getResult().isAuthenticated();
                if(!ok){
                    logAuthFailure("Silent authentication", task.getException());
                }
                applyAuthResult(ok, false);
            });
    }

    /**
     * Starts the interactive Play Games sign-in. GPGS v2 does not show a prompt from
     * isAuthenticated(); this checks isAuthenticated() first and only calls signIn() if false.
     */
    public void signIn(){
        ensureSdkInitialized();
        if(authenticated){
            applyAuthResult(true, true);
            return;
        }
        GamesSignInClient client = PlayGames.getGamesSignInClient(activity);
        client.isAuthenticated().addOnCompleteListener(checkTask -> {
            boolean alreadyAuthed = checkTask.isSuccessful()
                && checkTask.getResult() != null
                && checkTask.getResult().isAuthenticated();
            if(alreadyAuthed){
                applyAuthResult(true, true);
                return;
            }
            Log.info("@ Requesting Play Games sign-in", TAG);
            client.signIn()
                .addOnCompleteListener(task -> {
                    boolean ok = task.isSuccessful()
                        && task.getResult() != null && task.getResult().isAuthenticated();
                    if(!ok){
                        logAuthFailure("Interactive sign-in", task.getException());
                    }
                    applyAuthResult(ok, true);
                });
        });
    }

    /** Applies either the silent check or an interactive sign-in result. */
    private void applyAuthResult(boolean success, boolean interactive){
        authenticated = success;

        if(!success){
            achievementsClient = null;
            //A silent check must not discard a callback registered by an explicit user
            //action that may have happened before this async result arrived.
            if(interactive){
                pendingAfterSignIn = null;
                signInCallback = null;
                String detail = lastAuthError != null ? lastAuthError : "isAuthenticated=false";
                Core.app.post(() -> {
                    if(Vars.ui != null){
                        Vars.ui.showInfo("[GPGS] Falha no login: " + detail);
                    }
                });
            }
            Log.warn("@ Not authenticated — achievements will only be stored locally", TAG);
            return;
        }
        lastAuthError = null;

        achievementsClient = PlayGames.getAchievementsClient(activity);
        flushPending();

        //Saved Games uses the same Play Games account. The sync runs once per process, on the
        //first successful authentication, silent or interactive: the newer side wins, so a player
        //who signs in later still gets the configuration from the cloud and pushes a local one.
        if(cloudSave == null) cloudSave = new PlayGamesCloudSave(activity);
        if(!cloudSyncDone){
            cloudSyncDone = true;
            Core.app.post(() -> cloudSave.sync());
        }

        //start the EOS identity bridge when the web client is configured
        if(ServiceFlags.eos() && !EosIdentityBridge.googleWebClientId.isEmpty()){
            requestAuthCode(EosIdentityBridge.googleWebClientId);
        }
        Log.info("@ Authenticated — achievements client ready", TAG);

        if(interactive && pendingAfterSignIn != null){
            Runnable action = pendingAfterSignIn;
            pendingAfterSignIn = null;
            action.run();
        }

        if(interactive && signInCallback != null){
            Runnable action = signInCallback;
            signInCallback = null;
            action.run();
        }
    }

    @Override
    public boolean canSignIn(){
        return true;
    }

    @Override
    public void signIn(Runnable onSuccess){
        signInCallback = onSuccess;
        signIn();
    }

    // ── GameService overrides ───────────────────────────────────────────────

    @Override
    public boolean enabled() {
        return authenticated;
    }

    @Override
    public void completeAchievement(String name) {
        // Always persist locally so isAchieved() works offline.
        Core.settings.put("gpgs-ach-" + name, true);

        if (achievementsClient != null) {
            String gpgsId = achievementMap.get(name);
            if (gpgsId != null) {
                achievementsClient.unlock(gpgsId);
                Log.info("@ Achievement unlocked: @ -> @", TAG, name, gpgsId);
            } else {
                Log.info("@ Achievement completed locally (no GPGS mapping): @", TAG, name);
            }
        }
    }

    @Override
    public void clearAchievement(String name) {
        // GPGS does not support clearing achievements in production; only clear locally.
        Core.settings.put("gpgs-ach-" + name, false);
        Log.info("@ Achievement cleared locally: @ (GPGS does not support remote clear)", TAG, name);
    }

    @Override
    public boolean isAchieved(String name) {
        return Core.settings.getBool("gpgs-ach-" + name, false);
    }

    @Override
    public int getStat(String name, int def) {
        return Core.settings.getInt("gpgs-stat-" + name, def);
    }

    @Override
    public void setStat(String name, int amount) {
        Core.settings.put("gpgs-stat-" + name, amount);
        dirty = true;
    }

    @Override
    public void storeStats() {
        if (dirty) {
            Core.settings.forceSave();
            dirty = false;
        }
    }

    // ── GPGS UI helpers (can be called from game menus) ─────────────────────

    /** Supplies an Arc-compatible activity-result launcher for the GPGS overlays. */
    public void setUiLauncher(UiLauncher launcher){
        uiLauncher = launcher;
    }

    /** Registers the consumer of the server auth code (used by the EOS identity bridge). */
    public void setAuthCodeListener(AuthCodeListener listener){
        authCodeListener = listener;
    }

    /**
     * Requests an auth code for the configured OAuth web client, asking for the OPEN_ID scope so
     * the backend can return a Google ID token suitable for EOS Connect.
     */
    public void requestAuthCode(String webClientId){
        if(!authenticated || achievementsClient == null){
            Log.warn("@ Cannot request auth code — not authenticated", TAG);
            return;
        }
        if(webClientId == null || webClientId.isEmpty()){
            Log.warn("@ OAuth web client ID is not configured", TAG);
            return;
        }
        PlayGames.getGamesSignInClient(activity)
            .requestServerSideAccess(webClientId, false,
                Collections.singletonList(com.google.android.gms.games.gamessignin.AuthScope.OPEN_ID))
            .addOnSuccessListener((com.google.android.gms.games.gamessignin.AuthResponse response) -> {
                String code = response == null ? null : response.getAuthCode();
                if(authCodeListener != null && code != null && !code.isEmpty()){
                    authCodeListener.onCode(code);
                }
            })
            .addOnFailureListener(e ->
                Log.warn("@ Failed to get Play Games auth code: @", TAG, e.getMessage()));
    }

    /** Requests a fresh server auth code after the CloudSync bearer token was rejected. */
    public void refreshAuthCode(){
        requestAuthCode(EosIdentityBridge.googleWebClientId);
    }

    @Override
    public boolean hasAchievementsUI(){
        return true;
    }

    @Override
    public boolean hasLeaderboardsUI(){
        //No leaderboard IDs are configured yet, but the overlay is still reachable so the
        //sign-in flow can be exercised; fill in the IDs when the Play Console entries exist.
        return true;
    }

    @Override
    public void showAchievements() {
        if(!authenticated || achievementsClient == null){
            pendingAfterSignIn = this::showAchievements;
            signIn();
            return;
        }
        achievementsClient.getAchievementsIntent()
            .addOnSuccessListener(this::open)
            .addOnFailureListener(e ->
                Log.err("@ Failed to show achievements UI: @", TAG, e.getMessage()));
    }

    @Override
    public void showLeaderboards() {
        if(!authenticated){
            pendingAfterSignIn = this::showLeaderboards;
            signIn();
            return;
        }
        PlayGames.getLeaderboardsClient(activity)
            .getAllLeaderboardsIntent()
            .addOnSuccessListener(this::open)
            .addOnFailureListener(e ->
                Log.err("@ Failed to show leaderboards UI: @", TAG, e.getMessage()));
    }

    private void open(Intent intent){
        if(uiLauncher != null){
            uiLauncher.open(intent);
        }else{
            activity.startActivityForResult(intent, 9003);
        }
    }

    /**
     * Achievements completed before GPGS finished signing in are kept in local flags; replay
     * them now so the remote unlock is not lost.
     */
    private void flushPending(){
        if(achievementsClient == null) return;
        for(Achievement ach : Achievement.all){
            if(!Core.settings.getBool("gpgs-ach-" + ach.name(), false)) continue;
            String id = achievementMap.get(ach.name());
            if(id != null) achievementsClient.unlock(id);
        }
    }

    /**
     * Submits a score to a GPGS leaderboard.
     *
     * @param leaderboardId The GPGS leaderboard resource ID.
     * @param score         The score to submit.
     */
    public void submitScore(String leaderboardId, long score) {
        if (authenticated) {
            PlayGames.getLeaderboardsClient(activity)
                .submitScore(leaderboardId, score);
        }
    }

    /** Returns whether the player is currently authenticated with GPGS. */
    public boolean isAuthenticated() {
        return authenticated;
    }

    /** Uploads the current Novidades configuration to Play Games when the player is signed in. */
    public void uploadCloudSave(){
        if(authenticated && cloudSave != null) cloudSave.upload();
    }
}

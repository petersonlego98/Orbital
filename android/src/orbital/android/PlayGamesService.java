package orbital.android;

import android.app.Activity;
import android.content.Intent;
import arc.ApplicationListener;
import arc.Core;
import arc.Events;
import arc.func.Boolc;
import arc.func.Cons;
import arc.util.Log;
import arc.util.Nullable;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.games.AchievementsClient;
import com.google.android.gms.games.GamesSignInClient;
import com.google.android.gms.games.PlayGames;
import com.google.android.gms.games.PlayGamesSdk;
import orbital.Vars;
import orbital.game.EventType.NovidadesSavedEvent;
import orbital.net.EosIdentityBridge;
import orbital.service.Achievement;
import orbital.service.GameService;
import orbital.service.SStat;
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
    /** Play Games player id of the last account seen on this device, to notice an account switch. */
    private static final String KEY_PLAYER = "gpgs-player-id";

    //Auth results are posted to the game thread, so this state is only touched there.
    private AchievementsClient achievementsClient;
    private @Nullable PlayGamesCloudSave cloudSave;
    /**
     * The debug app shares the Play Games project, and so the player's saved games, with the
     * published one: a test session would overwrite the real campaign. Only releases sync progress.
     */
    private static final boolean progressSync = !BuildConfig.DEBUG;
    /** Friend list copy in its own small snapshot; see {@link PlayGamesFriendsSave}. */
    private @Nullable PlayGamesFriendsSave friendsSave;
    private @Nullable PlayGamesCampaignSave campaignSave;
    private @Nullable UiLauncher uiLauncher;
    private @Nullable AuthCodeListener authCodeListener;
    private @Nullable Cons<String> authCodeErrorListener;
    private @Nullable String lastAuthCodeError;
    private boolean authCodeRequested;
    private boolean cloudConfigWarned;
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
        achievementMap.put("winOnline", "CgkIvJbxjMQWEAIQAQ"); // First Online Win

        // ── Atlas worlds: first sector explored (bulk import 2026-12-26) ──
        achievementMap.put("exploreAtlas1", "CgkIvJbxjMQWEAIQLQ"); // Krios 0
        achievementMap.put("exploreAtlas2", "CgkIvJbxjMQWEAIQWw"); // Lumen
        achievementMap.put("exploreAtlas3", "CgkIvJbxjMQWEAIQQw"); // Gargantua
        achievementMap.put("exploreAtlas4", "CgkIvJbxjMQWEAIQIQ"); // Aster
        achievementMap.put("exploreAtlas5", "CgkIvJbxjMQWEAIQGQ"); // Ferron
        achievementMap.put("exploreAtlas6", "CgkIvJbxjMQWEAIQNw"); // Nix
        achievementMap.put("exploreAtlas7", "CgkIvJbxjMQWEAIQaA"); // Drax
        achievementMap.put("exploreAtlas8", "CgkIvJbxjMQWEAIQVQ"); // Selene
        achievementMap.put("exploreAtlas9", "CgkIvJbxjMQWEAIQCg"); // Vesta
        achievementMap.put("exploreAtlas10", "CgkIvJbxjMQWEAIQFA"); // Aureon
        achievementMap.put("exploreAtlas11", "CgkIvJbxjMQWEAIQRw"); // Thalos
        achievementMap.put("exploreAtlas12", "CgkIvJbxjMQWEAIQSA"); // Evora
        achievementMap.put("exploreAtlas13", "CgkIvJbxjMQWEAIQGw"); // Kryon
        achievementMap.put("exploreAtlas14", "CgkIvJbxjMQWEAIQDA"); // Ceres
        achievementMap.put("exploreAtlas15", "CgkIvJbxjMQWEAIQTw"); // Vulkar
        achievementMap.put("exploreAtlas16", "CgkIvJbxjMQWEAIQOw"); // Ignis
        achievementMap.put("exploreAtlas17", "CgkIvJbxjMQWEAIQLw"); // Boreal
        achievementMap.put("exploreAtlas18", "CgkIvJbxjMQWEAIQZg"); // Glacius
        achievementMap.put("exploreAtlas19", "CgkIvJbxjMQWEAIQMQ"); // Orpheus
        achievementMap.put("exploreAtlas20", "CgkIvJbxjMQWEAIQKg"); // Helia
        achievementMap.put("exploreAtlas21", "CgkIvJbxjMQWEAIQCA"); // Alba
        achievementMap.put("exploreAtlas22", "CgkIvJbxjMQWEAIQNA"); // Zenite
        achievementMap.put("exploreAtlas23", "CgkIvJbxjMQWEAIQIA"); // Nimbo
        achievementMap.put("exploreAtlas24", "CgkIvJbxjMQWEAIQTA"); // Cobalto
        achievementMap.put("exploreAtlas25", "CgkIvJbxjMQWEAIQSg"); // Iris
        achievementMap.put("exploreAtlas26", "CgkIvJbxjMQWEAIQWg"); // Coral
        achievementMap.put("exploreAtlas27", "CgkIvJbxjMQWEAIQQA"); // Eolia
        achievementMap.put("exploreAtlas28", "CgkIvJbxjMQWEAIQOA"); // Mirra
        achievementMap.put("exploreAtlas29", "CgkIvJbxjMQWEAIQHA"); // Kael
        achievementMap.put("exploreAtlas30", "CgkIvJbxjMQWEAIQSQ"); // Vaelor
        achievementMap.put("exploreAtlas31", "CgkIvJbxjMQWEAIQXg"); // Rhea
        achievementMap.put("exploreAtlas32", "CgkIvJbxjMQWEAIQXA"); // Silex
        achievementMap.put("exploreAtlas33", "CgkIvJbxjMQWEAIQPA"); // Agata
        achievementMap.put("exploreAtlas34", "CgkIvJbxjMQWEAIQUw"); // Duna
        achievementMap.put("exploreAtlas35", "CgkIvJbxjMQWEAIQYA"); // Orbis
        achievementMap.put("exploreAtlas36", "CgkIvJbxjMQWEAIQKA"); // Elara
        achievementMap.put("exploreAtlas37", "CgkIvJbxjMQWEAIQDQ"); // Cirio
        achievementMap.put("exploreAtlas38", "CgkIvJbxjMQWEAIQHQ"); // Lyra
        achievementMap.put("exploreAtlas39", "CgkIvJbxjMQWEAIQEw"); // Polux
        achievementMap.put("exploreAtlas40", "CgkIvJbxjMQWEAIQTQ"); // Caldera
        achievementMap.put("exploreAtlas41", "CgkIvJbxjMQWEAIQXw"); // Brasa
        achievementMap.put("exploreAtlas42", "CgkIvJbxjMQWEAIQEg"); // Cinza
        achievementMap.put("exploreAtlas43", "CgkIvJbxjMQWEAIQYw"); // Onix
        achievementMap.put("exploreAtlas44", "CgkIvJbxjMQWEAIQPQ"); // Trama
        achievementMap.put("exploreAtlas45", "CgkIvJbxjMQWEAIQRQ"); // Forja
        achievementMap.put("exploreAtlas46", "CgkIvJbxjMQWEAIQNQ"); // Rubi
        achievementMap.put("exploreAtlas47", "CgkIvJbxjMQWEAIQEQ"); // Vortice
        achievementMap.put("exploreAtlas48", "CgkIvJbxjMQWEAIQRA"); // Escoria
        achievementMap.put("exploreAtlas49", "CgkIvJbxjMQWEAIQSw"); // Vesper
        achievementMap.put("exploreAtlas50", "CgkIvJbxjMQWEAIQRg"); // Arcadia
        achievementMap.put("exploreAtlas51", "CgkIvJbxjMQWEAIQBg"); // Reliquia
        achievementMap.put("exploreAtlas52", "CgkIvJbxjMQWEAIQPg"); // Porfiro
        achievementMap.put("exploreAtlas53", "CgkIvJbxjMQWEAIQDw"); // Eixo
        achievementMap.put("exploreAtlas54", "CgkIvJbxjMQWEAIQKw"); // Ion
        achievementMap.put("exploreAtlas55", "CgkIvJbxjMQWEAIQVg"); // Obelisco
        achievementMap.put("exploreAtlas56", "CgkIvJbxjMQWEAIQXQ"); // Selo
        achievementMap.put("exploreAtlas57", "CgkIvJbxjMQWEAIQZQ"); // Lacuna
        achievementMap.put("exploreAtlas58", "CgkIvJbxjMQWEAIQYQ"); // Eco
        achievementMap.put("exploreAtlas59", "CgkIvJbxjMQWEAIQIg"); // Vetor
        achievementMap.put("exploreAtlas60", "CgkIvJbxjMQWEAIQLA"); // Nadir
        achievementMap.put("exploreAtlas61", "CgkIvJbxjMQWEAIQVA"); // Breu
        achievementMap.put("exploreAtlas62", "CgkIvJbxjMQWEAIQQg"); // Vazio
        achievementMap.put("exploreAtlas63", "CgkIvJbxjMQWEAIQCQ"); // Ebano
        achievementMap.put("exploreAtlas64", "CgkIvJbxjMQWEAIQHg"); // Nevoa
        achievementMap.put("exploreAtlas65", "CgkIvJbxjMQWEAIQBw"); // Silente
        achievementMap.put("exploreAtlas66", "CgkIvJbxjMQWEAIQKQ"); // Fria
        achievementMap.put("exploreAtlas67", "CgkIvJbxjMQWEAIQOg"); // Tundra
        achievementMap.put("exploreAtlas68", "CgkIvJbxjMQWEAIQYg"); // Eclipse
        achievementMap.put("exploreAtlas69", "CgkIvJbxjMQWEAIQFg"); // Noctis
        achievementMap.put("exploreAtlas70", "CgkIvJbxjMQWEAIQNg"); // Vega
        achievementMap.put("exploreAtlas71", "CgkIvJbxjMQWEAIQZA"); // Halo
        achievementMap.put("exploreAtlas72", "CgkIvJbxjMQWEAIQFw"); // Pulso
        achievementMap.put("exploreAtlas73", "CgkIvJbxjMQWEAIQUg"); // Fluxo
        achievementMap.put("exploreAtlas74", "CgkIvJbxjMQWEAIQUA"); // Radial
        achievementMap.put("exploreAtlas75", "CgkIvJbxjMQWEAIQVw"); // Safira
        achievementMap.put("exploreAtlas76", "CgkIvJbxjMQWEAIQGA"); // Azul
        achievementMap.put("exploreAtlas77", "CgkIvJbxjMQWEAIQMw"); // Sinos
        achievementMap.put("exploreAtlas78", "CgkIvJbxjMQWEAIQUQ"); // Delta
        achievementMap.put("exploreAtlas79", "CgkIvJbxjMQWEAIQWA"); // Arco
        achievementMap.put("exploreAtlas80", "CgkIvJbxjMQWEAIQEA"); // Horizonte
        achievementMap.put("exploreAtlas81", "CgkIvJbxjMQWEAIQIw"); // Lente
        achievementMap.put("exploreAtlas82", "CgkIvJbxjMQWEAIQQQ"); // Rastro
        achievementMap.put("exploreAtlas83", "CgkIvJbxjMQWEAIQMg"); // Fenda
        achievementMap.put("exploreAtlas84", "CgkIvJbxjMQWEAIQFQ"); // Umbriel
        achievementMap.put("exploreAtlas85", "CgkIvJbxjMQWEAIQZw"); // Quasar
        achievementMap.put("exploreAtlas86", "CgkIvJbxjMQWEAIQJg"); // Faisca
        achievementMap.put("exploreAtlas87", "CgkIvJbxjMQWEAIQOQ"); // Mare
        achievementMap.put("exploreAtlas88", "CgkIvJbxjMQWEAIQHw"); // Orbita
        achievementMap.put("exploreAtlas89", "CgkIvJbxjMQWEAIQaQ"); // Veu
        achievementMap.put("exploreAtlas90", "CgkIvJbxjMQWEAIQGg"); // Itaca
        achievementMap.put("exploreAtlas91", "CgkIvJbxjMQWEAIQPw"); // Deltares
        achievementMap.put("exploreAtlas92", "CgkIvJbxjMQWEAIQJw"); // Prisma
        achievementMap.put("exploreAtlas93", "CgkIvJbxjMQWEAIQDg"); // Eter
        achievementMap.put("exploreAtlas94", "CgkIvJbxjMQWEAIQCw"); // Farol
        achievementMap.put("exploreAtlas95", "CgkIvJbxjMQWEAIQJA"); // Empireo
        achievementMap.put("exploreAtlas96", "CgkIvJbxjMQWEAIQLg"); // Terraco
        achievementMap.put("exploreAtlas97", "CgkIvJbxjMQWEAIQWQ"); // Origem
        achievementMap.put("exploreAtlas98", "CgkIvJbxjMQWEAIQJQ"); // Semente
        achievementMap.put("exploreAtlas99", "CgkIvJbxjMQWEAIQTg"); // Aurorae
        achievementMap.put("exploreAtlas100", "CgkIvJbxjMQWEAIQMA"); // Nexus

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

        //Remember a Novidades change even while signed out, so the next sync uploads it.
        Events.on(NovidadesSavedEvent.class, e -> PlayGamesCloudSave.markDirty());
        //SaveWriteEvent runs before the save stream is closed. Read it on the next game frame.
        Events.on(orbital.game.EventType.SaveWriteEvent.class, e -> {
            if(Vars.state.isCampaign()) Core.app.post(() -> syncCampaign(false));
        });
        Events.on(orbital.game.EventType.StateChangeEvent.class, e -> {
            if(e.to == orbital.core.GameState.State.menu) Core.app.post(() -> syncCampaign(true));
        });
    }

    private void syncCampaign(boolean full){
        if(authenticated && campaignSave != null) campaignSave.request(full);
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

        //The account can change, sign out or get its network back while the game is in the
        //background: check again on every resume (the PGS v2 guide recommends it).
        //posted: this runs from an event dispatched while the listener list is being iterated
        Core.app.post(() -> Core.app.addListener(new ApplicationListener(){
            @Override
            public void resume(){
                revalidate();
            }

            @Override
            public void pause(){
                //the one moment an edited friend list is sent; a no-op unless the player changed it
                if(authenticated && friendsSave != null) friendsSave.uploadIfDirty();
                syncCampaign(false);
            }
        }));

        PlayGames.getGamesSignInClient(activity)
            .isAuthenticated()
            .addOnCompleteListener(task -> {
                boolean ok = task.isSuccessful()
                    && task.getResult() != null && task.getResult().isAuthenticated();
                if(!ok){
                    logAuthFailure("Silent authentication", task.getException());
                }
                Core.app.post(() -> applyAuthResult(ok, false));
            });
    }

    /** Re-reads the authentication state, e.g. on resume, and applies sign-out or account changes. */
    public void revalidate(){
        if(!silentCheckStarted) return;
        PlayGames.getGamesSignInClient(activity)
            .isAuthenticated()
            .addOnCompleteListener(task -> {
                boolean ok = task.isSuccessful()
                    && task.getResult() != null && task.getResult().isAuthenticated();
                Core.app.post(() -> {
                    //a failed check (offline resume, transient service error) says nothing about the
                    //account: keep the current state and check again on the next resume
                    if(!task.isSuccessful() || task.getResult() == null){
                        logAuthFailure("Authentication check", task.getException());
                        return;
                    }
                    if(ok || authenticated){
                        if(!ok) logAuthFailure("Authentication check", task.getException());
                        applyAuthResult(ok, false);
                    }
                });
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
                Core.app.post(() -> applyAuthResult(true, true));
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
                    Core.app.post(() -> applyAuthResult(ok, true));
                });
        });
    }

    /** Applies the silent check, a resume check or an interactive sign-in result. Game thread only. */
    private void applyAuthResult(boolean success, boolean interactive){
        boolean wasAuthenticated = authenticated;
        authenticated = success;

        if(!success){
            achievementsClient = null;
            if(wasAuthenticated) signedOut();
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

        if(achievementsClient == null) achievementsClient = PlayGames.getAchievementsClient(activity);
        boolean fresh = !wasAuthenticated;
        checkAccount(changed -> {
            if(!authenticated) return;
            if(fresh || changed) flushPending();

            //Saved Games uses the same Play Games account. The check runs on sign-in and again on
            //resume (rate limited), so a configuration sent by another device is not missed.
            if(progressSync){
                if(cloudSave == null) cloudSave = new PlayGamesCloudSave(activity);
                cloudSave.syncIfDue();
            }
            //the friend list rides the same sign-in/resume moments, in its own snapshot (merged, not replaced)
            if(friendsSave == null) friendsSave = new PlayGamesFriendsSave(activity);
            friendsSave.syncIfDue();

            if(interactive || fresh || changed || !authCodeRequested) requestCloudIdentity();
        });
        if(fresh) Log.info("@ Authenticated — achievements client ready", TAG);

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

    /**
     * Reads the current player id and compares it with the last account seen on this device.
     * When the id cannot be read the account is assumed unchanged.
     */
    private void checkAccount(Boolc then){
        try{
            PlayGames.getPlayersClient(activity).getCurrentPlayerId()
                .addOnCompleteListener(task -> Core.app.post(() -> {
                    String id = task.isSuccessful() ? task.getResult() : null;
                    boolean changed = false;
                    if(id != null && !id.isEmpty()){
                        String previous = Core.settings.getString(KEY_PLAYER, "");
                        changed = !previous.isEmpty() && !previous.equals(id);
                        if(changed){
                            PlayGamesCampaignSave.rememberOwner(previous);
                            onAccountChanged();
                        }
                        Core.settings.put(KEY_PLAYER, id);
                        if(authenticated && progressSync){
                            if(campaignSave == null || !campaignSave.matches(id)){
                                if(campaignSave != null) campaignSave.stop();
                                campaignSave = new PlayGamesCampaignSave(activity, id);
                            }
                            campaignSave.resume();
                        }
                    }else{
                        if(campaignSave != null) campaignSave.stop();
                        Log.warn("@ Could not read the Play Games player id: @", TAG,
                            task.getException() == null ? "empty" : task.getException().getMessage());
                    }
                    then.get(changed);
                }));
        }catch(Throwable e){
            if(campaignSave != null) campaignSave.stop();
            Log.warn("@ Could not read the Play Games player id: @", TAG, e.getMessage());
            then.get(false);
        }
    }

    /**
     * Another Google account signed in on this device. Local data of the previous account must not
     * reach this one: achievement flags are not replayed, the Novidades file is not uploaded and
     * the cloud identity of the previous account is dropped.
     */
    private void onAccountChanged(){
        Log.info("@ Play Games account changed; local data of the previous account stays out of this one", TAG);
        //the flags record unlocks of the previous account: replaying them would unlock them here
        for(Achievement ach : Achievement.all){
            //also drops the in-memory "completed" cache, or this account could not unlock it until a restart
            ach.uncomplete();
            Core.settings.put("gpgs-ach-" + ach.name(), false);
        }
        //the counters are the previous account's too: with a threshold already met, the next stat
        //change would unlock stat-based achievements (e.g. winOnline) here without being earned
        for(SStat stat : SStat.values()){
            Core.settings.remove("gpgs-stat-" + stat.name());
        }
        PlayGamesCloudSave.accountChanged();
        //pending friend edits were made under the previous account: they are not sent to this one
        PlayGamesFriendsSave.accountChanged();
        signedOut();
    }

    /** Drops everything bound to the account that is no longer signed in. */
    private void signedOut(){
        if(campaignSave != null) campaignSave.stop();
        campaignSave = null;
        authCodeRequested = false;
        EosIdentityBridge.clearIdToken();
        if(Vars.cloudSync != null) Vars.cloudSync.setAuth("", "");
        if(cloudSave != null) cloudSave.reset();
        if(friendsSave != null) friendsSave.reset();
    }

    /**
     * Requests the server auth code that becomes the Google ID token. The token is needed by EOS
     * and also by CloudSync (Cloudflare/Supabase), so it does not depend on the EOS flag alone.
     */
    private void requestCloudIdentity(){
        //the profile sync is switched off in code for now (CloudSyncService.enabled): it must not be
        //the reason an auth code is requested. The EOS login below is unaffected.
        boolean cloud = orbital.service.CloudSyncService.enabled && (ServiceFlags.cloudflare() || ServiceFlags.supabase());
        if(!ServiceFlags.eos() && !cloud) return;
        if(EosIdentityBridge.googleWebClientId.isEmpty()){
            if(!cloudConfigWarned){
                cloudConfigWarned = true;
                Log.warn("@ OAuth web client ID is not configured: no ID token, so @ stays disabled", TAG,
                    cloud ? "cloud sync" : "EOS login");
            }
            return;
        }
        authCodeRequested = true;
        requestAuthCode(EosIdentityBridge.googleWebClientId);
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
        if(ONLINE_WINS_STAT.equals(name)) submitOnlineWins();
        if(BR_UNITS_STAT.equals(name)) submitBattleRoyaleUnits();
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
     * Registers a consumer for auth code failures, called on the game thread with a readable
     * reason (status code included), so a flow waiting for the EOS login can stop at once.
     */
    public void setAuthCodeErrorListener(@Nullable Cons<String> listener){
        authCodeErrorListener = listener;
    }

    /** @return why the last auth code request failed, or null after a success. */
    public @Nullable String lastAuthCodeError(){
        return lastAuthCodeError;
    }

    private void authCodeFailed(String reason){
        Log.warn("@ Failed to get Play Games auth code: @", TAG, reason);
        Core.app.post(() -> {
            lastAuthCodeError = reason;
            //let the next sign-in or resume ask again
            authCodeRequested = false;
            if(authCodeErrorListener != null) authCodeErrorListener.get(reason);
        });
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
                if(code == null || code.isEmpty()){
                    authCodeFailed("empty auth code");
                    return;
                }
                Core.app.post(() -> lastAuthCodeError = null);
                if(authCodeListener != null){
                    authCodeListener.onCode(code);
                }
            })
            .addOnFailureListener(e -> authCodeFailed(e instanceof ApiException
                ? "statusCode=" + ((ApiException)e).getStatusCode() + " (" + e.getMessage() + ")"
                : String.valueOf(e.getMessage())));
    }

    /** Requests a fresh server auth code after the CloudSync bearer token was rejected. */
    public void refreshAuthCode(){
        requestAuthCode(EosIdentityBridge.googleWebClientId);
    }

    @Override
    public boolean hasAchievementsUI(){
        return true;
    }

    /** Play Console ID of the "Online Wins" ranking. */
    private static final String LEADERBOARD_ONLINE_WINS = "CgkIvJbxjMQWEAIQBA";
    /** Name of {@code SStat.onlineWins}, the stat that ranking shows. */
    private static final String ONLINE_WINS_STAT = "onlineWins";
    /** Play Console ID of the "Battle Royale Units Destroyed" ranking; fill in after creating it. */
    private static final String LEADERBOARD_BR_UNITS = "CgkIvJbxjMQWEAIQBQ";
    /** Name of {@code SStat.battleRoyaleUnitsDestroyed}, the stat that ranking shows. */
    private static final String BR_UNITS_STAT = "battleRoyaleUnitsDestroyed";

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
        //a win counted while signed out reaches the ranking at the next sign-in
        submitOnlineWins();
        submitBattleRoyaleUnits();
        if(achievementsClient == null) return;
        for(Achievement ach : Achievement.all){
            if(!Core.settings.getBool("gpgs-ach-" + ach.name(), false)) continue;
            String id = achievementMap.get(ach.name());
            if(id != null) achievementsClient.unlock(id);
        }
    }

    /** Sends the player's total of won online matches to the "online wins" ranking. */
    private void submitOnlineWins(){
        if(LEADERBOARD_ONLINE_WINS.isEmpty()) return;
        int wins = getStat(ONLINE_WINS_STAT, 0);
        //the ranking keeps the best score sent, so the running total is always safe to resend
        if(wins > 0) submitScore(LEADERBOARD_ONLINE_WINS, wins);
    }

    /**
     * Submits a score to a GPGS leaderboard.
     *
     * @param leaderboardId The GPGS leaderboard resource ID.
     * @param score         The score to submit.
     */
    /** Sends the player's total of units destroyed in Battle Royale to its ranking. */
    private void submitBattleRoyaleUnits(){
        if(LEADERBOARD_BR_UNITS.isEmpty()) return;
        int units = getStat(BR_UNITS_STAT, 0);
        //the ranking keeps the best score sent, so the running total is always safe to resend
        if(units > 0) submitScore(LEADERBOARD_BR_UNITS, units);
    }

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

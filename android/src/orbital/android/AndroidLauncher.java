package orbital.android;

import android.*;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.*;
import android.os.*;
import android.os.Build.*;
import android.telephony.*;
import android.graphics.*;
import android.view.*;
import arc.*;
import arc.graphics.g2d.*;
import arc.backend.android.*;
import arc.files.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import dalvik.system.*;
import orbital.*;
import orbital.core.UiLayoutPreference;
import orbital.game.BattleRoyaleMode;
import orbital.game.EventType.*;
import orbital.net.*;
import orbital.net.Net.*;
import orbital.service.ServiceFlags;
import orbital.ui.*;
import orbital.ui.FileChooser.*;
import orbital.ui.dialogs.*;

import java.io.*;
import java.lang.Thread.*;
import java.util.*;

import static orbital.Vars.*;

public class AndroidLauncher extends AndroidApplication{
    public static final int PERMISSION_REQUEST_CODE = 1;
    boolean doubleScaleTablets = true;
    FileChooserDialog chooser;
    Runnable permCallback;

    /** The layout's orientation by default. Settings are not loaded yet, so this resolves from the ABI detection above; the loaded preference is re-applied by the game loop. */
    private int defaultOrientation(){
        return orientation(UiLayoutPreference.isLandscape());
    }

    /** Locked (no sensor) orientation; the layout setting decides which one. */
    private int orientation(boolean landscape){
        return landscape ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState){
        UncaughtExceptionHandler handler = Thread.getDefaultUncaughtExceptionHandler();

        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            //try to forward exception to system handler
            if(handler != null){
                handler.uncaughtException(thread, error);
            }else{
                Log.err(error);
                System.exit(1);
            }
        });

        super.onCreate(savedInstanceState);

        //x86/x64 Android devices (Chromebooks, x86 handhelds, emulators) are desktop-class:
        //use the desktop UI layout that already lives in core/ and keep the touch UI on ARM.
        //This must run before initialize(): Vars reads the flag while loading settings and
        //building the interface.
        String abi = Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "";
        Vars.desktopUI = abi != null && abi.contains("x86");
        if(Vars.desktopUI){
            Log.info("[Android] x86 ABI (@): using desktop UI layout", abi);
        }

        //Optional external services are opt-in from local.properties (gitignored). A fresh
        //build has all three flags false and no endpoint, so no request leaves the device.
        System.setProperty("orbital.service.cloudflare", Boolean.toString(BuildConfig.SERVICE_CLOUDFLARE));
        System.setProperty("orbital.service.supabase", Boolean.toString(BuildConfig.SERVICE_SUPABASE));
        System.setProperty("orbital.service.eos", Boolean.toString(BuildConfig.SERVICE_EOS));
        if(ServiceFlags.cloudflare()){
            Vars.cloudSync.primaryUrl = getString(R.string.cloudflare_api_url);
            Vars.cloudSync.remoteConfigUrl = getString(R.string.cloud_config_url);
        }
        if(ServiceFlags.supabase()){
            Vars.cloudSync.fallbackUrl = getString(R.string.supabase_api_url);
            Vars.cloudSync.remoteConfigUrl = getString(R.string.cloud_config_url);
        }
        Vars.cloudSync.requireAuth = true;

        //Epic Online Services is opt-in. While it is off we do not load the proprietary SDK and
        //the identity bridge stays unconfigured, so no auth code is exchanged on the Worker.
        if(ServiceFlags.eos()){
            try{
                System.loadLibrary("EOSSDK");
                //Reflection keeps the build compilable when the proprietary SDK (and its AAR)
                //is not provisioned. R8 keeps EOSSDK when the AAR is present.
                Class<?> eosSdk = Class.forName("com.epicgames.mobile.eossdk.EOSSDK");
                eosSdk.getMethod("init", Activity.class).invoke(null, this);
            }catch(Throwable e){
                Log.warn("[EOS] Failed to init EOSSDK Android layer: @", e.getMessage());
            }

            EosIdentityBridge.productId = getString(R.string.eos_product_id);
            EosIdentityBridge.sandboxId = getString(R.string.eos_sandbox_id);
            EosIdentityBridge.deploymentId = getString(R.string.eos_deployment_id);
            EosIdentityBridge.clientId = getString(R.string.eos_client_id);
            EosIdentityBridge.tokenExchangeUrl = getString(R.string.eos_token_exchange_url);
            EosIdentityBridge.googleWebClientId = getString(R.string.gpgs_web_client_id);
        }else{
            EosIdentityBridge.productId = "";
            EosIdentityBridge.sandboxId = "";
            EosIdentityBridge.deploymentId = "";
            EosIdentityBridge.clientId = "";
            EosIdentityBridge.tokenExchangeUrl = "";
            EosIdentityBridge.googleWebClientId = "";
        }
        //The EOS client secret is server-side only: it is never shipped in the APK.
        EosIdentityBridge.clientSecret = "";

        //Initialize Google Play Games Services and wire it into the game's service layer.
        //This must happen before initialize() so that Vars.service is ready when
        //GameService.init() registers its event listeners on ClientLoadEvent.
        PlayGamesService gpgsService = new PlayGamesService(this);
        Vars.service = gpgsService;
        //arc dispatches activity results by request code; route the GPGS overlays through it
        gpgsService.setUiLauncher(intent -> addResultListener(
            code -> startActivityForResult(intent, code), (code, result) -> {}));
        //Play Games only returns a one-time auth code; the bridge exchanges it on the Worker
        //for a Google ID token and logs the player into EOS Connect.
        gpgsService.setAuthCodeListener(code -> {
            String displayName = Core.settings.getString("name", "Orbital");
            if(displayName == null || displayName.trim().isEmpty()) displayName = "Orbital";
            EosIdentityBridge.signInWithGoogle(displayName, code, null,
                e -> Log.warn("[EOS] Play Games to EOS login failed: @", e.getMessage()));
        });
        //without this, GameService never registers the achievement events on Android
        Vars.service.init();
        //The layout decides the orientation (see UiLayoutPreference); 8x8 forces landscape on top.
        //The manifest no longer locks the orientation.
        setRequestedOrientation(defaultOrientation());
        boolean tablet = !Vars.desktopUI && doubleScaleTablets && isTablet(this);
        if(tablet){
            Scl.setAddition(0.5f);
        }

        //Must run before initialize(): Vars reads the DPI recommendation while loading settings.
        //The desktop layout uses the 100% fallback, so no mobile DPI provider is installed there.
        if(!Vars.desktopUI){
            AndroidDpiSupport.install(this, tablet);
        }

        initialize(new ClientLauncher(){

            /** Match the game's frame cap to the MAXIMUM refresh rate the screen supports. */
            @Override
            protected int defaultFpsCap(){
                try{
                    Display display = ((WindowManager)getSystemService(WINDOW_SERVICE)).getDefaultDisplay();
                    float refresh = 0f;
                    if(VERSION.SDK_INT >= VERSION_CODES.R){
                        //getRefreshRate() returns the current mode (often 60Hz to save battery);
                        //getSupportedRefreshRates() lists every mode the panel actually supports.
                        for(float rate : display.getSupportedRefreshRates()){
                            if(rate > refresh) refresh = rate;
                        }
                    }
                    if(refresh == 0f) refresh = display.getRefreshRate();
                    if(refresh >= 30f && refresh <= 240f){
                        int cap = Math.round(refresh);
                        Log.info("[Android] max screen refresh @ Hz, fps cap set to @", refresh, cap);
                        return cap;
                    }
                }catch(Throwable e){
                    Log.warn("[Android] could not read screen refresh rates: @", e.getMessage());
                }
                return 120;
            }

            /** On upgrade, replace an old saved cap once so the 120Hz default actually takes effect. */
            @Override
            protected void applyFpsCapDefault(){
                if(!Core.settings.getBool("fpscap.autoset.v2", false)){
                    int cap = defaultFpsCap();
                    Core.settings.put("fpscap", cap);
                    Core.settings.put("fpscap.autoset.v2", true);
                    Log.info("[Android] applying @ fps cap on upgrade", cap);
                }else{
                    super.applyFpsCapDefault();
                }
            }

            @Override
            public NetProvider getNet(){
                //With EOS off, real-player matches use the plain TCP/LAN provider.
                return ServiceFlags.eos() ? new EosNetProvider(new ArcNetProvider()) : new ArcNetProvider();
            }

            @Override
            public void hide(){
                moveTaskToBack(true);
            }

            @Override
            public boolean requireMultiplayerLogin(){
                //Only Android: joining or hosting a match with real players needs Play Games.
                return true;
            }

            @Override
            public void requestCloudAuth(){
                //A 401 means the ID token expired. Play Games can hand us a fresh auth code
                //without any prompt while the account is still authenticated.
                gpgsService.refreshAuthCode();
            }

            @Override
            public rhino.Context getScriptContext(){
                return AndroidRhinoContext.enter(getCacheDir());
            }

            @Override
            public void shareFile(Fi file){
                // Sharing is not implemented yet for Orbital Android
            }

            @Override
            public ClassLoader loadJar(Fi jar, ClassLoader parent) throws Exception{
                // Required to load jar files in Android 14: safer dynamic code loading
                try{
                    jar.file().setReadOnly();
                    return new DexClassLoader(jar.file().getPath(), getFilesDir().getPath(), null, parent){
                        @Override
                        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException{
                            Class<?> loadedClass = findLoadedClass(name);
                            if(loadedClass == null){
                                try{
                                    loadedClass = findClass(name);
                                }catch(ClassNotFoundException | NoClassDefFoundError e){
                                    return parent.loadClass(name);
                                }
                            }
                            if(resolve) resolveClass(loadedClass);
                            return loadedClass;
                        }
                    };
                }catch(SecurityException e){
                    if(Build.VERSION.SDK_INT < VERSION_CODES.O_MR1) throw e;

                    Fi cacheDir = new Fi(getCacheDir()).child("mods");
                    cacheDir.mkdirs();

                    Fi modCacheDir = cacheDir.child(jar.nameWithoutExtension());
                    Fi modCache = modCacheDir.child(Long.toHexString(jar.lastModified()) + ".zip");

                    if(modCacheDir.equals(jar.parent())) throw e;

                    if(!modCache.exists() || jar.length() != modCache.length()){
                        modCacheDir.mkdirs();
                        jar.copyTo(modCache);
                    }
                    modCache.file().setReadOnly();
                    return loadJar(modCache, parent);
                }
            }

            @Override
            public void showFileChooser(FileChooserParams params){
                try{
                    String extension = params.extensions[0];

                    if(VERSION.SDK_INT >= VERSION_CODES.Q){
                        Intent intent = new Intent(params.open ? Intent.ACTION_OPEN_DOCUMENT : Intent.ACTION_CREATE_DOCUMENT);
                        intent.addCategory(Intent.CATEGORY_OPENABLE);
                        intent.setType(extension.equals("zip") && !params.open && params.extensions.length == 1 ? "application/zip" : "*/*");
                        intent.putExtra(Intent.EXTRA_TITLE, params.fileName);
                        if(params.allowMultiple){
                            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        }

                        addResultListener(i -> startActivityForResult(intent, i), (code, in) -> {
                            if(code == Activity.RESULT_OK && in != null && in.getData() != null){
                                Uri[] uris;
                                if(in.getClipData() != null){
                                    uris = new Uri[in.getClipData().getItemCount()];
                                    for(int i = 0; i < uris.length; i++){
                                        uris[i] = in.getClipData().getItemAt(i).getUri();
                                    }
                                }else{
                                    uris = new Uri[]{in.getData()};
                                }

                                if(uris.length == 0 || uris[0].getPath().contains("(invalid)")) return;

                                Fi[] files = Seq.with(uris).map(uri -> new Fi(uri.getPath()){
                                    @Override
                                    public InputStream read(){
                                        try{
                                            return getContentResolver().openInputStream(uri);
                                        }catch(IOException e){
                                            throw new ArcRuntimeException(e);
                                        }
                                    }

                                    @Override
                                    public OutputStream write(boolean append){
                                        try{
                                            return getContentResolver().openOutputStream(uri, "rwt");
                                        }catch(IOException e){
                                            throw new ArcRuntimeException(e);
                                        }
                                    }

                                    @Override
                                    public Writer writer(boolean append, String charset){
                                        try{
                                            return new OutputStreamWriter(write(append), charset);
                                        }catch(IOException ex){
                                            throw new ArcRuntimeException(ex);
                                        }
                                    }
                                }).toArray(Fi.class);

                                Core.app.post(() -> Core.app.post(() -> params.handleChooseResult(files)));
                            }
                        });
                    }else if(VERSION.SDK_INT >= VERSION_CODES.M &&
                        !(checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
                          checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED)){
                        chooser = FileChooser.createFallbackFileChooser(params);

                        ArrayList<String> perms = new ArrayList<>();
                        if(checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED){
                            perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
                        }
                        if(checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED){
                            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE);
                        }
                        requestPermissions(perms.toArray(new String[0]), PERMISSION_REQUEST_CODE);
                    }else{
                        FileChooser.showFallbackFileChooser(params);
                    }
                }catch(Throwable error){
                    Core.app.post(() -> Vars.ui.showException(error));
                }
            }

            @Override
            public void beginForceLandscape(){
                setRequestedOrientation(orientation(true));
            }

            @Override
            public void endForceLandscape(){
                //restore the layout-owned orientation (8x8 still forces landscape)
                setRequestedOrientation(orientation(BattleRoyaleMode.active() || UiLayoutPreference.isLandscape()));
            }

            @Override
            public void setGameOrientation(boolean landscape){
                setRequestedOrientation(orientation(landscape));
            }

            @Override
            public void notifyUpgradeComplete(String module, String name, int level, TextureRegion icon){
                try{
                    NotificationManager manager = (NotificationManager)getSystemService(Context.NOTIFICATION_SERVICE);
                    if(manager == null) return;
                    String channelId = "upgrades";
                    if(Build.VERSION.SDK_INT >= 26 && manager.getNotificationChannel(channelId) == null){
                        manager.createNotificationChannel(new NotificationChannel(channelId, "Melhorias concluídas", NotificationManager.IMPORTANCE_DEFAULT));
                    }
                    if(Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED){
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
                        return;
                    }
                    Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                        ? new Notification.Builder(AndroidLauncher.this, channelId)
                        : new Notification.Builder(AndroidLauncher.this);
                    builder.setSmallIcon(R.mipmap.ic_launcher);
                    Bitmap large = regionBitmap(icon);
                    if(large != null) builder.setLargeIcon(large);
                    builder.setContentTitle(name);
                    builder.setContentText("Melhoria concluída — nível " + level);
                    builder.setStyle(new Notification.BigTextStyle().bigText(name + " — melhoria concluída para o nível " + level));
                    Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
                    if(launch != null){
                        builder.setContentIntent(PendingIntent.getActivity(AndroidLauncher.this, 0, launch, PendingIntent.FLAG_IMMUTABLE));
                        builder.setAutoCancel(true);
                    }
                    manager.notify(module.hashCode(), builder.build());
                }catch(Throwable e){
                    Log.warn("[Android] upgrade notification failed", e);
                }
            }

            @Override
            public void notifyDrillReady(){
                try{
                    NotificationManager manager = (NotificationManager)getSystemService(Context.NOTIFICATION_SERVICE);
                    if(manager == null) return;
                    String channelId = "orbital_drill";
                    if(Build.VERSION.SDK_INT >= 26 && manager.getNotificationChannel(channelId) == null){
                        manager.createNotificationChannel(new NotificationChannel(channelId, "Orbital", NotificationManager.IMPORTANCE_DEFAULT));
                    }
                    if(Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED){
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 3);
                        return;
                    }
                    String text = Core.bundle.get("planetdrill.ready", "Planetary drill ready to use again.");
                    Notification.Builder builder = Build.VERSION.SDK_INT >= 26 && manager.getNotificationChannel(channelId) != null
                        ? new Notification.Builder(AndroidLauncher.this, channelId)
                        : new Notification.Builder(AndroidLauncher.this);
                    builder.setSmallIcon(R.mipmap.ic_launcher)
                        .setContentTitle(text)
                        .setContentText(text)
                        .setAutoCancel(true);
                    Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
                    if(launch != null){
                        builder.setContentIntent(PendingIntent.getActivity(AndroidLauncher.this, 0, launch, PendingIntent.FLAG_IMMUTABLE));
                    }
                    manager.notify(4242, builder.build());
                }catch(Throwable e){
                    Log.warn("[Android] drill ready notification failed", e);
                }
            }

            /** Downloads an atlas region to a Bitmap for the notification large icon; null on any failure. */
            private Bitmap regionBitmap(TextureRegion region){
                if(region == null || region.texture == null) return null;
                try{
                    arc.graphics.Pixmap pixmap = region.texture.getTextureData().consumePixmap();
                    Bitmap full = Bitmap.createBitmap(pixmap.width, pixmap.height, Bitmap.Config.ARGB_8888);
                    pixmap.getPixels().rewind();
                    full.copyPixelsFromBuffer(pixmap.getPixels());
                    int rx = Math.round(region.u * pixmap.width);
                    int ryTop = Math.round((1f - region.v2) * pixmap.height);
                    //GL readback rows are bottom-up
                    int y = pixmap.height - ryTop - region.height;
                    Bitmap cropped = Bitmap.createBitmap(full, rx, y, region.width, region.height);
                    if(cropped != full) full.recycle();
                    return cropped;
                }catch(Throwable e){
                    return null;
                }
            }

        }, new AndroidApplicationConfiguration(){{
            useImmersiveMode = true;
            hideStatusBar = true;
            useGL30 = true;
        }});

        // Store external data to Android-specific folder
        try{
            Fi data = Core.files.absolute(((Context)this).getExternalFilesDir(null).getAbsolutePath());
            Core.settings.setDataDirectory(data);

            // Delete unused cache folder to free up space
            try{
                Fi cache = Core.settings.getDataDirectory().child("cache");
                if(cache.exists()) cache.deleteDirectory();
            }catch(Throwable t){
                Log.err("Failed to delete cached folder", t);
            }

            // Move existing saves from internal to external storage on first run
            if(!Core.files.local("files_moved").exists()){
                Log.info("Moving files to external storage...");
                try{
                    Fi src = Core.files.absolute(Core.files.getLocalStoragePath());
                    for(Fi fi : src.list()) fi.copyTo(data);
                    Core.files.local("files_moved").writeString("files moved to " + data);
                    Log.info("Files moved.");
                }catch(Throwable t){
                    Log.err("Failed to move files!", t);
                }
            }
        }catch(Exception e){
            Log.err(e);
        }

        var intent = getIntent();
        Events.on(ClientLoadEvent.class, u -> {
            //Google may open an account resolution overlay; do it after the loading screen so
            //it cannot hold the game's render loop for tens of seconds.
            gpgsService.startSilentSignIn();

            //Play Games cloud save. Only the "Novidades" session configuration is synchronized:
            //the campaign saves stay local. The event fires after the configuration file is
            //complete on disk, so the snapshot never carries a half-written file.
            Events.on(NovidadesSavedEvent.class, e -> {
                if(!gpgsService.isAuthenticated()) return;
                Core.app.post(gpgsService::uploadCloudSave);
            });

            handleIntent(intent);
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults){
        if(requestCode == PERMISSION_REQUEST_CODE){
            for(int i : grantResults){
                if(i != PackageManager.PERMISSION_GRANTED) return;
            }
            if(chooser != null){
                Core.app.post(chooser::show);
            }
            if(permCallback != null){
                Core.app.post(permCallback);
                permCallback = null;
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onDestroy(){
        //EOS is single threaded: release the native platform on the game thread, not here.
        //EosNetProvider notices EosBridge.generation() and re-creates it if the app resumes.
        Core.app.post(() -> {
            try{
                EosBridge.shutdown();
            }catch(Throwable t){
                Log.warn("[EOS] shutdown failed: @", t.getMessage());
            }
        });
        super.onDestroy();
    }

    private void handleIntent(Intent intent){
        if(intent == null) return;

        try{
            Uri uri = intent.getData();
            if(uri != null){
                String scheme = uri.getScheme();

                // Clear intent data to avoid re-handling on resume
                intent.setAction(Intent.ACTION_MAIN);
                intent.setData(null);
                setIntent(intent);

                if("orbital".equalsIgnoreCase(scheme)){
                    // Handle orbital://host:port server join links
                    String host = uri.getHost();
                    int port = uri.getPort();
                    if(host != null && !host.isEmpty()){
                        Core.app.post(() -> {
                            ui.showConfirm(Core.bundle.format("servers.connect.confirm", host),
                                () -> ui.join.connect(host, port != -1 ? port : 6567));
                        });
                    }
                }else if("content".equalsIgnoreCase(scheme) || "file".equalsIgnoreCase(scheme)){
                    // Import save / schematic / mod file. Other schemes (notably the EOS
                    // redirect) belong to their own activities and are not files.
                    Fi file = Core.files.cache("imported");
                    file.write(getContentResolver().openInputStream(uri), false);
                    ClientLauncher.handleFileImport(file);
                }
            }
        }catch(Throwable e){
            Log.err(e);
        }
    }

    private boolean isTablet(Context context){
        TelephonyManager manager = (TelephonyManager)context.getSystemService(Context.TELEPHONY_SERVICE);
        return manager != null && manager.getPhoneType() == TelephonyManager.PHONE_TYPE_NONE;
    }
}

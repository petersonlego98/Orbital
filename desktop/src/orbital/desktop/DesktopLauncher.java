package orbital.desktop;

import arc.*;
import arc.Files.*;
import arc.backend.sdl.*;
import arc.backend.sdl.jni.*;
import arc.discord.*;
import arc.discord.DiscordRPC.*;
import arc.filedialogs.*;
import arc.files.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.profiling.*;
import arc.struct.*;
import arc.util.*;
import arc.util.Log.*;
import arc.util.serialization.*;
import orbital.*;
import orbital.core.*;
import orbital.desktop.steam.*;
import orbital.desktop.vulkan.*;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.mod.Mods.*;
import orbital.net.*;
import orbital.net.Net.*;
import orbital.service.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.ui.FileChooser.*;
import orbital.ui.dialogs.*;
import steamworks.*;

import javax.sound.sampled.*;

import java.io.*;

import static orbital.Vars.*;

public class DesktopLauncher extends ClientLauncher{
    public final static long discordID = 610508934456934412L;
    public final String[] args;

    boolean useDiscord = !OS.hasProp("nodiscord"), loadError = false;
    Throwable steamError;

    /**
     * The software-renderer .bat temporarily copies Mesa's opengl32.dll next to Orbital.exe and
     * removes it when the game exits. If the process is killed, the DLL stays and the next normal
     * launch silently switches to llvmpipe (slow from loading all the way to exit). Move any such
     * leftover aside before SDL loads OpenGL, unless a software-rendering flag is active.
     */
    private static void clearStaleSoftwareGL(){
        try{
            if(System.getProperty("orbital.softwaregl") != null
                || System.getenv("ORBITAL_SOFTWAREGL") != null
                || System.getenv("LIBGL_ALWAYS_SOFTWARE") != null) return;

            String command = ProcessHandle.current().info().command().orElse(null);
            if(command == null) return;
            java.nio.file.Path dll = java.nio.file.Path.of(command).getParent().resolve("opengl32.dll");
            if(java.nio.file.Files.exists(dll)){
                java.nio.file.Files.move(dll, dll.resolveSibling("opengl32.dll.stale"),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Log.warn("[GL] Removed a leftover Mesa opengl32.dll from the application folder; "
                    + "using the GPU driver again.");
                Log.info("[GL] If you need software rendering, start Orbital-Software.bat.");
            }
        }catch(Throwable ignored){
        }
    }

    public static void main(String[] arg){
        try{
            Version.init();
            Vars.loadLogger();
            Vars.loadFileLogger(new Fi(Version.isSteam ? "saves" : OS.getAppDataDirectoryString(appName)).child("last_log.txt"));

            check32Bit();
            checkJavaVersion();
            clearStaleSoftwareGL();

            // DPI awareness has to be enabled before SDL creates the window. The provider is also
            // used by the core to choose a consistent default UI scale on high-DPI displays.
            if(OS.isWindows){
                WindowsDpiSupport.install();
                DpiPreference.scaleProvider = WindowsDpiSupport::recommendedUiScale;
            }

            // The desktop display API enumerates only modes supported by the user's computer and
            // applies the selected size to the SDL window.
            WindowPreference.provider = new DesktopDisplayProvider();
            WindowResolution storedResolution = WindowPreferences.load();
            WindowResolution preferredResolution = storedResolution != null
                && WindowPreference.available().contains(storedResolution) ? storedResolution : null;

            // Vulkan is desktop-only. The renderer preference (Settings > Advanced Graphics) and the
            // -vulkan flag both resolve through VulkanBackend.select, which only returns VULKAN when
            // a usable Vulkan device is present (rendererReady). The preference has to be read from
            // the settings file because Core.settings only exists once the application is created.
            VulkanPreferences.load();
            //Settings > Advanced Graphics reports whether Vulkan can actually be used on this
            //machine; core must not depend on this module, so the probe is handed over here.
            RendererPreference.vulkanProbe = VulkanSupport::isAvailable;
            VulkanBackend.Type backend = VulkanBackend.select(arg);
            if(backend == VulkanBackend.Type.VULKAN){
                // Reserved for VulkanApplication. Do NOT wire this: the preference path was wired
                // on 2026-11-10 and on a Vulkan-capable machine it rendered broken output (colored
                // rectangles) in real gameplay. Reverted the same day; the port is only reachable
                // through the explicit -vulkan-app flag below until the defect is fixed there.
                Log.warn("[Vulkan] Renderer entry point is not wired yet; falling back to OpenGL.");
            }

            // Offscreen Vulkan self-check: exercises the native core and reports the pixels it
            // reads back. Useful to validate a shipped build without a development environment.
            if(VulkanBackend.checkRequested(arg)){
                for(String line : VulkanSelfTest.report(256).split("\n")){
                    Log.info(line);
                }
            }

            // window self-check flag: read once here, executed from the SdlApplication main loop
            // in setup() (it runs once the window exists and reads the presented pixels back).
            VulkanChecks.windowCheck = VulkanBackend.windowCheckRequested(arg);

            // Full Vulkan application backend: replaces SdlApplication, so Arc renders through
            // VulkanGL20. Experimental: reachable only through this explicit flag, and it keeps the
            // same OpenGL fallback rules as the rest of the port.
            if(VulkanBackend.appRequested(arg)){
                new VulkanApplication(new DesktopLauncher(arg), "Orbital", 900, 700, !OS.isAndroid,
                    VulkanBackend.pixelReportRequested(arg));
                return;
            }

            //EOS identity config from system properties (desktop activation: -Dorbital.service.eos=true -Dorbital.eos.productId=...)
            orbital.net.EosIdentityBridge.productId = System.getProperty("orbital.eos.productId", "");
            orbital.net.EosIdentityBridge.sandboxId = System.getProperty("orbital.eos.sandboxId", "");
            orbital.net.EosIdentityBridge.deploymentId = System.getProperty("orbital.eos.deploymentId", "");
            orbital.net.EosIdentityBridge.clientId = System.getProperty("orbital.eos.clientId", "");
            orbital.net.EosIdentityBridge.clientSecret = System.getProperty("orbital.eos.clientSecret", "");
            orbital.net.EosIdentityBridge.tokenExchangeUrl = System.getProperty("orbital.eos.tokenExchangeUrl", "");
            orbital.net.EosIdentityBridge.googleWebClientId = System.getProperty("orbital.gpgs.webClientId", "");

            //push-to-talk voice capture through the default or the pinned microphone (see VoiceChat)
            Vars.voiceCapture = (puid, start) -> {
                if(start) DesktopVoice.start(puid); else DesktopVoice.stop();
            };

            new SdlApplication(new DesktopLauncher(arg), new SdlConfig(){{
                title = "Orbital";
                maximized = preferredResolution == null;
                coreProfile = true;
                width = preferredResolution == null ? 900 : preferredResolution.width;
                height = preferredResolution == null ? 700 : preferredResolution.height;
                // Keep Arc's logical coordinate system. On a high-DPI Windows display the physical
                // drawable can be larger; HdpiUtils maps logical UI coordinates to that drawable.
                hdpiMode = HdpiMode.logical;

                //On Windows, Intel drivers (especially the HD 4600 / ig75icd64.dll) are buggy with
                //modern OpenGL: they corrupt memory and crash in SDL_GL_SwapWindow. Keep the oldest
                //rotation we can request, but restore MSAA (samples=16) for image quality per request.
                //See https://github.com/Anuken/Orbital/issues/11041
                boolean softwareGL = System.getProperty("orbital.softwaregl") != null
                    || System.getenv("ORBITAL_SOFTWAREGL") != null
                    || System.getenv("LIBGL_ALWAYS_SOFTWARE") != null;
                if(IntelGpuCheck.wasIntel() || softwareGL){
                    allowGl30 = false;
                    coreProfile = false;
                    samples = 16;
                    //Request a strict 2.1 context; Intel ICDs misbehave with 4.x contexts, and a
                    //software renderer has no reason to request a high version either.
                    glVersions = new int[][]{{2, 1}, {2, 0}};
                    Log.info("[GL] @: forced OpenGL 2.1 compatibility context, MSAA on.",
                        softwareGL ? "software renderer" : "Intel GPU");
                }else if(OS.isMac){
                    //MacOS supports 4.1 at most
                    glVersions = new int[][]{{4, 1}, {3, 2}, {2, 1}, {2, 0}};
                }else{
                    //try essentially every OpenGL version
                    glVersions = new int[][]{{4, 6}, {4, 5}, {4, 4}, {4, 1}, {3, 3}, {3, 2}, {3, 1}, {2, 1}, {2, 0}};
                }

                for(int i = 0; i < arg.length; i++){
                    if(arg[i].charAt(0) == '-'){
                        String name = arg[i].substring(1);
                        switch(name){
                            case "width" -> width = Strings.parseInt(arg[i + 1], width);
                            case "height" -> height = Strings.parseInt(arg[i + 1], height);
                            case "gl" -> {
                                String str = arg[i + 1];
                                if(str.contains(".")){
                                    String[] split = str.split("\\.");
                                    if(split.length == 2 && Strings.canParsePositiveInt(split[0]) && Strings.canParsePositiveInt(split[1])){
                                        glVersions = new int[][]{{Strings.parseInt(split[0]), Strings.parseInt(split[1])}};
                                        allowGl30 = true; //when a version is explicitly specified always allow GL 3
                                        break;
                                    }
                                }
                                Log.err("Invalid GL version format string: '@'. GL version must be of the form <major>.<minor>", str);
                            }
                            case "coreGl" -> coreProfile = true;
                            case "compatibilityGl" -> coreProfile = false;
                            case "antialias" -> samples = 16;
                            case "debug" -> Log.level = LogLevel.debug;
                            case "maximized" -> maximized = Boolean.parseBoolean(arg[i + 1]);
                            case "testMobile" -> testMobile = true;
                            case "gltrace" -> {
                                Events.on(ClientCreateEvent.class, e -> {
                                    var profiler = new GLProfiler(Core.graphics);
                                    profiler.enable();
                                    Core.app.addListener(new ApplicationListener(){
                                        @Override
                                        public void update(){
                                            profiler.reset();
                                        }
                                    });
                                });
                            }
                        }
                    }
                }
                if(!(OS.isMac && Version.build != -1)){
                    setWindowIcon(FileType.internal, "icons/icon.png");
                }
            }});
        }catch(Throwable e){
            handleCrash(e);
        }
    }

    static void checkJavaVersion(){
        if(OS.javaVersionNumber < 17){
            //this is technically a lie: Java 25 isn't actually required (17 is), but I want people to get the highest available version they can.
            //Java 25 *might* be required in the future for FFM bindings.
            ErrorDialog.show("Java 25 is required to run Orbital. Your version: " + OS.javaVersionNumber + "\n" +
            "\n" +
            "Please uninstall your current Java version, and download Java 25.\n" +
            "\n" +
            "It is recommended to download Java from adoptium.net.\n" +
            "Do not download from java.com, as that will give you Java 8 by default.");
        }
    }

    static void check32Bit(){
        if(OS.isWindows && !OS.is64Bit){
            String versionWarning = "";

            if(Version.isSteam){
                versionWarning = "\n\nIf you are unable to upgrade, consider switching to the legacy v7 branch on Steam, which is the last release that supported 32-bit windows:\n(properties -> betas -> select version-7.0 in the drop-down box).";
            }else if(OS.javaVersion.equals("1.8.0_151-1-ojdkbuild")){ //version string of JVM packaged with the 32-bit version of the game on itch/steam
                versionWarning = "\n\nMake sure you have downloaded the 64-bit version of the game, not the 32-bit one.";
            }else if(OS.javaVersionNumber < 25){
                //technically, java 25 isn't required yet, but it might be in the future, so tell users to get that one
                versionWarning = "\n\nYour current Java version is: " + OS.javaVersionNumber + ". To run the game, upgrade to Java 25 on a 64-bit machine.";
            }

            ErrorDialog.show("You are running a 32-bit installation of Windows and/or a 32-bit JVM. 32-bit windows is no longer supported." + versionWarning);
        }
    }

    public DesktopLauncher(String[] args){
        this.args = args;
        //custom/dev builds and an explicit -debug flag unlock debug-only modes; official releases hide them
        Vars.debugBuild = Version.build == -1 || java.util.Arrays.asList(args).contains("-debug");
        //Battle room deep link / URL from the command line (orbital://battle/CODE, HTTPS App Link or --mp-link=...)
        for(String arg : args){
            if(arg == null) continue;
            String raw = arg.startsWith("--mp-link=") ? arg.substring("--mp-link=".length()) : arg;
            String code = orbital.game.multiplayer.InviteLink.parse(raw);
            if(!code.isEmpty()){
                runOnClientLoad(() -> Core.app.post(() -> orbital.game.multiplayer.MpDeepLinks.openJoin(code)));
                break;
            }
        }

        //The windowed Vulkan check needs the SDL window, which exists by the time the client
        //finishes loading; runOnClientLoad defers it until then.
        if(VulkanChecks.windowCheck){
            runOnClientLoad(() -> VulkanWindowSelfTest.report());
        }

        if(useDiscord){
            Runtime.getRuntime().addShutdownHook(new Thread(DiscordRPC::close));
            Threads.daemon(() -> {
                try{
                    DiscordRPC.connect(discordID);
                    Log.info("Initialized Discord rich presence.");
                }catch(NoDiscordClientException none){
                    //don't log if no client is found
                    useDiscord = false;
                }catch(Throwable t){
                    useDiscord = false;
                    Log.warn("Failed to initialize Discord RPC - you are likely using a JVM <16.");
                }
            });
        }

        if(Version.isSteam){
            Events.on(ClientLoadEvent.class, event -> {
                if(steamError != null){
                    Core.app.post(() -> Core.app.post(() -> Core.app.post(() -> {
                        ui.showErrorMessage(Core.bundle.format("steam.error", (steamError.getMessage() == null) ? steamError.getClass().getSimpleName() : steamError.getClass().getSimpleName() + ": " + steamError.getMessage()));
                    })));
                }
            });

            try{
                SteamAPI.loadLibraries();

                if(!SteamAPI.init()){
                    loadError = true;
                    Log.err("Steam client not running.");
                }else{
                    initSteam(args);
                    Vars.steam = true;
                }

                if(SteamAPI.restartAppIfNecessary(SVars.steamID)){
                    System.exit(0);
                }
            }catch(Throwable e){
                steam = false;
                Log.err("Failed to load Steam native libraries.");
                logSteamError(e);
            }
        }
    }

    void logSteamError(Throwable e){
        steamError = e;
        loadError = true;
        Log.err(e);
        try(OutputStream s = new FileOutputStream("steam-error-log-" + System.nanoTime() + ".txt")){
            String log = Strings.neatError(e);
            s.write(log.getBytes());
        }catch(Exception e2){
            Log.err(e2);
        }
    }

    void initSteam(String[] args){
        SVars.net = new SNet(new ArcNetProvider());
        SVars.stats = new SStats();
        SVars.workshop = new SWorkshop();
        SVars.user = new SUser();
        boolean[] isShutdown = {false};

        service = new GameService(){

            @Override
            public boolean enabled(){
                return true;
            }

            @Override
            public void completeAchievement(String name){
                SVars.stats.stats.setAchievement(name);
                SVars.stats.stats.storeStats();
            }

            @Override
            public void clearAchievement(String name){
                SVars.stats.stats.clearAchievement(name);
                SVars.stats.stats.storeStats();
            }

            @Override
            public boolean isAchieved(String name){
                return SVars.stats.stats.isAchieved(name, false);
            }

            @Override
            public int getStat(String name, int def){
                return SVars.stats.stats.getStatI(name, def);
            }

            @Override
            public void setStat(String name, int amount){
                SVars.stats.stats.setStatI(name, amount);
            }

            @Override
            public void storeStats(){
                SVars.stats.onUpdate();
            }
        };

        Events.on(ClientLoadEvent.class, event -> {
            Core.settings.defaults("name", SVars.net.friends.getPersonaName());
            if(player.name.isEmpty()){
                player.name = SVars.net.friends.getPersonaName();
                Core.settings.put("name", player.name);
            }
            steamPlayerName = SVars.net.friends.getPersonaName();
            //update callbacks
            Core.app.addListener(new ApplicationListener(){
                @Override
                public void update(){
                    if(SteamAPI.isSteamRunning()){
                        SteamAPI.runCallbacks();
                    }
                }
            });

            Core.app.post(() -> {
                if(args.length >= 2 && args[0].equals("+connect_lobby")){
                    try{
                        long id = Long.parseLong(args[1]);
                        ui.join.connect("steam:" + id, port);
                    }catch(Exception e){
                        Log.err("Failed to parse steam lobby ID: @", e.getMessage());
                        e.printStackTrace();
                    }
                }
            });
        });

        Events.on(DisposeEvent.class, event -> {
            SteamAPI.shutdown();
            isShutdown[0] = true;
        });

        //steam shutdown hook
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if(!isShutdown[0]){
                SteamAPI.shutdown();
            }
        }));
    }

    static void handleCrash(Throwable e){
        boolean badGPU = false;
        String finalMessage = Strings.getFinalMessage(e);
        String total = Strings.getCauses(e).toString();

        if(total.contains("Couldn't create window") || total.contains("OpenGL 2.0 or higher") || total.toLowerCase().contains("pixel format") || total.contains("GLEW")|| total.contains("unsupported combination of formats")){

            message(
                total.contains("Couldn't create window") ? "A graphics initialization error has occured! Try to update your graphics drivers:\n" + finalMessage :
                            "Your graphics card does not support the right OpenGL features.\n" +
                                    "Try to update your graphics drivers. If this doesn't work, your computer may not support Orbital.\n\n" +
                                    "Full message: " + finalMessage);
            badGPU = true;
        }

        boolean fbgp = badGPU;

        LoadedMod cause = CrashHandler.getModCause(e);
        String causeString = cause == null ? (Structs.contains(e.getStackTrace(), st -> st.getClassName().contains("rhino.gen.")) ? "A mod or script has caused Orbital to crash.\nConsider disabling your mods if the issue persists.\n" : "Orbital has crashed.") :
            "'" + cause.meta.displayName + "' (" + cause.name + ") has caused Orbital to crash.\nConsider disabling this mod if issues persist.\n";

        CrashHandler.handle(e, file -> {
            Throwable fc = Strings.getFinalCause(e);
            if(!fbgp){
                String firstStackTraces = "";

                try{
                    var s = Seq.with(fc.getStackTrace());
                    s.removeAll(st -> st.getClassName().contains("MethodAccessor") || st.getClassName().substring(st.getClassName().lastIndexOf(".") + 1).equals("Method"));
                    s.truncate(3);
                    firstStackTraces = "\n" + s.toString("\n", st -> {
                        String className = st.getClassName();
                        return className.substring(className.lastIndexOf(".") + 1) + "." + st.getMethodName() + ": " + st.getLineNumber();
                    });
                }catch(Throwable ignored){
                }

                message(causeString + "\nThe logs have been saved in:\n" + file.getAbsolutePath() + "\n" + fc.getClass().getSimpleName().replace("Exception", "") + (fc.getMessage() == null ? "" : ":\n" + fc.getMessage()) + firstStackTraces);
            }
        });
    }

    @Override
    public void showFileChooser(FileChooserParams params){
        Threads.daemon(() -> {
            try{
                FileDialogs.loadNatives();
                var ext = params.extensions;

                String result;
                String[] patterns = new String[ext.length];
                for(int i = 0; i < ext.length; i++){
                    patterns[i] = "*." + ext[i];
                }

                //on MacOS, .msav is not properly recognized until I put garbage into the array?
                if(patterns.length == 1 && OS.isMac && params.open){
                    patterns = new String[]{"", "*." + ext[0]};
                }

                if(params.open){
                    result = FileDialogs.openFileDialog(params.title, FileChooserDialog.getLastDirectory().absolutePath() + "/", patterns, "." + ext[0] + " files", params.allowMultiple);
                }else{
                    result = FileDialogs.saveFileDialog(params.title, FileChooserDialog.getLastDirectory().child(params.fileName).absolutePath(), patterns, "." + ext[0] + " files");
                }

                if(result == null) return;

                if(result.length() > 1 && result.contains("\n")){
                    result = result.split("\n")[0];
                }

                //cancelled selection, ignore result
                if(result.isEmpty() || result.equals("\n")) return;
                if(result.endsWith("\n")) result = result.substring(0, result.length() - 1);

                Fi[] resultFiles = Seq.with(result.split("\\|")).map(Core.files::absolute).toArray(Fi.class);

                if(result.isEmpty()) return;

                Core.app.post(() -> {
                    FileChooserDialog.setLastDirectory(resultFiles[0].isDirectory() ? resultFiles[0] : resultFiles[0].parent());

                    if(!params.open){
                        Fi single = resultFiles[0];
                        //fix extension to match filters
                        if(!Structs.contains(params.extensions, single::extEquals)){
                            single = single.parent().child(single.nameWithoutExtension() + "." + ext[0]);
                        }
                        params.handleChooseResult(single);
                    }else{
                        params.handleChooseResult(resultFiles);
                    }
                });
            }catch(Throwable error){
                Log.err("Failed to execute native file chooser", error);
                Core.app.post(() -> FileChooser.showFallbackFileChooser(params));
            }
        });
    }

    @Override
    public Seq<Fi> getWorkshopContent(Class<? extends Publishable> type){
        return !steam ? super.getWorkshopContent(type) : SVars.workshop.getWorkshopFiles(type);
    }

    @Override
    public void viewListing(Publishable pub){
        SVars.workshop.viewListing(pub);
    }

    @Override
    public void viewListingID(String id){
        SVars.net.friends.activateGameOverlayToWebPage("steam://url/CommunityFilePage/" + id);
    }

    @Override
    public NetProvider getNet(){
        return steam ? SVars.net : new ArcNetProvider();
    }

    @Override
    public void openWorkshop(){
        SVars.net.friends.activateGameOverlayToWebPage("https://steamcommunity.com/app/1127400/workshop/");
    }

    @Override
    public void publish(Publishable pub){
        SVars.workshop.publish(pub);
    }

    @Override
    public void inviteFriends(){
        SVars.net.showFriendInvites();
    }

    @Override
    public void updateLobby(){
        if(SVars.net != null){
            SVars.net.updateLobby();
        }
    }

    @Override
    public void updateRPC(){
        //if we're using neither discord nor steam, do no work
        if(!useDiscord && !steam) return;

        //common elements they each share
        boolean inGame = state.isGame();
        String gameMapWithWave = "Unknown Map";
        String gameMode = "";
        String gamePlayersSuffix = "";
        String uiState = "";

        if(inGame){
            gameMapWithWave = Strings.capitalize(Strings.stripColors(state.map.name()));

            if(state.rules.waves){
                gameMapWithWave += " | Wave " + state.wave;
            }
            gameMode = state.rules.pvp ? "PvP" : state.rules.attackMode ? "Attack" : state.rules.infiniteResources ? "Sandbox" : "Survival";
            if(net.active() && Groups.player.size() > 1){
                gamePlayersSuffix = " | " + Groups.player.size() + " Players";
            }
        }else{
            if(ui.editor != null && ui.editor.isShown()){
                uiState = "In Editor";
            }else if(ui.planet != null && ui.planet.isShown()){
                uiState = "In Launch Selection";
            }else{
                uiState = "In Menu";
            }
        }

        if(useDiscord){
            RichPresence presence = new RichPresence();

            if(inGame){
                presence.state = gameMode + gamePlayersSuffix;
                presence.details = gameMapWithWave;
                if(state.rules.waves){
                    presence.largeImageText = "Wave " + state.wave;
                }
            }else{
                presence.state = uiState;
            }

            presence.largeImageKey = "logo";

            try{
                DiscordRPC.send(presence);
            }catch(Exception ignored){}
        }

        if(steam){
            //Steam mostly just expects us to give it a nice string, but it apparently expects "steam_display" to always be a loc token, so I've uploaded this one which just passes through 'steam_status' raw.
            SVars.net.friends.setRichPresence("steam_display", "#steam_status_raw");

            if(inGame){
                SVars.net.friends.setRichPresence("steam_status", gameMapWithWave);
            }else{
                SVars.net.friends.setRichPresence("steam_status", uiState);
            }
        }
    }

    @Override
    public String getUUID(){
        if(steam){
            try{
                byte[] result = new byte[8];
                new Rand(SVars.user.user.getSteamID().getAccountID()).nextBytes(result);
                return new String(Base64Coder.encode(result));
            }catch(Exception e){
                e.printStackTrace();
            }
        }

        return super.getUUID();
    }

    private static void message(String message){
        SDL.SDL_ShowSimpleMessageBox(SDL.SDL_MESSAGEBOX_ERROR, "oh no", message);
    }

    /** Desktop microphone capture for push-to-talk voice frames (see VoiceChat). */
    private static class DesktopVoice{
        /** The line of the active capture; each capture thread runs only while this is still its own line. */
        static volatile TargetDataLine line;
        static Thread thread;
        static String target = "";

        static AudioFormat format(){
            return new AudioFormat(orbital.net.VoiceChat.sampleRate, 16, 1, true, false);
        }

        /** Capture mixers that can record in the voice format, as {id, name}; the mixer name is the id. */
        static Seq<String[]> microphones(){
            Seq<String[]> out = new Seq<>();
            try{
                DataLine.Info info = new DataLine.Info(TargetDataLine.class, format());
                for(Mixer.Info mixerInfo : AudioSystem.getMixerInfo()){
                    try{
                        String name = mixerInfo.getName();
                        if(name == null || name.isEmpty() || !AudioSystem.getMixer(mixerInfo).isLineSupported(info)) continue;
                        if(!out.contains(pair -> pair[0].equals(name))) out.add(new String[]{name, name});
                    }catch(Throwable ignored){
                        //a broken driver must not hide the other devices
                    }
                }
            }catch(Throwable t){
                Log.warn("[voice] could not list microphones: @", t.toString());
            }
            return out;
        }

        /** The line of the microphone pinned in the settings, or the system default when none is pinned or it is missing (warned once). */
        static TargetDataLine openLine(DataLine.Info info) throws LineUnavailableException{
            String id = orbital.net.VoiceChat.micId();
            if(!id.isEmpty()){
                for(Mixer.Info mixerInfo : AudioSystem.getMixerInfo()){
                    if(!id.equals(mixerInfo.getName())) continue;
                    try{
                        Mixer mixer = AudioSystem.getMixer(mixerInfo);
                        if(mixer.isLineSupported(info)){
                            TargetDataLine pinned = (TargetDataLine)mixer.getLine(info);
                            orbital.net.VoiceChat.micFound();
                            return pinned;
                        }
                    }catch(Throwable ignored){
                    }
                }
                orbital.net.VoiceChat.micMissing();
            }
            return (TargetDataLine)AudioSystem.getLine(info);
        }

        static void start(String puid){
            try{
                stop();
                AudioFormat format = format();
                final TargetDataLine mine = openLine(new DataLine.Info(TargetDataLine.class, format));
                mine.open(format);
                target = puid;
                line = mine;
                mine.start();
                orbital.net.VoiceChat.setCapturing(true);
                thread = new Thread(() -> {
                    byte[] frame = new byte[orbital.net.VoiceChat.frameBytes];
                    java.util.concurrent.atomic.AtomicInteger queued = new java.util.concurrent.atomic.AtomicInteger();
                    //a shared "running" flag would let an old thread see a newer capture's "true" and keep reading its closed line
                    while(line == mine){
                        int read = mine.read(frame, 0, frame.length);
                        if(read <= 0){
                            if(!mine.isOpen()) break;
                            //a stalled line returns at once: do not spin on it
                            Threads.sleep(5);
                            continue;
                        }
                        //the EOS SDK is single threaded: the game thread sends, this one only captures
                        if(queued.get() < 10){
                            byte[] pcm = java.util.Arrays.copyOf(frame, read);
                            String to = target;
                            queued.incrementAndGet();
                            Core.app.post(() -> {
                                queued.decrementAndGet();
                                orbital.net.VoiceChat.sendFrame(to, pcm);
                            });
                        }
                    }
                    //the line died on its own (device unplugged): the capture is over
                    if(line == mine){
                        line = null;
                        orbital.net.VoiceChat.setCapturing(false);
                        try{ mine.close(); }catch(Throwable ignored){}
                    }
                });
                thread.setDaemon(true);
                thread.start();
            }catch(Throwable t){
                Log.warn("[voice] desktop microphone unavailable: @", t.getMessage());
                orbital.net.VoiceChat.notice(Core.bundle.get("voice.mic.failed"));
            }
        }

        static void stop(){
            TargetDataLine current = line;
            line = null;
            orbital.net.VoiceChat.setCapturing(false);
            if(current != null){
                try{ current.stop(); }catch(Throwable ignored){}
                try{ current.close(); }catch(Throwable ignored){}
            }
        }

        /** Streaming output for incoming voice through the default output device; null when it cannot be opened. */
        static orbital.net.VoiceChat.Playback openPlayback(){
            try{
                AudioFormat format = format();
                final SourceDataLine out = (SourceDataLine)AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, format));
                //160 ms of device buffer: room for the lead-in plus scheduling jitter without adding latency by itself
                out.open(format, orbital.net.VoiceChat.frameBytes * 8);
                out.start();
                return new orbital.net.VoiceChat.Playback(){
                    @Override
                    public void write(byte[] pcm, int offset, int length){
                        if(!out.isOpen()) throw new IllegalStateException("voice output closed");
                        out.write(pcm, offset, length);
                    }

                    @Override
                    public void close(){
                        try{ out.stop(); }catch(Throwable ignored){}
                        out.close();
                    }
                };
            }catch(Throwable t){
                Log.warn("[voice] streaming playback unavailable: @", t.getMessage());
                return null;
            }
        }
    }

    @Override
    public Seq<String[]> microphones(){
        return DesktopVoice.microphones();
    }

    @Override
    public orbital.net.VoiceChat.Playback voicePlayback(){
        return DesktopVoice.openPlayback();
    }
}

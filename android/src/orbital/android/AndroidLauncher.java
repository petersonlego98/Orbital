package orbital.android;

import android.*;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.*;
import android.os.*;
import android.os.Process;
import android.media.audiofx.NoiseSuppressor;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.AudioTrack;
import android.media.AudioManager;
import android.media.AudioDeviceInfo;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioFocusRequest;
import android.media.AudioRecord;
import android.media.MediaRecorder;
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
import orbital.audio.AudioFocus;
import orbital.audio.SoundControl;
import orbital.core.UiLayoutPreference;
import orbital.game.BattleRoyaleMode;
import orbital.game.multiplayer.MpConfig;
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
    long lastVibrate;
    /** The recorder of the active capture; each capture thread runs only while this is still its own recorder. */
    volatile AudioRecord voiceRecorder;
    Thread voiceThread;
    String voiceTarget = "";
    /** Request code of the RECORD_AUDIO prompt raised by push-to-talk. */
    static final int VOICE_PERMISSION_REQUEST_CODE = 77;
    /** True while a Bluetooth headset was requested as the communication device for the pinned microphone. */
    volatile boolean voiceCommunicationDevice;
    /** Voice frames handed to the game thread and not sent yet; bounded so a stalled loop cannot pile them up. */
    final java.util.concurrent.atomic.AtomicInteger voiceFramesQueued = new java.util.concurrent.atomic.AtomicInteger();

    /** Starts microphone capture streaming 20 ms PCM frames to the target PUID; stops any previous capture first. */
    private void startVoice(String puid){
        try{
            if(checkSelfPermission("android.permission.RECORD_AUDIO") != PackageManager.PERMISSION_GRANTED){
                //the answer is handled in onRequestPermissionsResult; capture does not resume by itself
                requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, VOICE_PERMISSION_REQUEST_CODE);
                return;
            }
            stopVoice();
            final AudioRecord rec = openVoiceRecorder();
            if(rec == null){
                VoiceChat.notice(Core.bundle.get("voice.mic.failed"));
                return;
            }
            AudioDeviceInfo pinned = pinnedMicrophone();
            if(pinned != null){
                rec.setPreferredDevice(pinned);
                routeBluetoothMicrophone(pinned);
            }
            //echo cancelling and noise suppression where the device offers them; released with the recorder
            final ArrayList<AudioEffect> effects = attachVoiceEffects(rec.getAudioSessionId());
            rec.startRecording();
            if(rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING){
                //another app holds the microphone (a call, a recorder)
                releaseVoiceRecorder(rec, effects);
                clearBluetoothMicrophone();
                VoiceChat.notice(Core.bundle.get("voice.mic.failed"));
                return;
            }
            voiceRecorder = rec;
            voiceTarget = puid;
            VoiceChat.setCapturing(true);
            voiceThread = new Thread(() -> {
                try{
                    byte[] frame = new byte[VoiceChat.frameBytes];
                    //a shared flag would let an old thread see a newer capture's "true" and spin on its stopped recorder
                    while(voiceRecorder == rec){
                        int read = rec.read(frame, 0, frame.length);
                        if(read < 0) break;
                        //the EOS SDK is single threaded: the game thread sends, this one only captures
                        if(read > 0 && voiceFramesQueued.get() < 10){
                            byte[] pcm = java.util.Arrays.copyOf(frame, read);
                            String target = voiceTarget;
                            voiceFramesQueued.incrementAndGet();
                            Core.app.post(() -> {
                                voiceFramesQueued.decrementAndGet();
                                VoiceChat.sendFrame(target, pcm);
                            });
                        }
                    }
                }catch(Throwable ignored){
                }finally{
                    releaseVoiceRecorder(rec, effects);
                    //the recorder died on its own (device unplugged): the capture is over
                    if(voiceRecorder == rec){
                        voiceRecorder = null;
                        VoiceChat.setCapturing(false);
                    }
                }
            });
            voiceThread.setDaemon(true);
            voiceThread.start();
        }catch(Throwable t){
            Log.warn("[voice] microphone capture failed: @", t.toString());
            VoiceChat.notice(Core.bundle.get("voice.mic.failed"));
        }
    }

    private void stopVoice(){
        AudioRecord rec = voiceRecorder;
        voiceRecorder = null;
        VoiceChat.setCapturing(false);
        if(rec != null){
            try{ rec.stop(); }catch(Throwable ignored){}
        }
        clearBluetoothMicrophone();
    }

    /** Opens the recorder with the voice-call source (platform echo/noise processing), or the plain microphone where that is rejected; null on failure. */
    private AudioRecord openVoiceRecorder(){
        int minBuf = AudioRecord.getMinBufferSize(VoiceChat.sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufferSize = Math.max(minBuf, VoiceChat.frameBytes * 2);
        for(int source : new int[]{MediaRecorder.AudioSource.VOICE_COMMUNICATION, MediaRecorder.AudioSource.MIC}){
            try{
                AudioRecord rec = new AudioRecord(source, VoiceChat.sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize);
                if(rec.getState() == AudioRecord.STATE_INITIALIZED) return rec;
                rec.release();
            }catch(Throwable t){
                Log.warn("[voice] AudioRecord source @ unavailable: @", source, t.toString());
            }
        }
        return null;
    }

    private void releaseVoiceRecorder(AudioRecord rec, ArrayList<AudioEffect> effects){
        try{ rec.stop(); }catch(Throwable ignored){}
        for(AudioEffect effect : effects){
            try{ effect.release(); }catch(Throwable ignored){}
        }
        try{ rec.release(); }catch(Throwable ignored){}
    }

    private ArrayList<AudioEffect> attachVoiceEffects(int session){
        ArrayList<AudioEffect> effects = new ArrayList<>();
        try{
            if(AcousticEchoCanceler.isAvailable()){
                AcousticEchoCanceler echo = AcousticEchoCanceler.create(session);
                if(echo != null){
                    effects.add(echo);
                    echo.setEnabled(true);
                }
            }
        }catch(Throwable ignored){}
        try{
            if(NoiseSuppressor.isAvailable()){
                NoiseSuppressor noise = NoiseSuppressor.create(session);
                if(noise != null){
                    effects.add(noise);
                    noise.setEnabled(true);
                }
            }
        }catch(Throwable ignored){}
        return effects;
    }

    /** Capture devices a player can meaningfully pin: built-in, wired, USB and Bluetooth microphones. */
    private ArrayList<AudioDeviceInfo> voiceInputs(){
        ArrayList<AudioDeviceInfo> out = new ArrayList<>();
        try{
            AudioManager audio = (AudioManager)getSystemService(AUDIO_SERVICE);
            if(audio == null) return out;
            for(AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_INPUTS)){
                switch(device.getType()){
                    case AudioDeviceInfo.TYPE_BUILTIN_MIC:
                    case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                    case AudioDeviceInfo.TYPE_USB_DEVICE:
                    case AudioDeviceInfo.TYPE_USB_HEADSET:
                    case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                    case AudioDeviceInfo.TYPE_BLE_HEADSET:
                        out.add(device);
                        break;
                    default:
                        break;
                }
            }
        }catch(Throwable t){
            Log.warn("[voice] could not list microphones: @", t.toString());
        }
        return out;
    }

    private static String voiceInputAddress(AudioDeviceInfo device){
        String address = Build.VERSION.SDK_INT >= 28 ? device.getAddress() : "";
        return address == null ? "" : address;
    }

    /** Stable id of a capture device: type, product name and address (the numeric id changes on every reconnect). */
    private static String voiceInputId(AudioDeviceInfo device){
        return device.getType() + "|" + device.getProductName() + "|" + voiceInputAddress(device);
    }

    private static boolean isBluetoothInput(AudioDeviceInfo device){
        return device.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || device.getType() == AudioDeviceInfo.TYPE_BLE_HEADSET;
    }

    private static String voiceInputLabel(AudioDeviceInfo device){
        String product = String.valueOf(device.getProductName());
        switch(device.getType()){
            case AudioDeviceInfo.TYPE_BUILTIN_MIC:
                //phones expose several built-in microphones, told apart by the address ("bottom", "back")
                String address = voiceInputAddress(device);
                return Core.bundle.get("voice.mic.builtin") + (address.isEmpty() ? "" : " (" + address + ")");
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                return Core.bundle.get("voice.mic.wired");
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
                return Core.bundle.format("voice.mic.bluetooth", product);
            default:
                return Core.bundle.format("voice.mic.usb", product);
        }
    }

    /** The microphone pinned in the settings when it is connected; null for the system default or when it is missing (warned once). */
    private AudioDeviceInfo pinnedMicrophone(){
        String id = VoiceChat.micId();
        if(id.isEmpty()) return null;
        for(AudioDeviceInfo device : voiceInputs()){
            if(id.equals(voiceInputId(device))){
                VoiceChat.micFound();
                return device;
            }
        }
        VoiceChat.micMissing();
        return null;
    }

    /**
     * A Bluetooth microphone only delivers audio once the headset's call link is up. On Android 12+
     * that is requested with setCommunicationDevice, which needs no extra permission; older versions
     * would need startBluetoothSco, so there the pinned Bluetooth microphone may record silence.
     */
    private void routeBluetoothMicrophone(AudioDeviceInfo input){
        if(Build.VERSION.SDK_INT < 31 || !isBluetoothInput(input)) return;
        try{
            AudioManager audio = (AudioManager)getSystemService(AUDIO_SERVICE);
            if(audio == null) return;
            //the call takes the output side of the same headset
            for(AudioDeviceInfo device : audio.getAvailableCommunicationDevices()){
                if(device.getType() == input.getType() && voiceInputAddress(device).equals(voiceInputAddress(input))){
                    voiceCommunicationDevice = audio.setCommunicationDevice(device);
                    return;
                }
            }
        }catch(Throwable t){
            Log.warn("[voice] could not route the Bluetooth microphone: @", t.toString());
        }
    }

    private void clearBluetoothMicrophone(){
        if(!voiceCommunicationDevice) return;
        voiceCommunicationDevice = false;
        try{
            AudioManager audio = (AudioManager)getSystemService(AUDIO_SERVICE);
            if(audio != null && Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice();
        }catch(Throwable ignored){}
    }

    /** Streaming output for incoming voice (see VoiceChat); null when the track cannot be opened. */
    private VoiceChat.Playback openVoicePlayback(){
        try{
            int minBuf = AudioTrack.getMinBufferSize(VoiceChat.sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            //game usage keeps the phone's normal speaker/headphone routing (a voice-call usage would move it to the earpiece)
            final AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build())
                .setAudioFormat(new AudioFormat.Builder()
                    .setSampleRate(VoiceChat.sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build())
                .setBufferSizeInBytes(Math.max(minBuf, VoiceChat.frameBytes * 8))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
            if(track.getState() != AudioTrack.STATE_INITIALIZED){
                track.release();
                return null;
            }
            track.play();
            return new VoiceChat.Playback(){
                @Override
                public void write(byte[] pcm, int offset, int length){
                    //blocking write; a negative result means the track is dead, which ends the playback thread
                    if(track.write(pcm, offset, length) < 0) throw new IllegalStateException("AudioTrack write failed");
                }

                @Override
                public void close(){
                    try{ track.stop(); }catch(Throwable ignored){}
                    track.release();
                }
            };
        }catch(Throwable t){
            Log.warn("[voice] streaming playback unavailable: @", t.toString());
            return null;
        }
    }

    /**
     * Lets the game hold the audio focus while it plays music (see AudioFocus): a notification ducks
     * the game, a call pauses it and it resumes afterwards. The game requests the focus from its own
     * thread; the changes arrive on the main thread.
     */
    private void setupAudioFocus(){
        try{
            AudioManager audio = (AudioManager)getSystemService(AUDIO_SERVICE);
            if(audio == null) return;
            AudioManager.OnAudioFocusChangeListener listener = SoundControl.focus::changed;

            if(Build.VERSION.SDK_INT >= 26){
                AudioFocusRequest request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                    //during a call the focus comes later instead of being refused
                    .setAcceptsDelayedFocusGain(true)
                    //the system may duck the game by itself; otherwise the game lowers its own volume
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener(listener, new Handler(Looper.getMainLooper()))
                    .build();
                SoundControl.focus.platform = new AudioFocus.Platform(){
                    @Override
                    public int request(){
                        return audio.requestAudioFocus(request);
                    }

                    @Override
                    public void abandon(){
                        audio.abandonAudioFocusRequest(request);
                    }
                };
            }else{
                SoundControl.focus.platform = new AudioFocus.Platform(){
                    @Override
                    @SuppressWarnings("deprecation")
                    public int request(){
                        return audio.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
                    }

                    @Override
                    @SuppressWarnings("deprecation")
                    public void abandon(){
                        audio.abandonAudioFocus(listener);
                    }
                };
            }
        }catch(Throwable t){
            Log.warn("[audio] Audio focus unavailable: @", t.toString());
        }
    }

    /** Tells EOS when the device goes offline or back online (EOS_ENetworkStatus 1 offline, 2 online), e.g. on a wifi/4G switch. */
    private void watchNetworkForEos(){
        try{
            android.net.ConnectivityManager connectivity = (android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
            if(connectivity == null) return;
            //the provider applies it on the game thread, before the next SDK tick
            EosNetProvider.setNetworkStatus(connectivity.getActiveNetwork() != null ? 2 : 1);
            connectivity.registerDefaultNetworkCallback(new android.net.ConnectivityManager.NetworkCallback(){
                @Override
                public void onAvailable(android.net.Network network){
                    EosNetProvider.setNetworkStatus(2);
                }

                @Override
                public void onLost(android.net.Network network){
                    EosNetProvider.setNetworkStatus(1);
                }
            });
        }catch(Throwable e){
            Log.warn("[EOS] Could not watch the network state: @", e.getMessage());
        }
    }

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

        LauncherWindow.configure(this);
        super.onCreate(savedInstanceState);
        LumenPreview.enabled = BuildConfig.DEBUG;
        Vars.debugBuild = BuildConfig.DEBUG;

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
            //Portal 3D rooms are served by the same Worker at /rooms/{code}.
            MpConfig.signalingUrl = MpConfig.signalingRoot(Vars.cloudSync.primaryUrl);
        }
        if(ServiceFlags.supabase()){
            Vars.cloudSync.fallbackUrl = getString(R.string.supabase_api_url);
            Vars.cloudSync.remoteConfigUrl = getString(R.string.cloud_config_url);
        }
        Vars.cloudSync.requireAuth = true;

        //push-to-talk voice: microphone frames go straight to the friend's PUID over EOS P2P (see VoiceChat)
        Vars.voiceCapture = (puid, start) -> {
            if(start) startVoice(puid); else stopVoice();
        };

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
            EosIdentityBridge.clientSecret = AndroidEosCredentials.read(this);
            EosIdentityBridge.tokenExchangeUrl = getString(R.string.eos_token_exchange_url);
            EosIdentityBridge.googleWebClientId = getString(R.string.gpgs_web_client_id);
            watchNetworkForEos();
        }else{
            EosIdentityBridge.productId = "";
            EosIdentityBridge.sandboxId = "";
            EosIdentityBridge.deploymentId = "";
            EosIdentityBridge.clientId = "";
            EosIdentityBridge.clientSecret = "";
            EosIdentityBridge.tokenExchangeUrl = "";
            EosIdentityBridge.googleWebClientId = "";
        }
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
        gpgsService.setAuthCodeErrorListener(reason -> EosIdentityBridge.reportLoginError("Play Games auth code: " + reason));
        //without this, GameService never registers the achievement events on Android
        Vars.service.init();
        //haptics: core bullet impacts ask for a buzz through Vars.vibrate (throttled, null-safe)
        Vars.vibrate = intensity -> {
            try{
                Vibrator vibrator = (Vibrator)getSystemService(VIBRATOR_SERVICE);
                if(vibrator == null || !vibrator.hasVibrator()) return;
                long now = System.currentTimeMillis();
                if(now - lastVibrate < 120) return;
                lastVibrate = now;
                float feel = Math.max(0f, Math.min(1f, intensity));
                long duration = 60 + (long)(feel * 160);
                if(Build.VERSION.SDK_INT >= 26){
                    int amplitude = (int)(feel * 255);
                    vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude));
                }else{
                    vibrator.vibrate(duration);
                }
            }catch(Throwable ignored){}
        };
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

        setupAudioFocus();

        var particleRenderer = new orbital.android.acceleration.AndroidParticles(
            (android.os.PowerManager)getSystemService(POWER_SERVICE));
        orbital.graphics.g3d.Fx3D.acceleration = particleRenderer;
        initialize(new ClientLauncher(){
            @Override
            public orbital.service.FounderInventory founderInventory(){
                return AndroidFounderInventory.forApp(AndroidLauncher.this);
            }

            @Override
            protected orbital.graphics.StartupAtlas.Upload atlasStorage(){
                if(arc.Core.gl30 == null) return orbital.graphics.StartupAtlas.Upload.arc;
                // A full transfer of sprites4.png can stall even when sprites.png used rows.
                return orbital.graphics.StartupAtlas.Upload.allPages;
            }

            @Override
            protected boolean prepareAtlas(){
                ActivityManager activity = (ActivityManager)getSystemService(ACTIVITY_SERVICE);
                if(activity == null || !Process.is64Bit()) return false;
                ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
                activity.getMemoryInfo(info);
                return orbital.graphics.StartupAtlas.eligible(info.totalMem >> 20, info.availMem >> 20,
                    Runtime.getRuntime().availableProcessors(), info.lowMemory || activity.isLowRamDevice());
            }

            @Override
            public void pause(){
                particleRenderer.close();
                super.pause();
            }

            @Override
            public void dispose(){
                particleRenderer.close();
                if(orbital.graphics.g3d.Fx3D.acceleration == particleRenderer){
                    orbital.graphics.g3d.Fx3D.acceleration = null;
                }
                super.dispose();
            }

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
            public Seq<String[]> microphones(){
                Seq<String[]> out = new Seq<>();
                for(AudioDeviceInfo device : voiceInputs()){
                    String id = voiceInputId(device);
                    //the same physical device can be listed twice; one row per id
                    if(!out.contains(pair -> pair[0].equals(id))) out.add(new String[]{id, voiceInputLabel(device)});
                }
                return out;
            }

            @Override
            public VoiceChat.Playback voicePlayback(){
                return openVoicePlayback();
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
            public boolean canShareText(){
                return true;
            }

            @Override
            public void shareText(String text){
                AndroidTextSharing.share(AndroidLauncher.this, text);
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
        if(requestCode == VOICE_PERMISSION_REQUEST_CODE){
            //the push-to-talk press that raised the prompt is long over, so tell the player what to do next
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            String key;
            if(granted){
                key = "voice.perm.granted";
            }else if(grantResults.length > 0 && !shouldShowRequestPermissionRationale("android.permission.RECORD_AUDIO")){
                //denied with no rationale left: the system will not ask again, only the app settings can enable it
                key = "voice.perm.settings";
            }else{
                //an empty result is a cancelled prompt
                key = "voice.perm.denied";
            }
            Core.app.post(() -> VoiceChat.notice(Core.bundle.get(key)));
            return;
        }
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
    protected void onPause(){
        //push-to-talk must not keep the microphone open in the background. EOS itself hears
        //about pause/resume from EosNetProvider, on the thread that ticks it.
        stopVoice();
        //the voices are paused in the background anyway; other apps get the focus back
        SoundControl.focus.appPaused();
        super.onPause();
    }

    /**
     * Rotating the screen (layout switch, 8x8) brings the navigation bar back over the bottom of
     * the game, and arc only hides it again when the window regains focus.
     */
    @Override
    public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        hideSystemBars();
        //the bar can still return while the rotation animation runs
        getWindow().getDecorView().postDelayed(this::hideSystemBars, 500);
    }

    private void hideSystemBars(){
        if(isFinishing()) return;
        View decor = getWindow().getDecorView();
        if(Build.VERSION.SDK_INT >= 30){
            //the legacy flags did not change, so setting them again would do nothing
            WindowInsetsController bars = decor.getWindowInsetsController();
            if(bars != null) bars.hide(WindowInsets.Type.systemBars());
        }
        useImmersiveMode(true);
    }

    @Override
    protected void onResume(){
        SoundControl.focus.appResumed();
        super.onResume();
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

                //P2P multiplayer battle room deep links (cold and warm start), both orbital://battle/CODE and HTTPS App Link.
                String battleCode = orbital.game.multiplayer.InviteLink.parse(uri.toString());
                if(!battleCode.isEmpty()){
                    String finalCode = battleCode;
                    Core.app.post(() -> orbital.game.multiplayer.MpDeepLinks.openJoin(finalCode));
                    return;
                }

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

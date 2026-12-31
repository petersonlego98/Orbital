package orbital.core;

import arc.*;
import arc.files.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.struct.*;
import arc.util.serialization.*;
import orbital.mod.*;
import orbital.net.*;
import orbital.net.Net.*;
import orbital.type.*;
import orbital.ui.FileChooser.*;
import rhino.*;

import java.net.*;

public interface Platform{

    default orbital.service.FounderInventory founderInventory(){
        return null;
    }

    /** Dynamically creates a class loader for a jar file. This loader must be child-first. */
    default ClassLoader loadJar(Fi jar, ClassLoader parent) throws Exception{
        return new URLClassLoader(new URL[]{jar.file().toURI().toURL()}, parent){
            static{
                registerAsParallelCapable();
            }

            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException{
                //check for loaded state
                Class<?> loadedClass;
                //lock per class name
                synchronized(getClassLoadingLock(name)){
                    //check for loaded state
                    loadedClass = findLoadedClass(name);
                    if(loadedClass == null){
                        try{
                            //try to load own class first
                            loadedClass = findClass(name);
                        }catch(ClassNotFoundException ignored){
                        }
                    }
                }

                //use parent if not found
                if(loadedClass == null){
                    return parent.loadClass(name);
                }

                if(resolve){
                    resolveClass(loadedClass);
                }
                return loadedClass;
            }
        };
    }

    /** Steam: Update lobby visibility.*/
    default void updateLobby(){}

    /** Steam: Show multiplayer friend invite dialog.*/
    default void inviteFriends(){}

    /** Steam: Share a map on the workshop.*/
    default void publish(Publishable pub){}

    /** Steam: View a listing on the workshop.*/
    default void viewListing(Publishable pub){}

    /** Steam: View a listing on the workshop by an ID.*/
    default void viewListingID(String mapid){}

    /** Steam: Return external workshop maps to be loaded.*/
    default Seq<Fi> getWorkshopContent(Class<? extends Publishable> type){
        return new Seq<>(0);
    }

    /** Steam: Open workshop for maps.*/
    default void openWorkshop(){}

    /** Get the networking implementation.*/
    default NetProvider getNet(){
        return new ArcNetProvider();
    }

    /** Gets the scripting implementation. */
    default Scripts createScripts(){
        return new Scripts();
    }

    default Context getScriptContext(){
        Context context = Context.getCurrentContext();
        if(context == null) context = Context.enter();
        context.setOptimizationLevel(9);
        return context;
    }

    /** Update discord RPC. */
    /** Android: post a system notification when a module upgrade completes. Default: no-op (desktop). */
    default void notifyUpgradeComplete(String module, String name, int level, TextureRegion icon){}

    /** Android: post a system notification when a planetary drill finishes recharging. Default: no-op (desktop). */
    default void notifyDrillReady(){}

    default void updateRPC(){
    }

    /** Must be a base64 string 8 bytes in length. */
    default String getUUID(){
        String uuid = Core.settings.getString("uuid", "");
        if(uuid.isEmpty()){
            byte[] result = new byte[8];
            new Rand().nextBytes(result);
            uuid = new String(Base64Coder.encode(result));
            Core.settings.put("uuid", uuid);
            return uuid;
        }
        return uuid;
    }

    /** Requests a fresh Play Games auth code when the CloudSync bearer token was rejected. */
    default void requestCloudAuth(){
    }

    /**
     * @return whether connecting to or hosting a match with other players requires a platform
     * sign-in first. Only the Android launcher opts in (Google Play Games); desktop, iOS and
     * the headless server keep their current behaviour.
     */
    default boolean requireMultiplayerLogin(){
        return false;
    }

    /**
     * Microphones that can be pinned for push-to-talk voice, as {id, readable name} pairs. The id is
     * stable across sessions and stored by {@link VoiceChat#setMic}. Empty where the platform cannot
     * list or select capture devices.
     */
    default Seq<String[]> microphones(){
        return new Seq<>(0);
    }

    /**
     * Opens a streaming output for incoming voice (16 kHz mono PCM16), or null when unsupported or
     * unavailable; {@link VoiceChat} then falls back to playing each frame as its own sound.
     */
    default VoiceChat.Playback voicePlayback(){
        return null;
    }

    /** Only used for iOS: open the share menu for a map or save. */
    default void shareFile(Fi file){
    }

    default boolean canShareText(){
        return false;
    }

    default void shareText(String text){
    }

    /** Do not call directly; use the builder pattern in {@link orbital.ui.FileChooser}. */
    default void showFileChooser(FileChooserParams params){
        throw new IllegalArgumentException("Not implemented on this platform!");
    }

    /** Hide the app. Android only. */
    default void hide(){
    }

    /** Forces the app into landscape mode.*/
    default void beginForceLandscape(){
    }

    /** Stops forcing the app into landscape orientation.*/
    default void endForceLandscape(){
    }

    /** Sets the orientation the game wants: the layout's (ARM portrait, x86 landscape), forced landscape in 8x8. */
    default void setGameOrientation(boolean landscape){
    }

    interface FileWriter{
        void write(Fi file) throws Throwable;
    }
}

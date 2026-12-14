package orbital.android;

import android.content.Context;
import arc.util.Log;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Supplies the EOS game-client credential: built into the app, with a debug-only override in private storage. */
final class AndroidEosCredentials{
    private static final String fileName = "eos-client-secret.txt";
    private static final int maxSecretLength = 64;

    private AndroidEosCredentials(){
    }

    /** The game-client secret: the debug override file when present, otherwise the one built into the app. */
    static String read(Context context){
        String override = readDebugSecret(context);
        if(!override.isEmpty()) return override;
        String built = context.getString(R.string.eos_client_secret).trim();
        if(built.isEmpty()) Log.warn("[EOS] No game-client secret in this build; EOS stays off.");
        return built;
    }

    static String readDebugSecret(Context context){
        if(!BuildConfig.DEBUG) return "";
        File file = new File(context.getNoBackupFilesDir(), fileName);
        if(!file.isFile()){
            Log.info("[EOS] Debug game-client credential is missing.");
            return "";
        }

        // Allow one line ending from the provisioning script.
        long size = file.length();
        if(size <= 0 || size > maxSecretLength + 2){
            Log.warn("[EOS] Debug game-client credential has an invalid length.");
            return "";
        }
        byte[] bytes = new byte[(int)size];
        try(DataInputStream input = new DataInputStream(new FileInputStream(file))){
            input.readFully(bytes);
            if(input.read() != -1) return "";
        }catch(IOException ignored){
            Log.warn("[EOS] Could not read the debug game-client credential.");
            return "";
        }

        String secret = new String(bytes, StandardCharsets.US_ASCII).trim();
        if(secret.isEmpty() || secret.length() > maxSecretLength || !secret.chars().allMatch(ch -> ch >= 33 && ch <= 126)){
            Log.warn("[EOS] Debug game-client credential must be one line of printable ASCII.");
            return "";
        }
        Log.info("[EOS] Debug game-client credential loaded.");
        return secret;
    }
}

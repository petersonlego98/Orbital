package orbital.android;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.WindowManager;

/** The Android decor and the Arc GL surface have independent renderers. */
final class LauncherWindow{
    private LauncherWindow(){}

    static boolean affected(int sdk, String abi, String home){
        return sdk == 28 && "x86_64".equals(abi) &&
            "com.bluestacks.launcher.activity.HomeActivity".equals(home);
    }

    static void configure(Activity activity){
        String abi = Build.SUPPORTED_ABIS.length == 0 ? "" : Build.SUPPORTED_ABIS[0];
        String home = null;
        if(Build.VERSION.SDK_INT == 28 && "x86_64".equals(abi)){
            var intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            var info = activity.getPackageManager().resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if(info != null && info.activityInfo != null) home = info.activityInfo.name;
        }
        // HWUI cannot be turned off after opt-in. Enable it before attaching the window elsewhere.
        if(!affected(Build.VERSION.SDK_INT, abi, home)){
            int flag = WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
            activity.getWindow().setFlags(flag, flag);
        }
    }
}

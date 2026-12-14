package orbital.android;

import android.app.Activity;
import android.content.Intent;

final class AndroidTextSharing{
    private AndroidTextSharing(){
    }

    static void share(Activity activity, String text){
        activity.runOnUiThread(() -> {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, text);
            activity.startActivity(Intent.createChooser(send, null));
        });
    }
}

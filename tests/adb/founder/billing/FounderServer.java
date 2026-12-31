package orbital.android;

import android.app.Activity;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Only debug builds accept a private test fixture. Release has a fixed HTTPS destination. */
final class FounderServer{
    static final class Rejected extends IOException{
        final int code;
        final boolean mismatch;
        Rejected(int code, InputStream body){
            this.code = code;
            boolean other = false;
            if(code == 409 && body != null){
                try{ other = "ACCOUNT_MISMATCH".equals(read(body).optString("code")); }
                catch(Exception ignored){ /* Unknown conflict. Never infer ownership. */ }
            }
            mismatch = other;
        }
    }
    private final File config;

    FounderServer(Activity activity){
        config = (activity.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
            ? new File(activity.getFilesDir(), "founder-session.json") : null;
    }

    boolean configured(){
        return config != null && config.isFile();
    }

    private static JSONObject read(InputStream input) throws Exception{
        try(BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))){
            StringBuilder text = new StringBuilder();
            String line;
            while((line = reader.readLine()) != null){
                text.append(line);
                if(text.length() > 16384) throw new IOException();
            }
            return new JSONObject(text.toString());
        }
    }

    JSONObject check(String purchaseToken, String idToken) throws Exception{
        String project = FounderProbeConfig.project;
        if(idToken == null && configured()){
            JSONObject session = read(new FileInputStream(config));
            project = session.getString("project");
            idToken = session.getString("idToken");
        }
        if(idToken == null || idToken.trim().isEmpty()) throw new IOException();
        if(!project.matches("[a-z0-9]{20}")) throw new IOException();
        URL url = new URL("https://" + project + ".supabase.co/functions/v1/founder-test");
        HttpsURLConnection http = (HttpsURLConnection)url.openConnection();
        try{
            http.setInstanceFollowRedirects(false);
            http.setConnectTimeout(8000);
            http.setReadTimeout(12000);
            http.setInstanceFollowRedirects(false);
            http.setRequestMethod("POST");
            http.setRequestProperty("Authorization", "Bearer " + idToken);
            http.setRequestProperty("Content-Type", "application/json");
            http.setDoOutput(true);
            JSONObject body = new JSONObject();
            if(purchaseToken != null) body.put("token", purchaseToken);
            try(OutputStream out = http.getOutputStream()){
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = http.getResponseCode();
            if(code != 200) throw new Rejected(code, code == 409 ? http.getErrorStream() : null);
            return read(http.getInputStream());
        }finally{
            http.disconnect();
        }
    }
}

package orbital.android;

import android.app.Activity;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Debug-only private configuration. Never read credentials or URLs from an Intent. */
final class FounderServer{
    private final File config;

    FounderServer(Activity activity){
        config = new File(activity.getFilesDir(), "founder-session.json");
    }

    boolean configured(){
        return config.isFile();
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

    JSONObject check(String purchaseToken) throws Exception{
        JSONObject session = read(new FileInputStream(config));
        String project = session.getString("project");
        if(!project.matches("[a-z0-9]{20}")) throw new IOException();
        URL url = new URL("https://" + project + ".supabase.co/functions/v1/founder-test");
        HttpsURLConnection http = (HttpsURLConnection)url.openConnection();
        try{
            http.setConnectTimeout(8000);
            http.setReadTimeout(12000);
            http.setInstanceFollowRedirects(false);
            http.setRequestMethod("POST");
            http.setRequestProperty("Authorization", "Bearer " + session.getString("idToken"));
            http.setRequestProperty("Content-Type", "application/json");
            http.setDoOutput(true);
            JSONObject body = new JSONObject();
            if(purchaseToken != null) body.put("token", purchaseToken);
            try(OutputStream out = http.getOutputStream()){
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            if(http.getResponseCode() != 200) throw new IOException();
            return read(http.getInputStream());
        }finally{
            http.disconnect();
        }
    }
}

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Standalone ADB probe. No user account, purchase token or app data. */
public final class FounderDisabledProbe{
    public static void main(String[] args) throws Exception{
        if(args.length != 1 || !args[0].matches("[a-z0-9]{20}")) throw new IllegalArgumentException("Project ref");
        URL url = new URL("https://" + args[0] + ".supabase.co/functions/v1/founder");
        HttpURLConnection connection = (HttpURLConnection)url.openConnection();
        try{
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(15000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setDoOutput(true);
            try(OutputStream stream = connection.getOutputStream()){
                stream.write("{}".getBytes(StandardCharsets.UTF_8));
            }
            int status = connection.getResponseCode();
            if(status != 403) throw new IOException("Unexpected HTTP " + status);
            try(BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getErrorStream(), StandardCharsets.UTF_8))){
                if(!"{\"code\":\"SALES_DISABLED\",\"owned\":false}".equals(reader.readLine())) throw new IOException("Unexpected response");
            }
            System.out.println("403 SALES_DISABLED owned=false");
        }finally{
            connection.disconnect();
        }
    }
}

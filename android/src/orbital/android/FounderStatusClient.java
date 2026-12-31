package orbital.android;

import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import orbital.service.FounderInventory.Status;

final class FounderStatusClient{
    static Status check(android.content.Context app, String id, String token){
        HttpURLConnection conn = null;
        try{
            String base = app.getString(R.string.supabase_api_url);
            if(!base.matches("https://[a-z0-9]{20}\\.supabase\\.co/functions/v1")) return Status.serverError;
            conn = (HttpURLConnection)new URL(base + "/founder-status").openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Authorization","Bearer " + id);
            conn.setRequestProperty("Content-Type","application/json");
            conn.setDoOutput(true);
            try(var out = conn.getOutputStream()){
                out.write(new JSONObject().put("token",token).toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if(code == 401) return Status.loginError;
            if(code == 409) return Status.otherAccount;
            if(code == 422) return Status.invalidReceipt;
            if(code != 200) return Status.serverError;
            try(var reader = new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream(),StandardCharsets.UTF_8))){
                return decode(reader.readLine(),token != null && !token.isEmpty());
            }
        }catch(Exception error){return Status.serverError;}
        finally{if(conn != null) conn.disconnect();}
    }

    static Status decode(String json, boolean hasToken){
        try{
            var body = new JSONObject(json);
            if(!Boolean.FALSE.equals(body.get("salesEnabled"))) return Status.serverError;
            if(Boolean.TRUE.equals(body.get("owned"))){
                return hasToken && "ENTITLED".equals(body.getString("status")) &&
                    "founder_pack".equals(body.getString("product")) ? Status.entitled : Status.serverError;
            }
            if(!Boolean.FALSE.equals(body.get("owned"))) return Status.serverError;
            return switch(body.getString("status")){
                    case "EMPTY" -> Status.signedEmpty;
                    case "PURCHASED" -> Status.verifiedLocked;
                    case "PENDING" -> Status.pending;
                    case "CANCELLED" -> Status.invalidReceipt;
                    case "RECHECK" -> Status.unverified;
                    default -> Status.serverError;
                };
        }catch(Exception error){return Status.serverError;}
    }
}

package orbital.android;

import android.app.*;
import android.content.DialogInterface;
import android.util.Log;
import com.android.billingclient.api.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONObject;
import static com.android.billingclient.api.BillingClient.BillingResponseCode.*;

/** Only compiled into the isolated Android test package. All state changes run on the UI thread. */
public final class FounderBilling implements BillingClientStateListener{
    static final String product = "founder_test";
    private static FounderBilling current;
    private final Activity app;
    private final AlertDialog dialog;
    private final BillingClient client;
    private final FounderServer server;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final FounderLogin login = new FounderLogin();
    private String idToken;
    private boolean signingIn;
    private final FounderReconciliation sync = new FounderReconciliation();
    private boolean connecting, busy;
    private ProductDetails details;
    private String account, offer;

    public static void open(Activity app){
        if(!"com.orbital.peterson.foundertest".equals(app.getPackageName()) || app.isFinishing() || app.isDestroyed()) return;
        if(current != null) current.close();
        current = new FounderBilling(app);
        current.refresh();
    }

    public static void resume(Activity app){
        if(current != null && current.app == app && !current.signingIn && !current.sync.verifyingReceipt()){
            current.reset();
            current.refresh();
        }
    }

    public static void stop(Activity app){
        if(current != null && current.app == app) current.close();
    }

    private FounderBilling(Activity app){
        this.app = app;
        server = new FounderServer(app);
        client = BillingClient.newBuilder(app).setListener((result, purchases) ->
            app.runOnUiThread(() -> updated(result, purchases)))
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
            .enableAutoServiceReconnection().build();
        dialog = new AlertDialog.Builder(app).setTitle("Fundador · Google Play · TESTE")
            .setMessage("Conectando…").setNegativeButton("Fechar", null)
            .setNeutralButton("Restaurar", null).setPositiveButton("Testar compra", null).show();
        dialog.setOnDismissListener(d -> close());
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> purchase());
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v -> authenticate());
    }

    private boolean needsLogin(){
        return idToken == null && !server.configured();
    }

    private void authenticate(){
        if(current != this || signingIn || busy || connecting) return;
        if(!needsLogin()){
            refresh();
            return;
        }
        reset();
        signingIn = true;
        status("LOGIN", "Escolha a conta Google cadastrada para o teste.");
        login.start(app, token -> {
            if(current != this) return;
            signingIn = false;
            idToken = token;
            refresh();
        }, message -> {
            if(current != this) return;
            signingIn = false;
            status("LOGIN_FAILED", message + " Toque em Entrar com Google para repetir.");
        });
    }

    private void close(){
        if(current != this) return;
        current = null;
        sync.reset();
        login.close();
        idToken = null;
        worker.shutdownNow();
        client.endConnection();
        dialog.dismiss();
    }

    private void status(String code, String message){
        if(current != this) return;
        Log.i("FounderBilling", code);
        dialog.setMessage(message);
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(!busy && account != null && details != null);
        var action = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
        action.setText(needsLogin() ? "Entrar com Google" : "Restaurar");
        action.setEnabled(!busy && !connecting && !signingIn);
    }

    private void reset(){
        sync.reset();
        details = null;
        account = offer = null;
        busy = false;
    }

    private void refresh(){
        if(current != this || connecting || busy) return;
        reset();
        if(!client.isReady()){
            connecting = true;
            status("CONNECT", "Conectando ao Google Play…");
            client.startConnection(this);
            return;
        }
        int request = sync.request();
        status("QUERY", "Consultando compras de teste…");
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build(),
            (result, purchases) -> app.runOnUiThread(() -> {
                if(current != this || !sync.active(request)) return;
                Log.i("FounderBilling", "inventory=" + result.getResponseCode());
                if(result.getResponseCode() != OK){
                    status("INVENTORY_ERROR", "Não foi possível consultar compras. Tente restaurar.");
                }else if(!handle(purchases)){
                    catalog(request, 0);
                }
            }));
    }

    @Override public void onBillingSetupFinished(BillingResult result){
        app.runOnUiThread(() -> {
            if(current != this) return;
            connecting = false;
            int code = result.getResponseCode();
            Log.i("FounderBilling", "setup=" + code);
            if(code == OK) refresh();
            else status("UNAVAILABLE", "Google Play indisponível (" + code + "). Verifique a conta de teste.");
        });
    }

    @Override public void onBillingServiceDisconnected(){
        app.runOnUiThread(() -> {
            if(current != this) return;
            connecting = false;
            reset();
            status("DISCONNECTED", "Conexão interrompida. Toque em Restaurar.");
        });
    }

    private void catalog(int request, int retry){
        if(current != this || !sync.active(request)) return;
        FounderCatalog.query(client, (result, response) -> app.runOnUiThread(() -> {
                if(current != this || !sync.active(request)) return;
                Log.i("FounderBilling", "catalog=" + result.getResponseCode() + " found=" + response.getProductDetailsList().size());
                int code = result.getResponseCode();
                if((code == SERVICE_UNAVAILABLE || code == NETWORK_ERROR || code == ERROR) && retry < 2){
                    status("RETRY", "Google Play temporariamente indisponível. Tentando novamente…");
                    dialog.getWindow().getDecorView().postDelayed(() -> catalog(request, retry + 1), 1500L << retry);
                    return;
                }
                if(code == OK){
                    for(ProductDetails p : response.getProductDetailsList()){
                        if(product.equals(p.getProductId()) && p.getOneTimePurchaseOfferDetails() != null) details = p;
                    }
                }
                if(details == null && !response.getUnfetchedProductList().isEmpty()){
                    Log.i("FounderBilling", "unfetched=" + response.getUnfetchedProductList().get(0).getStatusCode());
                }
                if(code != OK){
                    status("CATALOG_ERROR", "Google Play indisponível (" + code + "). Toque em Restaurar para tentar novamente.");
                    return;
                }
                verify(null);
            }));
    }

    private boolean handle(List<Purchase> purchases){
        if(purchases == null) return false;
        for(Purchase p : purchases){
            if(!p.getProducts().contains(product) || !app.getPackageName().equals(p.getPackageName())) continue;
            reset();
            boolean purchased = p.getPurchaseState() == Purchase.PurchaseState.PURCHASED;
            sync.observeReceipt(purchased && !needsLogin());
            if(purchased) verify(p.getPurchaseToken());
            else status("PENDING", "Compra em espera. Nenhum benefício liberado.");
            return true;
        }
        return false;
    }

    private void updated(BillingResult result, List<Purchase> purchases){
        if(current != this) return;
        int code = result.getResponseCode();
        if(code == USER_CANCELED){
            if(sync.shouldRequeryAfterCancel()){
                reset();
                refresh();
            }
            return;
        }
        if(sync.verifyingReceipt()) return;
        if(code == OK && handle(purchases)) return;
        reset();
        if(code == ITEM_ALREADY_OWNED || code == OK) refresh();
        else status("FLOW=" + code, "Falha no Google Play (" + code + ").");
    }

    private void verify(String token){
        if(needsLogin()){
            String catalog = details != null ? "Pacote Fundador · " + details.getOneTimePurchaseOfferDetails().getFormattedPrice() + "\n"
                : token == null ? "Produto de teste indisponível. " : "";
            status("NO_SESSION", catalog +
                "Entre com a conta Google de teste para validar ou restaurar o pacote.");
            return;
        }
        busy = true;
        status("VERIFY", "Validando com o servidor de teste…");
        int request = sync.request();
        String identity = idToken;
        worker.execute(() -> {
            try{
                JSONObject answer = server.check(token, identity);
                String id = answer.getString("account");
                boolean owned = answer.getBoolean("owned");
                if(!product.equals(answer.getString("product")) || !id.matches("[a-f0-9]{64}")) throw new IllegalArgumentException();
                app.runOnUiThread(() -> {
                    if(current != this || !sync.active(request)) return;
                    sync.completed();
                    busy = false;
                    if(owned) status("VERIFIED", "Pacote de teste confirmado. Sem efeitos na campanha.");
                    else if(token != null || details == null) status("UNAVAILABLE", "Pacote de teste indisponível.");
                    else{
                        account = id;
                        var price = details.getOneTimePurchaseOfferDetails();
                        offer = price.getOfferToken();
                        status("READY", sync.readyMessage() + price.getFormattedPrice() + " · Use apenas o cartão de teste do Google Play. Cancele se aparecer um meio de pagamento real.");
                    }
                });
            }catch(Exception e){
                app.runOnUiThread(() -> {
                    if(current != this || !sync.active(request)) return;
                    reset();
                    if(e instanceof FounderServer.Rejected rejection){
                        if(rejection.code == 401 || rejection.code == 403){
                            idToken = null;
                            status("AUTH_" + rejection.code, rejection.code == 403
                                ? "Conta fora da lista de testadores. Entre com outra conta."
                                : "Login inválido ou expirado. Entre novamente.");
                            return;
                        }
                    }
                    status("VERIFY_ERROR", "Falha na validação. Toque em Restaurar para repetir.");
                });
            }
        });
    }

    private void purchase(){
        if(current != this || busy || account == null || details == null) return;
        sync.checkout();
        var flow = FounderCatalog.flow(details, account, offer);
        busy = true;
        status("LAUNCH", "Aguardando o Google Play…");
        BillingResult result = client.launchBillingFlow(app, flow);
        if(result.getResponseCode() != OK) updated(result, null);
    }
}

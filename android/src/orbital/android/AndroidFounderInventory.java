package orbital.android;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import arc.Core;
import arc.func.Cons;
import com.android.billingclient.api.*;
import orbital.service.FounderInventory;
import orbital.service.FounderInventory.Status;
import static com.android.billingclient.api.BillingClient.BillingResponseCode.OK;

/** One short-lived connection per manual check. No catalog, checkout, acknowledgement or consumption. */
final class AndroidFounderInventory implements BillingClientStateListener{
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Activity app;
    private final arc.func.Cons2<Status,String> callback;
    private final Runnable timeout = () -> finish(Status.unavailable);
    private BillingClient client;
    private boolean done;
    private String purchaseToken;

    static FounderInventory forApp(Activity app){
        if(app.getPackageName().equals("com.orbital.peterson.foundertest")) return null;
        return new FounderInventory(){
            public Runnable query(Cons<Status> result){
                return runQuery(app, (state, token) -> result.get(state));
            }
            public Runnable verify(Cons<Status> result){
                return new FounderSessionCheck(app, result).start();
            }
        };
    }

    static Runnable runQuery(Activity app, arc.func.Cons2<Status,String> result){
        AndroidFounderInventory check = new AndroidFounderInventory(app, result);
        check.main.post(check::start);
        return () -> check.main.post(() -> check.finish(null));
    }

    private AndroidFounderInventory(Activity app, arc.func.Cons2<Status,String> callback){
        this.app = app;
        this.callback = callback;
    }

    private void start(){
        if(app.isFinishing() || app.isDestroyed()) return;
        main.postDelayed(timeout, 15000);
        try{
            client = BillingClient.newBuilder(app).setListener((result, purchases) -> {})
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .build();
            client.startConnection(this);
        }catch(RuntimeException unavailable){
            finish(Status.unavailable);
        }
    }

    @Override public void onBillingSetupFinished(BillingResult result){
        main.post(() -> {
            if(done) return;
            if(result.getResponseCode() != OK){
                finish(Status.unavailable);
                return;
            }
            try{
                client.queryPurchasesAsync(QueryPurchasesParams.newBuilder()
                    .setProductType(BillingClient.ProductType.INAPP).build(), (response, purchases) -> {
                    Status state = response.getResponseCode() == OK ? Status.empty : Status.unavailable;
                    if(state == Status.empty){
                        for(Purchase purchase : purchases){
                            int type = purchase.getPurchaseState();
                            for(String item : purchase.getProducts()){
                                if(type == Purchase.PurchaseState.PURCHASED && FounderInventory.product.equals(item)
                                    && app.getPackageName().equals(purchase.getPackageName())) purchaseToken = purchase.getPurchaseToken();
                                state = FounderInventory.include(state, app.getPackageName(), purchase.getPackageName(),
                                    item, type == Purchase.PurchaseState.PURCHASED, type == Purchase.PurchaseState.PENDING);
                            }
                        }
                    }
                    Status value = state;
                    main.post(() -> finish(value));
                });
            }catch(RuntimeException unavailable){
                finish(Status.unavailable);
            }
        });
    }

    @Override public void onBillingServiceDisconnected(){
        main.post(timeout);
    }

    private void finish(Status result){
        if(done) return;
        done = true;
        main.removeCallbacksAndMessages(null);
        if(client != null) client.endConnection();
        if(result != null && !app.isFinishing() && !app.isDestroyed()){
            Log.i("FounderInventory", "read-only " + result);
            String token = purchaseToken;
            Core.app.post(() -> callback.get(result, token));
        }
    }
}

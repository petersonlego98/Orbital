package orbital.android;

import com.android.billingclient.api.*;
import java.util.Collections;

final class FounderCatalog{
    static void query(BillingClient client, ProductDetailsResponseListener callback){
        var item = QueryProductDetailsParams.Product.newBuilder().setProductId(FounderBilling.product)
            .setProductType(BillingClient.ProductType.INAPP).build();
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder()
            .setProductList(Collections.singletonList(item)).build(), callback);
    }

    static BillingFlowParams flow(ProductDetails details, String account, String offer){
        var builder = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details);
        if(offer != null && !offer.isEmpty()) builder.setOfferToken(offer);
        return BillingFlowParams.newBuilder().setObfuscatedAccountId(account)
            .setProductDetailsParamsList(Collections.singletonList(builder.build())).build();
    }
}

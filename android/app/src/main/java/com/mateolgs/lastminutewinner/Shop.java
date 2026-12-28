package com.mateolgs.lastminutewinner;

import android.app.Activity;
import android.app.AlertDialog;

import androidx.annotation.NonNull;

import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.ConsumeParams;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Coin packs, sold by Google Play. The game adds the coins and then says it is done; only then is the purchase used up,
 * so a phone that dies in between gets its coins the next time the app opens.
 */
class Shop {
    interface Page {
        void run(String js);
    }

    private static final String[] PACKS = {"coins_250", "coins_700", "coins_1600"};
    private static final String[] PRETEND = {"€0.99", "€2.49", "€4.99"};
    private final Activity activity;
    private final Page page;
    private final Map<String, ProductDetails> found = new HashMap<>();
    private BillingClient play;
    private boolean started;

    Shop(Activity activity, Page page) {
        this.activity = activity;
        this.page = page;
    }

    /** The page is ready to hear about prices and purchases. */
    void start() {
        started = true;
        if (BuildConfig.PRETEND_SHOP) {
            JSONArray l = new JSONArray();
            for (int i = 0; i < PACKS.length; i++) l.put(item(PACKS[i], PRETEND[i]));
            page.run("appShop(" + l + ")");
            return;
        }
        if (play != null) {
            if (play.isReady()) load();
            return;
        }
        play = BillingClient.newBuilder(activity)
                .setListener((r, list) -> {
                    if (r.getResponseCode() == BillingClient.BillingResponseCode.OK && list != null) tell(list);
                    else if (r.getResponseCode() == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) owned();
                })
                .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
                .enableAutoServiceReconnection()
                .build();
        play.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(@NonNull BillingResult r) {
                if (r.getResponseCode() == BillingClient.BillingResponseCode.OK) load();
            }

            @Override
            public void onBillingServiceDisconnected() {
            }
        });
    }

    private void load() {
        List<QueryProductDetailsParams.Product> l = new ArrayList<>();
        for (String id : PACKS) {
            l.add(QueryProductDetailsParams.Product.newBuilder().setProductId(id)
                    .setProductType(BillingClient.ProductType.INAPP).build());
        }
        play.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(l).build(), (r, res) -> {
            if (r.getResponseCode() != BillingClient.BillingResponseCode.OK) return;
            JSONArray out = new JSONArray();
            for (ProductDetails d : res.getProductDetailsList()) {
                ProductDetails.OneTimePurchaseOfferDetails o = d.getOneTimePurchaseOfferDetails();
                if (o == null) continue;
                synchronized (found) {
                    found.put(d.getProductId(), d);
                }
                out.put(item(d.getProductId(), o.getFormattedPrice()));
            }
            page.run("appShop(" + out + ")");
        });
        owned();
    }

    /** Bought earlier, or paid for later in cash, and not handed out yet. */
    void owned() {
        if (!started || play == null || !play.isReady()) return;
        play.queryPurchasesAsync(QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP).build(), (r, list) -> {
            if (r.getResponseCode() == BillingClient.BillingResponseCode.OK) tell(list);
        });
    }

    private void tell(List<Purchase> list) {
        for (Purchase p : list) {
            if (p.getPurchaseState() != Purchase.PurchaseState.PURCHASED) continue;
            for (String id : p.getProducts()) {
                page.run("appBought(" + JSONObject.quote(id) + "," + JSONObject.quote(p.getPurchaseToken()) + ")");
            }
        }
    }

    void buy(String id) {
        if (BuildConfig.PRETEND_SHOP) {
            new AlertDialog.Builder(activity).setTitle("Test version")
                    .setMessage("In the real app Google Play asks for the payment here. Nothing is charged now.")
                    .setPositiveButton("Pretend to pay", (d, w) -> page.run("appBought(" + JSONObject.quote(id) + ",'test-" + UUID.randomUUID() + "')"))
                    .setNegativeButton("Cancel", null).show();
            return;
        }
        ProductDetails d;
        synchronized (found) {
            d = found.get(id);
        }
        if (d == null || play == null) return;
        play.launchBillingFlow(activity, BillingFlowParams.newBuilder().setProductDetailsParamsList(
                Collections.singletonList(BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(d).build())).build());
    }

    void done(String token) {
        if (token.startsWith("test-") || play == null) return;
        play.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(token).build(), (r, t) -> {
        });
    }

    private static JSONObject item(String id, String price) {
        try {
            return new JSONObject().put("id", id).put("price", price);
        } catch (JSONException e) {
            return new JSONObject();
        }
    }
}

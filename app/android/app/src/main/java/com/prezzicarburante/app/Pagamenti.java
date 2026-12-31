package com.prezzicarburante.app;

import android.app.Activity;
import android.content.Context;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Abbonamento annuale con il pagamento di Google Play.
 * L'app non vede mai carte o dati di pagamento: riceve solo "abbonato sì/no".
 * Il prodotto va creato in Play Console con questo codice.
 */
final class Pagamenti {
    static final String PRODOTTO = "pro_annuale";
    private static final long TOLLERANZA = 7L * 24 * 3600 * 1000; // senza rete si resta sbloccati una settimana

    private final Activity a;
    private final Runnable cambiato;
    private BillingClient client;
    private ProductDetails dettagli;
    volatile String prezzo = "", messaggio = "";

    /** Impronta del codice personale del titolare: il codice vero non è scritto da nessuna parte nell'app. */
    private static final String IMPRONTA = "39c0a2ea3c98e0ba9287bcb1f1c5c88fd0a82706fbf1f9641801f573cc3392e2";

    static String pulisci(String codice) {
        return codice.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    static boolean titolare(Context c) {
        return giusto(Dati.pref(c).getString("codice", ""));
    }

    static boolean giusto(String codice) {
        if (codice.length() != 16) return false;
        try {
            StringBuilder b = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-256").digest(codice.getBytes(StandardCharsets.UTF_8))) b.append(String.format(Locale.ROOT, "%02x", x));
            return b.toString().equals(IMPRONTA);
        } catch (NoSuchAlgorithmException e) {
            return false;
        }
    }

    static boolean attivo(Context c) {
        return BuildConfig.PROVA || titolare(c) || System.currentTimeMillis() - Dati.pref(c).getLong("abbonato", 0) < TOLLERANZA;
    }

    Pagamenti(Activity a, Runnable cambiato) {
        this.a = a;
        this.cambiato = cambiato;
        if (!BuildConfig.FLAVOR.equals("play")) return; // il pagamento esiste solo nella versione di Google Play
        client = BillingClient.newBuilder(a).setListener((r, l) -> {
            if (r.getResponseCode() == BillingClient.BillingResponseCode.OK && l != null) esamina(l, false);
            else if (r.getResponseCode() != BillingClient.BillingResponseCode.USER_CANCELED) messaggio = "Pagamento non riuscito. Non ti è stato addebitato nulla.";
            cambiato.run();
        }).enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()).enableAutoServiceReconnection().build();
        client.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(BillingResult r) {
                if (r.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    chiediPrezzo();
                    controlla();
                } else {
                    messaggio = "Google Play non è disponibile su questo telefono.";
                    cambiato.run();
                }
            }

            @Override
            public void onBillingServiceDisconnected() {
            }
        });
    }

    private void chiediPrezzo() {
        QueryProductDetailsParams q = QueryProductDetailsParams.newBuilder().setProductList(Collections.singletonList(
                QueryProductDetailsParams.Product.newBuilder().setProductId(PRODOTTO).setProductType(BillingClient.ProductType.SUBS).build())).build();
        client.queryProductDetailsAsync(q, (r, ris) -> {
            if (ris.getProductDetailsList().isEmpty()) return;
            dettagli = ris.getProductDetailsList().get(0);
            List<ProductDetails.SubscriptionOfferDetails> o = dettagli.getSubscriptionOfferDetails();
            if (o == null || o.isEmpty()) return;
            List<ProductDetails.PricingPhase> f = o.get(0).getPricingPhases().getPricingPhaseList();
            prezzo = f.get(f.size() - 1).getFormattedPrice();
            cambiato.run();
        });
    }

    /** Ricontrolla con Google Play se l'abbonamento è attivo (serve anche per ripristinarlo su un telefono nuovo). */
    void controlla() {
        if (client == null) return;
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build(), (r, l) -> {
            if (r.getResponseCode() == BillingClient.BillingResponseCode.OK) esamina(l, true);
            cambiato.run();
        });
    }

    private void esamina(List<Purchase> l, boolean completo) {
        boolean ok = false;
        for (Purchase p : l) {
            if (!p.getProducts().contains(PRODOTTO)) continue;
            if (p.getPurchaseState() == Purchase.PurchaseState.PENDING) messaggio = "Pagamento in attesa: si sblocca appena Google lo conferma.";
            if (p.getPurchaseState() != Purchase.PurchaseState.PURCHASED) continue;
            ok = true;
            messaggio = "";
            // senza questa conferma Google rimborsa l'acquisto dopo tre giorni
            if (!p.isAcknowledged())
                client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.getPurchaseToken()).build(), r -> { });
        }
        if (ok) Dati.pref(a).edit().putLong("abbonato", System.currentTimeMillis()).apply();
        else if (completo) Dati.pref(a).edit().remove("abbonato").apply();
    }

    void abbona() {
        if (dettagli == null || dettagli.getSubscriptionOfferDetails() == null || dettagli.getSubscriptionOfferDetails().isEmpty()) {
            messaggio = BuildConfig.FLAVOR.equals("play") ? "L'abbonamento non è disponibile in questo momento. Riprova più tardi." : "In questa versione di prova il pagamento non è attivo: ci sarà in quella di Google Play.";
            cambiato.run();
            return;
        }
        BillingFlowParams.ProductDetailsParams p = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(dettagli)
                .setOfferToken(dettagli.getSubscriptionOfferDetails().get(0).getOfferToken()).build();
        client.launchBillingFlow(a, BillingFlowParams.newBuilder().setProductDetailsParamsList(Collections.singletonList(p)).build());
    }

    void chiudi() {
        if (client != null) client.endConnection();
    }
}

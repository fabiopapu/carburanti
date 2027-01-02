package com.prezzicarburante.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.GeolocationPermissions;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Il sito prezzicarburante.com, con in più le funzioni che solo il telefono può fare. */
public class MainActivity extends Activity {
    private static final String HOST = "prezzicarburante.com", SITO = "https://" + HOST;
    private static final int AVVIA = 1, GEO = 2, SINGOLO = 3, PDF = 4;

    static volatile boolean davanti;
    private WebView web;
    private JavaScriptReplyProxy pagina;
    private boolean avviaDopo, vai;
    private Pagamenti pagamenti;
    private Voce esempio;
    private GeolocationPermissions.Callback geoCb;
    private String geoOrigine;

    @Override
    @SuppressLint("SetJavaScriptEnabled")
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout radice = new LinearLayout(this);
        radice.setOrientation(LinearLayout.VERTICAL);
        View sopra = new View(this), sotto = new View(this);
        sopra.setBackgroundColor(getColor(R.color.blu));
        sotto.setBackgroundColor(getColor(R.color.cemento));
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.cemento));
        radice.addView(sopra, new LinearLayout.LayoutParams(-1, 0));
        radice.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        radice.addView(sotto, new LinearLayout.LayoutParams(-1, 0));
        setContentView(radice);
        radice.setOnApplyWindowInsetsListener((v, w) -> {
            int l, t, r, g;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets s = w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                l = s.left;
                t = s.top;
                r = s.right;
                g = s.bottom;
            } else {
                l = w.getSystemWindowInsetLeft();
                t = w.getSystemWindowInsetTop();
                r = w.getSystemWindowInsetRight();
                g = w.getSystemWindowInsetBottom();
            }
            v.setPadding(l, 0, r, 0);
            sopra.getLayoutParams().height = t;
            sotto.getLayoutParams().height = g;
            sopra.requestLayout();
            sotto.requestLayout();
            return Build.VERSION.SDK_INT >= 30 ? WindowInsets.CONSUMED : w.consumeSystemWindowInsets();
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        pagamenti = new Pagamenti(this, this::stato);
        // il ponte esiste solo per le pagine del nostro sito, non per altri domini
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))
            WebViewCompat.addWebMessageListener(web, "AppNativa", Collections.singleton(SITO), (v, m, origine, principale, risposta) -> {
                if (!principale || m.getData() == null) return;
                pagina = risposta;
                try {
                    comando(new JSONObject(m.getData()));
                } catch (Exception e) {
                    // messaggio non valido: si ignora
                }
            });
        else Toast.makeText(this, "Aggiorna «Android System WebView» dal Play Store per usare tutte le funzioni.", Toast.LENGTH_LONG).show();
        web.setWebViewClient(new Cliente());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback c) {
                if (!HOST.equals(Uri.parse(o).getHost())) c.invoke(o, false, false);
                else if (posizione()) c.invoke(o, true, false);
                else {
                    geoCb = c;
                    geoOrigine = o;
                    chiediPosizione(GEO);
                }
            }
        });
        PrezziJob.programma(this);
        arrivo(getIntent());
        web.loadUrl(SITO + "/");
        new Thread(() -> {
            Dati.aggiorna(getApplicationContext());
            stato();
        }).start();
    }

    private class Cliente extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            String h = String.valueOf(r.getUrl().getHost());
            // niente pubblicità (Google non la ammette dentro le app) e niente statistiche con cookie
            boolean via = h.endsWith("googlesyndication.com") || h.endsWith("doubleclick.net") || h.contains("adservice.google") || h.endsWith("googleadservices.com")
                    || h.endsWith("googletagmanager.com") || h.endsWith("google-analytics.com");
            return via ? new WebResourceResponse("text/javascript", "utf-8", 200, "OK", Collections.singletonMap("Access-Control-Allow-Origin", "*"), new ByteArrayInputStream(new byte[0])) : null;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            if (HOST.equals(r.getUrl().getHost()) || !r.isForMainFrame()) return false;
            fuori(r.getUrl());
            return true;
        }

        @Override
        public void onPageFinished(WebView v, String u) {
            Uri x = Uri.parse(u);
            if (!HOST.equals(x.getHost())) return;
            v.evaluateJavascript("document.head.insertAdjacentHTML('beforeend','<style>a[href*=\"paypal\"],ins.adsbygoogle{display:none!important}</style>')", null);
            if (x.getPath() == null || x.getPath().length() > 1) return; // le funzioni in più stanno nella pagina principale
            v.evaluateJavascript(asset("aggiunte.js"), null);
            v.evaluateJavascript(asset("app.js"), null);
        }

        @Override
        public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
            if (!r.isForMainFrame()) return;
            v.loadDataWithBaseURL(null, "<meta name=viewport content='width=device-width'><body style='margin:0;background:#eef0ee;font:16px sans-serif;color:#161b20'><div style='background:#0b4ea2;color:#fff;padding:24px 20px;font-size:24px;font-weight:800;text-transform:uppercase'>Osserva Carburanti</div>"
                    + "<p style='padding:20px'>Non c'è connessione.</p><a href='" + SITO + "/' style='display:block;margin:0 20px;padding:14px;text-align:center;border-radius:8px;background:#0b4ea2;color:#fff;font-weight:700;text-decoration:none'>Riprova</a>", "text/html", "utf-8", null);
        }
    }

    private String asset(String nome) {
        try (InputStream in = getAssets().open(nome)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        } catch (IOException e) {
            return "";
        }
    }

    // ---- dialogo con la pagina

    private void stato() {
        runOnUiThread(() -> {
            if (pagina == null || isDestroyed()) return;
            try {
                SharedPreferences sp = Dati.pref(this);
                JSONObject o = new JSONObject().put("tipo", "stato").put("attivo", GuidaService.attivo).put("stato", GuidaService.stato).put("ultimo", GuidaService.ultimo)
                        .put("pro", Pagamenti.attivo(this)).put("titolare", Pagamenti.titolare(this)).put("prezzo", pagamenti.prezzo).put("messaggio", pagamenti.messaggio)
                        .put("dataPrezzi", Dati.dataPrezzi(this)).put("versione", BuildConfig.VERSION_NAME).put("android", Build.VERSION.RELEASE).put("telefono", Build.MANUFACTURER + " " + Build.MODEL)
                        .put("profilo", Dati.profilo(this)).put("rimandato", sp.getBoolean("rimandato", false))
                        .put("spese", new JSONArray(sp.getString("spese", "[]"))).put("avvisi", new JSONObject(sp.getString("avvisi", "{}")))
                        .put("posizione", posizione()).put("microfono", ha(Manifest.permission.RECORD_AUDIO)).put("sopra", Settings.canDrawOverlays(this)).put("dispositivi", dispositivi()).put("vai", vai)
                        .put("sempre", Build.VERSION.SDK_INT < 29 || ha(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                        .put("bluetooth", Build.VERSION.SDK_INT < 31 || ha(Manifest.permission.BLUETOOTH_CONNECT))
                        .put("notifiche", Build.VERSION.SDK_INT < 33 || ha(Manifest.permission.POST_NOTIFICATIONS));
                pagina.postMessage(o.toString());
                vai = false;
            } catch (Exception e) {
                // la pagina è cambiata nel frattempo
            }
        });
    }

    private void comando(JSONObject m) throws Exception {
        SharedPreferences.Editor sp = Dati.pref(this).edit();
        switch (m.optString("az")) {
            case "stato": stato(); break;
            case "salva":
                sp.putString("profilo", m.getJSONObject("profilo").toString()).apply();
                stato();
                break;
            case "dopo": sp.putBoolean("rimandato", true).apply(); break;
            case "spese": sp.putString("spese", m.getJSONArray("spese").toString()).apply(); break;
            case "avvisi":
                sp.putString("avvisi", m.getJSONObject("avvisi").toString()).remove("sotto").remove("viste").remove("base").apply();
                if (m.getJSONObject("avvisi").length() > 0) permesso("notifiche");
                PrezziJob.adesso(this);
                break;
            case "avvia": avvia(); break;
            case "ferma":
                stopService(new Intent(this, GuidaService.class));
                dopo();
                break;
            case "permesso": permesso(m.optString("nome")); break;
            case "esempio":
                if (esempio == null) esempio = new Voce(this);
                esempio.parla(m.optString("testo"), Conferma::domandaFinita);
                startActivity(Conferma.apri(this, "Esempio: esci a Ivrea", 45.4647, 7.8790, "Ivrea"));
                break;
            case "pdf":
                if (!Pagamenti.attivo(this) || !m.optString("mese").matches("\\d{4}-\\d{2}")) break;
                sp.putString("mese", m.optString("mese")).apply();
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/pdf").putExtra(Intent.EXTRA_TITLE, "Nota spese " + m.optString("mese") + ".pdf"), PDF);
                break;
            case "codice":
                String cod = Pagamenti.pulisci(m.optString("codice"));
                boolean ok = Pagamenti.giusto(cod);
                if (ok) sp.putString("codice", cod).apply();
                Toast.makeText(this, ok ? "Sbloccato." : "Codice non valido.", Toast.LENGTH_LONG).show();
                stato();
                break;
            case "blocca":
                sp.remove("codice").apply();
                stopService(new Intent(this, GuidaService.class));
                dopo();
                break;
            case "abbona": pagamenti.abbona(); break;
            case "ripristina": pagamenti.controlla(); break;
            case "gestisci": fuori(Uri.parse("https://play.google.com/store/account/subscriptions?sku=" + Pagamenti.PRODOTTO + "&package=" + getPackageName())); break;
            default:
        }
    }

    @Override
    protected void onActivityResult(int codice, int esito, Intent d) {
        super.onActivityResult(codice, esito, d);
        if (codice != PDF || esito != RESULT_OK || d == null || d.getData() == null) return;
        try (OutputStream o = getContentResolver().openOutputStream(d.getData())) {
            NotaSpese.scrivi(new JSONArray(Dati.pref(this).getString("spese", "[]")), Dati.pref(this).getString("mese", ""), o);
            Toast.makeText(this, "PDF salvato.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Il PDF non è stato salvato. Riprova.", Toast.LENGTH_LONG).show();
        }
    }

    // ---- vita dell'app

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        arrivo(i);
    }

    private void arrivo(Intent i) {
        if (i == null || !i.getBooleanExtra("avvia", false)) return;
        i.removeExtra("avvia");
        vai = true;
        avvia();
    }

    @Override
    protected void onResume() {
        super.onResume();
        davanti = true;
        pagamenti.controlla();
        stato();
    }

    @Override
    protected void onPause() {
        davanti = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        pagamenti.chiudi();
        if (esempio != null) esempio.chiudi();
        pagina = null;
        web.destroy();
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    private void fuori(Uri u) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Exception e) {
            Toast.makeText(this, "Non c'è un'app per aprire questo collegamento.", Toast.LENGTH_LONG).show();
        }
    }

    @SuppressLint("MissingPermission")
    private JSONArray dispositivi() {
        JSONArray a = new JSONArray();
        if (Build.VERSION.SDK_INT >= 31 && !ha(Manifest.permission.BLUETOOTH_CONNECT)) return a;
        try {
            BluetoothAdapter ad = ((BluetoothManager) getSystemService(BLUETOOTH_SERVICE)).getAdapter();
            if (ad != null) for (BluetoothDevice d : ad.getBondedDevices()) a.put(new JSONObject().put("id", d.getAddress()).put("nome", String.valueOf(d.getName())));
        } catch (Exception e) {
            // Bluetooth assente o spento
        }
        return a;
    }

    // ---- permessi e avvio

    private boolean ha(String p) {
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean posizione() {
        return ha(Manifest.permission.ACCESS_FINE_LOCATION);
    }

    private void chiediPosizione(int codice) {
        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, codice);
    }

    private void permesso(String nome) {
        if (nome.equals("posizione")) chiediPosizione(SINGOLO);
        else if (nome.equals("microfono")) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, SINGOLO);
        else if (nome.equals("sopra")) startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        else if (nome.equals("sempre") && Build.VERSION.SDK_INT >= 29) requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, SINGOLO);
        else if (nome.equals("bluetooth") && Build.VERSION.SDK_INT >= 31) requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, SINGOLO);
        else if (nome.equals("notifiche") && Build.VERSION.SDK_INT >= 33 && !ha(Manifest.permission.POST_NOTIFICATIONS)) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, SINGOLO);
    }

    @Override
    public void onRequestPermissionsResult(int codice, String[] p, int[] esiti) {
        super.onRequestPermissionsResult(codice, p, esiti);
        if (codice == GEO && geoCb != null) {
            geoCb.invoke(geoOrigine, posizione(), false);
            geoCb = null;
        }
        if (codice == AVVIA && avviaDopo) {
            avviaDopo = false;
            if (posizione()) avvia();
            else Toast.makeText(this, "Senza la posizione precisa non posso dirti dove conviene.", Toast.LENGTH_LONG).show();
        }
        // dopo due rifiuti Android non mostra più la domanda: si va nelle impostazioni
        if (codice == SINGOLO && p.length > 0 && esiti[0] != PackageManager.PERMISSION_GRANTED && !shouldShowRequestPermissionRationale(p[0]))
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        stato();
    }

    private void avvia() {
        if (!Pagamenti.attivo(this) || Dati.profilo(this).optString("alim").isEmpty()) return;
        if (!posizione()) {
            avviaDopo = true;
            List<String> l = new ArrayList<>();
            l.add(Manifest.permission.ACCESS_FINE_LOCATION);
            l.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            if (Build.VERSION.SDK_INT >= 33 && !ha(Manifest.permission.POST_NOTIFICATIONS)) l.add(Manifest.permission.POST_NOTIFICATIONS);
            requestPermissions(l.toArray(new String[0]), AVVIA);
            return;
        }
        if (!((LocationManager) getSystemService(LOCATION_SERVICE)).isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            Toast.makeText(this, "Accendi la posizione del telefono, poi tocca di nuovo Avvia.", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            return;
        }
        startForegroundService(new Intent(this, GuidaService.class));
        dopo();
    }

    private void dopo() {
        new Handler(Looper.getMainLooper()).postDelayed(this::stato, 700);
    }
}

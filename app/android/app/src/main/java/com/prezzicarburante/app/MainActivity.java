package com.prezzicarburante.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Quattro schede: guida, vicino a me, sito completo, auto e impostazioni. */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net", SITO = "prezzicarburante.com", POSTA = "papurellofabio@gmail.com";
    private static final String[] SCHEDE = {"guida", "vicino", "sito", "auto"}, NOMI = {"Guida", "Vicino a me", "Sito", "La mia auto"};

    private WebView web, sito;
    private boolean sitoCaricato, avviaDopo;
    private final TextView[] tasti = new TextView[4];
    private LinearLayout barra;
    private int scheda;
    private Pagamenti pagamenti;
    private Voce esempio;
    private GeolocationPermissions.Callback geoCb;
    private String geoOrigine;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout radice = new LinearLayout(this);
        radice.setOrientation(LinearLayout.VERTICAL);
        radice.setBackgroundColor(getColor(R.color.barra));
        FrameLayout f = new FrameLayout(this);
        web = nuova();
        sito = nuova();
        sito.setVisibility(View.GONE);
        f.addView(web);
        f.addView(sito);
        radice.addView(f, new LinearLayout.LayoutParams(-1, 0, 1));
        barra = new LinearLayout(this);
        int alto = (int) (56 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < 4; i++) {
            TextView t = tasti[i] = new TextView(this);
            t.setText(NOMI[i]);
            t.setTextSize(14);
            t.setGravity(Gravity.CENTER);
            t.setClickable(true);
            t.setFocusable(true);
            final int k = i;
            t.setOnClickListener(v -> apri(k));
            barra.addView(t, new LinearLayout.LayoutParams(0, alto, 1));
        }
        radice.addView(barra);
        setContentView(radice);
        radice.setOnApplyWindowInsetsListener((v, w) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets s = w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(s.left, s.top, s.right, s.bottom);
                return WindowInsets.CONSUMED;
            }
            v.setPadding(w.getSystemWindowInsetLeft(), w.getSystemWindowInsetTop(), w.getSystemWindowInsetRight(), w.getSystemWindowInsetBottom());
            return w.consumeSystemWindowInsets();
        });

        pagamenti = new Pagamenti(this, () -> js("aggiorna()"));
        web.addJavascriptInterface(new Ponte(), "AppNativa");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (!HOST.equals(r.getUrl().getHost())) return vuota();
                try {
                    return new WebResourceResponse("text/html", "utf-8", getAssets().open("app.html"));
                } catch (IOException e) {
                    return vuota();
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                fuori(r.getUrl());
                return true;
            }
        });
        sito.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String h = String.valueOf(r.getUrl().getHost());
                // Google non ammette la pubblicità dei siti dentro le app
                return h.endsWith("googlesyndication.com") || h.endsWith("doubleclick.net") || h.contains("adservice.google") || h.endsWith("googleadservices.com") ? vuota() : null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String h = String.valueOf(r.getUrl().getHost());
                if (h.equals(SITO) || h.endsWith("." + SITO) || !r.isForMainFrame()) return false;
                fuori(r.getUrl());
                return true;
            }

            @Override
            public void onPageFinished(WebView v, String u) {
                // le donazioni PayPal non sono ammesse nelle app del Play Store
                v.evaluateJavascript("(function(){var s=document.createElement('style');s.textContent='a[href*=\"paypal\"],form[action*=\"paypal\"],ins.adsbygoogle{display:none!important}';document.head.appendChild(s)})()", null);
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (!r.isForMainFrame()) return;
                sitoCaricato = false;
                v.loadDataWithBaseURL(null, "<meta name=viewport content='width=device-width'><p style='font:18px sans-serif;padding:32px 20px'>Il sito non risponde. Controlla la connessione e tocca di nuovo Sito.</p>", "text/html", "utf-8", null);
            }
        });
        sito.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback c) {
                if (!SITO.equals(Uri.parse(o).getHost()) && !("www." + SITO).equals(Uri.parse(o).getHost())) c.invoke(o, false, false);
                else if (posizione()) c.invoke(o, true, false);
                else {
                    geoCb = c;
                    geoOrigine = o;
                    chiediPosizione(2);
                }
            }
        });
        web.loadUrl("https://" + HOST + "/app.html");
        colora();
        PrezziJob.programma(this);
        new Thread(() -> {
            Dati.aggiorna(getApplicationContext());
            js("aggiorna()");
        }).start();
        arrivo(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        arrivo(i);
    }

    private void arrivo(Intent i) {
        if (i != null && i.getBooleanExtra("avvia", false)) {
            i.removeExtra("avvia");
            avvia();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        pagamenti.controlla();
        js("aggiorna()");
    }

    @Override
    protected void onDestroy() {
        pagamenti.chiudi();
        if (esempio != null) esempio.chiudi();
        web.destroy();
        sito.destroy();
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (scheda == 2 && sito.canGoBack()) sito.goBack();
        else if (scheda != 0) apri(0);
        else super.onBackPressed();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView nuova() {
        WebView w = new WebView(this);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        w.setBackgroundColor(getColor(R.color.sfondo));
        w.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        return w;
    }

    private static WebResourceResponse vuota() {
        return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
    }

    private void apri(int k) {
        scheda = k;
        sito.setVisibility(k == 2 ? View.VISIBLE : View.GONE);
        web.setVisibility(k == 2 ? View.GONE : View.VISIBLE);
        if (k == 2 && !sitoCaricato) {
            sitoCaricato = true;
            sito.loadUrl("https://" + SITO + "/");
        }
        if (k != 2) js("mostra('" + SCHEDE[k] + "')");
        colora();
    }

    private void colora() {
        for (int i = 0; i < 4; i++) {
            tasti[i].setTextColor(getColor(i == scheda ? R.color.scelto : R.color.testo));
            tasti[i].setTypeface(null, i == scheda ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            tasti[i].setSelected(i == scheda);
        }
    }

    private void js(String codice) {
        runOnUiThread(() -> {
            if (web != null) web.evaluateJavascript("window.pronta&&(" + codice + ")", null);
        });
    }

    private void fuori(Uri u) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Exception e) {
            Toast.makeText(this, "Non c'è un'app per aprire questo collegamento.", Toast.LENGTH_LONG).show();
        }
    }

    // ---- permessi

    private boolean ha(String p) {
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean posizione() {
        return ha(Manifest.permission.ACCESS_FINE_LOCATION);
    }

    private void chiediPosizione(int codice) {
        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, codice);
    }

    private void impostazioni() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    @Override
    public void onRequestPermissionsResult(int codice, String[] p, int[] esiti) {
        super.onRequestPermissionsResult(codice, p, esiti);
        if (codice == 2 && geoCb != null) {
            geoCb.invoke(geoOrigine, posizione(), false);
            geoCb = null;
        }
        if (codice == 1 && avviaDopo) {
            avviaDopo = false;
            if (posizione()) avvia();
            else Toast.makeText(this, "Senza la posizione precisa non posso dirti dove conviene.", Toast.LENGTH_LONG).show();
        }
        // Android non mostra più la domanda dopo due rifiuti: si va nelle impostazioni
        if (codice == 3 && p.length > 0 && esiti[0] != PackageManager.PERMISSION_GRANTED && !shouldShowRequestPermissionRationale(p[0])) impostazioni();
        js("aggiorna()");
    }

    private void avvia() {
        if (!Pagamenti.attivo(this)) {
            apri(0);
            return;
        }
        if (Dati.profilo(this).optString("alim").isEmpty()) return;
        if (!posizione()) {
            avviaDopo = true;
            chiediPosizione(1);
            return;
        }
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            Toast.makeText(this, "Accendi la posizione del telefono, poi tocca di nuovo Avvia.", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            return;
        }
        startForegroundService(new Intent(this, GuidaService.class));
        new Handler(Looper.getMainLooper()).postDelayed(() -> js("aggiorna()"), 600);
    }

    // ---- vicino a me

    private void trovaPosizione(java.util.function.Consumer<Location> esito) {
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        Handler h = new Handler(Looper.getMainLooper());
        Location ult = null;
        try {
            for (String p : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (ult == null || l.getTime() > ult.getTime())) ult = l;
            }
            if (ult != null && System.currentTimeMillis() - ult.getTime() < 120000) {
                esito.accept(ult);
                return;
            }
            final Location riserva = ult;
            final boolean[] fatto = {false};
            final LocationListener[] a = new LocationListener[1];
            a[0] = new LocationListener() {
                @Override
                public void onLocationChanged(Location l) {
                    chiudi(l);
                }

                void chiudi(Location l) {
                    if (fatto[0]) return;
                    fatto[0] = true;
                    lm.removeUpdates(a[0]);
                    esito.accept(l);
                }

                @Override
                public void onStatusChanged(String p, int s, Bundle b) {
                }

                @Override
                public void onProviderEnabled(String p) {
                }

                @Override
                public void onProviderDisabled(String p) {
                }
            };
            for (String p : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER})
                if (lm.isProviderEnabled(p)) lm.requestLocationUpdates(p, 0, 0, a[0], Looper.getMainLooper());
            h.postDelayed(() -> {
                if (fatto[0]) return;
                fatto[0] = true;
                lm.removeUpdates(a[0]);
                esito.accept(riserva);
            }, 15000);
        } catch (SecurityException | IllegalArgumentException e) {
            esito.accept(ult);
        }
    }

    private void vicini(boolean ricarica) {
        if (!posizione()) {
            js("vicini({errore:'permesso'})");
            return;
        }
        trovaPosizione(l -> new Thread(() -> {
            JSONObject o = new JSONObject();
            try {
                if (l == null) {
                    o.put("errore", "posizione");
                } else {
                    Dati.pref(this).edit().putFloat("zonaLa", (float) l.getLatitude()).putFloat("zonaLo", (float) l.getLongitude()).apply();
                    JSONObject p = Dati.profilo(this);
                    Guida.Scelte s = Dati.scelte(this);
                    JSONArray a = new JSONArray();
                    if (ricarica) {
                        for (Colonnine.Punto q : Dati.colonnine(this).vicine(l.getLatitude(), l.getLongitude(), Math.max(s.raggio, 15000), s.prese, 0)) {
                            if (a.length() >= 80) break;
                            a.put(new JSONObject().put("la", q.la).put("lo", q.lo).put("nome", q.nome()).put("dove", (q.via + (q.via.isEmpty() || q.citta.isEmpty() ? "" : ", ") + q.citta))
                                    .put("km", q.metri * 1.3 / 1000).put("kw", q.kw).put("prese", new JSONArray(q.prese)).put("posti", q.posti).put("orari", q.orari).put("gratis", q.gratis)
                                    .put("compatibile", q.compatibile).put("certa", q.presaCerta).put("rapida", q.rapida()));
                        }
                    } else {
                        Consigli k = Dati.aggiorna(this) ? Dati.consigli(this, Dati.carburante(p)) : null;
                        if (k == null) {
                            o.put("errore", "rete");
                        } else {
                            List<Consigli.Stazione> v = k.vicine(l.getLatitude(), l.getLongitude(), s.raggio);
                            double med = Consigli.mediano(v);
                            o.put("tipico", med);
                            for (Consigli.Stazione q : v) {
                                double km = Autostrade.dist(l.getLatitude(), l.getLongitude(), q.la, q.lo) * 1.3 / 1000;
                                a.put(new JSONObject().put("la", q.la).put("lo", q.lo).put("nome", q.nome).put("dove", q.comune).put("insegna", q.insegna).put("km", km).put("prezzo", q.prezzo)
                                        .put("servito", q.servito).put("dubbio", q.prezzo < med * 0.87).put("netto", s.litri * (med - q.prezzo) - km / s.kmLitro * q.prezzo));
                            }
                        }
                    }
                    o.put("lista", a);
                }
            } catch (Exception e) {
                try {
                    o.put("errore", "dati");
                } catch (Exception x) {
                    return;
                }
            }
            js("vicini(" + o.toString().replace("\u2028", " ").replace("\u2029", " ") + ")");
        }).start());
    }

    // ---- segnalazioni

    private void manda(String json) {
        new Thread(() -> {
            boolean ok = false;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL("https://" + SITO + "/api/feedback").openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                c.setInstanceFollowRedirects(false);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream o = c.getOutputStream()) {
                    o.write(json.getBytes(StandardCharsets.UTF_8));
                }
                ok = c.getResponseCode() == 201;
                c.disconnect();
            } catch (Exception e) {
                // si propone l'email
            }
            js("segnalato(" + ok + ")");
        }).start();
    }

    private class Ponte {
        @JavascriptInterface
        public String profilo() {
            return Dati.profilo(MainActivity.this).toString();
        }

        @JavascriptInterface
        public void salva(String json) {
            try {
                Dati.pref(MainActivity.this).edit().putString("profilo", new JSONObject(json).toString()).apply();
            } catch (Exception e) {
                // profilo non valido: si tiene quello di prima
            }
        }

        @JavascriptInterface
        public String stato() {
            try {
                MainActivity m = MainActivity.this;
                return new JSONObject().put("attivo", GuidaService.attivo).put("stato", GuidaService.stato).put("ultimo", GuidaService.ultimo)
                        .put("pro", Pagamenti.attivo(m)).put("prova", BuildConfig.PROVA).put("prezzo", pagamenti.prezzo).put("messaggio", pagamenti.messaggio)
                        .put("dataPrezzi", Dati.dataPrezzi(m)).put("versione", BuildConfig.VERSION_NAME).put("android", Build.VERSION.RELEASE).put("telefono", Build.MANUFACTURER + " " + Build.MODEL)
                        .put("posizione", posizione())
                        .put("sempre", Build.VERSION.SDK_INT < 29 || ha(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                        .put("bluetooth", Build.VERSION.SDK_INT < 31 || ha(Manifest.permission.BLUETOOTH_CONNECT))
                        .put("notifiche", Build.VERSION.SDK_INT < 33 || ha(Manifest.permission.POST_NOTIFICATIONS)).toString();
            } catch (Exception e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public void permesso(String nome) {
            runOnUiThread(() -> {
                if (nome.equals("posizione")) chiediPosizione(3);
                else if (nome.equals("sempre") && Build.VERSION.SDK_INT >= 29) requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 3);
                else if (nome.equals("bluetooth") && Build.VERSION.SDK_INT >= 31) requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 3);
                else if (nome.equals("notifiche") && Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 3);
            });
        }

        @JavascriptInterface
        @SuppressLint("MissingPermission")
        public String dispositivi() {
            JSONArray a = new JSONArray();
            try {
                BluetoothAdapter ad = ((BluetoothManager) getSystemService(BLUETOOTH_SERVICE)).getAdapter();
                if (ad != null) for (BluetoothDevice d : ad.getBondedDevices()) a.put(new JSONObject().put("id", d.getAddress()).put("nome", String.valueOf(d.getName())));
            } catch (Exception e) {
                // permesso mancante o Bluetooth assente
            }
            return a.toString();
        }

        @JavascriptInterface
        public void avvia() {
            runOnUiThread(MainActivity.this::avvia);
        }

        @JavascriptInterface
        public void ferma() {
            stopService(new Intent(MainActivity.this, GuidaService.class));
        }

        @JavascriptInterface
        public void esempio(String testo) {
            runOnUiThread(() -> {
                if (esempio == null) esempio = new Voce(MainActivity.this);
                esempio.parla(testo);
            });
        }

        @JavascriptInterface
        public void vicini(boolean ricarica) {
            runOnUiThread(() -> MainActivity.this.vicini(ricarica));
        }

        @JavascriptInterface
        public void naviga(double la, double lo, String nome) {
            runOnUiThread(() -> {
                try {
                    startActivity(GuidaService.naviga(la, lo, nome));
                } catch (Exception e) {
                    fuori(Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + la + "," + lo));
                }
            });
        }

        @JavascriptInterface
        public void segnala(String json) {
            manda(json);
        }

        @JavascriptInterface
        public void email(String testo) {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + POSTA + "?subject=" + Uri.encode("Segnalazione app Osserva Carburanti") + "&body=" + Uri.encode(testo)));
                try {
                    startActivity(i);
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "Scrivi a " + POSTA, Toast.LENGTH_LONG).show();
                }
            });
        }

        @JavascriptInterface
        public void abbona() {
            runOnUiThread(pagamenti::abbona);
        }

        @JavascriptInterface
        public void ripristina() {
            runOnUiThread(pagamenti::controlla);
        }

        @JavascriptInterface
        public void gestisci() {
            runOnUiThread(() -> fuori(Uri.parse("https://play.google.com/store/account/subscriptions?sku=" + Pagamenti.PRODOTTO + "&package=" + getPackageName())));
        }
    }
}

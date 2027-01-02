package com.prezzicarburante.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;

/** Segue il viaggio in sottofondo, mentre Google Maps o Waze restano aperti, e parla solo quando conviene. */
public class GuidaService extends Service implements LocationListener {
    static final String VIAGGIO = "viaggio", AVVISI = "avvisi";
    private static final int NOTIFICA = 42;
    static volatile boolean attivo, daBluetooth;
    static volatile String stato = "", ultimo = "";

    private HandlerThread thread;
    private Handler h;
    private Voce voce;
    private Guida guida;
    private LocationManager lm;
    private PowerManager.WakeLock wl;
    private Location ultima, primaFissa;
    private long fermoDal;

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    static void canali(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(VIAGGIO, "Guida attiva", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel a = new NotificationChannel(AVVISI, "Consigli e avvisi di prezzo", NotificationManager.IMPORTANCE_HIGH);
        a.setSound(null, null); // parla già la voce
        nm.createNotificationChannel(a);
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        if (i == null || "FERMA".equals(i.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if ("NO".equals(i.getAction())) { // rifiutato dalla notifica: non verrà riproposto
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(43);
            Conferma.chiudi();
            ultimo = "";
            if (!attivo) stopSelf();
            return START_NOT_STICKY;
        }
        if (i.getBooleanExtra("bluetooth", false)) daBluetooth = true;
        if (attivo) return START_NOT_STICKY;
        canali(this);
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICA, notifica("Cerco la posizione…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            else startForeground(NOTIFICA, notifica("Cerco la posizione…"));
        } catch (RuntimeException e) { // posizione non concessa, o avvio in sottofondo vietato
            AutoReceiver.invita(this);
            stopSelf();
            return START_NOT_STICKY;
        }
        attivo = true;
        qui = this;
        ultimo = "";
        stato = "Cerco la posizione…";
        fermoDal = SystemClock.elapsedRealtime();
        wl = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "osserva:guida");
        wl.acquire(10L * 3600 * 1000);
        voce = new Voce(this);
        thread = new HandlerThread("guida");
        thread.start();
        h = new Handler(thread.getLooper());
        h.post(this::prepara);
        return START_NOT_STICKY;
    }

    private void prepara() {
        try {
            Guida.Scelte s = Dati.scelte(this);
            String carb = Dati.carburante(Dati.profilo(this));
            Consigli k = null;
            if (!carb.isEmpty()) {
                if (!Dati.aggiorna(this) || (k = Dati.consigli(this, carb)) == null) {
                    mostra("Non riesco a scaricare i prezzi: riprovo tra un minuto.");
                    h.postDelayed(this::prepara, 60000);
                    return;
                }
            }
            guida = new Guida(Dati.rete(this), k, s.elettrica ? colonnine(k) : null, s, this::avviso);
        } catch (Exception e) {
            mostra("I dati dei prezzi non si leggono: riprovo tra un minuto.");
            h.postDelayed(this::prepara, 60000);
            return;
        }
        mostra("Guida attiva: parlo solo se conviene.");
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER})
            try {
                lm.requestLocationUpdates(p, p.equals(LocationManager.GPS_PROVIDER) ? 2000L : 10000L, 0f, this, thread.getLooper());
            } catch (SecurityException | IllegalArgumentException e) {
                // provider assente o permesso negato
            }
    }

    /** Se le colonnine non si scaricano, un'auto con due alimentazioni parte lo stesso con i distributori. */
    private Colonnine colonnine(Consigli k) throws java.io.IOException {
        try {
            return Dati.colonnine(this);
        } catch (java.io.IOException e) {
            if (k == null) throw e;
            return null;
        }
    }

    @Override
    public void onLocationChanged(Location l) {
        if (guida == null) return;
        boolean gps = LocationManager.GPS_PROVIDER.equals(l.getProvider());
        if (!gps && ultima != null) return; // la rete serve solo finché il GPS non è pronto
        long ora = SystemClock.elapsedRealtime();
        double v = l.hasSpeed() ? l.getSpeed() : 0;
        double rotta = l.hasBearing() && v > 2 ? l.getBearing() : -1;
        if (gps && ultima != null && (v < 0.5 || rotta < 0)) { // alcuni telefoni non danno velocità o direzione: si ricavano dallo spostamento
            double dt = (l.getElapsedRealtimeNanos() - ultima.getElapsedRealtimeNanos()) / 1e9, d = ultima.distanceTo(l);
            if (dt > 0.5 && dt < 15 && d > 15 && d / dt < 70) {
                v = d / dt;
                rotta = (ultima.bearingTo(l) + 360) % 360;
            }
        }
        if (gps) ultima = l;
        if (primaFissa == null || v > 3 || l.distanceTo(primaFissa) > 200) {
            primaFissa = l;
            fermoDal = ora;
        } else if (!daBluetooth && ora - fermoDal > 45 * 60000L) {
            stopSelf(); // auto ferma da 45 minuti: si spegne per non consumare batteria
            return;
        }
        boolean prima = guida.inAutostrada;
        guida.posizione(ora, l.getLatitude(), l.getLongitude(), v, rotta, l.hasAccuracy() ? l.getAccuracy() : 50);
        if (guida.inAutostrada != prima || stato.startsWith("Guida attiva"))
            mostra(guida.inAutostrada ? "In autostrada " + guida.sigla + ": controllo le uscite." : "Controllo i prezzi intorno a te.");
    }

    static final String SALUTO = "Ti porto al distributore. Dopo il pieno ricordati di reimpostare la tua meta.";
    private static GuidaService qui;

    private void avviso(String titolo, String testo, double la, double lo, String nome, boolean chiedi) {
        String tutto = chiedi ? testo + " Vuoi andarci?" : testo;
        ultimo = testo;
        Notification.Builder b = new Notification.Builder(this, AVVISI).setSmallIcon(R.drawable.ic_goccia).setContentTitle(titolo).setContentText(tutto)
                .setStyle(new Notification.BigTextStyle().bigText(tutto)).setAutoCancel(true).setTimeoutAfter((chiedi ? 10 : 30) * 60000L);
        if (la != 0) {
            Intent si = Conferma.apri(this, titolo, la, lo, nome).putExtra("si", true);
            PendingIntent ps = PendingIntent.getActivity(this, 101, si, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            b.addAction(new Notification.Action.Builder(null, chiedi ? "Sì, portami" : "Portami lì", ps).build());
            if (chiedi) b.addAction(new Notification.Action.Builder(null, "No", PendingIntent.getService(this, 102, new Intent(this, GuidaService.class).setAction("NO"), PendingIntent.FLAG_IMMUTABLE)).build());
        }
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(43, b.build());
        voce.parla(tutto, chiedi ? Conferma::domandaFinita : null);
        if (chiedi && (Settings.canDrawOverlays(this) || MainActivity.davanti))
            try { // con il permesso "sopra le altre app" la domanda compare anche sopra il navigatore
                startActivity(Conferma.apri(this, titolo, la, lo, nome));
            } catch (RuntimeException e) {
                // restano i pulsanti della notifica
            }
    }

    /** Da Conferma. Restituisce true se la voce sta parlando e avviserà quando ha finito. */
    static boolean risposta(Context c, boolean si) {
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        nm.cancel(43);
        GuidaService g = qui;
        if (!si) {
            ultimo = "";
            return false;
        }
        nm.notify(43, new Notification.Builder(c, AVVISI).setSmallIcon(R.drawable.ic_goccia).setContentTitle("Dopo il pieno reimposta la tua meta")
                .setContentText("Il navigatore ora va al distributore.").setAutoCancel(true).setTimeoutAfter(2 * 3600000L).build());
        if (g == null || g.h == null || g.voce == null) return false;
        ultimo = SALUTO;
        g.h.post(() -> {
            if (g.guida != null) g.guida.accettata(SystemClock.elapsedRealtime());
        });
        g.voce.parla(SALUTO, Conferma::salutoFinito);
        return true;
    }

    /** Apre il navigatore scelto, con la strada già avviata; se manca, quello che c'è. */
    static void parti(Context c, double la, double lo, String nome) {
        String m = la + "," + lo;
        boolean waze = Dati.profilo(c).optString("navigatore", "maps").equals("waze");
        Intent[] prove = {
                new Intent(Intent.ACTION_VIEW, Uri.parse(waze ? "waze://?ll=" + m + "&navigate=yes" : "google.navigation:q=" + m)).setPackage(waze ? "com.waze" : "com.google.android.apps.maps"),
                naviga(la, lo, nome), new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + m))};
        for (Intent i : prove)
            try {
                c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            } catch (RuntimeException e) {
                // quel navigatore non c'è: si prova il prossimo
            }
    }

    /** Mostra il punto sulla mappa che usi di solito. */
    static Intent naviga(double la, double lo, String nome) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + la + "," + lo + "?q=" + la + "," + lo + "(" + Uri.encode(nome) + ")")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private void mostra(String t) {
        stato = t;
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFICA, notifica(t));
    }

    private Notification notifica(String t) {
        PendingIntent apri = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent ferma = PendingIntent.getService(this, 1, new Intent(this, GuidaService.class).setAction("FERMA"), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, VIAGGIO).setSmallIcon(R.drawable.ic_goccia).setContentTitle("Esci e risparmia").setContentText(t)
                .setContentIntent(apri).setOngoing(true).addAction(new Notification.Action.Builder(null, "Ferma", ferma).build()).build();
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

    @Override
    public void onDestroy() {
        qui = null;
        Conferma.chiudi();
        if (lm != null) lm.removeUpdates(this);
        if (h != null) h.removeCallbacksAndMessages(null);
        if (thread != null) thread.quitSafely();
        if (voce != null) voce.chiudi();
        if (wl != null && wl.isHeld()) wl.release();
        attivo = false;
        daBluetooth = false;
        stato = "";
        super.onDestroy();
    }
}

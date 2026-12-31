package com.prezzicarburante.app;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONObject;

/** Una volta al giorno: scarica i prezzi e avvisa se in zona si scende sotto la soglia scelta. */
public class PrezziJob extends JobService {
    static void programma(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js.getPendingJob(1) == null)
            js.schedule(new JobInfo.Builder(1, new ComponentName(c, PrezziJob.class)).setPeriodic(12 * 3600000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        new Thread(() -> {
            try {
                controlla(getApplicationContext());
            } catch (Exception e) {
                // si riprova al prossimo giro
            }
            jobFinished(p, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        return true;
    }

    private static void controlla(Context c) throws Exception {
        JSONObject pr = Dati.profilo(c);
        double soglia = pr.optDouble("prezzoSotto", 0);
        String carb = Dati.carburante(pr);
        SharedPreferences sp = Dati.pref(c);
        if (soglia <= 0 || carb.isEmpty() || !sp.contains("zonaLa") || !Dati.aggiorna(c)) return;
        Consigli k = Dati.consigli(c, carb);
        if (k == null) return;
        Consigli.Stazione best = null;
        java.util.List<Consigli.Stazione> l = k.vicine(sp.getFloat("zonaLa", 0), sp.getFloat("zonaLo", 0), pr.optDouble("raggio", 8) * 1000);
        double med = Consigli.mediano(l);
        for (Consigli.Stazione s : l) if (s.prezzo > med * 0.87 && s.prezzo <= soglia && (best == null || s.prezzo < best.prezzo)) best = s;
        String chiave = best == null ? "" : best.la + "," + best.lo + "," + best.prezzo;
        if (best != null && !chiave.equals(sp.getString("avvisato", ""))) {
            GuidaService.canali(c);
            PendingIntent pi = PendingIntent.getActivity(c, 8, GuidaService.naviga(best.la, best.lo, Consigli.luogo(best)), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            String t = Consigli.luogo(best) + ": " + Consigli.prezzo(best.prezzo) + " al litro. Tocca per la strada.";
            ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).notify(45, new Notification.Builder(c, GuidaService.AVVISI).setSmallIcon(R.drawable.ic_goccia)
                    .setContentTitle("Prezzo sotto la tua soglia").setContentText(t).setStyle(new Notification.BigTextStyle().bigText(t)).setContentIntent(pi).setAutoCancel(true).build());
        }
        sp.edit().putString("avvisato", chiave).apply();
    }
}

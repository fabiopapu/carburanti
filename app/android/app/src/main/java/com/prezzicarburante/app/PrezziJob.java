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
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

/** Due volte al giorno: gli avvisi scelti nel sito (soglia per regione, grandi variazioni, notizie), mandati dal telefono. */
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

    /** Subito dopo aver acceso un avviso: segna il punto di partenza. */
    static void adesso(Context c) {
        Context a = c.getApplicationContext();
        new Thread(() -> {
            try {
                controlla(a);
            } catch (Exception e) {
                // ci pensa il controllo periodico
            }
        }).start();
    }

    private static synchronized void controlla(Context c) throws Exception {
        SharedPreferences sp = Dati.pref(c);
        JSONObject a = new JSONObject(sp.getString("avvisi", "{}"));
        if (a.length() == 0 || !Dati.aggiorna(c)) return;
        JSONObject regioni = Dati.prezzi(c).optJSONObject("regioni"), s = a.optJSONObject("soglia");
        if (s != null && regioni != null) {
            JSONObject r = regioni.optJSONObject(s.optString("regione"));
            String carb = s.optString("carburante");
            double p = r == null ? 0 : r.optDouble(carb, 0);
            boolean sotto = p > 0 && p < s.optDouble("prezzo", 0);
            // un solo avviso quando scende sotto; il prossimo dopo che è risalito
            if (sotto && !sp.getBoolean("sotto", false))
                avvisa(c, 45, "Prezzo sotto la tua soglia", (carb.equals("gpl") ? "GPL" : Dati.maiuscole(carb)) + " in " + s.optString("regione") + ": " + String.format(Locale.ITALIAN, "%.3f", p) + " euro di media.", null);
            if (p > 0) sp.edit().putBoolean("sotto", sotto).apply();
        }
        if (a.has("variazioni") && regioni != null) {
            JSONObject base = new JSONObject(sp.getString("base", "{}")), ora = new JSONObject();
            StringBuilder t = new StringBuilder();
            for (String carb : new String[]{"benzina", "gasolio", "gpl", "metano"}) {
                double somma = 0;
                int n = 0;
                for (Iterator<String> i = regioni.keys(); i.hasNext(); ) {
                    double v = regioni.getJSONObject(i.next()).optDouble(carb, 0);
                    if (v > 0) {
                        somma += v;
                        n++;
                    }
                }
                if (n == 0) continue;
                double m = somma / n, b = base.optDouble(carb, m);
                if (Math.abs(m / b - 1) > 0.15) {
                    t.append(Dati.maiuscole(carb)).append(m > b ? " +" : " ").append(Math.round((m / b - 1) * 100)).append("%. ");
                    b = m;
                }
                ora.put(carb, b);
            }
            if (t.length() > 0) avvisa(c, 46, "Grande variazione dei prezzi", t.toString().trim(), null);
            sp.edit().putString("base", ora.toString()).apply();
        }
        if (a.has("notizie")) {
            JSONArray l = Dati.leggi(c, "notizie").optJSONArray("notizie");
            Set<String> viste = sp.getStringSet("viste", null), tutte = new HashSet<>();
            JSONObject nuova = null;
            for (int i = 0; l != null && i < l.length(); i++) {
                JSONObject x = l.getJSONObject(i);
                tutte.add(x.optString("titolo"));
                if (viste != null && !viste.contains(x.optString("titolo")) && nuova == null) nuova = x;
            }
            if (nuova != null) avvisa(c, 47, nuova.optString("fonte", "Notizia sui carburanti"), nuova.optString("titolo"), nuova.optString("link"));
            if (!tutte.isEmpty()) sp.edit().putStringSet("viste", tutte).apply();
        }
    }

    private static void avvisa(Context c, int id, String titolo, String testo, String link) {
        GuidaService.canali(c);
        Intent i = link != null && link.startsWith("https://") ? new Intent(Intent.ACTION_VIEW, Uri.parse(link)) : new Intent(c, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(c, id, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).notify(id, new Notification.Builder(c, GuidaService.AVVISI).setSmallIcon(R.drawable.ic_goccia)
                .setContentTitle(titolo).setContentText(testo).setStyle(new Notification.BigTextStyle().bigText(testo)).setContentIntent(pi).setAutoCancel(true).build());
    }
}

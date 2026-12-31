package com.prezzicarburante.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Prezzi e colonnine del sito, rete autostradale e profilo dell'auto. Profilo e posizione restano sul telefono. */
final class Dati {
    private static final String BASE = "https://prezzicarburante.com/api/";
    private static Autostrade rete;
    private static Colonnine colonnine;
    private static Consigli consigli;
    private static String consigliPer = "";

    static SharedPreferences pref(Context c) {
        return c.getSharedPreferences("osserva", Context.MODE_PRIVATE);
    }

    static JSONObject profilo(Context c) {
        try {
            return new JSONObject(pref(c).getString("profilo", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    // ---- carburante dell'auto

    static boolean elettrica(JSONObject p) {
        String a = p.optString("alim");
        return a.equals("elettrica") || a.equals("plugin");
    }

    /** Nome del carburante nei dati MIMIT; vuoto per la sola elettrica. */
    static String carburante(JSONObject p) {
        switch (p.optString("alim")) {
            case "elettrica": return "";
            case "gasolio": case "ibrida_gasolio": return "gasolio";
            case "gpl": return "gpl";
            case "metano": return "metano";
            default: return "benzina";
        }
    }

    static String articolo(String carb) {
        switch (carb) {
            case "gasolio": return "il gasolio";
            case "gpl": return "il GPL";
            case "metano": return "il metano";
            case "benzina": return "la benzina";
            default: return "";
        }
    }

    static Guida.Scelte scelte(Context c) {
        JSONObject p = profilo(c);
        Guida.Scelte s = new Guida.Scelte();
        String carb = carburante(p);
        s.carburante = articolo(carb);
        s.elettrica = elettrica(p);
        s.prese = p.optString("prese", "Type 2,CCS2");
        s.kwMin = p.optInt("kwMin", 0);
        s.litri = Math.max(1, p.optDouble("litri", 40));
        s.kmLitro = Math.max(1, p.optDouble("kmLitro", 15));
        s.soglia = p.optDouble("soglia", 2);
        s.raggio = p.optDouble("raggio", 8) * 1000;
        s.allaPartenza = p.optBoolean("allaPartenza", true);
        s.strade = p.optBoolean("strade", true);
        s.autostrada = p.optBoolean("autostrada", true);
        s.prezzoAuto = prezzoAutostrada(c, carb);
        return s;
    }

    // ---- scaricamento

    /** Scarica i prezzi se quelli sul telefono hanno più di 3 ore. Da chiamare fuori dal thread dell'interfaccia. */
    static synchronized boolean aggiorna(Context c) {
        SharedPreferences sp = pref(c);
        File f = new File(c.getFilesDir(), "impianti.json");
        if (f.isFile() && System.currentTimeMillis() - sp.getLong("scaricato", 0) < 3 * 3600000L) return true;
        try {
            scarica(BASE + "prezzi", new File(c.getFilesDir(), "prezzi.json"), 200);
            if (scarica(BASE + "impianti", f, 1000000)) consigliPer = "";
            if (elettrica(profilo(c)) && scarica(BASE + "colonnine", new File(c.getFilesDir(), "colonnine.json"), 100000)) colonnine = null;
            sp.edit().putLong("scaricato", System.currentTimeMillis()).apply();
        } catch (Exception e) {
            // senza rete si usano gli ultimi prezzi scaricati
        }
        return f.isFile();
    }

    private static boolean scarica(String url, File dest, long minimo) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(60000);
        try {
            if (h.getResponseCode() != 200) throw new IOException("risposta " + h.getResponseCode());
            File tmp = new File(dest.getPath() + ".tmp");
            long n = 0;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] b = new byte[32768];
                int r;
                while ((r = in.read(b)) > 0) {
                    out.write(b, 0, r);
                    n += r;
                }
            }
            if (n < minimo) {
                tmp.delete();
                throw new IOException("file troppo corto");
            }
            return tmp.renameTo(dest);
        } finally {
            h.disconnect();
        }
    }

    // ---- lettura

    private static BufferedReader testo(InputStream in) {
        return new BufferedReader(new InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
    }

    static synchronized Autostrade rete(Context c) throws IOException {
        if (rete == null) try (BufferedReader r = testo(c.getAssets().open("autostrade.txt"))) {
            rete = new Autostrade(r);
        }
        return rete;
    }

    /** Le stesse colonnine della mappa del sito. */
    static synchronized Colonnine colonnine(Context c) throws IOException {
        File f = new File(c.getFilesDir(), "colonnine.json");
        if (!f.isFile()) scarica(BASE + "colonnine", f, 100000);
        if (colonnine != null) return colonnine;
        List<Colonnine.Punto> l = new ArrayList<>();
        try (JsonReader j = new JsonReader(testo(new FileInputStream(f)))) {
            j.beginObject();
            while (j.hasNext()) {
                if (!j.nextName().equals("colonnine")) {
                    j.skipValue();
                    continue;
                }
                j.beginArray();
                while (j.hasNext()) {
                    Colonnine.Punto p = new Colonnine.Punto();
                    j.beginObject();
                    while (j.hasNext()) {
                        String k = j.nextName();
                        if (j.peek() == JsonToken.NULL) j.skipValue();
                        else if (k.equals("la")) p.la = j.nextDouble();
                        else if (k.equals("lo")) p.lo = j.nextDouble();
                        else if (k.equals("kw")) p.kw = (int) Math.round(j.nextDouble());
                        else if (k.equals("o")) p.gestore = j.nextString().trim();
                        else if (k.equals("pl")) {
                            j.beginArray();
                            while (j.hasNext()) p.prese.add(j.nextString());
                            j.endArray();
                        } else j.skipValue();
                    }
                    j.endObject();
                    l.add(p);
                }
                j.endArray();
            }
            j.endObject();
        } catch (IllegalStateException | NumberFormatException e) {
            f.delete();
            throw new IOException(e);
        }
        return colonnine = new Colonnine(l);
    }

    /** null se i prezzi non sono mai stati scaricati. */
    static synchronized Consigli consigli(Context c, String carb) throws IOException {
        File f = new File(c.getFilesDir(), "impianti.json");
        if (!f.isFile()) return null;
        if (consigli != null && consigliPer.equals(carb)) return consigli;
        List<Consigli.Stazione> l = new ArrayList<>();
        try (JsonReader j = new JsonReader(testo(new FileInputStream(f)))) {
            j.beginObject();
            while (!j.nextName().equals("impianti")) j.skipValue();
            j.beginArray();
            while (j.hasNext()) {
                Consigli.Stazione s = new Consigli.Stazione();
                String marca = "", nome = "";
                int self = -1;
                s.comune = "";
                j.beginObject();
                while (j.hasNext()) {
                    switch (j.nextName()) {
                        case "la": s.la = j.nextDouble(); break;
                        case "lo": s.lo = j.nextDouble(); break;
                        case "c": s.comune = maiuscole(j.nextString()); break;
                        case "b": marca = j.nextString().trim(); break;
                        case "s": nome = j.nextString().trim(); break;
                        case "pz":
                            j.beginObject();
                            while (j.hasNext()) {
                                if (j.nextName().equals(carb)) s.prezzo = j.nextDouble();
                                else j.skipValue();
                            }
                            j.endObject();
                            break;
                        case "sf":
                            j.beginObject();
                            while (j.hasNext()) {
                                if (j.nextName().equals(carb)) self = j.nextInt();
                                else j.skipValue();
                            }
                            j.endObject();
                            break;
                        default: j.skipValue();
                    }
                }
                j.endObject();
                if (s.prezzo <= 0) continue;
                s.nome = marca.isEmpty() ? nome : marca;
                s.insegna = nome.replaceAll("\\s+", " ");
                s.servito = self == 0;
                l.add(s);
            }
            j.endArray();
        } catch (IllegalStateException | NumberFormatException e) {
            f.delete();
            pref(c).edit().remove("scaricato").apply();
            throw new IOException(e);
        }
        consigli = new Consigli(rete(c), l);
        consigliPer = carb;
        return consigli;
    }

    static String maiuscole(String s) {
        StringBuilder b = new StringBuilder();
        boolean su = true;
        for (char x : s.toLowerCase(Locale.ITALIAN).toCharArray()) {
            b.append(su ? Character.toUpperCase(x) : x);
            su = !Character.isLetter(x);
        }
        return b.toString();
    }

    private static JSONObject json(File f) throws Exception {
        try (BufferedReader r = testo(new FileInputStream(f))) {
            StringBuilder b = new StringBuilder();
            String s;
            while ((s = r.readLine()) != null) b.append(s);
            return new JSONObject(b.toString());
        }
    }

    /** Contenuto di /api/prezzi, lo stesso che mostra il sito. */
    static JSONObject prezzi(Context c) {
        try {
            return json(new File(c.getFilesDir(), "prezzi.json"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    static JSONObject leggi(Context c, String url) throws Exception {
        File f = new File(c.getCacheDir(), "r.json");
        scarica(BASE + url, f, 2);
        return json(f);
    }

    /** Prezzo medio in autostrada; se manca, valori del 31/12/2026. */
    static double prezzoAutostrada(Context c, String carb) {
        JSONObject a = prezzi(c).optJSONObject("autostrade");
        double v = a == null ? 0 : a.optDouble(carb, 0);
        if (v > 0) return v;
        return carb.equals("gasolio") ? 2.157 : carb.equals("gpl") ? 0.933 : carb.equals("metano") ? 2.152 : 1.910;
    }

    static String dataPrezzi(Context c) {
        return prezzi(c).optString("dataAggiornamento", "");
    }
}

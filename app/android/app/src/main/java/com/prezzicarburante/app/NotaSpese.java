package com.prezzicarburante.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;

/** Riepilogo dei rifornimenti di un mese in PDF, formato A4. */
final class NotaSpese {
    private static final int[] X = {40, 105, 270, 335, 405, 485};

    static void scrivi(JSONArray spese, String mese, OutputStream out) throws IOException {
        PdfDocument d = new PdfDocument();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        PdfDocument.Page pag = null;
        Canvas c = null;
        int y = 0, n = 0;
        double tot = 0;
        for (int i = 0; i < spese.length(); i++) {
            JSONObject s = spese.optJSONObject(i);
            if (s == null || !s.optString("data").startsWith(mese)) continue;
            if (pag == null || y > 760) {
                if (pag != null) d.finishPage(pag);
                pag = d.startPage(new PdfDocument.PageInfo.Builder(595, 842, ++n).create());
                c = pag.getCanvas();
                testa(c, p, mese);
                y = 135;
            }
            double e = s.optDouble("euro", 0), q = s.optDouble("q", 0), km = s.optDouble("km", 0);
            tot += e;
            String[] v = {data(s.optString("data")), taglia(s.optString("dove"), p, 155), q > 0 ? num(q, 2) + " " + s.optString("unita") : "", km > 0 ? num(km, 0) : "", s.optString("targa"), num(e, 2) + " €"};
            for (int k = 0; k < v.length; k++) c.drawText(v[k], X[k], y, p);
            y += 20;
        }
        if (pag == null) throw new IOException("nessuna spesa");
        p.setTypeface(Typeface.DEFAULT_BOLD);
        c.drawText("Totale", X[4], y + 14, p);
        c.drawText(num(tot, 2) + " €", X[5], y + 14, p);
        p.setTypeface(Typeface.DEFAULT);
        p.setTextSize(9);
        c.drawText("Riepilogo compilato a mano con Osserva Carburanti. Non è un documento fiscale e non sostituisce la fattura.", 40, 810, p);
        d.finishPage(pag);
        d.writeTo(out);
        d.close();
    }

    private static void testa(Canvas c, Paint p, String mese) {
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(18);
        c.drawText("Nota spese carburante " + mese.substring(5) + "/" + mese.substring(0, 4), 40, 60, p);
        p.setTextSize(11);
        String[] t = {"Data", "Distributore", "Quantità", "Km", "Targa", "Importo"};
        for (int k = 0; k < t.length; k++) c.drawText(t[k], X[k], 108, p);
        c.drawLine(40, 115, 555, 115, p);
        p.setTypeface(Typeface.DEFAULT);
    }

    private static String num(double v, int d) {
        return String.format(Locale.ITALIAN, "%,." + d + "f", v);
    }

    private static String data(String s) {
        String[] f = s.split("-");
        return f.length == 3 ? f[2] + "/" + f[1] + "/" + f[0] : s;
    }

    private static String taglia(String s, Paint p, float largo) {
        int k = p.breakText(s, true, largo, null);
        return k < s.length() ? s.substring(0, Math.max(0, k - 1)) + "…" : s;
    }
}

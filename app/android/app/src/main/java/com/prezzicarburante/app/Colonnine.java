package com.prezzicarburante.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** Punti di ricarica, gli stessi della mappa del sito. Dove i dati mancano lo si dice, non si inventa. */
final class Colonnine {
    static final class Punto {
        double la, lo, metri;
        String gestore = "";
        TreeSet<String> prese = new TreeSet<>();
        int kw;            // 0 = non indicata
        boolean compatibile, presaCerta;

        /** Potenza dichiarata oppure minima plausibile per il tipo di presa. */
        boolean rapida() {
            return kw >= 43 || (kw == 0 && (prese.contains("CCS2") || prese.contains("CHAdeMO")));
        }

        String nome() {
            return gestore.isEmpty() ? "Colonnina" : gestore;
        }
    }

    private final List<Punto> tutte = new ArrayList<>();

    Colonnine(List<Punto> l) {
        tutte.addAll(l);
    }

    /** Le più vicine, unendo i punti doppi nello stesso posto. */
    List<Punto> vicine(double la, double lo, double raggio, String presePerAuto, int kwMin) {
        List<Punto> out = new ArrayList<>();
        for (Punto t : tutte) {
            if (Math.abs(t.la - la) * 111195 > raggio) continue;
            double m = Autostrade.dist(la, lo, t.la, t.lo);
            if (m > raggio) continue;
            Punto doppio = null;
            for (Punto q : out)
                if (Autostrade.dist(q.la, q.lo, t.la, t.lo) < 35 && (q.gestore.isEmpty() || t.gestore.isEmpty() || q.gestore.equalsIgnoreCase(t.gestore))) doppio = q;
            if (doppio != null) {
                doppio.prese.addAll(t.prese);
                doppio.kw = Math.max(doppio.kw, t.kw);
                if (doppio.gestore.isEmpty()) doppio.gestore = t.gestore;
                continue;
            }
            Punto p = new Punto();
            p.la = t.la;
            p.lo = t.lo;
            p.metri = m;
            p.gestore = t.gestore;
            p.kw = t.kw;
            p.prese.addAll(t.prese);
            out.add(p);
        }
        for (Punto p : out) {
            p.presaCerta = !p.prese.isEmpty();
            boolean ok = !p.presaCerta;
            for (String x : p.prese) if (presePerAuto.contains(x)) ok = true;
            p.compatibile = ok && (kwMin <= 0 || p.kw >= kwMin || (kwMin <= 50 && p.rapida()));
        }
        Collections.sort(out, (a, b) -> Double.compare(a.metri, b.metri));
        return out;
    }

    static Punto prima(List<Punto> l, boolean rapida) {
        for (Punto p : l) if (p.compatibile && p.presaCerta && (!rapida || p.rapida())) return p;
        if (!rapida) for (Punto p : l) if (p.compatibile) return p;
        return null;
    }

    static String voce(Punto p) {
        return voce(p, "");
    }

    static String voce(Punto p, String da) {
        return p.nome() + ", a circa " + Consigli.km(p.metri * 1.3 / 1000) + da
                + (p.kw > 0 ? String.format(Locale.ITALIAN, ", %d kilowatt", p.kw) : p.rapida() ? ", ricarica rapida" : "")
                + (p.presaCerta ? "" : ". Il tipo di presa non è indicato, controllalo prima")
                + (p.gestore.toLowerCase(Locale.ITALIAN).contains("tesla") ? ". Se non hai una Tesla, controlla che sia aperta a tutti" : "");
    }
}

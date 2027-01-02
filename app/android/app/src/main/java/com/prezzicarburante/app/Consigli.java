package com.prezzicarburante.app;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Decide se conviene uscire: confronta il prezzo medio in autostrada con i distributori vicini alle prossime uscite. */
final class Consigli {
    static final class Stazione {
        double la, lo, prezzo;
        String nome, comune, insegna = "";
        boolean servito;

        String id() {
            return la + "," + lo;
        }
    }

    static final class Consiglio {
        String autostrada, uscita;
        double metriUscita, kmDopo, risparmio, prezzoAuto, litri;
        Stazione s;
    }

    static final double RAGGIO = 3000;      // distanza massima dal casello, in linea d'aria
    static final double GUARDA = 25000;     // quanto guardare avanti
    static final double PRESTO = 9000, TARDI = 2500; // si avvisa quando l'uscita è in questa fascia

    private static final double CELLA = 0.05;
    private final Autostrade rete;
    private final Map<Long, List<Stazione>> griglia = new HashMap<>();

    Consigli(Autostrade rete, List<Stazione> tutte) {
        this.rete = rete;
        for (Stazione s : tutte) {
            if (inAutostrada(s)) continue;
            long k = chiave((int) Math.floor(s.la / CELLA), (int) Math.floor(s.lo / CELLA));
            List<Stazione> l = griglia.get(k);
            if (l == null) griglia.put(k, l = new ArrayList<>());
            l.add(s);
        }
    }

    private static long chiave(int a, int b) {
        return ((long) a << 32) ^ (b & 0xffffffffL);
    }

    /** Le aree di servizio non vanno proposte: stanno a ridosso della carreggiata o lo dicono nel nome. */
    private boolean inAutostrada(Stazione s) {
        String n = (s.nome + " " + s.insegna).toLowerCase(Locale.ITALIAN);
        return n.contains("autostrad") || n.matches(".*\\ba\\s?\\d{1,2}\\b.*") || rete.trova(s.la, s.lo, -1, 110) != null;
    }

    static boolean areaServizio(String n) {
        return n.matches("(?i)(a\\.?d\\.?s\\b|area |autogrill|servizio).*");
    }

    /** Miglior consiglio possibile da qui, o null. */
    Consiglio migliore(Autostrade.Posto p, double prezzoAuto, double litri, double kmLitro) {
        return migliore(p, prezzoAuto, prezzoAuto, litri, kmLitro, java.util.Collections.<String>emptySet());
    }

    /** Come sopra, ma solo distributori che costano al massimo tetto e che non sono tra gli esclusi. */
    Consiglio migliore(Autostrade.Posto p, double prezzoAuto, double tetto, double litri, double kmLitro, java.util.Set<String> esclusi) {
        Consiglio best = null;
        for (Autostrade.Avanti a : rete.uscite(p, GUARDA)) {
            if (a.metri < TARDI || areaServizio(a.u.nome)) continue;
            for (double[] f : a.u.fuori) {
                int i0 = (int) Math.floor(f[0] / CELLA), j0 = (int) Math.floor(f[1] / CELLA);
                for (int i = i0 - 1; i <= i0 + 1; i++)
                    for (int j = j0 - 1; j <= j0 + 1; j++) {
                        List<Stazione> l = griglia.get(chiave(i, j));
                        if (l == null) continue;
                        for (Stazione s : l) {
                            if (s.prezzo > tetto || esclusi.contains(s.id())) continue;
                            if (s.prezzo < prezzoAuto * 0.85) continue; // troppo basso per essere vero: prezzo sbagliato
                            double aria = Autostrade.dist(f[0], f[1], s.la, s.lo);
                            if (aria > RAGGIO) continue;
                            double km = (f[2] + aria * 1.4) / 1000;     // strada stimata, solo andata
                            double r = litri * (prezzoAuto - s.prezzo) - 2 * km / kmLitro * s.prezzo;
                            if (best == null || r > best.risparmio) {
                                best = new Consiglio();
                                best.autostrada = a.c.sigla;
                                best.uscita = a.u.nome;
                                best.metriUscita = a.metri;
                                best.kmDopo = km;
                                best.risparmio = r;
                                best.prezzoAuto = prezzoAuto;
                                best.litri = litri;
                                best.s = s;
                            }
                        }
                    }
            }
        }
        return best;
    }

    /** Distributori fuori dall'autostrada entro raggio metri (in linea d'aria). */
    List<Stazione> vicine(double la, double lo, double raggio) {
        List<Stazione> out = new ArrayList<>();
        int di = (int) Math.ceil(raggio / 111195 / CELLA), dj = (int) Math.ceil(raggio / 111195 / Math.cos(Math.toRadians(la)) / CELLA);
        int i0 = (int) Math.floor(la / CELLA), j0 = (int) Math.floor(lo / CELLA);
        for (int i = i0 - di; i <= i0 + di; i++)
            for (int j = j0 - dj; j <= j0 + dj; j++) {
                List<Stazione> l = griglia.get(chiave(i, j));
                if (l != null) for (Stazione s : l) if (Autostrade.dist(la, lo, s.la, s.lo) <= raggio) out.add(s);
            }
        return out;
    }

    /** Prezzo a metà classifica della zona: è il termine di paragone sulle strade normali. */
    static double mediano(List<Stazione> l) {
        double[] v = new double[l.size()];
        for (int i = 0; i < v.length; i++) v[i] = l.get(i).prezzo;
        java.util.Arrays.sort(v);
        return v.length == 0 ? 0 : v[v.length / 2];
    }

    static String euro(double e) {
        long c = Math.round(e * 10) * 10;
        return c / 100 + " euro" + (c % 100 == 0 ? "" : " e " + c % 100);
    }

    static String prezzo(double e) {
        long c = Math.round(e * 100);
        return c < 100 ? c + " centesimi" : c / 100 + " euro" + (c % 100 == 0 ? "" : " e " + (c % 100 < 10 ? "0" : "") + c % 100);
    }

    static String luogo(Stazione s) {
        return s.nome + (s.comune.isEmpty() ? "" : ", " + s.comune);
    }

    static String km(double k) {
        if (k < 0.95) return (int) (Math.max(1, Math.round(k * 10)) * 100) + " metri";
        long r = Math.round(k);
        return r == 1 ? "un chilometro" : r + " chilometri";
    }

    /** "5 centesimi in meno al litro. Tolta la deviazione, circa 1 euro e 70 sul pieno" */
    static String meno(double differenza, double risparmio, boolean chili) {
        long c = Math.round(differenza * 100);
        return (c == 1 ? "un centesimo" : c + " centesimi") + " in meno al " + (chili ? "chilo" : "litro") + ". Tolta la deviazione, circa " + euro(risparmio) + " sul pieno";
    }

    static String voce(Consiglio c, String carburante, double differenza) {
        return "Tra " + km(c.metriUscita / 1000) + ", uscita " + c.uscita.replace(" - ", ", ") + ". "
                + "Dopo circa " + km(c.kmDopo) + " trovi " + carburante + " da " + c.s.nome + " a " + prezzo(c.s.prezzo)
                + (c.s.servito ? ", servito" : "") + ": " + meno(differenza, c.risparmio, carburante.contains("metano")) + ".";
    }
}

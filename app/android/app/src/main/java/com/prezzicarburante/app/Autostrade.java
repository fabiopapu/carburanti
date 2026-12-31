package com.prezzicarburante.app;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Rete autostradale (dati OpenStreetMap): riconosce la carreggiata e trova le uscite che ti aspettano. Niente Android qui dentro. */
final class Autostrade {
    static final class Uscita {
        int punto;            // indice del punto nella carreggiata
        String nome;
        double[][] fuori;     // lat, lon, metri di rampa fino alla strada normale
    }

    static final class Catena {
        String inizio, fine, sigla, nome;
        double[] la, lo, prog; // prog = metri dall'inizio
        List<Uscita> uscite = new ArrayList<>();
    }

    static final class Posto {
        Catena c;
        double metri;         // progressiva sulla carreggiata
        double scarto;        // distanza dalla carreggiata
    }

    static final class Avanti {
        Uscita u;
        Catena c;
        double metri;         // quanto manca
    }

    private static final double CELLA = 0.02;
    final List<Catena> catene = new ArrayList<>();
    private final Map<String, List<Catena>> partenze = new HashMap<>();
    private final Map<Long, List<int[]>> griglia = new HashMap<>();

    Autostrade(BufferedReader r) throws java.io.IOException {
        String riga;
        Catena c = null;
        while ((riga = r.readLine()) != null) {
            if (riga.startsWith("A\t")) {
                String[] f = riga.split("\t", -1);
                c = new Catena();
                c.inizio = f[1];
                c.fine = f[2];
                c.sigla = f[3];
                c.nome = f[4];
                String[] p = f[5].split(" ");
                c.la = new double[p.length];
                c.lo = new double[p.length];
                c.prog = new double[p.length];
                long a = 0, b = 0;
                for (int i = 0; i < p.length; i++) {
                    int v = p[i].indexOf(',');
                    a += Long.parseLong(p[i].substring(0, v));
                    b += Long.parseLong(p[i].substring(v + 1));
                    c.la[i] = a / 1e5;
                    c.lo[i] = b / 1e5;
                    if (i > 0) c.prog[i] = c.prog[i - 1] + dist(c.la[i - 1], c.lo[i - 1], c.la[i], c.lo[i]);
                }
                int id = catene.size();
                catene.add(c);
                List<Catena> l = partenze.get(c.inizio);
                if (l == null) partenze.put(c.inizio, l = new ArrayList<>());
                l.add(c);
                for (int i = 1; i < p.length; i++) metti(id, i, c);
            } else if (riga.startsWith("U\t") && c != null) {
                String[] f = riga.split("\t", -1);
                Uscita u = new Uscita();
                u.punto = Integer.parseInt(f[1]);
                u.nome = f[2];
                u.fuori = new double[f.length - 4][];
                for (int i = 4; i < f.length; i++) {
                    String[] q = f[i].split(",");
                    u.fuori[i - 4] = new double[]{Double.parseDouble(q[0]), Double.parseDouble(q[1]), Double.parseDouble(q[2])};
                }
                c.uscite.add(u);
            }
        }
    }

    private static long chiave(int a, int b) {
        return ((long) a << 32) ^ (b & 0xffffffffL);
    }

    private void metti(int id, int i, Catena c) {
        int a0 = (int) Math.floor(Math.min(c.la[i - 1], c.la[i]) / CELLA), a1 = (int) Math.floor(Math.max(c.la[i - 1], c.la[i]) / CELLA);
        int b0 = (int) Math.floor(Math.min(c.lo[i - 1], c.lo[i]) / CELLA), b1 = (int) Math.floor(Math.max(c.lo[i - 1], c.lo[i]) / CELLA);
        for (int a = a0; a <= a1; a++)
            for (int b = b0; b <= b1; b++) {
                List<int[]> l = griglia.get(chiave(a, b));
                if (l == null) griglia.put(chiave(a, b), l = new ArrayList<>());
                l.add(new int[]{id, i});
            }
    }

    static double dist(double a, double b, double c, double d) {
        double k = Math.cos(Math.toRadians((a + c) / 2));
        return Math.hypot(a - c, (b - d) * k) * 111195;
    }

    static double rotta(double a, double b, double c, double d) {
        double k = Math.cos(Math.toRadians((a + c) / 2));
        return (Math.toDegrees(Math.atan2((d - b) * k, c - a)) + 360) % 360;
    }

    static double angolo(double a, double b) {
        double d = Math.abs(a - b) % 360;
        return d > 180 ? 360 - d : d;
    }

    /** Carreggiata più vicina entro max metri; con rotta >= 0 deve anche andare nella stessa direzione. */
    Posto trova(double la, double lo, double rotta, double max) {
        Posto best = null;
        int a = (int) Math.floor(la / CELLA), b = (int) Math.floor(lo / CELLA);
        double k = Math.cos(Math.toRadians(la));
        for (int i = a - 1; i <= a + 1; i++)
            for (int j = b - 1; j <= b + 1; j++) {
                List<int[]> l = griglia.get(chiave(i, j));
                if (l == null) continue;
                for (int[] s : l) {
                    Catena c = catene.get(s[0]);
                    int n = s[1];
                    double ax = (c.lo[n - 1] - lo) * k * 111195, ay = (c.la[n - 1] - la) * 111195;
                    double bx = (c.lo[n] - lo) * k * 111195, by = (c.la[n] - la) * 111195;
                    double dx = bx - ax, dy = by - ay, q = dx * dx + dy * dy;
                    double t = q == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / q));
                    double d = Math.hypot(ax + t * dx, ay + t * dy);
                    if (d > max || (best != null && d >= best.scarto)) continue;
                    if (rotta >= 0 && angolo(rotta, rotta(c.la[n - 1], c.lo[n - 1], c.la[n], c.lo[n])) > 35) continue;
                    if (best == null) best = new Posto();
                    best.c = c;
                    best.metri = c.prog[n - 1] + t * (c.prog[n] - c.prog[n - 1]);
                    best.scarto = d;
                }
            }
        return best;
    }

    /** Uscite davanti a te, in ordine, seguendo la stessa autostrada (ai bivi: stessa sigla, poi la più dritta). */
    List<Avanti> uscite(Posto p, double max) {
        List<Avanti> out = new ArrayList<>();
        Catena c = p.c;
        double base = -p.metri;
        for (int giro = 0; giro < 60 && c != null; giro++) {
            for (Uscita u : c.uscite) {
                double m = base + c.prog[u.punto];
                if (m <= 0) continue;
                if (m > max) return out;
                Avanti x = new Avanti();
                x.u = u;
                x.c = c;
                x.metri = m;
                out.add(x);
            }
            int n = c.la.length - 1;
            base += c.prog[n];
            if (base > max) break;
            List<Catena> l = partenze.get(c.fine);
            Catena scelta = null;
            double min = 1e9, r0 = rotta(c.la[n - 1], c.lo[n - 1], c.la[n], c.lo[n]);
            if (l != null) for (Catena s : l) {
                double g = angolo(r0, rotta(s.la[0], s.lo[0], s.la[1], s.lo[1])) + (s.sigla.equals(c.sigla) ? 0 : 90);
                if (g < min) {
                    min = g;
                    scelta = s;
                }
            }
            c = scelta;
        }
        return out;
    }
}

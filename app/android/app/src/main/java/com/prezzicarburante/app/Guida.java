package com.prezzicarburante.app;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Segue le posizioni una dopo l'altra e decide quando parlare:
 *  - appena parti, il posto più conveniente vicino a te;
 *  - sulle strade normali, un distributore davanti a te che fa risparmiare davvero;
 *  - in autostrada, l'uscita che conviene.
 * Niente Android qui dentro, così si può provare anche fuori dal telefono.
 */
final class Guida {
    interface Voce {
        void avviso(String titolo, String testo, double la, double lo, String nome);
    }

    static final class Scelte {
        String carburante = "";          // "il gasolio", "la benzina"...; vuoto = solo elettrica
        boolean elettrica;
        String prese = "Tipo 2,CCS2";
        int kwMin = 0;
        double prezzoAuto, litri = 40, kmLitro = 15, soglia = 2, raggio = 8000;
        boolean allaPartenza = true, strade = true, autostrada = true;
    }

    private static final long PAUSA_AUTOSTRADA = 40 * 60000L, PAUSA_STRADE = 15 * 60000L;
    private final Autostrade rete;
    private final Consigli consigli;      // null se l'auto è solo elettrica
    private final Colonnine colonnine;    // null se l'auto non si ricarica
    private final Scelte s;
    private final Voce voce;

    private boolean partito;
    private int conferme;
    private long primaConferma, zittoAutostrada, zittoStrade, ultimoGiro;
    private Consigli.Consiglio attivo;
    private boolean ricordato;
    private final Set<String> detti = new HashSet<>();
    boolean inAutostrada;
    String sigla = "";

    Guida(Autostrade rete, Consigli consigli, Colonnine colonnine, Scelte s, Voce voce) {
        this.rete = rete;
        this.consigli = consigli;
        this.colonnine = colonnine;
        this.s = s;
        this.voce = voce;
    }

    /** ora in millisecondi, velocità in m/s, rotta in gradi (-1 se sconosciuta), precisione in metri. */
    void posizione(long ora, double la, double lo, double velocita, double rotta, double precisione) {
        if (precisione > 60) return;
        Autostrade.Posto p = velocita < 8 || rotta < 0 ? null : rete.trova(la, lo, rotta, 25 + precisione / 2);
        if (!partito) {
            partito = true;
            if (p == null || velocita < 19) {
                if (s.allaPartenza) partenza(la, lo);
                zittoStrade = ora + PAUSA_STRADE;
            }
        }
        if (p == null) {
            if (velocita >= 8 && conferme > 0 && --conferme == 0) {
                inAutostrada = false;
                attivo = null;
            }
            if (!inAutostrada && s.strade && consigli != null && velocita >= 5 && rotta >= 0 && ora >= zittoStrade && ora - ultimoGiro > 10000) {
                ultimoGiro = ora;
                davanti(ora, la, lo, rotta);
            }
            return;
        }
        if (conferme == 0) primaConferma = ora;
        conferme = Math.min(5, conferme + 1);
        // una strada accanto o un cavalcavia non bastano: servono velocità da autostrada e più conferme di fila
        if (!inAutostrada && (conferme < 4 || ora - primaConferma < 15000 || velocita < 19)) return;
        inAutostrada = true;
        sigla = p.c.sigla;
        if (!s.autostrada) return;
        if (attivo != null) {
            double manca = -1;
            for (Autostrade.Avanti a : rete.uscite(p, 12000))
                if (a.u.nome.equals(attivo.uscita)) {
                    manca = a.metri;
                    break;
                }
            if (manca > 0) {
                if (!ricordato && manca < 1500) {
                    ricordato = true;
                    voce.avviso("Prossima uscita: " + attivo.uscita, "Se vuoi risparmiare, esci alla prossima: " + attivo.uscita.replace(" - ", ", ") + ".", attivo.s.la, attivo.s.lo, attivo.s.nome);
                }
                return;
            }
            attivo = null;
        }
        if (ora < zittoAutostrada) return;
        if (consigli != null) {
            Consigli.Consiglio c = consigli.migliore(p, s.prezzoAuto, s.litri, s.kmLitro);
            // se la migliore è più avanti si aspetta: si parla solo dell'uscita che conviene di più
            if (c == null || c.risparmio < s.soglia || c.metriUscita > Consigli.PRESTO) return;
            attivo = c;
            ricordato = false;
            zittoAutostrada = ora + PAUSA_AUTOSTRADA;
            voce.avviso("Esci a " + c.uscita + " e risparmia circa " + Consigli.euro(c.risparmio), Consigli.voce(c, s.carburante), c.s.la, c.s.lo, Consigli.luogo(c.s));
        } else if (colonnine != null) {
            for (Autostrade.Avanti a : rete.uscite(p, Consigli.PRESTO)) {
                if (a.metri < Consigli.TARDI || Consigli.areaServizio(a.u.nome)) continue;
                double[] f = a.u.fuori[0];
                Colonnine.Punto q = Colonnine.prima(colonnine.vicine(f[0], f[1], Consigli.RAGGIO, s.prese, s.kwMin), true);
                if (q == null) continue;
                zittoAutostrada = ora + PAUSA_AUTOSTRADA;
                voce.avviso("Ricarica rapida a " + a.u.nome, "Tra " + Consigli.km(a.metri / 1000) + ", uscita " + a.u.nome + ", c'è una ricarica rapida adatta alla tua auto: "
                        + Colonnine.voce(q, " dal casello") + ".", q.la, q.lo, q.nome());
                return;
            }
        }
    }

    private void partenza(double la, double lo) {
        if (consigli != null) {
            List<Consigli.Stazione> l = consigli.vicine(la, lo, s.raggio);
            double med = Consigli.mediano(l), max = -1e9;
            Consigli.Stazione best = null;
            for (Consigli.Stazione x : l) {
                if (x.prezzo < med * 0.87) continue; // prezzo quasi certamente sbagliato
                double r = netto(x, med, Autostrade.dist(la, lo, x.la, x.lo));
                if (r > max) {
                    max = r;
                    best = x;
                }
            }
            if (best == null) {
                voce.avviso("Nessun distributore qui vicino", "Entro " + Consigli.km(s.raggio / 1000) + " non trovo distributori con il prezzo per " + s.carburante + ".", 0, 0, "");
            } else {
                detti.add(id(best));
                String dove = best.nome + ", " + best.comune + ", a circa " + Consigli.km(Autostrade.dist(la, lo, best.la, best.lo) * 1.3 / 1000);
                String quanto = Consigli.prezzo(best.prezzo) + " al litro" + (best.servito ? ", servito" : "");
                if (max >= 1)
                    voce.avviso("Conviene " + best.nome + ", " + best.comune, "Oggi qui vicino per " + s.carburante + " ti conviene " + dove + ": " + quanto + ". Su " + Math.round(s.litri)
                            + " litri risparmi circa " + Consigli.euro(max) + " rispetto alla zona.", best.la, best.lo, Consigli.luogo(best));
                else
                    voce.avviso("Prezzi simili in zona", "Oggi qui vicino i prezzi sono quasi uguali. Il più comodo per " + s.carburante + " è " + dove + ": " + quanto + ".", best.la, best.lo, Consigli.luogo(best));
            }
        }
        if (colonnine != null) {
            List<Colonnine.Punto> l = colonnine.vicine(la, lo, Math.max(s.raggio, 15000), s.prese, s.kwMin);
            Colonnine.Punto v = Colonnine.prima(l, false), r = Colonnine.prima(l, true);
            if (v == null && r == null) {
                voce.avviso("Nessuna ricarica vicina", "Qui intorno non trovo colonnine adatte alla tua auto.", 0, 0, "");
            } else {
                Colonnine.Punto q = v != null ? v : r;
                String t = "La ricarica adatta alla tua auto più vicina è " + Colonnine.voce(q) + ".";
                if (r != null && r != q) t += " La rapida più vicina è " + Colonnine.voce(r) + ".";
                voce.avviso("Ricarica vicina: " + q.nome(), t, q.la, q.lo, q.nome());
            }
        }
    }

    private void davanti(long ora, double la, double lo, double rotta) {
        List<Consigli.Stazione> l = consigli.vicine(la, lo, s.raggio);
        if (l.size() < 4) return;
        double med = Consigli.mediano(l), max = s.soglia;
        Consigli.Stazione best = null;
        for (Consigli.Stazione x : l) {
            if (x.prezzo < med * 0.87 || detti.contains(id(x))) continue;
            double d = Autostrade.dist(la, lo, x.la, x.lo);
            if (d < 400 || d > 3000 || Autostrade.angolo(rotta, Autostrade.rotta(la, lo, x.la, x.lo)) > 30) continue;
            double r = netto(x, med, d * 0.3);
            if (r >= max) {
                max = r;
                best = x;
            }
        }
        if (best == null) return;
        detti.add(id(best));
        zittoStrade = ora + PAUSA_STRADE;
        voce.avviso("Davanti a te: " + best.nome + ", " + best.comune, "Più avanti, a circa " + Consigli.km(Autostrade.dist(la, lo, best.la, best.lo) * 1.2 / 1000) + ", " + best.nome + " ha " + s.carburante + " a "
                + Consigli.prezzo(best.prezzo) + (best.servito ? ", servito" : "") + ". Risparmi circa " + Consigli.euro(max) + ".", best.la, best.lo, Consigli.luogo(best));
    }

    /** Risparmio in euro contro il prezzo tipico, tolta la benzina per arrivarci. */
    private double netto(Consigli.Stazione x, double riferimento, double metri) {
        return s.litri * (riferimento - x.prezzo) - metri * 1.3 / 1000 / s.kmLitro * x.prezzo;
    }

    private static String id(Consigli.Stazione x) {
        return x.la + "," + x.lo;
    }
}

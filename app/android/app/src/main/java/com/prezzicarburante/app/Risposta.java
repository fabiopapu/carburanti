package com.prezzicarburante.app;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Capisce se una frase è un sì o un no. Nel dubbio non decide: meglio non portare nessuno dove non vuole. */
final class Risposta {
    private static final Set<String> SI = new HashSet<>(Arrays.asList("sì", "si", "sii", "ok", "okay", "okey", "certo", "vai", "andiamo", "andiamoci", "portami", "volentieri", "esatto", "procedi", "yes"));
    private static final Set<String> NO = new HashSet<>(Arrays.asList("no", "non", "lascia", "niente", "dopo", "annulla", "basta", "stop"));

    /** 1 = sì, -1 = no, 0 = non si capisce. */
    static int leggi(String frase) {
        String f = " " + frase.toLowerCase(Locale.ITALIAN).replaceAll("[^a-zàèéìòù]+", " ").trim() + " ";
        boolean si = f.contains(" va bene ") || f.contains(" d accordo "), no = false;
        for (String p : f.trim().split(" ")) {
            si |= SI.contains(p);
            no |= NO.contains(p);
        }
        return no ? -1 : si ? 1 : 0;
    }

    static int leggi(List<String> frasi) {
        if (frasi != null) for (String f : frasi) {
            int r = leggi(f);
            if (r != 0) return r;
        }
        return 0;
    }
}

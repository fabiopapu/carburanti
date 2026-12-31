#!/bin/bash
# Aggiunge a prezzicarburante.com segnalazioni e listini delle colonnine. Si può rilanciare senza danni.
# Uso sulla VPS:  bash /root/aggiunte/installa.sh
set -eu
QUI=$(cd "$(dirname "$0")" && pwd); SITO=${SITO:-/root/prezzicarburante}; SERVIZIO=${SERVIZIO:-prezzicarburante}; cd "$SITO"
COPIA="$SITO/copia-prima-aggiunte-$(date +%Y%m%d-%H%M%S)"; mkdir "$COPIA"
APP=$(grep -lE '^[A-Za-z_]+ *= *Flask\(' *.py | head -1 || true)
[ -n "$APP" ] && [ -f templates/index.html ] || { echo "Non trovo il file principale del sito: non ho cambiato niente."; rmdir "$COPIA"; exit 1; }
cp -p "$APP" "$COPIA/"; cp -p templates/index.html "$COPIA/"
for f in segnalazioni.py aggiunte.js; do [ ! -f $f ] || cp -p $f "$COPIA/"; done
indietro(){ echo "Qualcosa non va: rimetto il sito com'era."; cp -p "$COPIA/$APP" "$APP"; cp -p "$COPIA/index.html" templates/index.html; for f in segnalazioni.py aggiunte.js; do [ ! -f "$COPIA/$f" ] || cp -p "$COPIA/$f" $f; done; systemctl restart "$SERVIZIO"; exit 1; }
trap indietro ERR
cp "$QUI/segnalazioni.py" "$QUI/aggiunte.js" .
if [ ! -s .segnalazioni_chiave ]; then (umask 077; python3 -c 'import secrets;print(secrets.token_urlsafe(18))' > .segnalazioni_chiave); fi
UTENTE=$(systemctl show -p User --value "$SERVIZIO" 2>/dev/null || true)
[ -z "$UTENTE" ] || [ "$UTENTE" = root ] || chown "$UTENTE" .segnalazioni_chiave
python3 - "$APP" <<'PY'
import re, sys
f = sys.argv[1]; s = open(f, encoding="utf-8").read()
if "from segnalazioni import" not in s:
    m = re.search(r"^([A-Za-z_]+) *= *Flask\(", s, re.M)
    i, liv = m.end(), 1                      # fino alla parentesi che chiude Flask(...)
    while liv:
        liv += {"(": 1, ")": -1}.get(s[i], 0); i += 1
    i = s.find("\n", i); i = len(s) if i < 0 else i + 1
    s = s[:i] + "\nfrom segnalazioni import bp as segnalazioni_bp\n%s.register_blueprint(segnalazioni_bp)\n" % m.group(1) + s[i:]
    open(f, "w", encoding="utf-8").write(s)
f = "templates/index.html"; s = open(f, encoding="utf-8").read()
if "/aggiunte.js" not in s:
    i = s.rindex("</body>")
    open(f, "w", encoding="utf-8").write(s[:i] + '<script src="/aggiunte.js" defer></script>\n' + s[i:])
PY
python3 -m py_compile "$APP" segnalazioni.py
systemctl restart "$SERVIZIO"; sleep 4; systemctl is-active --quiet "$SERVIZIO"
prova(){ [ "$(curl -s -o /dev/null -w '%{http_code}' -H 'X-Forwarded-Proto: https' -H "Host: ${NOME:-prezzicarburante.com}" "$1")" = 200 ]; }
if [ -z "${BASE:-}" ]; then BASE=https://prezzicarburante.com; fi
for p in / /aggiunte.js /segnala /privacy-app /api/prezzi; do prova "$BASE$p" || { echo "Non risponde: $p"; false; }; done
trap - ERR
echo; echo "Fatto. Copia di prima in: $COPIA"
echo "Le segnalazioni si leggono su https://prezzicarburante.com/segnalazioni"
echo "Utente: fabio   Password: $(cat .segnalazioni_chiave)"
echo "La password vale solo per quella pagina: tienila per te."

"""Segnalazioni degli utenti per prezzicarburante.com.

Si installa con installa.sh, che fa una copia di sicurezza e torna indietro da solo se qualcosa non va.
  /segnala        pagina per chi visita il sito
  /api/feedback   riceve i messaggi dell'app e del sito
  /segnalazioni   elenco per te (utente qualsiasi, password = la chiave)
  /aggiunte.js    riquadro "Scrivimi" e listini delle colonnine nella pagina principale
  /privacy-app    informativa dell'app, da indicare a Google Play
"""
import hmac
import os
import sqlite3
import time

from flask import Blueprint, Response, jsonify, redirect, render_template_string, request, send_file

bp = Blueprint("segnalazioni", __name__)
QUI = os.path.dirname(os.path.abspath(__file__))
DB = os.environ.get("SEGNALAZIONI_DB") or os.path.join(QUI, "segnalazioni.db")
CHIAVE = os.environ.get("SEGNALAZIONI_FILE_CHIAVE") or os.path.join(QUI, ".segnalazioni_chiave")
CATEGORIE = ["Qualcosa non funziona", "Prezzo o distributore sbagliato", "Colonnina sbagliata o guasta", "Avviso a voce sbagliato", "Ho un'idea"]
MASSIMO_ORA = 200  # in tutto, contro i messaggi a raffica


def db():
    c = sqlite3.connect(DB, timeout=10)
    c.row_factory = sqlite3.Row
    c.execute("CREATE TABLE IF NOT EXISTS segnalazioni(id INTEGER PRIMARY KEY, quando INTEGER, categoria TEXT, testo TEXT, email TEXT, info TEXT, fatta INTEGER DEFAULT 0)")
    return c


@bp.post("/api/feedback")
def ricevi():
    if (request.content_length or 0) > 20000:
        return jsonify(errore="troppo lungo"), 413
    d = request.get_json(silent=True)
    if not isinstance(d, dict):
        return jsonify(errore="formato"), 400
    if d.get("sito_web"):  # casella nascosta: la compilano solo i robot
        return jsonify(ok=True), 201
    testo = str(d.get("testo") or "").strip()[:2000]
    if len(testo) < 5:
        return jsonify(errore="testo mancante"), 400
    cat = d.get("categoria") if d.get("categoria") in CATEGORIE else CATEGORIE[0]
    ora = int(time.time())
    c = db()
    try:
        with c:
            c.execute("DELETE FROM segnalazioni WHERE quando < ?", (ora - 365 * 86400,))  # come promesso nella privacy
            if c.execute("SELECT count(*) FROM segnalazioni WHERE quando > ?", (ora - 3600,)).fetchone()[0] >= MASSIMO_ORA:
                return jsonify(errore="riprova più tardi"), 429
            c.execute("INSERT INTO segnalazioni(quando,categoria,testo,email,info) VALUES(?,?,?,?,?)",
                      (ora, cat, testo, str(d.get("email") or "")[:200], str(d.get("info") or "")[:300]))
    finally:
        c.close()
    return jsonify(ok=True), 201


def autorizzato():
    try:
        with open(CHIAVE, encoding="utf-8") as f:
            k = f.read().strip()
    except OSError:
        return False
    a = request.authorization
    return len(k) >= 12 and a is not None and hmac.compare_digest((a.password or "").encode(), k.encode())


@bp.route("/segnalazioni", methods=["GET", "POST"])
def elenco():
    if not autorizzato():
        return Response("Serve la chiave.", 401, {"WWW-Authenticate": 'Basic realm="Segnalazioni"'})
    c = db()
    try:
        if request.method == "POST":
            if request.headers.get("Sec-Fetch-Site", "same-origin") != "same-origin":
                return "Richiesta non valida", 403
            with c:
                c.execute("UPDATE segnalazioni SET fatta = 1 - fatta WHERE id = ?", (request.form.get("id", type=int),))
            return redirect(request.path, 303)
        r = c.execute("SELECT * FROM segnalazioni ORDER BY fatta, quando DESC LIMIT 500").fetchall()
    finally:
        c.close()
    return render_template_string(ELENCO, righe=[dict(x, data=time.strftime("%d/%m/%Y %H:%M", time.localtime(x["quando"]))) for x in r])


@bp.get("/segnala")
def pagina():
    return render_template_string(PAGINA, categorie=CATEGORIE)


@bp.get("/aggiunte.js")
def aggiunte():
    r = send_file(os.path.join(QUI, "aggiunte.js"), mimetype="text/javascript")
    r.headers["Cache-Control"] = "no-cache"
    return r


@bp.get("/privacy-app")
def privacy_app():
    return render_template_string(PRIVACY)


STILE = """<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><style>
:root{color-scheme:light dark}body{font:17px/1.5 system-ui,sans-serif;max-width:640px;margin:auto;padding:24px 18px}
label{display:block;margin:16px 0;font-weight:600}select,input,textarea{display:block;width:100%;box-sizing:border-box;font:inherit;font-weight:400;padding:10px;margin-top:6px}
button{font:inherit;font-weight:600;padding:12px 20px;border:0;border-radius:10px;background:#0b57d0;color:#fff;cursor:pointer}
article{border-bottom:1px solid #8886;padding:16px 0}.fatta{opacity:.55}p{white-space:pre-wrap;overflow-wrap:anywhere;margin:6px 0}small{opacity:.75}</style>"""

PAGINA = "<!doctype html><html lang=it><title>Segnala un problema</title>" + STILE + """
<h1>Scrivimi</h1><p>Qualcosa non va, un prezzo è sbagliato o hai un'idea? Leggo tutto.</p>
<form id="f"><label>Di cosa si tratta<select name="categoria">{% for c in categorie %}<option>{{ c }}</option>{% endfor %}</select></label>
<label>Racconta<textarea name="testo" rows="6" maxlength="2000" required minlength="5"></textarea></label>
<label>Email, solo se vuoi una risposta<input name="email" type="email" maxlength="200"></label>
<input name="sito_web" tabindex="-1" autocomplete="off" aria-hidden="true" style="position:absolute;left:-9999px">
<button>Invia</button><p id="e" role="status"></p></form><p><a href="/">Torna ai prezzi</a></p>
<script>document.getElementById('f').addEventListener('submit',async ev=>{ev.preventDefault();const f=ev.target,e=document.getElementById('e');e.textContent='Invio…';
try{const r=await fetch('/api/feedback',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({...Object.fromEntries(new FormData(f)),info:'Sito'})});if(!r.ok)throw 0;f.reset();e.textContent='Arrivato, grazie.'}catch(x){e.textContent='Non è partito. Riprova tra poco.'}})</script>"""

ELENCO = "<!doctype html><html lang=it><title>Segnalazioni</title>" + STILE + """<h1>Segnalazioni</h1>
{% for r in righe %}<article class="{{ 'fatta' if r.fatta }}"><b>{{ r.categoria }}</b> <small>{{ r.data }}</small><p>{{ r.testo }}</p>
<small>{{ r.info }}{% if r.email %}, <a href="mailto:{{ r.email }}">{{ r.email }}</a>{% endif %}</small>
<form method="post"><input type="hidden" name="id" value="{{ r.id }}"><button>{{ 'Riapri' if r.fatta else 'Fatta' }}</button></form></article>{% else %}<p>Ancora nessuna.</p>{% endfor %}"""


PRIVACY = "<!doctype html><html lang=it><title>Privacy dell'app Osserva Carburanti</title>" + STILE + """<h1>Privacy dell'app Osserva Carburanti</h1>
<h2>Posizione</h2><p>Serve a trovare distributori, uscite e colonnine vicino a te. Se scegli «Consenti sempre» viene usata anche ad app chiusa, solo mentre la guida a voce è accesa. La guida a voce fa i calcoli sul telefono: la posizione non viene inviata a noi e il percorso non viene salvato.</p>
<h2>Microfono</h2><p>Si accende solo dopo la domanda «Vuoi andarci?», per pochi secondi, per capire il tuo sì o no. La voce viene riconosciuta dal servizio vocale del telefono, di solito quello di Google: noi non la riceviamo e non la salviamo. Puoi non dare il permesso e usare i pulsanti.</p>
<h2>Bluetooth</h2><p>Serve solo a riconoscere quando il telefono si collega all'auto. L'elenco dei dispositivi non esce dal telefono.</p>
<h2>Pagamenti</h2><p>L'abbonamento annuale si paga con Google Play. Noi non vediamo carte o conti, solo se l'abbonamento è attivo. Si disdice da Google Play.</p>
<h2>Profilo dell'auto, avvisi e nota spese</h2><p>Restano sul telefono e si cancellano disinstallando l'app.</p>
<h2>Segnalazioni</h2><p>Se ci scrivi riceviamo il testo, l'email se la inserisci, la versione dell'app, il modello del telefono e il tipo di auto. Usiamo questi dati solo per rispondere e correggere, e li cancelliamo entro 12 mesi.</p>
<h2>Pubblicità e statistiche</h2><p>Nell'app non ci sono pubblicità né Google Analytics. L'app mostra le pagine del sito: come per ogni sito, il server riceve l'indirizzo IP.</p>
<h2>I tuoi diritti</h2><p>Puoi chiedere di vedere, correggere o cancellare i tuoi dati con il contatto nella pagina <a href="/chi-siamo">Chi siamo</a>. Per il sito vale la <a href="/privacy">sua informativa</a>.</p>"""

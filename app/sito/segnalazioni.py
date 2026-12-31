"""Segnalazioni degli utenti per prezzicarburante.com.

Installazione (vicino al file principale Flask del sito):

    from segnalazioni import bp as segnalazioni
    app.register_blueprint(segnalazioni)

Poi imposta la variabile d'ambiente SEGNALAZIONI_CHIAVE con una password lunga e riavvia il sito.
  /segnala        pagina per chi visita il sito
  /api/feedback   riceve i messaggi dell'app e del sito
  /segnalazioni   elenco per te (utente qualsiasi, password = la chiave)
"""
import hmac
import os
import sqlite3
import time

from flask import Blueprint, Response, jsonify, redirect, render_template_string, request

bp = Blueprint("segnalazioni", __name__)
DB = os.environ.get("SEGNALAZIONI_DB") or os.path.join(os.path.dirname(os.path.abspath(__file__)), "segnalazioni.db")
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
    k = os.environ.get("SEGNALAZIONI_CHIAVE", "")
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

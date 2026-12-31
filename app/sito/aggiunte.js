/* Aggiunte a prezzicarburante.com: listini dei gestori nel popup delle colonnine e segnalazioni degli utenti.
   Lo stesso file e' usato dal sito (/aggiunte.js) e dall'app Android. */
(function(){
"use strict";
if (window.__ocAggiunte) return; window.__ocAggiunte = true;
const id = i => document.getElementById(i);

/* Prezzi a consumo in euro/kWh, IVA inclusa: [AC, DC, alta potenza]. null = non pubblicato.
   Da ricontrollare ogni mese: basta cambiare numeri e data. */
const F1 = "30/12/2026", F2 = "27/11/2026";
const LISTINI = [
  [/plenitude|be ?charge/i, "Plenitude", [.65,.85,.90], F1],
  [/ewiva/i, "Ewiva", [null,.80,.80], F2],
  [/enel/i, "Enel", [.73,.79,.82], F1, "prezzo di giorno, di notte costa meno"],
  [/ionity/i, "Ionity", [null,null,.85], F1, "a partire da, 0,80 con la loro app"],
  [/duferco/i, "Duferco", [.74,.74,.79], F1, "prezzo delle ore piene"],
  [/neogy|alperia/i, "Neogy", [.67,.79,.98], F1],
  [/powy/i, "Powy", [.72,.92,.97], F1],
  [/electrip/i, "Electrip", [.75,.80,.87], F1, "senza registrazione"],
  [/electra/i, "Electra", [null,.82,.82], F1, "a partire da, senza app"],
  [/free ?(to|2) ?x/i, "Free To X", [.50,.65,.79], F2],
  [/on ?charge/i, "On Charge", [.65,.85,.95], F2],
  [/\bhera\b/i, "Hera", [.72,.85,.85], F2],
  [/tesla/i, "Tesla", null], [/a2a|e-?moving/i, "A2A", null], [/atlante/i, "Atlante", null], [/repower/i, "Repower", null],
];
const eur = n => n.toFixed(2).replace(".", ",");
function listino(c){
  const l = LISTINI.find(x => x[0].test(c.o || ""));
  if (!l) return "";
  if (!l[2]) return `<div class="pp-costo">${l[1]} non ha un listino unico: il prezzo cambia da colonnina a colonnina, guarda la sua app.</div>`;
  const pl = c.pl || [], i = c.kw ? (c.kw >= 100 ? 2 : c.kw > 43 || (c.kw >= 23 && !pl.includes("Type 2")) ? 1 : 0) : pl.includes("CCS2") || pl.includes("CHAdeMO") ? 1 : pl.length ? 0 : -1;
  const v = i < 0 ? null : l[2][i], tutti = ["lenta","veloce","ultra"].map((n, k) => l[2][k] ? `${n} ${eur(l[2][k])}` : "").filter(Boolean).join(", ");
  return `<div class="pp-costo" data-listino>Listino ${l[1]}: ${v ? `<b>${eur(v)} €/kWh</b><br>Dal 20 all'80% circa <b>${Math.round(v * 36)} €</b> (batteria da 60 kWh)` : `${tutti} €/kWh`}${l[4] ? `<br>${l[4]}` : ""}<br>Controllato il ${l[3]}, senza abbonamento. Vale il prezzo mostrato alla colonnina.</div>`;
}
let prove = 0;
const attesa = setInterval(() => {
  let m = null; try { m = mappaLeaflet } catch (e) {}
  if (!m){ if (++prove > 600) clearInterval(attesa); return }
  clearInterval(attesa);
  m.on("popupopen", e => {
    const el = e.popup.getElement(), box = el && el.querySelector(".popup-impianto"), p = e.popup.getLatLng();
    if (!box || box.dataset.oc) return; box.dataset.oc = 1;
    const cosa = (box.querySelector(".pp-bandiera") || {}).textContent || "", ric = box.classList.contains("popup-colonnina");
    if (ric){
      const c = (colonnineCache || []).find(x => x.la === p.lat && x.lo === p.lng), h = c && listino(c), costo = box.querySelector(".pp-costo");
      if (h && costo){ if (h.includes("data-listino")) costo.outerHTML = h; else costo.insertAdjacentHTML("afterend", h) }
    }
    const b = document.createElement("button");
    b.textContent = "Segnala un errore"; b.style.cssText = "display:block;margin:8px auto 0;background:none;border:none;color:var(--blu);text-decoration:underline;font:inherit;font-size:13px;padding:8px;cursor:pointer";
    b.onclick = () => segnala(ric ? 2 : 1, `Riguarda: ${cosa.trim()} (${p.lat}, ${p.lng})\n`);
    box.appendChild(b); e.popup.update();
  });
}, 300);

/* ---- segnalazioni */
const CAT = ["Qualcosa non funziona","Prezzo o distributore sbagliato","Colonnina sbagliata o guasta","Avviso a voce sbagliato","Ho un'idea"];
const s = document.createElement("section");
s.className = "calcolatore"; s.id = "segnalazioni"; s.style.marginTop = "18px";
s.innerHTML = `<h2>✉️ Qualcosa non va? Scrivimi</h2>
<p class="calc-sotto">Un prezzo sbagliato, una colonnina guasta, un'idea: leggo tutto e serve a migliorare.</p>
<div class="calc-griglia"><div class="calc-campo"><label for="oc-cat">Di cosa si tratta</label><select id="oc-cat">${CAT.map(c => `<option>${c}</option>`).join("")}</select></div>
<div class="calc-campo"><label for="oc-mail">Email, solo se vuoi una risposta</label><input id="oc-mail" type="email" maxlength="200" autocomplete="email"></div></div>
<div class="calc-campo"><label for="oc-testo">Racconta</label><textarea id="oc-testo" rows="4" maxlength="2000" style="width:100%;padding:9px 10px;border:1px solid var(--linea);border-radius:7px;font-family:'Saira';font-size:14px"></textarea></div>
<input id="oc-sito" tabindex="-1" autocomplete="off" aria-hidden="true" style="position:absolute;left:-9999px">
<button class="btn-aggiorna" id="oc-invia" style="margin-top:12px;padding:10px 22px">Invia</button><div id="oc-esito" role="status" style="font-size:13px;margin-top:10px"></div>`;
const dopo = id("sezione-faq"), main = document.querySelector("main");
if (dopo) dopo.before(s); else if (main) main.append(s); else return;
function segnala(cat, testo){ id("oc-cat").selectedIndex = cat; id("oc-testo").value = testo || ""; id("oc-esito").textContent = ""; s.scrollIntoView({block:"start"}); id("oc-testo").focus({preventScroll:true}) }
id("oc-invia").onclick = async () => {
  const e = id("oc-esito"), testo = id("oc-testo").value.trim(), b = id("oc-invia");
  if (testo.length < 5){ e.textContent = "Scrivi due parole su cosa è successo."; return }
  b.disabled = true; e.textContent = "Invio…";
  try {
    const r = await fetch("/api/feedback", {method:"POST", headers:{"Content-Type":"application/json"}, body:JSON.stringify({categoria:id("oc-cat").value, testo, email:id("oc-mail").value.trim(), sito_web:id("oc-sito").value, info:window.ocInfo ? window.ocInfo() : "Sito"})});
    if (r.status !== 201) throw 0;
    id("oc-testo").value = ""; e.innerHTML = '<span style="color:var(--verde)">Arrivato, grazie.</span>';
  } catch (x){ e.innerHTML = '<span style="color:var(--rosso)">Non è partito. Riprova tra poco, oppure usa il contatto nella pagina <a href="/chi-siamo">Chi siamo</a>.</span>' }
  finally { b.disabled = false }
};

/* voce nel menu rotondo del telefono */
window.ocVoce = (testo, dest, disegno) => {
  const m = id("fab-menu"), n = id("fab-nav"); if (!m) return;
  const b = document.createElement("button"); b.className = "fab-voce";
  b.innerHTML = `<span>${testo}</span><span class="fab-icona"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${disegno}</svg></span>`;
  b.onclick = () => { n.classList.remove("aperto"); setTimeout(() => id(dest).scrollIntoView({behavior:"smooth", block:"start"}), 150) };
  m.append(b);
};
window.ocVoce("Scrivimi", "segnalazioni", '<path d="M4 6h16v12H4zM4 7l8 6 8-6"/>');
})();

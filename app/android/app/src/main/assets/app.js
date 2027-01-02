/* Funzioni della sola app Android, disegnate con le classi del sito. */
(function(){
"use strict";
if (window.__ocApp || !window.AppNativa || !document.querySelector("main")) return; window.__ocApp = true;
const id = i => document.getElementById(i), main = document.querySelector("main");
const manda = (az, d) => AppNativa.postMessage(JSON.stringify(Object.assign({az}, d)));
const esc2 = t => String(t ?? "").replace(/[&<>"']/g, c => "&#" + c.charCodeAt(0) + ";");
let S = {}, P = {}, primaVolta = true, spese = [];

document.head.insertAdjacentHTML("beforeend", `<style>
#btn-installa,#overlay-installa,a[href*="paypal"],form[action*="paypal"],ins.adsbygoogle{display:none!important}
.oc-sez{margin-top:18px}.oc-sez button,.oc-sez select,.oc-sez input{font-size:15px}
.oc-btn{display:block;width:100%;background:var(--blu);color:#fff;border:none;border-radius:8px;padding:13px 16px;font-family:'Saira Condensed';font-weight:700;font-size:16px!important;text-transform:uppercase;letter-spacing:.4px;cursor:pointer}
.oc-btn.giallo{background:#ffd140;color:#1b2126;border:2px solid #1b2126}.oc-btn.chiaro{background:#fff;color:var(--inchiostro);border:1px solid var(--linea)}
.oc-pan{background:var(--asfalto);color:#dfe5e9;border:3px solid #2f3941;border-radius:12px;padding:14px 16px;margin-bottom:12px}
.oc-pan b{display:block;color:var(--led);font-family:'Saira Condensed';font-size:19px;letter-spacing:.3px;line-height:1.25}.oc-pan p{margin-top:8px;font-size:14px}
.oc-si{display:flex;justify-content:space-between;align-items:center;gap:14px;padding:11px 0;border-top:1px solid var(--linea);font-size:14.5px;cursor:pointer}
.oc-si small{display:block;color:var(--grigio);font-size:12.5px}.oc-si input{width:24px!important;height:24px;flex:none;accent-color:var(--blu)}.oc-si button{flex:none}
.calc-dettaglio .etich,.calc-dettaglio .val{background:none!important;border:0!important;padding:0!important}
.oc-link{background:none;border:none;color:var(--blu);text-decoration:underline;font:inherit;padding:10px 0;cursor:pointer}
.oc-velo{position:fixed;inset:0;background:rgba(22,27,32,.7);z-index:1000;display:flex;align-items:center;justify-content:center;padding:16px}
.oc-foglio{background:#fff;border-radius:14px;padding:22px 18px;max-width:440px;width:100%;max-height:92vh;overflow:auto}.oc-foglio h2{text-transform:uppercase;font-size:22px;line-height:1.15;margin-bottom:6px}
.oc-foglio h3{margin:14px 0 4px;font-size:16px;text-transform:uppercase}.oc-foglio p{font-size:14px;margin-bottom:8px}
#esci-risparmia details{border-top:1px solid var(--linea)}#esci-risparmia summary{display:flex;justify-content:space-between;gap:10px;align-items:center;min-height:46px;cursor:pointer;font-family:'Saira Condensed';font-weight:700;font-size:15px;text-transform:uppercase;letter-spacing:.4px;list-style:none}
#esci-risparmia summary::-webkit-details-marker{display:none}#esci-risparmia summary::after{content:"+";color:var(--blu);font-size:20px}#esci-risparmia details[open] summary::after{content:"−"}#esci-risparmia summary small{margin-left:auto;text-transform:none;letter-spacing:0;font-family:'Saira';font-weight:400;color:var(--grigio);font-size:13px}
#esci-risparmia details>div{padding-bottom:12px}#esci-risparmia .oc-si:first-child{border-top:0}
.oc-otto{display:grid;grid-template-columns:1fr 1fr;gap:8px;margin:14px 0}.oc-otto .chip{justify-content:center;padding:12px 8px;font-size:14px}
</style>`);

const ALIM = [["benzina","Benzina"],["gasolio","Gasolio"],["gpl","GPL + benzina"],["metano","Metano + benzina"],["ibrida","Ibrida benzina"],["ibrida_gasolio","Ibrida gasolio"],["plugin","Ibrida con spina"],["elettrica","Elettrica"]];
const CONSUMI = {benzina:15,gasolio:18,gpl:11,metano:20,ibrida:20,ibrida_gasolio:20,plugin:17,elettrica:15}, LITRI = {gpl:35,metano:12};
const carb = () => ({gasolio:"gasolio",ibrida_gasolio:"gasolio",gpl:"gpl",metano:"metano",elettrica:""})[P.alim] ?? "benzina";
const spina = () => P.alim === "plugin" || P.alim === "elettrica";
const salva = () => manda("salva", {profilo:P});

/* il sito si apre gia' sul carburante della tua auto */
function adatta(){
  const c = carb(), scegli = (sel, v) => { const e = id(sel); if (e && v){ e.value = v; e.dispatchEvent(new Event("input", {bubbles:true})); e.dispatchEvent(new Event("change", {bubbles:true})) } };
  if (c){
    const ch = document.querySelector(`#chips [data-cat="${c}"]`); if (ch && !ch.classList.contains("attivo")) ch.click();
    const cm = document.querySelector(`#chips-mappa [data-cat="${c}"]`); if (cm && !cm.classList.contains("attivo")) cm.click();
    ["calc-carburante","spesa-carburante","notif-carburante"].forEach(x => scegli(x, c));
    ["calc-consumo","spesa-consumo"].forEach(x => scegli(x, P.kmLitro)); scegli("calc-litri", P.litri);
  } else { const e = document.querySelector('#chips-mappa [data-cat="colonnine"]'); if (e && !e.classList.contains("attivo")) e.click() }
}
function scelta(a){ P.alim = a; P.kmLitro = CONSUMI[a]; P.litri = LITRI[a] || 40; salva(); adatta(); disegna() }

function benvenuto(){
  if (id("oc-benvenuto")) return;
  const v = document.createElement("div"); v.className = "oc-velo"; v.id = "oc-benvenuto";
  v.innerHTML = `<div class="oc-foglio" role="dialog" aria-modal="true"><h2>Che auto hai?</h2><p>Lo chiedo una volta sola: ti mostro subito i prezzi che ti servono.</p>
  <div class="oc-otto">${ALIM.map(a => `<button class="chip" data-a="${a[0]}">${a[1]}</button>`).join("")}</div><button class="oc-link" data-a="">Lo faccio dopo</button></div>`;
  v.onclick = e => { const b = e.target.closest("[data-a]"); if (!b) return; if (b.dataset.a) scelta(b.dataset.a); else manda("dopo"); v.remove() };
  document.body.append(v);
}

/* ---- riquadri nuovi */
const nuovo = (i, prima) => { const s = document.createElement("section"); s.className = "calcolatore oc-sez"; s.id = i; prima.before(s); return s };
const mappa = id("sezione-mappa") || main.lastElementChild;
const blocco = nuovo("esci-risparmia", mappa);
blocco.innerHTML = `<div id="oc-guida"></div><details id="oc-d-voce"><summary>Quando parla</summary><div></div></details><details id="mia-auto"><summary>La mia auto</summary><div></div></details><details id="nota-spese"><summary>Nota spese in PDF</summary><div></div></details><button class="oc-link" data-az="privacy" style="font-size:13px">Privacy e pagamenti dell'app</button>`;
const guida = id("oc-guida"), dentro = i => document.querySelector(`#${i} > div`), voci = dentro("oc-d-voce"), auto = dentro("mia-auto"), nota = dentro("nota-spese");
const az = document.querySelector(".header-azioni") || document.querySelector(".header-inner");
if (az){ const b = document.createElement("button"); b.className = "btn-dona"; b.style.cursor = "pointer"; b.textContent = "🚗 Esci e risparmia"; b.onclick = () => blocco.scrollIntoView({behavior:"smooth", block:"start"}); az.append(b) }
if (window.ocVoce){
  ocVoce("Esci e risparmia", "esci-risparmia", '<path d="M8 21V9a5 5 0 0 1 5-5h6M15 1l4 3-4 3"/>');
}
const si = (k, t, s) => `<label class="oc-si"><span>${t}<small>${s}</small></span><input type="checkbox" data-si="${k}" ${(P[k] ?? true) ? "checked" : ""}></label>`;
const campo = (k, t, v) => `<div class="calc-campo"><label for="oc-${k}">${t}</label><input id="oc-${k}" data-num="${k}" inputmode="decimal" value="${esc2(v)}"></div>`;
const tendina = (k, t, o, v) => `<div class="calc-campo"><label for="oc-${k}">${t}</label><select id="oc-${k}" data-sel="${k}">${o.map(x => `<option value="${esc2(x[0])}" ${String(x[0]) === String(v) ? "selected" : ""}>${esc2(x[1])}</option>`).join("")}</select></div>`;

function disegna(){
  const e = P.alim === "elettrica", per = [];
  if (S.pro && P.alim){
    if (!S.posizione) per.push(["posizione","Posizione precisa","Serve a trovare uscite e distributori. Resta sul telefono."]);
    else if ((P.avvioAuto ?? true) && !S.sempre) per.push(["sempre","Partenza da sola","Osserva Carburanti usa la posizione anche ad app chiusa, solo mentre il telefono è collegato alla tua auto, per dirti dove conviene. Scegli «Consenti sempre»."]);
    if ((P.avvioAuto ?? true) && !S.bluetooth) per.push(["bluetooth","Riconoscere l'auto","Per accorgersi che il telefono si è collegato al Bluetooth dell'auto."]);
    if (!S.sopra) per.push(["sopra","Domanda sopra il navigatore","Così «Vuoi andarci?» compare sopra Maps o Waze, con due pulsanti grandi. Attiva «Mostra sopra altre app»."]);
    if ((P.rispostaVoce ?? true) && !S.microfono) per.push(["microfono","Rispondere a voce","Il microfono ascolta solo dopo la domanda, per pochi secondi, il tuo sì o no."]);
    if (!S.notifiche) per.push(["notifiche","Notifiche","Per lasciarti scritto il consiglio, con i tasti Sì e No."]);
  }
  const nomeAuto = (ALIM.find(a => a[0] === P.alim) || [])[1];
  guida.innerHTML = `<h2>🚗 Esci e risparmia</h2>
  ${!P.alim ? `<p class="calc-sotto">Una voce ti dice dove conviene ${e ? "ricaricare" : "fare il pieno"} mentre guidi.</p><button class="oc-btn" data-az="benvenuto">Scegli la tua auto</button>` : !S.pro ? `<p class="calc-sotto">Mentre guidi, una voce ti dice dove conviene ${e ? "ricaricare" : "fare il pieno"} e a quale uscita. Il tuo navigatore resta aperto. Comprende la nota spese in PDF.</p>
  <button class="oc-btn giallo" data-az="abbona">Abbonati${S.prezzo ? ": " + esc2(S.prezzo) + " all'anno" : ""}</button><p class="calc-sotto" style="margin:8px 0 0">Paghi con Google Play, si rinnova ogni anno e lo disdici quando vuoi. Tutto il resto dell'app è gratis.</p>${S.messaggio ? `<p style="color:var(--rosso);font-size:14px">${esc2(S.messaggio)}</p>` : ""}
  <button class="oc-link" data-az="ripristina">Ho già pagato</button> · <button class="oc-link" data-az="esempio">Senti un esempio</button> · <button class="oc-link" data-az="mettiCodice">Ho un codice</button>`
  : `<div class="oc-pan"><b>${S.attivo ? esc2(S.stato) : "Voce spenta"}</b>${S.ultimo ? `<p>${esc2(S.ultimo)}</p>` : S.attivo ? "" : `<p>${(P.avvioAuto ?? true) && S.sempre && S.bluetooth ? "Si accende da sola quando ti colleghi all'auto." : "Accendila prima di partire e tieni aperto il navigatore."}</p>`}</div>
  <button class="oc-btn ${S.attivo ? "chiaro" : ""}" data-az="${S.attivo ? "ferma" : "avvia"}">${S.attivo ? "Ferma" : "Avvia adesso"}</button>
  ${per.map(p => `<div class="oc-si" style="border-top:0"><span>${p[1]}<small>${p[2]}</small></span><button class="btn-aggiorna" data-perm="${p[0]}" style="width:auto;padding:9px 14px">Attiva</button></div>`).join("")}<div style="height:10px"></div>`}`;
  id("oc-d-voce").hidden = !(S.pro && P.alim);
  document.querySelector("#mia-auto summary").innerHTML = `La mia auto<small>${nomeAuto || "da scegliere"}</small>`;
  voci.innerHTML = `${si("avvioAuto","Quando mi collego all'auto","Parte da sola con il Bluetooth.")}${si("allaPartenza","Alla partenza",e ? "La ricarica adatta più vicina." : "Il distributore più conveniente vicino a te.")}
  ${e ? "" : si("strade","Sulle strade normali","Un distributore davanti a te che costa meno.")}${si("autostrada","In autostrada",e ? "Le ricariche rapide vicino alle uscite." : "L'uscita dove si risparmia.")}
  ${si("rispostaVoce","Rispondo a voce","Dici sì o no. I pulsanti ci sono sempre.")}
  <button class="oc-link" data-az="esempio">Prova la domanda</button>
  <p class="calc-sotto" style="margin:0">Al massimo una proposta ogni 15 minuti. Se dici no, quel posto non te lo ripropongo. ${e ? "" : "Di solito si risparmiano da 1 a 3 euro su 40 litri. "}Prezzi del ${esc2((S.dataPrezzi || "giorno").replace(/-/g, "/"))}: al distributore fa fede il cartello.${S.titolare ? ` Sbloccato con il tuo codice. <button class="oc-link" data-az="blocca" style="padding:0">Guarda la versione gratis</button>` : ` <button class="oc-link" data-az="gestisci" style="padding:0">Gestisci l'abbonamento</button>`}</p>`;

  const prese = (P.prese || "Type 2,CCS2").split(",");
  auto.innerHTML = `<div class="calc-griglia">
  ${tendina("alim","Alimentazione",[...(P.alim ? [] : [["","Scegli"]]),...ALIM],P.alim || "")}
  ${P.alim && !e ? campo("litri",P.alim === "metano" ? "Chili per pieno" : "Litri per pieno",P.litri || 40) + campo("kmLitro",P.alim === "metano" ? "Km con un chilo" : "Km con un litro",P.kmLitro || 15) + tendina("cent","Avvisami da",[2,3,5,8].map(x => [x,x + (P.alim === "metano" ? " cent in meno al kg" : " cent in meno al litro")]),P.cent || 3) : ""}
  ${P.alim ? tendina("raggio","Cerca entro",[3,5,8,15,25].map(x => [x,x + " km"]),P.raggio || 8) : ""}
  ${P.alim ? tendina("navigatore","Navigatore",[["maps","Google Maps"],["waze","Waze"]],P.navigatore || "maps") : ""}
  ${spina() ? tendina("kwMin","Potenza minima",[[0,"Qualsiasi"],[11,"11 kW"],[22,"22 kW"],[50,"50 kW"],[100,"100 kW"]],P.kwMin || 0) : ""}
  ${(S.dispositivi || []).length ? tendina("dispositivo","Bluetooth dell'auto",[["","Riconoscilo da solo"],...S.dispositivi.map(d => [d.id,d.nome])],P.dispositivo || "") : ""}</div>
  ${spina() ? `<div class="chips" role="group" aria-label="Prese dell'auto">${["Type 2","CCS2","CHAdeMO"].map(x => `<button class="chip ${prese.includes(x) ? "attivo" : ""}" aria-pressed="${prese.includes(x)}" data-presa="${x}">${x}</button>`).join("")}</div>` : ""}`;

  const mesi = [...new Set(spese.map(x => x.data.slice(0, 7)))].sort().reverse();
  nota.innerHTML = `<p class="calc-sotto">Segni i rifornimenti e ti fai il riepilogo del mese. Non sostituisce la fattura elettronica.</p>
  ${!S.pro ? `<p class="calc-sotto">Compresa nell'abbonamento «Esci e risparmia».</p>` : `<div class="calc-griglia"><div class="calc-campo"><label for="ns-data">Data</label><input type="date" id="ns-data" value="${oggi()}"></div>
  <div class="calc-campo"><label for="ns-dove">Distributore</label><input id="ns-dove" maxlength="60"></div><div class="calc-campo"><label for="ns-q">${e ? "kWh" : P.alim === "metano" ? "Chili" : "Litri"}</label><input id="ns-q" inputmode="decimal"></div>
  <div class="calc-campo"><label for="ns-euro">Importo in €</label><input id="ns-euro" inputmode="decimal"></div><div class="calc-campo"><label for="ns-km">Km dell'auto</label><input id="ns-km" inputmode="numeric"></div>
  <div class="calc-campo"><label for="ns-targa">Targa</label><input id="ns-targa" maxlength="12" value="${esc2(P.targa || "")}"></div></div><button class="oc-btn" data-az="spesa">Aggiungi</button><p id="ns-esito" role="status" style="font-size:14px;margin-top:8px"></p>
  ${spese.length ? `<div class="calc-dettaglio" style="margin-top:12px">${spese.slice(-4).reverse().map(x => `<div><div class="etich">${x.data.split("-").reverse().join("/")} ${esc2(x.dove)}</div><div class="val">${x.euro.toFixed(2).replace(".", ",")} €</div><button class="oc-link" data-via="${x.id}" style="padding:4px 0;font-size:13px">Elimina</button></div>`).join("")}</div>
  <div class="calc-griglia" style="margin:14px 0 8px"><div class="calc-campo"><label for="ns-mese">Mese</label><select id="ns-mese">${mesi.map(m => `<option value="${m}">${m.slice(5)}/${m.slice(0, 4)}</option>`).join("")}</select></div></div><button class="oc-btn chiaro" data-az="pdf">Crea il PDF del mese</button>` : ""}`}`;
}
const oggi = () => { const d = new Date(); return new Date(d - d.getTimezoneOffset() * 6e4).toISOString().slice(0, 10) };
const num = v => { const n = parseFloat(String(v).replace(",", ".")); return n > 0 && n < 1e7 ? n : 0 };
/* non ridisegno mentre stai scrivendo in un riquadro dell'app */
const scrive = () => { const a = document.activeElement; return a && /INPUT|SELECT|TEXTAREA/.test(a.tagName) && a.closest(".oc-sez") };

function codice(){
  const v = document.createElement("div"); v.className = "oc-velo";
  v.innerHTML = `<form class="oc-foglio" role="dialog" aria-modal="true"><h2>Il tuo codice</h2><div class="calc-campo"><label for="oc-codice">Codice di 16 caratteri</label><input id="oc-codice" maxlength="24" autocapitalize="characters" autocomplete="off" spellcheck="false"></div>
  <button class="oc-btn" style="margin-top:12px">Sblocca</button><button class="oc-link" type="button" data-chiudi>Annulla</button></form>`;
  v.onclick = e => { if (e.target === v || e.target.closest("[data-chiudi]")) v.remove() };
  v.querySelector("form").onsubmit = e => { e.preventDefault(); manda("codice", {codice:id("oc-codice").value}); v.remove() };
  document.body.append(v); id("oc-codice").focus();
}
function privacy(){
  const v = document.createElement("div"); v.className = "oc-velo";
  v.innerHTML = `<div class="oc-foglio" role="dialog" aria-modal="true"><h2>Privacy e pagamenti dell'app</h2>
  <h3>Posizione</h3><p>Serve a trovare distributori, uscite e colonnine vicino a te. Con «Consenti sempre» viene usata anche ad app chiusa, solo mentre la voce è accesa. La voce fa i calcoli sul telefono: la posizione non viene inviata a noi e il percorso non viene salvato.</p>
  <h3>Microfono</h3><p>Si accende solo dopo la domanda «Vuoi andarci?», per pochi secondi, per capire il tuo sì o no. La voce la riconosce il servizio vocale del telefono, di solito quello di Google: noi non la riceviamo e non la salviamo.</p><h3>Pagamenti</h3><p>L'abbonamento si paga con Google Play. Noi non vediamo carte o conti, solo se l'abbonamento è attivo. Si disdice da Google Play.</p>
  <h3>Profilo, avvisi e nota spese</h3><p>Restano sul telefono e si cancellano disinstallando l'app.</p>
  <h3>Segnalazioni</h3><p>Riceviamo il testo, l'email se la scrivi, versione dell'app, modello del telefono e tipo di auto. Le usiamo solo per rispondere e correggere e le cancelliamo entro 12 mesi.</p>
  <p>Dentro l'app non ci sono pubblicità né Google Analytics. Per il sito vale la <a href="/privacy">sua informativa</a>.</p><button class="oc-btn" data-chiudi>Chiudi</button></div>`;
  v.onclick = e => { if (e.target === v || e.target.closest("[data-chiudi]")) v.remove() }; document.body.append(v);
}

document.addEventListener("click", e => {
  const b = e.target.closest(".oc-sez button"); if (!b) return; const d = b.dataset;
  if (d.perm) manda("permesso", {nome:d.perm});
  else if (d.presa){ let l = (P.prese || "Type 2,CCS2").split(","); l = l.includes(d.presa) ? l.filter(x => x !== d.presa) : [...l, d.presa]; if (l.length) P.prese = l.join(","); salva(); disegna() }
  else if (d.via){ if (d.sicuro){ spese = spese.filter(x => String(x.id) !== d.via); manda("spese", {spese}); disegna() } else { d.sicuro = 1; b.textContent = "Tocca ancora per eliminare" } }
  else if (d.az === "benvenuto") benvenuto();
  else if (d.az === "privacy") privacy();
  else if (d.az === "mettiCodice") codice();
  else if (d.az === "esempio") manda("esempio", {testo: P.alim === "elettrica" ? "Questo è un esempio. Tra 8 chilometri, uscita Ivrea, c'è una ricarica rapida adatta alla tua auto. Vuoi andarci?" : "Questo è un esempio. Tra 8 chilometri, uscita Ivrea. Dopo circa 2 chilometri trovi un distributore più conveniente: 5 centesimi in meno al litro, circa 2 euro sul pieno. Vuoi andarci?"});
  else if (d.az === "spesa"){
    const x = {id:Date.now(), data:id("ns-data").value, dove:id("ns-dove").value.trim(), q:num(id("ns-q").value), unita:P.alim === "elettrica" ? "kWh" : P.alim === "metano" ? "kg" : "L", euro:num(id("ns-euro").value), km:num(id("ns-km").value), targa:id("ns-targa").value.trim().toUpperCase()};
    if (!x.data || !x.euro){ id("ns-esito").textContent = "Servono almeno la data e l'importo."; return }
    spese.push(x); spese.sort((a, c) => a.data < c.data ? -1 : 1); P.targa = x.targa; manda("spese", {spese}); salva(); disegna(); id("ns-esito").textContent = "Aggiunto.";
  }
  else if (d.az === "pdf") manda("pdf", {mese:id("ns-mese").value});
  else if (d.az) manda(d.az);
});
document.addEventListener("change", e => {
  const d = e.target.dataset;
  if (d.si) P[d.si] = e.target.checked;
  else if (d.num){ const n = num(e.target.value); if (n && n < 1000) P[d.num] = n; adatta() }
  else if (d.sel === "alim"){ if (e.target.value) scelta(e.target.value); return }
  else if (d.sel) P[d.sel] = d.sel === "dispositivo" || d.sel === "navigatore" ? e.target.value : +e.target.value;
  else return;
  salva();
});

/* ---- avvisi del sito: nell'app li manda il telefono, perche' il push del browser qui non esiste */
const AV = {"btn-attiva-notifica":"soglia","btn-disattiva-notifica":"soglia-no","btn-attiva-variazioni":"variazioni","btn-disattiva-variazioni":"variazioni-no","btn-iscrivi-notizie":"notizie"};
document.addEventListener("click", e => {
  const b = e.target.closest("button"), k = b && AV[b.id]; if (!k) return;
  e.stopImmediatePropagation(); e.preventDefault();
  const A = S.avvisi || {};
  if (k === "soglia"){
    if (!id("notif-consenso").checked){ id("notifica-stato").innerHTML = '<span style="color:var(--rosso)">Spunta la casella di consenso per attivare la notifica.</span>'; return }
    A.soglia = {regione:id("notif-regione").value, carburante:id("notif-carburante").value, prezzo:num(id("notif-soglia").value)};
  } else if (k === "soglia-no") delete A.soglia; else if (k === "variazioni") A.variazioni = 1; else if (k === "variazioni-no") delete A.variazioni; else if (A.notizie) delete A.notizie; else A.notizie = 1;
  S.avvisi = A; manda("avvisi", {avvisi:A}); avvisi();
}, true);
function avvisi(){
  const A = S.avvisi || {}, v = (i, on) => { const e = id(i); if (e) e.style.display = on ? "inline-block" : "none" }, t = (i, x) => { const e = id(i); if (e) e.textContent = x };
  v("btn-disattiva-notifica", A.soglia); v("btn-disattiva-variazioni", A.variazioni);
  t("notifica-stato", A.soglia ? `Attivo: ti avviso quando ${A.soglia.carburante} in ${A.soglia.regione} scende sotto ${A.soglia.prezzo.toFixed(2).replace(".", ",")} €.` : "");
  t("variazioni-stato", A.variazioni ? "Attivo: ti avviso solo per variazioni oltre il 15%." : ""); t("notizie-iscrizione-stato", A.notizie ? "Ti avviso quando esce una notizia nuova." : "");
}

window.ocInfo = () => `App ${S.versione}, Android ${S.android}, ${S.telefono}, auto ${P.alim || "non scelta"}, prezzi del ${S.dataPrezzi || "?"}`;
AppNativa.onmessage = e => {
  const m = JSON.parse(e.data);
  if (m.tipo !== "stato") return;
  S = m; if (primaVolta){ P = m.profilo || {}; spese = m.spese || [] }
  if (!scrive()) disegna(); avvisi();
  if (primaVolta){
    primaVolta = false;
    /* aspetto che il sito abbia caricato i prezzi, poi scelgo il carburante dell'auto */
    let n = 0; const t = setInterval(() => { let ok = false; try { ok = !!DATI } catch (x) {} if (ok || ++n > 60){ clearInterval(t); if (P.alim) adatta() } }, 250);
    if (!P.alim && !m.rimandato) benvenuto();
  }
  if (m.vai) blocco.scrollIntoView();
};
manda("stato");
setInterval(() => { if (S.attivo && !document.hidden) manda("stato") }, 4000);
})();

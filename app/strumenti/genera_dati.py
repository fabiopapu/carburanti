#!/usr/bin/env python3
"""Prepara i dati OpenStreetMap usati dall'app (licenza ODbL, © collaboratori di OpenStreetMap).

  autostrade.txt  carreggiate autostradali italiane (nel verso di marcia) con le uscite
  colonnine.txt   punti di ricarica per auto elettriche

Uso: genera_dati.py cartella_uscita
"""
import collections, json, math, re, sys, time, urllib.parse, urllib.request

SERVER = ["https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter"]
UA = "OsservaCarburanti/1.0 (+https://prezzicarburante.com)"


def overpass(q):
    for giro in range(6):
        url = SERVER[giro % len(SERVER)]
        try:
            r = urllib.request.Request(url, urllib.parse.urlencode({"data": q}).encode(), {"User-Agent": UA})
            with urllib.request.urlopen(r, timeout=600) as f:
                d = json.load(f)
            if d.get("elements") and "remark" not in d:
                return d["elements"]
            print("risposta incompleta", d.get("remark"), file=sys.stderr)
        except Exception as e:
            print(url, e, file=sys.stderr)
        time.sleep(30 * (giro + 1))
    sys.exit("Overpass non risponde")


def dist(a, b):
    k = math.cos(math.radians((a[0] + b[0]) / 2))
    return math.hypot(a[0] - b[0], (a[1] - b[1]) * k) * 111195


def semplifica(p, tieni, tol=8):
    """Douglas-Peucker in metri; restituisce gli indici tenuti."""
    ok = set(tieni) | {0, len(p) - 1}
    pila = []
    s = sorted(ok)
    pila = list(zip(s, s[1:]))
    while pila:
        a, b = pila.pop()
        k = math.cos(math.radians(p[a][0])) * 111195
        ax, ay, bx, by = p[a][1] * k, p[a][0] * 111195, p[b][1] * k, p[b][0] * 111195
        L = math.hypot(bx - ax, by - ay) or 1
        m, im = 0, None
        for i in range(a + 1, b):
            x, y = p[i][1] * k, p[i][0] * 111195
            t = max(0, min(1, ((x - ax) * (bx - ax) + (y - ay) * (by - ay)) / L / L))
            d = math.hypot(x - ax - t * (bx - ax), y - ay - t * (by - ay))
            if d > m:
                m, im = d, i
        if m > tol:
            ok.add(im)
            pila += [(a, im), (im, b)]
    return sorted(ok)


def pulito(s):
    return re.sub(r"[\t\n|]+", " ", s or "").strip()


def autostrade(out):
    el = overpass('[out:json][timeout:500];area["ISO3166-1"="IT"][admin_level=2]->.i;'
                  '(way[highway=motorway](area.i);way[highway=motorway_link](area.i););out body;>;out body qt;')
    nodi, tag, vie, link = {}, {}, {}, {}
    for e in el:
        if e["type"] == "node":
            nodi[e["id"]] = (e["lat"], e["lon"])
            if e.get("tags"):
                tag[e["id"]] = e["tags"]
        else:
            t = e.get("tags", {})
            n = e["nodes"]
            if t.get("oneway") == "-1":
                n = n[::-1]
            if t.get("highway") == "motorway":
                vie[e["id"]] = (n, t)
                if t.get("oneway") == "no":
                    vie[-e["id"]] = (n[::-1], t)
            else:
                link[e["id"]] = (n, t)
    print("autostrade", len(vie), "rampe", len(link), "nodi", len(nodi))
    in_auto = {n for v, _ in vie.values() for n in v}
    # grafo delle rampe
    g = collections.defaultdict(list)
    uso = collections.Counter()
    for v, t in link.values():
        for a, b in zip(v, v[1:]):
            d = dist(nodi[a], nodi[b])
            g[a].append((b, d))
            if t.get("oneway") == "no":
                g[b].append((a, d))
        for n in v:
            uso[n] += 1

    def fuori(start):
        """Punti in cui le rampe che partono da qui arrivano sulla viabilità ordinaria."""
        visti, coda, fine = {start: 0}, [start], []
        while coda:
            n = coda.pop(0)
            succ = g.get(n, [])
            if n != start and n in in_auto:
                continue  # rientra in autostrada: svincolo tra autostrade o area di servizio
            if not succ and n != start:
                fine.append((visti[n], n))
            for m, d in succ:
                if m not in visti and visti[n] + d < 7000:
                    visti[m] = visti[n] + d
                    coda.append(m)
        return sorted(fine)[:3]

    # catene di vie consecutive
    part, arr = collections.defaultdict(list), collections.Counter()
    for i, (v, t) in vie.items():
        part[v[0]].append(i)
        arr[v[-1]] += 1
    interni = collections.Counter(n for v, _ in vie.values() for n in v[1:-1])
    rif = lambda t: pulito((t.get("ref") or "").split(";")[0]).replace(" ", "")
    prossima = {}
    for i, (v, t) in vie.items():
        s = part.get(v[-1], [])
        if len(s) == 1 and arr[v[-1]] == 1 and rif(vie[s[0]][1]) == rif(t) and s[0] != i:
            prossima[i] = s[0]
    con_prec = set(prossima.values())
    fatte, righe, n_usc = set(), [], 0
    for i in list(vie):
        if i in con_prec or i in fatte:
            continue
        catena, j = [], i
        while j is not None and j not in fatte:
            fatte.add(j)
            catena.append(j)
            j = prossima.get(j)
        seq = list(vie[catena[0]][0])
        for c in catena[1:]:
            seq += vie[c][0][1:]
        t = vie[catena[0]][1]
        usc = {}
        for k, n in enumerate(seq):
            if n in g and k > 0:
                f = fuori(n)
                tn = tag.get(n, {})
                nome = pulito(tn.get("name") or tn.get("exit_to") or "")
                if not nome:
                    for v, lt in link.values():
                        if v[0] == n:
                            nome = pulito(lt.get("destination") or lt.get("name") or "").split(";")[0]
                            break
                if f and nome and tn.get("highway") == "motorway_junction":
                    usc[k] = (nome, pulito(tn.get("ref")), f)
        p = [nodi[n] for n in seq]
        tieni = semplifica(p, list(usc))
        pos = {k: a for a, k in enumerate(tieni)}
        cod, la, lo = [], 0, 0
        for k in tieni:
            a, b = round(p[k][0] * 1e5), round(p[k][1] * 1e5)
            cod.append(f"{a - la},{b - lo}")
            la, lo = a, b
        righe.append("\t".join(["A", str(seq[0]), str(seq[-1]), rif(t), pulito(t.get("name")), " ".join(cod)]))
        for k, (nome, ref, f) in sorted(usc.items()):
            n_usc += 1
            righe.append("\t".join(["U", str(pos[k]), nome, ref] + [f"{nodi[n][0]:.5f},{nodi[n][1]:.5f},{round(d)}" for d, n in f]))
    # catene chiuse ad anello non previste: ignorate
    with open(out + "/autostrade.txt", "w", encoding="utf-8") as fo:
        fo.write("# (c) collaboratori di OpenStreetMap, ODbL. " + time.strftime("%Y-%m-%d") + "\n" + "\n".join(righe) + "\n")
    print("catene", sum(r[0] == "A" for r in righe), "uscite", n_usc)


def kw(t):
    m = 0
    for k, v in t.items():
        if "output" in k or k in ("charging_station:output", "maxpower"):
            for x, u in re.findall(r"(\d+(?:[.,]\d+)?)\s*(kw|kva|w)?", v.lower()):
                x = float(x.replace(",", "."))
                x = x / 1000 if u == "w" or x > 1000 else x
                if 1 < x <= 500:
                    m = max(m, x)
    return round(m)


def colonnine(out):
    el = overpass('[out:json][timeout:300];area["ISO3166-1"="IT"][admin_level=2]->.i;nwr[amenity=charging_station](area.i);out center tags;')
    righe = []
    for e in el:
        t = e.get("tags", {})
        la, lo = (e.get("lat"), e.get("lon")) if "lat" in e else (e["center"]["lat"], e["center"]["lon"])
        if t.get("access") in ("private", "no") or t.get("motorcar") == "no" or (t.get("bicycle") == "yes" and "motorcar" not in t):
            continue
        prese = []
        for chiave, nome in (("type2_combo", "CCS2"), ("chademo", "CHAdeMO"), ("type2", "Tipo 2"), ("type2_cable", "Tipo 2")):
            v = t.get("socket:" + chiave)
            if v and v != "no":
                q = re.match(r"\d+", v)
                prese.append(nome + (":" + q.group() if q else ""))
        nome = pulito(t.get("operator") or t.get("network") or t.get("brand") or t.get("name"))
        via = pulito(" ".join(filter(None, [t.get("addr:street"), t.get("addr:housenumber")])) or t.get("name") or "")
        citta = pulito(t.get("addr:city"))
        righe.append("\t".join([f"{la:.5f}", f"{lo:.5f}", nome, str(kw(t)), ",".join(prese), pulito(t.get("capacity")),
                                pulito(t.get("opening_hours")), {"no": "0", "yes": "1"}.get(t.get("fee"), ""), via, citta]))
    with open(out + "/colonnine.txt", "w", encoding="utf-8") as fo:
        fo.write("# (c) collaboratori di OpenStreetMap, ODbL. " + time.strftime("%Y-%m-%d") + "\n" + "\n".join(righe) + "\n")
    print("colonnine", len(righe), "con potenza", sum(r.split("\t")[3] != "0" for r in righe), "con prese", sum(bool(r.split("\t")[4]) for r in righe))


if __name__ == "__main__":
    autostrade(sys.argv[1])
    colonnine(sys.argv[1])

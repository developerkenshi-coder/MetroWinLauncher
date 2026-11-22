#!/bin/sh
# Controllo dei server pubblici di Mappe (MT34): una richiesta per tipo, e confronto della STRUTTURA della risposta (nomi e tipi dei campi)
# con le risposte registrate in app/src/test/resources/maps/. Non gira da solo: lo lanci tu, per esempio una volta alla settimana.
#
#   tools/maps-check-servers.sh            confronta, esce con 1 se manca un campo che il codice legge
#   tools/maps-check-servers.sh record     riscrive le risposte registrate (accorciate) dai server veri
#
# Rispetta le regole dei servizi: 7 richieste in tutto, Nominatim una al secondo, User-Agent con nome, versione e contatto.
# Le coordinate sono quelle del Duomo di Milano (un luogo pubblico), mai quelle di una persona.
set -eu
DIR="$(cd "$(dirname "$0")/.." && pwd)/app/src/test/resources/maps"
VERSION="${MAPS_VERSION:-26.11.10B}"
UA="MetroWinLauncher/$VERSION (+https://github.com/developerkenshi-coder/MetroWinLauncher)"
MODE="${1:-check}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

get() { # nome url
  curl -fsS --max-time 30 -H "User-Agent: $UA" -H "Accept-Encoding: gzip" --compressed "$2" -o "$TMP/$1.json" || { echo "ERRORE: $1 non risponde ($2)"; FAILED=1; }
}
FAILED=0
NOW="$(python3 -c 'import datetime as d;print(d.datetime.now(d.timezone.utc).strftime("%Y-%m-%dT%H:%M:00Z"))')"
LATER="$(python3 -c 'import datetime as d;print((d.datetime.now(d.timezone.utc)+d.timedelta(minutes=10)).strftime("%Y-%m-%dT%H:%M:00Z"))')"

get nominatim_search "https://nominatim.openstreetmap.org/search?q=Duomo%20di%20Milano&format=jsonv2&limit=3&accept-language=it&extratags=1&addressdetails=1"
sleep 1.2
get nominatim_reverse "https://nominatim.openstreetmap.org/reverse?lat=45.464200&lon=9.191600&format=jsonv2&zoom=18&accept-language=it&extratags=1&addressdetails=1"
get osrm_route "https://routing.openstreetmap.de/routed-car/route/v1/driving/9.191600,45.464200;9.200000,45.480000?overview=full&geometries=geojson&steps=true&alternatives=true"
get openmeteo_elevation "https://api.open-meteo.com/v1/elevation?latitude=45.4642,45.4700&longitude=9.1916,9.2000"
get motis_plan "https://api.transitous.org/api/v1/plan?fromPlace=45.464200,9.191600&toPlace=45.480000,9.200000&numItineraries=2"
get motis_stoptimes "https://api.transitous.org/api/v5/stoptimes?center=45.464200,9.191600&radius=400&n=10"
get motis_trips "https://api.transitous.org/api/v5/map/trips?min=45.4600,9.1850&max=45.4700,9.1990&startTime=$NOW&endTime=$LATER&zoom=15"

python3 - "$MODE" "$TMP" "$DIR" "$FAILED" <<'PY'
import json, os, sys
mode, tmp, out, failed = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4] == "1"
KEEP = 8  # a list longer than this is cut: the shape stays, the file stays small

def trim(x):
    if isinstance(x, list):
        return [trim(i) for i in x[:KEEP]]
    if isinstance(x, dict):
        return {k: trim(v) for k, v in x.items()}
    return x

def paths(x, prefix=""):
    found = set()
    if isinstance(x, dict):
        for k, v in x.items():
            found |= paths(v, f"{prefix}.{k}" if prefix else k)
    elif isinstance(x, list):
        for i in x:
            found |= paths(i, prefix + "[]")
        if not x:
            found.add(prefix + "[]:empty")
    else:
        found.add(f"{prefix}:{type(x).__name__}")
    return found

names = ["nominatim_search", "nominatim_reverse", "osrm_route", "openmeteo_elevation", "motis_plan", "motis_stoptimes", "motis_trips"]
bad = failed
for n in names:
    live_file = os.path.join(tmp, n + ".json")
    if not os.path.exists(live_file):
        continue
    try:
        live = json.load(open(live_file))
    except ValueError:
        print(f"CAMBIATO {n}: la risposta non è JSON (portale di accesso, errore del server?)"); bad = True; continue
    target = os.path.join(out, n + ".json")
    if mode == "record":
        os.makedirs(out, exist_ok=True)
        json.dump(trim(live), open(target, "w"), ensure_ascii=False, indent=1)
        print(f"registrata {n}")
        continue
    if not os.path.exists(target):
        print(f"MANCA la risposta registrata {n}: lancia «record»"); bad = True; continue
    old, new = paths(json.load(open(target))), paths(trim(live))
    # an empty list says nothing about its items, and "int" and "float" are both numbers
    norm = lambda s: {p.replace(":float", ":int") for p in s if not p.endswith("[]:empty")}
    old, new = norm(old), norm(new)
    gone, added = sorted(old - new), sorted(new - old)
    if gone:
        bad = True
        print(f"CAMBIATO {n}: campi che non ci sono più (il codice potrebbe leggerli): " + ", ".join(gone[:12]))
    if added:
        print(f"nuovi {n}: " + ", ".join(added[:12]))
    if not gone and not added:
        print(f"ok {n}")
sys.exit(1 if bad and mode != "record" else 0)
PY

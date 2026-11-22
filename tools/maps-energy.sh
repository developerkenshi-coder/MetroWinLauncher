#!/usr/bin/env sh
# Misura quanta energia usa Mappe in N minuti di navigazione (MT96), su un telefono o un emulatore collegato (adb), senza librerie in più.
#
#   tools/maps-energy.sh [minuti, 30 di base] [file.gpx]
#
# Prima avvia una guida (Mappe, Indicazioni, Avvia: anche simulata) e lascia lo schermo come lo terresti in auto. Lo script legge le statistiche di
# consumo di Android (`dumpsys batterystats`) all'inizio e alla fine e scrive la differenza: livello della batteria, stima in mAh del launcher
# (la riga "Uid" delle statistiche, con le parti: cpu, gps, schermo, radio), secondi di GPS e di schermo acceso. Con un file GPX la posizione
# si muove lungo il file (solo emulatore, con tools/maps-gpx-replay.sh, in ripetizione finché passa il tempo).
#
# Legge soltanto, a parte `RESET=1` che azzera prima le statistiche di Android (per partire da zero). Una prova su emulatore non vale per un
# telefono vero: l'emulatore non ha un modello di consumo e le righe "Uid" restano vuote. Per un numero vero serve il telefono scollegato dal
# cavo (`adb tcpip`/Wi-Fi) o `dumpsys battery unplug` e, alla fine, `dumpsys battery reset`. Non provato su telefono vero.
# Con più dispositivi: ANDROID_SERIAL=<numero di serie> tools/maps-energy.sh 30

PKG=com.metrowin.launcher
ADB=${ADB:-adb}
command -v "$ADB" >/dev/null 2>&1 || ADB=$HOME/Library/Android/sdk/platform-tools/adb
command -v "$ADB" >/dev/null 2>&1 || { echo "adb non trovato (ADB=percorso)"; exit 1; }
"$ADB" get-state >/dev/null 2>&1 || { echo "nessun dispositivo collegato"; exit 1; }
minutes=${1:-30}
gpx=${2:-}
here=$(cd "$(dirname "$0")" && pwd)

snapshot() {
  level=$("$ADB" shell dumpsys battery | tr -d '\r' | awk '/^ *level:/ { print $2 }')
  uid=$("$ADB" shell dumpsys package "$PKG" | tr -d '\r' | awk -F'[= ]' '/userId=/ { print $0; exit }' | sed 's/.*userId=\([0-9]*\).*/\1/')
  stats=$("$ADB" shell dumpsys batterystats --charged "$PKG" | tr -d '\r')
  line=$(printf '%s\n' "$stats" | grep -E "^ +Uid u0a$((uid - 10000)):" | head -1 | sed 's/^ *//')
  gps=$(printf '%s\n' "$stats" | grep -iE "gps" | head -3 | sed 's/^ *//' | tr '\n' ';')
  screen=$("$ADB" shell dumpsys batterystats --charged | tr -d '\r' | grep -E "Screen on:" | head -1 | sed 's/^ *//')
}

[ "${RESET:-0}" = 1 ] && "$ADB" shell dumpsys batterystats --reset >/dev/null
snapshot
level0=$level; line0=$line; gps0=$gps; screen0=$screen
t0=$(date +%s)
end=$((t0 + minutes * 60))
echo "inizio: batteria ${level0:-?}%, ${minutes} minuti"
if [ -n "$gpx" ]; then
  (
    while [ "$(date +%s)" -lt "$end" ]; do "$here/maps-gpx-replay.sh" "$gpx" 1 >/dev/null 2>&1 || break; done
  ) &
  replay=$!
fi
while [ "$(date +%s)" -lt "$end" ]; do sleep 5; done
[ -n "${replay:-}" ] && { kill "$replay" 2>/dev/null; wait "$replay" 2>/dev/null; }
snapshot
real=$(( ($(date +%s) - t0) / 60 ))
echo "fine: ${real} minuti, batteria ${level:-?}% (da ${level0:-?}%): ${level0:+$((level0 - level))} punti in meno"
echo "launcher prima:  ${line0:-nessuna riga Uid (senza un modello di consumo, come su emulatore)}"
echo "launcher dopo:   ${line:-nessuna riga Uid}"
echo "gps prima/dopo:  ${gps0:-—} / ${gps:-—}"
echo "schermo prima/dopo: ${screen0:-—} / ${screen:-—}"

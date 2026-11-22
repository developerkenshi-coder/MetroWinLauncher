#!/usr/bin/env sh
# Misura Mappe su un telefono o un emulatore collegato (adb), senza librerie né moduli in più (al posto di Macrobenchmark).
#
#   tools/maps-bench.sh startup [N]    avvio a freddo di Mappe, N volte (3 di base): `am start -W`, minimo, mediana, massimo in ms
#   tools/maps-bench.sh frames [S]     fotogrammi per S secondi (10 di base) mentre la mappa viene spostata: `dumpsys gfxinfo`
#                                      (fotogrammi, lenti, percentili). Per la navigazione: avvia prima una guida (anche simulata), poi lancia
#                                      "frames" con NOPAN=1, che non tocca lo schermo e misura quello che la guida disegna da sola.
#
# Solo legge e muove la mappa con `input`: non installa, non cambia impostazioni. Il numero di una prova su emulatore non vale per un telefono vero.
# Con più dispositivi: ANDROID_SERIAL=<numero di serie> tools/maps-bench.sh startup

PKG=com.metrowin.launcher
ACT=$PKG/.maps.MapsActivity
ADB=${ADB:-adb}
command -v "$ADB" >/dev/null 2>&1 || ADB=$HOME/Library/Android/sdk/platform-tools/adb
command -v "$ADB" >/dev/null 2>&1 || { echo "adb non trovato (ADB=percorso)"; exit 1; }
"$ADB" get-state >/dev/null 2>&1 || { echo "nessun dispositivo collegato"; exit 1; }

startup() {
  n=${1:-3}
  i=0
  : > /tmp/maps-bench-startup.$$
  while [ "$i" -lt "$n" ]; do
    "$ADB" shell am force-stop "$PKG"
    sleep 1
    "$ADB" shell am start -W -n "$ACT" | tr -d '\r' | awk '/TotalTime/ { print $2 }' >> /tmp/maps-bench-startup.$$
    sleep 2
    i=$((i + 1))
  done
  sort -n /tmp/maps-bench-startup.$$ | awk '
    { v[NR] = $1 }
    END {
      if (NR == 0) { print "nessuna misura"; exit 1 }
      printf "avvio a freddo di Mappe, %d prove: minimo %d ms, mediana %d ms, massimo %d ms\n", NR, v[1], v[int((NR + 1) / 2)], v[NR]
    }'
  rm -f /tmp/maps-bench-startup.$$
}

frames() {
  secs=${1:-10}
  "$ADB" shell am start -W -n "$ACT" >/dev/null
  sleep 2
  size=$("$ADB" shell wm size | tr -d '\r' | awk -F'[ x]' '/Physical/ { print $3 " " $4 }')
  w=${size% *}
  h=${size#* }
  [ -n "$w" ] && [ -n "$h" ] || { echo "dimensioni dello schermo non lette"; exit 1; }
  "$ADB" shell dumpsys gfxinfo "$PKG" reset >/dev/null
  end=$(( $(date +%s) + secs ))
  while [ "$(date +%s)" -lt "$end" ]; do
    if [ -z "$NOPAN" ]; then
      "$ADB" shell input swipe $((w / 2)) $((h / 2)) $((w / 4)) $((h / 3)) 400
      "$ADB" shell input swipe $((w / 4)) $((h / 3)) $((w / 2)) $((h / 2)) 400
    else
      sleep 1
    fi
  done
  "$ADB" shell dumpsys gfxinfo "$PKG" | tr -d '\r' | awk '/Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile/ { print }'
}

case "$1" in
  startup) startup "$2" ;;
  frames) frames "$2" ;;
  *) sed -n '2,10p' "$0"; exit 1 ;;
esac

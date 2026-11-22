#!/usr/bin/env bash
# The base path of Maps on the emulator, end to end (MT90): search a place, open its card, ask for the directions (the page Go, then Route), start the drive, end it.
#   tools/maps-e2e.sh [search words, "Duomo Milano" by default] [regex of the title of the result to open, ^Duomo$] [serial, emulator-5554]
# Needs the app installed (release or debug), python3, a network, and the language of the phone English or Italian. It reads the screen with
# `uiautomator dump` and finds each control by its text or description, so it follows the layout: no coordinates. Each step is told as ok or FAILED
# (with a picture in $OUT, /tmp/maps-e2e by default); the exit code is 0 only when all went well. The position is set to Milan, with `adb emu geo fix`.
# It changes nothing but the state of Maps (a search, a drive that is ended) and the position of the emulator. Not for a real phone (the position).
set -u
place=${1:-Duomo Milano}
result=${2:-^Duomo$}
serial=${3:-emulator-5554}
adb=${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}
out=${OUT:-/tmp/maps-e2e}
pkg=com.metrowin.launcher
mkdir -p "$out"
A() { "$adb" -s "$serial" "$@"; }

# The center "x y" of the first control whose text or description matches the regex ($1), or nothing.
where() {
  A exec-out uiautomator dump /dev/tty 2>/dev/null | python3 -I -c '
import re, sys
want = re.compile(sys.argv[1], re.I)
x = sys.stdin.read()
for m in re.finditer(r"<node[^>]*?text=\"([^\"]*)\"[^>]*?content-desc=\"([^\"]*)\"[^>]*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"", x):
    if want.search(m.group(1)) or want.search(m.group(2)):
        a, b, c, d = (int(m.group(i)) for i in (3, 4, 5, 6))
        print((a + c) // 2, (b + d) // 2)
        break
' "$1"
}

# Waits up to $2 seconds (20 by default) for a control; prints where it is.
wait_for() {
  local t=0 w
  while [ "$t" -lt "${2:-20}" ]; do
    w=$(where "$1")
    [ -n "$w" ] && { echo "$w"; return 0; }
    sleep 1; t=$((t + 1))
  done
  return 1
}

n=0
step() { # step "what" regex [seconds]: waits for the control and taps it
  n=$((n + 1))
  local w
  if w=$(wait_for "$2" "${3:-20}"); then A shell input tap $w; echo "ok   $n $1"; sleep 1
  else A exec-out screencap -p > "$out/step$n.png"; echo "FAILED $n $1 (no \"$2\" on the screen; picture in $out/step$n.png)"; exit 1; fi
}
check() { # check "what" regex [seconds]: waits for it without a tap
  n=$((n + 1))
  if wait_for "$2" "${3:-20}" >/dev/null; then echo "ok   $n $1"
  else A exec-out screencap -p > "$out/step$n.png"; echo "FAILED $n $1 (no \"$2\" on the screen; picture in $out/step$n.png)"; exit 1; fi
}

A emu geo fix 9.19 45.4642 >/dev/null
A shell am force-stop $pkg
A shell am start -n $pkg/.maps.MapsActivity >/dev/null
check "Maps is open (the bar: Explore, Go, Saved, More)" '^(Explore|Esplora)$' 30
# The first time a short guide opens over the map: close it.
w=$(where '^(Close|Chiudi)$'); [ -n "$w" ] && { A shell input tap $w; sleep 1; }
step "touch the search box" '^(Search a place|Cerca un luogo)$'
sleep 3
# The words and Enter; once more, after clearing the box, when the results do not come (the box may not have had the focus yet).
type_search() { A shell input text "$(printf '%s' "$place" | sed 's/ /%s/g')"; A shell input keyevent 66; }
type_search
if ! wait_for "$result" 12 >/dev/null; then
  A shell input keyevent KEYCODE_MOVE_END; for _ in $(seq 1 30); do A shell input keyevent 67; done
  type_search
fi
check "the results are there" "$result" 30
step "open the first result" "$result"
step "the card has Directions: tap it" '^(Directions|Indicazioni)$' 15
step "the page Go opens: ask for the route" '^(Route|Percorso)$' 15
check "the route has Start" '^(Start navigation|Avvia la navigazione|Avvia navigazione|Start|Avvia)$' 40
step "start the drive" '^(Start navigation|Avvia la navigazione|Avvia navigazione|Start|Avvia)$'
check "the drive is on (a button to end it)" '^(End|Stop|Termina|Esci|Exit)' 20
A exec-out screencap -p > "$out/drive.png"
step "end the drive" '^(End|Stop|Termina|Esci|Exit)'
A shell am force-stop $pkg
echo "all steps ok; pictures in $out"

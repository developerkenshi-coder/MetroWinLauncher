#!/usr/bin/env bash
# Plays a GPX file (or a route of Maps saved as GPX) to the emulator, one point a second, with the speed: the position of the phone moves along it (MT57).
# Use: tools/maps-gpx-replay.sh file.gpx [seconds between points, default 1] [adb serial, default the only emulator]
# Needs python3 and an emulator; each point is `adb emu geo fix <lon> <lat> <altitude> <satellites> <speed in knots>`.
set -eu
file=${1:?usage: maps-gpx-replay.sh file.gpx [step-seconds] [serial]}
step=${2:-1}
serial=${3:-emulator-5554}
adb=${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}
python3 -I - "$file" "$step" <<'PY' | while read -r lon lat knots; do
import math, re, sys
text = open(sys.argv[1], encoding="utf-8").read()
step = float(sys.argv[2])
pts = [(float(a), float(b)) for a, b in re.findall(r'<trkpt[^>]*?lat="([-0-9.]+)"[^>]*?lon="([-0-9.]+)"', text)]
pts += [(float(b), float(a)) for a, b in re.findall(r'<trkpt[^>]*?lon="([-0-9.]+)"[^>]*?lat="([-0-9.]+)"', text)]
if not pts:
    sys.exit("no <trkpt> in the file")
def meters(a, b):
    k = math.cos(math.radians(a[0]))
    return math.hypot((b[0] - a[0]) * 111195, (b[1] - a[1]) * 111195 * k)
for i, p in enumerate(pts):
    q = pts[i + 1] if i + 1 < len(pts) else p
    r = pts[i - 1] if i and q == p else p
    d = meters(r if q == p else p, p if q == p else q)
    print(p[1], p[0], round(d / step * 1.94384, 1))
PY
  "$adb" -s "$serial" emu geo fix "$lon" "$lat" 120 12 "$knots" >/dev/null
  sleep "$step"
done

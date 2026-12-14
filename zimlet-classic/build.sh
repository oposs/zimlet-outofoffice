#!/bin/bash
# Build dist/ch_oetiker_ooo_persona.zip (Classic UI zimlet) from
# zimlet-classic/ch_oetiker_ooo_persona and shared/personaooo-config.js.
# All files sit at the top level of the zip; -FS drops entries whose source is gone.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
NAME=ch_oetiker_ooo_persona
OUT="$ROOT/dist/$NAME.zip"

mkdir -p "$ROOT/dist"
zip -q -X -j -FS "$OUT" "$HERE/$NAME"/* "$ROOT/shared/personaooo-config.js"
echo "$OUT"

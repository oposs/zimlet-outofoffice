#!/bin/bash
# Build dist/zimbra-zimlet-personaooo.zip (Modern UI zimlet) from
# zimlet-modern/zimbra-zimlet-personaooo and shared/personaooo-config.js.
# The served index.js is the shared module followed by the zimlet code, in one
# function scope: the Modern client concatenates all zimlets into one script,
# so nothing leaks into the shared global scope, and the module's
# `module.exports` branch stays off. The zip gets exactly the files listed
# below (no glob over the staging dir, so leftovers there are never packed);
# -FS drops zip entries not listed.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/.." && pwd)"
NAME=zimbra-zimlet-personaooo
SRC="$HERE/$NAME"
STAGE="$ROOT/dist/$NAME"
OUT="$ROOT/dist/$NAME.zip"

mkdir -p "$STAGE"
{
    printf '(function () {\nvar module;\n'
    cat "$ROOT/shared/personaooo-config.js"
    cat "$SRC/personaooo-modern.js"
    printf '}());\n'
} > "$STAGE/index.js"
cp "$SRC/$NAME.xml" "$SRC/$NAME.properties" "$SRC/${NAME}_de.properties" "$STAGE/"
zip -q -X -j -FS "$OUT" "$STAGE/index.js" "$STAGE/$NAME.xml" \
    "$STAGE/$NAME.properties" "$STAGE/${NAME}_de.properties"
echo "$OUT"

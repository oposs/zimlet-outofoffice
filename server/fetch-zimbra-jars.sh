#!/bin/bash
# Fetch the Zimbra jars needed to compile the extension from the public
# Zimbra apt repository and copy them into server/zimbra-jars/.
# Usage: fetch-zimbra-jars.sh [version]   (default 10.1.21)
set -euo pipefail

VERSION="${1:-10.1.21}"
REPO=https://repo.zimbra.com/apt/1010-ne
INDEX="$REPO/dists/jammy/zimbra/binary-amd64/Packages.gz"
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="$HERE/zimbra-jars"
SCRATCH="${TMPDIR:-/tmp}/zimbra-jars-$VERSION"

mkdir -p "$SCRATCH/debs" "$SCRATCH/x" "$OUT"
curl -sSfo "$SCRATCH/Packages.gz" "$INDEX"

# Print the pool path of the newest build of package $1 at version $VERSION.
# The third-party library package is only republished when its contents change,
# so it may have no build at $VERSION; then use its newest build (see below).
find_deb() {
    zcat "$SCRATCH/Packages.gz" | awk -v RS= -v p="$1" -v v="$VERSION" '
        {
            n = split($0, l, "\n"); name = ""; ver = ""; file = ""
            for (i = 1; i <= n; i++) {
                if (l[i] ~ /^Package: /)  name = substr(l[i], 10)
                if (l[i] ~ /^Version: /)  ver  = substr(l[i], 10)
                if (l[i] ~ /^Filename: /) file = substr(l[i], 11)
            }
            if (name == p && (v == "" || index(ver, v ".") == 1)) print ver, file
        }' | sort -V | tail -n 1 | cut -d' ' -f2
}

# Jars live in these packages (verified for 10.1.21).
for pkg in zimbra-common-core-jar zimbra-common-core-libs; do
    path="$(find_deb "$pkg")"
    if [ -z "$path" ] && [ "$pkg" = zimbra-common-core-libs ]; then
        path="$(VERSION= find_deb "$pkg")"
        echo "no $pkg build for $VERSION, using the newest available" >&2
    fi
    [ -n "$path" ] || { echo "no $pkg found for version $VERSION" >&2; exit 1; }
    deb="$SCRATCH/debs/$(basename "$path")"
    [ -f "$deb" ] || curl -sSfo "$deb" "$REPO/$path"
    echo "using $(basename "$deb")"
    # Extract file contents only; maintainer scripts are never run.
    dpkg-deb -x "$deb" "$SCRATCH/x"
done

JARS="$SCRATCH/x/opt/zimbra/lib/jars"
for pat in zimbrastore.jar zimbracommon.jar zimbrasoap.jar zimbraclient.jar \
           'apache-jsieve-core*.jar' 'mail-*.jar' 'json*.jar' 'guava*.jar' \
           'activation*.jar' 'log4j-*.jar'; do
    # shellcheck disable=SC2086
    found=$(cd "$JARS" && ls $pat 2>/dev/null | grep -v '^jersey' || true)
    [ -n "$found" ] || { echo "jar not found: $pat" >&2; exit 1; }
    for f in $found; do cp "$JARS/$f" "$OUT/"; echo "copied $f"; done
done

# The Zimbra JVM is the zimbra-openjdk package (not in this repo); report the
# minimum version the Zimbra packages depend on and the bytecode level used.
zcat "$SCRATCH/Packages.gz" | grep -ho 'zimbra-openjdk ([^)]*)' | sort -u |
    sed 's/^/Java dependency: /'

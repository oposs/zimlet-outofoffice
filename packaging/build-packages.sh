#!/bin/bash
# Build dist/personaooo-zimbra_*.deb and dist/personaooo-zimbra-*.rpm with nfpm in podman.
# Requires the JAR (`server/build.sh package`) and both zimlet zips
# (zimlet-classic/build.sh, zimlet-modern/build.sh); fails if one is missing.
# Other zips in dist/ are not packaged.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
JAR=server/extension/target/personaooo.jar
[ -f "$JAR" ] || { echo "missing $JAR: run server/build.sh package first" >&2; exit 1; }
ZIMLETS="dist/ch_oetiker_personaooo.zip dist/zimbra-zimlet-personaooo.zip"
for z in $ZIMLETS; do
    [ -f "$z" ] || { echo "missing $z: run zimlet-classic/build.sh and zimlet-modern/build.sh first" >&2; exit 1; }
done

VERSION="$(git describe --tags --always | sed 's/^v//')"
case "$VERSION" in [0-9]*) ;; *) VERSION="0.0.0+$VERSION" ;; esac

mkdir -p dist
rm -rf dist/stage
mkdir -p dist/stage/zimlets
cp "$JAR" dist/stage/personaooo.jar
for z in $ZIMLETS; do cp "$z" dist/stage/zimlets/; done
echo "version $VERSION; zimlets: $(ls dist/stage/zimlets | tr '\n' ' ')"

# nfpm paths are relative to the working directory, which is dist/ plus packaging/
sed 's#stage/#dist/stage/#' packaging/nfpm.yaml > dist/stage/nfpm.yaml
for fmt in deb rpm; do
    podman run --rm --cpus=4 --entrypoint nfpm \
        -v "$ROOT":/work:Z -w /work \
        -e VERSION="$VERSION" \
        docker.io/goreleaser/nfpm \
        package --config dist/stage/nfpm.yaml --packager "$fmt" --target dist/
done
ls -l dist/*.deb dist/*.rpm

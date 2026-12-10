#!/bin/bash
# Build dist/zimbra-personaooo_*.deb and dist/zimbra-personaooo-*.rpm with nfpm in podman.
# Requires the JAR: run `server/build.sh package` first (server/extension/target/personaooo.jar).
# Zimlet zips (dist/*.zip) are included when present; none is not an error.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
JAR=server/extension/target/personaooo.jar
[ -f "$JAR" ] || { echo "missing $JAR: run server/build.sh package first" >&2; exit 1; }

VERSION="$(git describe --tags --always | sed 's/^v//')"
case "$VERSION" in [0-9]*) ;; *) VERSION="0.0.0+$VERSION" ;; esac

mkdir -p dist
rm -rf dist/stage
mkdir -p dist/stage/zimlets
cp "$JAR" dist/stage/personaooo.jar
shopt -s nullglob
for z in dist/*.zip; do cp "$z" dist/stage/zimlets/; done
shopt -u nullglob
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

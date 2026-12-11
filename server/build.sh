#!/bin/bash
# Build server/extension/target/personaooo.jar inside a Java 17 Maven container.
# Run fetch-zimbra-jars.sh first.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
# PERSONAOOO_M2_CACHE: Maven repository cache, kept between builds.
CACHE="${PERSONAOOO_M2_CACHE:-${XDG_CACHE_HOME:-$HOME/.cache}/personaooo-m2}"
mkdir -p "$CACHE"
[ $# -gt 0 ] || set -- clean package

[ -d "$HERE/zimbra-jars" ] || { echo "run fetch-zimbra-jars.sh first" >&2; exit 1; }

podman run --rm --cpus=4 \
    -v "$HERE":/build:Z \
    -v "$CACHE":/root/.m2:Z \
    -w /build \
    docker.io/library/maven:3-eclipse-temurin-17 \
    mvn -B -T4 -Dmaven.repo.local=/root/.m2/repository "$@"

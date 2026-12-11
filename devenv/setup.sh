#!/bin/bash
# Local Zimbra 10.1 development container (rootless podman, systemd as PID 1).
#
#   setup.sh build      build the base image
#   setup.sh create     create and start the container (no Zimbra yet)
#   setup.sh install    run the Zimbra installer non-interactively, then upgrade
#   setup.sh upgrade    apt dist-upgrade to the newest 10.1.x patch, restart Zimbra
#   setup.sh snapshot   stop Zimbra, save the container root as $SNAPSHOT
#   setup.sh restore    unpack that snapshot into a freshly created container
#   setup.sh start|stop|status|shell
#
# Environment: ZIMBRA_DEV_STATE (default $HOME/.cache/personaooo-dev)
# must contain download/zcs-NETWORK-10.1.0_*.UBUNTU22_64.*.tgz and license-key.
# ZIMBRA_DEV_SNAPSHOT (default $ZIMBRA_DEV_STATE/snapshot.tar.zst): the
# snapshot file, written readable for all users of the host (mode 0644).
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
STATE="${ZIMBRA_DEV_STATE:-$HOME/.cache/personaooo-dev}"
SNAPSHOT="${ZIMBRA_DEV_SNAPSHOT:-$STATE/snapshot.tar.zst}"
NAME=zimbra-dev
IMAGE=localhost/zimbra-dev-base:22.04

c() { podman exec "$NAME" "$@"; }

cmd_build() {
    taskset -c 0-3 podman build --cpuset-cpus=0-3 -t "$IMAGE" -f "$HERE/Containerfile" "$HERE"
}

cmd_create() {
    local image="${1:-$IMAGE}"
    podman run -d --name "$NAME" \
        --systemd=always --pid=private \
        --hostname zimbra-dev.local \
        --cpus=4 --memory=8g \
        -p 127.0.0.1:8443:443 -p 127.0.0.1:7071:7071 -p 127.0.0.1:2525:25 \
        -v "$STATE/download:/srv/download:ro" \
        "$image"
}

cmd_install() {
    local tgz key="$STATE/license-key"
    tgz="$(cd "$STATE/download" && ls zcs-NETWORK-10.1.*UBUNTU22_64*.tgz | head -n1)"
    [ -r "$key" ] || { echo "missing $key" >&2; exit 1; }

    echo "== unpack $tgz"
    c bash -c "mkdir -p /root/zcs && tar xzf /srv/download/$tgz -C /root/zcs --strip-components=1"

    echo "== installer answers (license key appended inside the container)"
    podman cp "$HERE/zmsetup.conf.in" "$NAME:/root/zmsetup.conf"
    podman exec -i "$NAME" sh -c 'umask 077; k=$(tr -cd "A-Za-z0-9"); printf "LICENSEKEY=%s\n" "$k" >> /root/zmsetup.conf; chmod 600 /root/zmsetup.conf' < "$key"

    echo "== install.sh (log: /root/install.out in the container)"
    c bash -c 'cd /root/zcs && ./install.sh /root/zmsetup.conf </dev/null >/root/install.out 2>&1'
    cmd_upgrade
}

# Bring all Zimbra packages to the newest 10.1.x build in the 1010-ne repo
# (the installer added it to /etc/apt/sources.list.d/zimbra.list).
cmd_upgrade() {
    echo "== before upgrade"
    versions
    c bash -c 'apt-get update -q && DEBIAN_FRONTEND=noninteractive apt-get -y -q dist-upgrade' \
        > "$STATE/apt-upgrade.log" 2>&1
    echo "== restart"
    c su - zimbra -c 'zmcontrol restart'
    echo "== after upgrade"
    versions
}

versions() {
    c su - zimbra -c 'zmcontrol -v'
    c dpkg -l 'zimbra-patch*' | grep '^ii'
}

# Not podman commit: LDAP's LMDB file is an 80 GB sparse file, which commit
# writes out in full. GNU tar --sparse keeps the holes in both directions.
SNAP_EXCLUDES=(--exclude=./proc --exclude=./sys --exclude=./dev --exclude=./run
    --exclude=./tmp --exclude=./srv/download --exclude=./etc/hosts
    --exclude=./etc/hostname --exclude=./etc/resolv.conf)

cmd_snapshot() {
    c su - zimbra -c 'zmcontrol stop'
    c tar --sparse --one-file-system -C / -cpf - "${SNAP_EXCLUDES[@]}" . \
        | (umask 022; mkdir -p "$(dirname "$SNAPSHOT")"; zstd -q -T4 -o "$SNAPSHOT.new")
    chmod 0644 "$SNAPSHOT.new"
    mv "$SNAPSHOT.new" "$SNAPSHOT"
    c su - zimbra -c 'zmcontrol start'
    du -h "$SNAPSHOT"
}

# Expects a container just made by "create" (base image, Zimbra not installed).
cmd_restore() {
    zstd -dc "$SNAPSHOT" | podman exec -i "$NAME" tar --sparse -xpf - -C /
    podman restart -t 120 "$NAME"
}

case "${1:-}" in
    build)    cmd_build ;;
    create)   shift; cmd_create "$@" ;;
    install)  cmd_install ;;
    upgrade)  cmd_upgrade ;;
    snapshot) cmd_snapshot ;;
    restore)  cmd_restore ;;
    start)    podman start "$NAME" ;;
    stop)     podman stop -t 120 "$NAME" ;;
    status)   c su - zimbra -c 'zmcontrol status' ;;
    shell)    podman exec -it "$NAME" bash ;;
    *)        sed -n '2,14p' "$0"; exit 1 ;;
esac

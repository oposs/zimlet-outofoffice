#!/bin/sh
# Point the container at dnsmasq and hand podman's resolvers to dnsmasq as
# upstream. Runs at every boot because podman rewrites /etc/resolv.conf.
set -e
if ! grep -q '^nameserver 127\.0\.0\.1$' /etc/resolv.conf; then
    grep '^nameserver' /etc/resolv.conf > /etc/resolv.dnsmasq
fi
[ -s /etc/resolv.dnsmasq ] || echo 'nameserver 10.0.2.3' > /etc/resolv.dnsmasq
search=$(grep '^search' /etc/resolv.conf || true)
{ echo 'nameserver 127.0.0.1'; [ -n "$search" ] && echo "$search"; } > /etc/resolv.conf.new
cat /etc/resolv.conf.new > /etc/resolv.conf

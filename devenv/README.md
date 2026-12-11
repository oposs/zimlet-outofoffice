# Zimbra development container

A single-server Zimbra 10.1 Network Edition in a rootless podman container,
with systemd as PID 1. Used to test the personaooo extension and zimlets.
Nothing here talks to a real mail server.

## Inputs

`$ZIMBRA_DEV_STATE` (default `$HOME/.cache/personaooo-dev`) holds:

- `download/zcs-NETWORK-10.1.0_GA_4655.UBUNTU22_64.20240819064312.tgz`, the
  installer (mounted read-only at `/srv/download`)
- `license-key`, mode 0600: the Zimbra 10.1 license key. `setup.sh install`
  feeds it to the container on stdin and appends it to `/root/zmsetup.conf`
  (mode 0600) inside the container. It is never passed on the host command
  line and never written to this repository.

The license key is activated online during install. Each fresh install
activates it again; licenses do not support many activations, so take a
snapshot after the first install and reset from it instead of reinstalling.
The container's `/root/zmsetup.conf` and `/opt/zimbra/config.*` contain
the key, and so does the snapshot. The snapshot is shared on purpose: it is
written to `$ZIMBRA_DEV_SNAPSHOT` (default
`$ZIMBRA_DEV_STATE/snapshot.tar.zst`), readable for every user of the
host, so others can reset their own dev container from it without
activating the key again.

## Install

```sh
devenv/setup.sh build      # base image: Ubuntu 22.04, systemd, dnsmasq, swaks
devenv/setup.sh create     # start container zimbra-dev
devenv/setup.sh install    # about 25 min; log in the container at /root/install.out
devenv/setup.sh snapshot   # $ZIMBRA_DEV_SNAPSHOT, about 1.7 GB
```

`install` runs `install.sh /root/zmsetup.conf` without a terminal; the
answers are in `zmsetup.conf.in`. The installer installs its bundled 10.1.0
packages and pulls `zimbra-patch` and the other patch packages from
`repo.zimbra.com/apt/1010-ne`. `install` then runs `upgrade`:
`apt-get update && apt-get -y dist-upgrade` and `zmcontrol restart`, which
takes every Zimbra package to the newest 10.1.x build in the repository.
`setup.sh upgrade` repeats that step on its own.

## Start, stop, reset

```sh
devenv/setup.sh start
devenv/setup.sh stop       # podman stop, 120 s grace for zmcontrol
devenv/setup.sh status     # zmcontrol status
devenv/setup.sh shell
```

All state lives in the container's own filesystem, so `stop` and `start`
keep it.

**Untested:** a snapshot was taken (`setup.sh snapshot`, 1.7 GB), but
`setup.sh restore` and the reset below have never been run. Treat them as a
sketch and check the result (`setup.sh status`, a web login) the first time.
The intended reset is to remove the container, create a fresh one and unpack
the snapshot into it:

```sh
podman rm -f zimbra-dev
devenv/setup.sh create
devenv/setup.sh restore
```

The snapshot is a `tar --sparse` of the container root, not `podman commit`:
LDAP's `data.mdb` is an 80 GB sparse file (under 1 MB used) and
`podman commit` writes it out in full (a 90 GB image).

## Ports (localhost only)

| Host             | Container | Service            |
|------------------|-----------|--------------------|
| 127.0.0.1:8443   | 443       | web client (proxy) |
| 127.0.0.1:7071   | 7071      | admin console      |
| 127.0.0.1:2525   | 25        | SMTP               |

Web client: <https://localhost:8443/>, admin console:
<https://localhost:7071/>. The certificate is self-signed.

## Accounts and passwords (DEV ONLY, throwaway)

| Account                   | Password          | Notes                       |
|---------------------------|-------------------|-----------------------------|
| admin@zimbra-dev.local    | DevOnly-Admin-1   | global admin                |
| user1@zimbra-dev.local    | DevOnly-User-1    | alias info@zimbra-dev.local |
| user2@zimbra-dev.local    | DevOnly-User-2    | sender for tests            |
| LDAP (all bind users)     | DevOnlyLdap1      |                             |

The test accounts are created after install:

```sh
podman exec zimbra-dev su - zimbra -c '
  zmprov ca user1@zimbra-dev.local DevOnly-User-1
  zmprov aaa user1@zimbra-dev.local info@zimbra-dev.local
  zmprov ca user2@zimbra-dev.local DevOnly-User-2
  zmprov mcf zimbraMtaRecipientDelimiter +'
```

## Test mail

`swaks` is installed in the container:

```sh
podman exec zimbra-dev swaks --server 127.0.0.1 \
    --from user2@zimbra-dev.local --to user1+test@zimbra-dev.local \
    --header 'Subject: test'
```

## Probe extension

```sh
server/fetch-zimbra-jars.sh      # once, if server/zimbra-jars/ is empty
server/build.sh
podman exec zimbra-dev mkdir -p /opt/zimbra/lib/ext/oposs-personaooo
podman cp server/extension/target/personaooo.jar \
    zimbra-dev:/opt/zimbra/lib/ext/oposs-personaooo/personaooo.jar
podman exec zimbra-dev su - zimbra -c 'zmmailboxdctl restart'
```

## Container notes

- `--pid=private` is required: the host `containers.conf` sets `pidns =
  "host"`, which stops systemd from running as PID 1.
- DNS: `zimbra-dev-dns.service` points `/etc/resolv.conf` at dnsmasq on
  127.0.0.1 at every boot and hands podman's resolvers to dnsmasq as
  upstream. dnsmasq serves the MX record for `zimbra-dev.local`; the A record
  comes from the `/etc/hosts` line podman writes for `--hostname`.
- Limits: `--cpus=4 --memory=8g`. Not installed: dnscache (dnsmasq covers
  DNS), amavis/antivirus/antispam, convertd, archiving, onlyoffice.

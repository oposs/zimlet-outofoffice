# personaooo: per-persona out-of-office replies for Zimbra

[![CI](https://github.com/oposs/zimlet-outofoffice/actions/workflows/ci.yml/badge.svg)](https://github.com/oposs/zimlet-outofoffice/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/oposs/zimlet-outofoffice)](https://github.com/oposs/zimlet-outofoffice/releases/latest)

Zimbra's built-in out-of-office reply has one text per account and always
answers from the primary address. personaooo gives each persona (a Zimbra
identity with its own address, an alias such as `info@example.com` or a plus
address such as `jane+sales@example.com`) its own reply: own text, own time
window, sent from the persona's address and display name. Mail to the primary
address gets no persona reply.

Developed and tested on Zimbra 10.1.21 Network Edition.

![Persona Out of Office in the Modern web client](docs/screenshot-modern.png)

![Persona Out of Office in the Classic web client](docs/screenshot-classic.png)

## Install

On every mailbox server, add the oposs package repository and install
`oposs-personaooo-zimbra`.

Debian and Ubuntu:

```sh
sudo install -d -m 0755 /etc/apt/keyrings
sudo curl -fsSL -o /etc/apt/keyrings/gitea-oposs.asc https://gitea.oetiker.ch/api/packages/oposs/debian/repository.key
echo "deb [signed-by=/etc/apt/keyrings/gitea-oposs.asc] https://gitea.oetiker.ch/api/packages/oposs/debian stable main" | sudo tee /etc/apt/sources.list.d/oposs.list
sudo apt update && sudo apt install oposs-personaooo-zimbra
```

RHEL, Rocky and Alma, with dnf4 and dnf5 alike:

```sh
sudo curl -fsSL -o /etc/yum.repos.d/oposs.repo https://gitea.oetiker.ch/api/packages/oposs/rpm.repo
sudo dnf install oposs-personaooo-zimbra
```

The .deb and .rpm are also on the
[releases page](https://github.com/oposs/zimlet-outofoffice/releases/latest).
The package deploys both zimlets, enabled in no COS. Then, as root, restart
mailboxd and enable the zimlets for each COS that gets the admin hook:

```sh
su - zimbra -c 'zmmailboxdctl restart'
su - zimbra -c 'zmprov mc <cos> +zimbraZimletAvailableZimlets +ch_oetiker_ooo_persona +zimbraZimletAvailableZimlets +oetikerch-zimlet-ooo-persona'
su - zimbra -c 'zmprov fc zimlet && zmprov fc cos && zmprov fc account'
```

Then enable the admin hook (`personaooo;` in `zimbraAdminSieveScriptBefore`)
as described in [docs/INSTALL.md](docs/INSTALL.md), which also covers
multi-server installations, upgrades and removal.

## Components

- `server/`: Zimbra server extension `personaooo.jar` (Java 17, Maven). It
  registers the sieve command `personaooo`, which the admin enables with the
  line `personaooo;` in `zimbraAdminSieveScriptBefore` of a COS, domain or
  account. It matches the persona from the message headers, applies the skip
  rules of Zimbra's own out-of-office (including its "direct recipient"
  rule), remembers whom it answered and sends the reply to the envelope
  sender, as Zimbra's own reply does.
- `zimlet-classic/`: zimlet `ch_oetiker_ooo_persona` for the Classic web
  client, a section under *Preferences*.
- `zimlet-modern/`: zimlet `oetikerch-zimlet-ooo-persona` for the Modern web
  client, a dialog opened from the gear menu.
- `shared/personaooo-config.js`: configuration module used by both zimlets.
  The settings are stored as JSON in the zimlet user property
  `ch_oetiker_ooo_persona:config`.
- `packaging/`: the `oposs-personaooo-zimbra` .deb and .rpm (nfpm), with the
  JAR, both zimlet zips and the docs. Removal is refused while the admin hook
  is still set.
- `devenv/`: Zimbra 10.1 development container (podman).

## Build

```sh
server/fetch-zimbra-jars.sh      # once
server/build.sh package
zimlet-classic/build.sh
zimlet-modern/build.sh
packaging/build-packages.sh      # dist/*.deb, dist/*.rpm
```

The build host needs podman and zip.

## Documentation

- [docs/INSTALL.md](docs/INSTALL.md): build, install, activation, upgrade,
  uninstall.
- [docs/HOW-IT-WORKS.md](docs/HOW-IT-WORKS.md): overview of the design, the
  reply rules and the user settings.
- [docs/DESIGN.md](docs/DESIGN.md): why it is built this way on Zimbra, and
  the alternatives that were rejected.
- [docs/spike-findings.md](docs/spike-findings.md): test results on Zimbra
  10.1.21.
- [devenv/README.md](devenv/README.md): the development container.

## Built-in out-of-office

Zimbra's built-in out-of-office reply keeps answering mail to the primary
address. When a persona replies, the built-in reply skips that sender, for
this message and for the cache period (`zimbraPrefOutOfOfficeCacheDuration`,
default 7 days).

## License

GPL-2.0-or-later, Copyright (C) 2026 Oetiker+Partner AG. See
[LICENSE](LICENSE).

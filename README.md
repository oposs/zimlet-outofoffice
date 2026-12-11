# personaooo: per-persona out-of-office replies for Zimbra

Zimbra's built-in out-of-office reply has one text per account and always
answers from the primary address. personaooo gives each persona (a Zimbra
identity with its own address, an alias such as `info@example.com` or a plus
address such as `jane+sales@example.com`) its own reply: own text, own time
window, sent from the persona's address and display name. Mail to the primary
address gets no persona reply.

Developed and tested on Zimbra 10.1.21 Network Edition.

## Components

- `server/`: Zimbra server extension `personaooo.jar` (Java 17, Maven). It
  registers the sieve command `personaooo`, which the admin enables with the
  line `personaooo;` in `zimbraAdminSieveScriptBefore` of a COS, domain or
  account. It matches the persona from the message headers, applies the skip
  rules of Zimbra's own out-of-office (including its "direct recipient"
  rule), remembers whom it answered and sends the reply to the envelope
  sender, as Zimbra's own reply does.
- `zimlet-classic/`: zimlet `ch_oetiker_personaooo` for the Classic web
  client, a section under *Preferences*.
- `zimlet-modern/`: zimlet `zimbra-zimlet-personaooo` for the Modern web
  client, a dialog opened from the gear menu.
- `shared/personaooo-config.js`: configuration module used by both zimlets.
  The settings are stored as JSON in the zimlet user property
  `ch_oetiker_personaooo:config`.
- `packaging/`: the `personaooo-zimbra` .deb and .rpm (nfpm), with the JAR,
  both zimlet zips and the docs. Removal is refused while the admin hook is
  still set.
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
- [docs/spike-findings.md](docs/spike-findings.md): test results on Zimbra
  10.1.21.
- [devenv/README.md](devenv/README.md): the development container.

## Known limitation

Zimbra's built-in out-of-office reply is not suppressed. When a user has it
enabled, mail to a persona can get both replies. Both zimlets show a hint in
that case.

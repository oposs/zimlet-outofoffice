# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
except that the first subsection is called `New` rather than `Added`. The release
workflow matches on `### New`; renaming it silently drops the section from the
release notes.

This project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### New

### Changed

### Fixed

## 0.9.3 - 2026-12-27

### Fixed

- Security: a malformed persona configuration could exhaust the memory of the mailbox server. The package now brings its own current JSON library (org.json 20261213) instead of using the old one that Zimbra ships (CVE-2022-45688, CVE-2023-5072). Restart mailboxd after the upgrade to load it.

## 0.9.2 - 2026-12-17

### Fixed

- With Zimbra 10.1.23 (Modern UI 5.0.0) the "Persona Out of Office" entry was missing from the gear menu of the Modern web client. It is back, with its suitcase icon.

## 0.9.1 - 2026-12-15

### Fixed

- The out-of-office settings listed a persona's "When sent to" addresses (Preferences, Accounts, persona) even while that option was off. An address that belongs to another persona then showed up under both, and mail to it could get the wrong persona's reply. For a persona saved with such an address, change and save its settings once to update the stored addresses.

## 0.9.0 - 2026-12-15

### Changed

- The footer of the persona settings in both web clients now reads `personaooo <version> · made by OP`, with OP linking to oetiker.ch.
- The "Persona Out of Office" entry in the Modern web client's gear menu shows a suitcase icon instead of the OP monogram.

### Fixed

- Upgrading the package no longer enables the zimlets in COS default. `zmzimletctl deploy` enables a zimlet there whenever its version changes, not only on the first deploy; the upgrade now puts COS default back as it was. Earlier upgrades left them enabled there: if they should not be, take them out with `zmprov mc default -zimbraZimletAvailableZimlets +ch_oetiker_ooo_persona -zimbraZimletAvailableZimlets +oetikerch-zimlet-ooo-persona`.

## 0.8.1 - 2026-12-14

### New

- The "Persona Out of Office" entry in the Modern web client's gear menu has an "OP" icon, like the other entries of that menu.

## 0.8.0 - 2026-12-14

### New

- The persona settings page in both web clients ends with the zimlet version and a link to Oetiker+Partner AG, for example `personaooo 0.8.0 · Oetiker+Partner AG`.

### Changed

- The zimlets are renamed to `ch_oetiker_ooo_persona` (Classic) and `oetikerch-zimlet-ooo-persona` (Modern), and the settings are stored as `ch_oetiker_ooo_persona:config`. After the upgrade, undeploy the old zimlets as zimbra (`zmzimletctl undeploy ch_oetiker_personaooo`, `zmzimletctl undeploy ch-oetiker-personaooo`) and enable the new ones per COS; persona settings made with 0.1.x are not carried over.

## 0.1.2 - 2026-12-14

### Changed

- Removing the package with `PERSONAOOO_FORCE_REMOVE=1` no longer undeploys the zimlets, since other mailbox servers may still use them; it prints the `zmzimletctl undeploy` commands to run once the package is gone from every server.
- The "already replied" memory of a mailbox now holds at most 5000 senders over all personas. On a very busy persona address, a sender can get a reply again once 5000 newer senders were answered.
- docs/INSTALL.md, section Upgrade: a new check that Zimbra's normal Out of Office reply is still skipped for senders who got a persona reply. If a Zimbra upgrade breaks that, `mailbox.log` shows `personaooo could not suppress the built-in reply to=<addr>`.

### Fixed

- Prepared for Zimbra 10.1.23 (Modern UI 5.0.0): the "Persona Out of Office" item in the Modern web client's gear menu would not open its dialog there. Earlier Zimbra 10.1 releases are not affected.
- A normal package removal left `+ch_oetiker_personaooo` and `+ch-oetiker-personaooo` in `zimbraZimletAvailableZimlets` of COS and accounts, so a later install found the zimlets enabled again. The removal now deletes these values and prints `zimlets removed from zimbraZimletAvailableZimlets of N COS/accounts.`

## 0.1.1 - 2026-12-11

### Changed

- The package now deploys both zimlets on install and undeploys them on removal. A first install enables them in no COS (enable them per COS with `zimbraZimletAvailableZimlets`), an upgrade keeps the COS settings, and if the installed zimlets cannot be listed the package deploys nothing and prints the commands instead. The install output ends with the mailboxd restart command.
- The package is now called `oposs-personaooo-zimbra`; its zimlet zips are in `/usr/share/oposs-personaooo-zimbra/`. Remove `personaooo-zimbra` before installing it.
- The server extension moved to `/opt/zimbra/lib/ext/oposs-personaooo/`.
- The hint in the settings, shown when the normal Out of Office reply is on, now says that a sender with a persona reply gets no normal reply within the reply interval (`zimbraPrefOutOfOfficeCacheDuration`, default 7 days).

### Fixed

- Mail to a persona got two out-of-office replies when the user also had Zimbra's normal Out of Office reply on: the persona's and the normal one from the primary address. Now only the persona replies, also to repeat mail and after the normal reply was switched on or edited, and the normal reply skips that sender within `zimbraPrefOutOfOfficeCacheDuration`.

## 0.1.0 - 2026-12-11

### New

- Per-persona out-of-office replies for Zimbra 10.1: each persona (an identity with an alias or plus address) has its own reply text and time window, and the reply is sent from the persona's address, once per sender.
- Server extension `personaooo.jar` with the sieve command `personaooo`, enabled by the admin line `personaooo;` in `zimbraAdminSieveScriptBefore`. It follows the skip rules of Zimbra's own out-of-office reply.
- Settings in the Classic web client (zimlet `ch_oetiker_personaooo`, under Preferences) and in the Modern web client (zimlet `ch-oetiker-personaooo`, in the gear menu), in English and German.
- Package `personaooo-zimbra` as .deb and .rpm, in the oposs package repository on gitea.oetiker.ch and on the GitHub release. It refuses removal while the admin line is still set.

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

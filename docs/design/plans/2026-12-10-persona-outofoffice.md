# Per-Persona Out-of-Office Implementation Plan

> Superseded by [docs/DESIGN.md](../../DESIGN.md), which describes the design
> as built. This file is kept as the original plan; package and directory
> names are updated to the current ones.

**Goal:** Users of Zimbra 10 configure a separate out-of-office reply per persona in the Classic and Modern UI; a small server extension sends it from the persona's address, once per sender per cache period.

**Architecture:** A Java server extension registers one sieve action `personaooo`, called from `zimbraAdminSieveScriptBefore` (set manually per COS). It reads the configuration from the user's Zimlet properties, keeps dedup state in mailbox metadata, and sends the reply. All decision logic lives in a Zimbra-free `core` module with unit tests; a thin `extension` module binds it to Zimbra. Two UI zimlets (Classic, Modern) share one JS config module and write the same Zimlet property.

**Tech Stack:** Java 17 (Zimbra 10 JVM), Maven in a podman container, JUnit 5, org.json, javax.mail; nfpm for .deb/.rpm; plain JS for the Classic zimlet; Preact + `zimlet-cli` for the Modern zimlet; `node:test` for shared JS.

**Spec:** `docs/design/specs/2026-12-10-persona-outofoffice-design.md`

## Global Constraints

- Target Zimbra Collaboration 10.1.x Network Edition.
- No Zimbra files patched, no database tables, no LDAP schema changes. The package never edits LDAP.
- Mail delivery must never depend on the extension: the action catches every exception, logs it via `ZimbraLog.filter`, and returns.
- Extension directory: `/opt/zimbra/lib/ext/oposs-personaooo/personaooo.jar`; extension name and sieve command name: `personaooo`.
- Admin hook (manual, documented): `zmprov mc <cos> zimbraAdminSieveScriptBefore 'personaooo;'` (exact `require` line fixed by Task 2).
- Shared Zimlet property: zimlet name `ch_oetiker_personaooo`, property name `config`, value = JSON object keyed by identity id: `{ "<identityId>": { "addresses": ["..."], "enabled": true, "text": "...", "from": "<ISO8601 with offset>|null", "until": "<ISO8601 with offset>|null", "rev": <int> } }`. Unknown fields are preserved by every writer.
- Default identity (`DEFAULT`, the primary address) is never offered as a persona.
- Cache period = account `zimbraPrefOutOfOfficeCacheDuration`, default 7 days.
- Replies: plain text UTF-8, `Auto-Submitted: auto-replied`, `Precedence: bulk`, `In-Reply-To` and `References` set, subject prefixed like Zimbra (`L10nUtil.MsgKey.replySubjectPrefix`), From = persona name + persona From address.
- All code, comments, docs and commit messages in English. No mention of AI tools anywhere.
- CPU: run all builds with `podman run --cpus=4`, `node --test --test-concurrency=4`.
- Temporary files under `$TMPDIR`.
- Development and all server tests run in a local podman container with Zimbra 10.1 NE (trial license), never on a production server. Installer: `$ZIMBRA_DEV_STATE/download/zcs-NETWORK-10.1.0_GA_4655.UBUNTU22_64.20240819064312.tgz` (sha256 verified); license: `$ZIMBRA_DEV_STATE/ZCSLicense.xml` (provided by the user). Public package repo: `https://repo.zimbra.com/apt/1010-ne` (jammy).
- Any `ssh`/`scp` to a real server needs the user's explicit confirmation each time.

## Review Focus

1. Plus addresses: mail to `info+foo@x` when a persona has `info@x` → exact address match wins; otherwise match with the extension stripped (`zimbraMtaRecipientDelimiter`, default `+`). Mail to `manuel+test@` never triggers a persona whose only address is a different `+` variant. Test in Task 4.
2. Broken or missing input: empty property, invalid JSON, entry for a deleted identity, missing `addresses` → no reply, no exception, delivery unchanged. Tests in Tasks 3 and 8.
3. Date window edges: `from`/`until` null, `until` in the past, `from` in the future, exactly on the boundary (inclusive both ends). Test in Task 4.
4. Unanswerable senders: null envelope sender (`<>`), sender equal to one of the account's own addresses, `Reply-To` with several addresses (reply to the first only). Tests in Tasks 5 and 7.
5. Non-ASCII text and subject (umlauts) encoded correctly in body and subject. Test in Task 7.

---

## File Structure

```
server/
  pom.xml                          parent (modules core, extension)
  build.sh                         runs Maven in podman (maven:3-eclipse-temurin-17, --cpus=4)
  fetch-zimbra-jars.sh             downloads the 10.1.16 .debs from repo.zimbra.com and extracts the needed jars into server/zimbra-jars/ (gitignored)
  core/src/main/java/ch/oetiker/zimbra/personaooo/core/
    PersonaEntry.java              record: identityId, addresses, enabled, text, from, until, rev
    PersonaConfig.java             JSON -> Map<String, PersonaEntry>
    RecipientMatcher.java          envelope recipients + config + now -> Optional<Match>
    Match.java                     record: PersonaEntry entry, String matchedAddress
    MessageFacts.java              record of what SkipRules needs from a message
    SkipRules.java                 MessageFacts -> Optional<String> skip reason
    DedupState.java                JSON-backed sender timestamps per persona
    ReplyBuilder.java              builds the reply MimeMessage
  core/src/test/java/...           one test class per main class
  extension/src/main/java/ch/oetiker/zimbra/personaooo/
    PersonaOooExtension.java       ZimbraExtension, registers the sieve command
    PersonaOooAction.java          jsieve command; gathers inputs, calls core, sends
    ZimbraFacts.java               reads account/identities/mailbox/message into core types
packaging/
  nfpm.yaml                        .deb and .rpm definition
  build-packages.sh                runs nfpm in podman
shared/
  personaooo-config.js             config parse/serialize/update/validate/time-zone helpers (UMD-style, no deps)
  personaooo-config.test.js        node:test tests
zimlet-classic/ch_oetiker_personaooo/
  ch_oetiker_personaooo.xml        zimlet definition
  ch_oetiker_personaooo.js         preferences UI
  ch_oetiker_personaooo.properties / _de.properties   strings
zimlet-modern/                     zimlet-cli project, name zimbra-zimlet-personaooo
docs/INSTALL.md                    install, admin hook, upgrade, uninstall
docs/spike-findings.md             results of Task 2
```

---

### Task 1: Server build skeleton and probe extension

**Files:**
- Create: `server/pom.xml`, `server/core/pom.xml`, `server/extension/pom.xml`, `server/build.sh`, `server/fetch-zimbra-jars.sh`, `.gitignore`
- Create: `server/extension/src/main/java/ch/oetiker/zimbra/personaooo/PersonaOooExtension.java`, `PersonaOooAction.java` (probe version)

**Interfaces:**
- Produces: `PersonaOooExtension implements com.zimbra.cs.extension.ZimbraExtension` with `getName()` = `"personaooo"`, `init()` calling `JsieveConfigMapHandler.registerCommand("personaooo", PersonaOooAction.class.getName())`.
- Produces: `PersonaOooAction extends org.apache.jsieve.commands.AbstractActionCommand` (or `AbstractCommand`, whichever `com.zimbra.cs.filter.jsieve.Reply` uses), method `executeBasic(MailAdapter, Arguments, Block, SieveContext)`.
- Produces: `server/build.sh` → `server/extension/target/personaooo.jar` (JAR with core classes shaded in; org.json and javax.mail stay `provided`).

- [ ] **Step 1:** `fetch-zimbra-jars.sh [version]` (default `10.1.16`, the production version) reads `https://repo.zimbra.com/apt/1010-ne/dists/jammy/zimbra/binary-amd64/Packages.gz`, downloads the .debs that contain the needed jars at that version, extracts them with `dpkg-deb -x` into a scratch dir, and copies into `server/zimbra-jars/`: `zimbrastore.jar`, `zimbracommon.jar`, `zimbrasoap.jar`, `zimbraclient.jar`, the `apache-jsieve-core*.jar`, `javax.mail*.jar`, `json*.jar`, `guava*.jar`. It also reports the Java major version the Zimbra JVM package (`zimbra-openjdk`) ships.
- [ ] **Step 2:** Maven: `extension` uses the Zimbra jars as `system`-scoped deps from `${project.basedir}/../zimbra-jars`; `maven.compiler.release` = Java version reported in Step 1 (expected 17); `finalName` `personaooo`; manifest `Zimbra-Extension-Class: ch.oetiker.zimbra.personaooo.PersonaOooExtension`. `core` depends only on `org.json:json` and `com.sun.mail:javax.mail:1.6.2` (both `provided`) and JUnit 5 (test).
- [ ] **Step 3:** Probe action body: log at INFO via `ZimbraLog.filter` the envelope recipients (via the `MailAdapter`'s envelope accessor, as `EnvelopeTest` in zm-mailbox reads it), envelope sender, account name; then try `mbox.getConfig(null, "personaooo-probe")` / `setConfig` with a counter and log it. Never throw.
- [ ] **Step 4:** Run `server/build.sh`. Expected: `BUILD SUCCESS`, `server/extension/target/personaooo.jar` exists, `unzip -p ... META-INF/MANIFEST.MF` shows `Zimbra-Extension-Class`.
- [ ] **Step 5:** Commit `build: server skeleton and probe extension`.

### Task 2: Dev container and verification spike

First build the dev container: `devenv/` with a `Containerfile` (Ubuntu 22.04, systemd as PID 1 via `podman run --systemd=always`, hostname `zimbra-dev.local`, local DNS via `/etc/hosts` + dnsmasq MX), and `devenv/setup.sh` that runs the installer non-interactively with the license (`install.sh -l ZCSLicense.xml` plus a `zmsetup` config file), then `apt` upgrades Zimbra to 10.1.16 from the public repo. `podman run --cpus=4 --memory=8g`; ports 8443 (web) and 25/7071 published on localhost only. `devenv/README.md` lists start/stop/reset and the admin + test-user passwords (dev only). Test mail is injected with `swaks` inside the container. Blocked until the user has put the license file in place. Output is `docs/spike-findings.md` with one section per item, each stating the observed result and the command used. If a result contradicts the plan, stop and report before Task 3.

- [ ] **Step 0:** Build and start the container, verify `zmcontrol status` all running and web login at https://localhost:8443 works. Commit `devenv/`.
- [ ] **Step 1:** Install probe JAR to `/opt/zimbra/lib/ext/oposs-personaooo/`, `zmmailboxdctl restart`, check `mailbox.log` for the extension init line.
- [ ] **Step 2:** Set `zimbraAdminSieveScriptBefore` on a test account. Determine the minimal working script (`personaooo;` alone, or with `require "personaooo";` given `zimbraSieveRequireControlEnabled`). Record it; it replaces the placeholder in Global Constraints and INSTALL.md.
- [ ] **Step 3:** Send mail to the account's address, an alias, and `<local>+test@<domain>`. Record what the probe logs as envelope recipient for each (is the `+test` extension preserved?).
- [ ] **Step 4:** Confirm `setConfig` works during LMTP delivery (counter increments, no lock errors).
- [ ] **Step 5:** Remove the JAR, restart, keep the admin script, send mail. Record whether mail is delivered (expected: delivered, sieve error logged). If not delivered, record it and flag for INSTALL.md.
- [ ] **Step 6:** Via SOAP as the test user, `ModifyPropertiesRequest` with zimlet `ch_oetiker_personaooo`, name `config`, an 8 KB JSON value: record whether it requires the zimlet to be deployed/enabled for the user, and the size limit (`zimbraZimletUserPropertiesMaxNumEntries`, value length). Confirm `GetInfoRequest` returns it under `props`.
- [ ] **Step 7:** Check the Zimbra 10 upgrade/installer scripts (`/opt/zimbra/libexec/zmsetup.pl`, install.sh) for whether third-party dirs under `/opt/zimbra/lib/ext/` are preserved; record finding.
- [ ] **Step 8:** In the Modern UI, find the slot for a settings section (check `zimlet-cli` templates and zm-x-web docs for a `settings` slot); if none, record the fallback: an entry in the user menu opening a modal. Also record whether one zimlet zip can carry Classic and Modern parts.
- [ ] **Step 9:** Commit `docs: spike findings`.

### Task 3: Config parsing (`PersonaConfig`)

**Files:** Create `core/.../PersonaEntry.java`, `PersonaConfig.java`; Test `core/src/test/.../PersonaConfigTest.java`

**Interfaces:**
- Produces: `record PersonaEntry(String identityId, List<String> addresses, boolean enabled, String text, Instant from, Instant until, long rev)` — `addresses` lower-cased, `from`/`until` nullable.
- Produces: `static Map<String, PersonaEntry> PersonaConfig.parse(String json)` — never throws; invalid JSON or null → empty map; an entry missing `addresses` or `text`, or with an unparsable date → skipped.

- [ ] **Step 1: Tests:** `parsesValidEntry` (all fields, `"2026-12-20T00:00:00+01:00"` → `Instant.parse("2026-12-19T23:00:00Z")`), `nullDatesAreNull`, `addressesLowerCased` (`"Info@X.CH"` → `"info@x.ch"`), `invalidJsonGivesEmptyMap`, `nullOrEmptyGivesEmptyMap`, `entryWithoutAddressesSkipped`, `entryWithBadDateSkipped`, `unknownFieldsIgnored`, `missingRevIsZero`.
- [ ] **Step 2:** Run `server/build.sh -pl core test` → FAIL (classes missing).
- [ ] **Step 3:** Implement with `org.json`; dates via `OffsetDateTime.parse(...).toInstant()`.
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(core): parse persona configuration`.

### Task 4: Recipient matching (`RecipientMatcher`)

**Files:** Create `core/.../RecipientMatcher.java`, `Match.java`; Test `RecipientMatcherTest.java`

**Interfaces:**
- Consumes: `PersonaEntry` (Task 3).
- Produces: `record Match(PersonaEntry entry, String matchedAddress)`; `static Optional<Match> RecipientMatcher.match(List<String> envelopeRecipients, Collection<PersonaEntry> entries, Set<String> existingIdentityIds, Instant now, String delimiter)`.

Algorithm: iterate recipients in envelope order; per recipient (lower-cased) first look for an enabled, in-window entry whose identity still exists and whose `addresses` contains it exactly; if none, strip the extension (`local` up to the first `delimiter` char + `@domain`) and look again. First hit wins. Window: `(from == null || !now.isBefore(from)) && (until == null || !now.isAfter(until))`.

- [ ] **Step 1: Tests:** `exactMatch`, `caseInsensitive`, `plusExactBeatsStripped` (personas `info@x` and `info+sales@x`, rcpt `info+sales@x` → the second), `plusFallsBackToBase` (rcpt `info+foo@x`, persona `info@x` → match), `noMatchForOtherPlusVariant` (persona only `info+a@x`, rcpt `info+b@x` → empty), `disabledIgnored`, `deletedIdentityIgnored`, `beforeFromIgnored`, `afterUntilIgnored`, `boundariesInclusive` (now == from, now == until → match), `firstRecipientWins`, `emptyRecipientsGivesEmpty`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(core): match envelope recipients to personas`.

### Task 5: Skip rules (`SkipRules`)

**Files:** Create `core/.../MessageFacts.java`, `SkipRules.java`; Test `SkipRulesTest.java`

**Interfaces:**
- Produces: `record MessageFacts(String envelopeSender, Function<String, List<String>> headers, String contentType, Set<String> ownAddresses)`.
- Produces: `static Optional<String> SkipRules.check(MessageFacts f)` — returns the reason string when no reply must be sent.

Rules (from `Notification#outOfOfficeIfNecessary` and the spec), each a reason string: null/empty envelope sender `"no sender"`; sender local part `mailer-daemon`, `majordomo`, `listserv`, starts with `owner-`, ends with `-owner`, contains `-request`; sender in `ownAddresses`; `Precedence` bulk/junk/list; `Auto-Submitted` present and not `no`; any `List-Id`, `List-Unsubscribe` or `List-Post` header; `X-Zimbra-Forwarded` present; content type `multipart/report`.

- [ ] **Step 1: Tests:** one test per rule asserting `isPresent()`, plus `ordinaryMailPasses` (sender `alice@example.org`, no special headers → `isEmpty()`), `autoSubmittedNoPasses`, `headerNamesCaseInsensitive`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(core): skip rules for auto-replies`.

### Task 6: Dedup state (`DedupState`)

**Files:** Create `core/.../DedupState.java`; Test `DedupStateTest.java`

**Interfaces:**
- Produces: `static DedupState DedupState.parse(String json)` (null/invalid → empty), `String toJson()`, `boolean alreadySent(String identityId, long rev, String sender, Instant now, Duration cache)`, `void record(String identityId, long rev, String sender, Instant now, Duration cache)` (also prunes entries older than `cache` for all personas).
- JSON shape: `{ "<identityId>": { "rev": 3, "sent": { "<sender lower>": <epochMillis> } } }`. A `rev` differing from the stored one means the persona's state is discarded.

- [ ] **Step 1: Tests:** `freshStateNotSent`, `recordedIsSent`, `expiredIsNotSent` (recorded 8 days ago, cache 7 days), `revChangeResets`, `sendersAreCaseInsensitive`, `personasIndependent`, `roundTripJson`, `pruneDropsExpired`, `invalidJsonGivesEmpty`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(core): per-persona dedup state`.

### Task 7: Reply message (`ReplyBuilder`)

**Files:** Create `core/.../ReplyBuilder.java`; Test `ReplyBuilderTest.java`

**Interfaces:**
- Produces: `static MimeMessage ReplyBuilder.build(Session session, InternetAddress from, InternetAddress to, String originalSubject, String originalMessageId, String originalReferences, String text, String subjectPrefix)`.
- Produces: `static InternetAddress ReplyBuilder.replyTarget(String replyToHeader, String fromHeader, String envelopeSender)` — first address of `Reply-To`, else `From`, else envelope sender; null if none parses.

- [ ] **Step 1: Tests:** `headersSet` (`Auto-Submitted` = `auto-replied`, `Precedence` = `bulk`, `In-Reply-To` = original id, `References` = original refs + original id), `subjectPrefixedOnce` (`"Re:"` + `"Hello"` → `"Re: Hello"`; `"re: Hello"` stays), `nullSubject` → `"Re: "`, `utf8BodyAndSubject` (`"Abwesend bis Mitte Dezember – Grüsse"` and subject `"Anfrage Müller"` round-trip via `getContent()`/`getSubject()`), `fromIsPersona` (name + address), `replyTargetPrefersReplyTo`, `replyTargetFirstOfSeveral`, `replyTargetFallsBack`, `replyTargetNullWhenUnparsable`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement with `MimeMessage.setText(text, "UTF-8")`, `setSubject(s, "UTF-8")`. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(core): build auto-reply message`.

### Task 8: Real action in the extension

**Files:** Modify `extension/.../PersonaOooAction.java`; Create `extension/.../ZimbraFacts.java`

**Interfaces:**
- Consumes: Tasks 3–7.
- Produces: `ZimbraFacts` with `static List<String> envelopeRecipients(MailAdapter)`, `static MessageFacts messageFacts(ZimbraMailAdapter, Account)`, `static Map<String, Identity> personaIdentities(Account)` (all identities except `DEFAULT`), `static String configJson(Account)` (Zimlet property `ch_oetiker_personaooo:config` from `zimbraZimletUserProperties`), `static Duration cacheDuration(Account)`, `static String recipientDelimiter()` (`zimbraMtaRecipientDelimiter`, default `+`).

Action flow: config → match → skip rules → dedup (`mbox.getConfig(octxt, "personaooo")` / `setConfig`, state read and written under the mailbox lock as Task 2 showed) → `ReplyBuilder` → `mbox.getMailSender()` with `setReplyType(MSGTYPE_REPLY)`, `setDsnNotifyOptions(NEVER)`, `sendMimeMessage` → record dedup → log `personaooo sent persona=<id> to=<addr>` at INFO; skips logged at DEBUG with the reason. Whole body in `try/catch (Throwable)` logging at WARN.

- [ ] **Step 1:** Build: `server/build.sh` → `BUILD SUCCESS`, all core tests pass.
- [ ] **Step 2:** In the dev container: install JAR, restart; set the test account's property with two personas (an alias and a `+` address) via `ModifyPropertiesRequest`. Send from an external address: (a) to persona 1 → one reply from persona 1's address with the configured text; (b) again → no reply, log `already sent`; (c) to persona 2 → reply from persona 2; (d) with `Precedence: bulk` → no reply; (e) to the primary address → no persona reply; (f) set the property to `{invalid` → mail delivered, no reply, WARN or DEBUG log, no delivery error. Record results in `docs/spike-findings.md` under "Integration".
- [ ] **Step 3:** Commit `feat(extension): send per-persona replies`.

### Task 9: Packages and install docs

**Files:** Create `packaging/nfpm.yaml`, `packaging/build-packages.sh`, `docs/INSTALL.md`

- [ ] **Step 1:** `nfpm.yaml`: package `oposs-personaooo-zimbra`, version from `git describe --tags --always`, installs `personaooo.jar` to `/opt/zimbra/lib/ext/oposs-personaooo/` owned `zimbra:zimbra`, also ships both zimlet zips to `/usr/share/oposs-personaooo-zimbra/`. postinstall only prints the restart and `zmzimletctl deploy` commands; no LDAP, no service restart. Builds `deb` and `rpm`.
- [ ] **Step 2:** `build-packages.sh` runs `goreleaser/nfpm` in podman with `--cpus=4`. Run it. Expected: one `.deb` and one `.rpm` in `dist/`; `dpkg-deb -c` lists the JAR path.
- [ ] **Step 3:** `INSTALL.md`: install package, `zmmailboxdctl restart`, deploy zimlets, the admin hook command from Task 2, how to verify (log line), upgrade procedure (based on Task 2 Step 5/7 findings), uninstall (remove admin hook first if Task 2 Step 5 showed delivery impact).
- [ ] **Step 4:** Commit `build: deb/rpm packaging and install docs`.

### Task 10: Shared JS config module

**Files:** Create `shared/personaooo-config.js`, `shared/personaooo-config.test.js`

**Interfaces:**
- Produces a global `PersonaOooConfig` (and `module.exports` when present) with:
  - `parse(str) -> object` (invalid → `{}`), `serialize(obj) -> string`
  - `updateEntry(cfg, identityId, {addresses, enabled, text, from, until}) -> cfg` — keeps unknown fields; increments `rev` when `enabled`, `text`, `from` or `until` changes; sets `rev` 1 for new entries.
  - `removeMissing(cfg, existingIdentityIds) -> cfg`
  - `identityAddresses(fromAddress, whenSentToList) -> string[]` — lower-cased, de-duplicated; both zimlets store its result as `addresses` on every save.
  - `validate(entry) -> string[]` of message keys: `textRequired` when enabled with empty text, `untilBeforeFrom`.
  - `zonedToIso(dateStr 'YYYY-MM-DD', timeStr 'HH:MM', tzId) -> 'YYYY-MM-DDTHH:MM:00+01:00'` and `isoToZoned(iso, tzId) -> {date, time}`, using `Intl.DateTimeFormat` with `timeZone` to find the offset (guess UTC, read offset at that instant, correct once).
- Constants `ZIMLET = 'ch_oetiker_personaooo'`, `PROP = 'config'`.

- [ ] **Step 1: Tests:** parse/serialize round trip; unknown field survives `updateEntry`; rev unchanged when nothing changes; rev increments on text change; new entry rev 1; `removeMissing`; validate both keys; `zonedToIso('2026-12-20','00:00','Europe/Zurich')` = `'2026-12-20T00:00:00+01:00'`; summer date `'2026-07-01','23:59'` → `+02:00`; `isoToZoned` round trip.
- [ ] **Step 2:** `node --test --test-concurrency=4 shared/` → FAIL. **Step 3:** Implement (ES2017, no modules syntax, works as a plain `<script>`). **Step 4:** → PASS.
- [ ] **Step 5:** Commit `feat(ui): shared persona config module`.

### Task 11: Classic UI zimlet

**Files:** Create `zimlet-classic/ch_oetiker_personaooo/*`, `zimlet-classic/build.sh` (zips the folder to `dist/ch_oetiker_personaooo.zip`, copying `shared/personaooo-config.js` in)

- [ ] **Step 1:** Zimlet XML includes `personaooo-config.js` and `ch_oetiker_personaooo.js`; handler class extends `ZmZimletBase`.
- [ ] **Step 2:** UI: an entry in Preferences (or the zimlet panel, per Task 2 findings) opens a dialog listing personas from `appCtxt.getIdentityCollection()` except the default; per persona: enabled checkbox, textarea, from date+time, until date+time (in `appCtxt.get(ZmSetting.DEFAULT_TIMEZONE)`). Shows a hint when `ZmSetting.VACATION_MSG_ENABLED` is on. Load/save via `getUserProperty('config')` / `setUserProperty('config', json, true)`; on save calls `removeMissing`, `updateEntry`, `validate` (errors shown inline, save blocked). Strings in `.properties` (English) and `_de.properties`.
- [ ] **Step 3:** Deploy to the dev container (`zmzimletctl deploy`), configure a persona in the Classic UI, then `zmprov ga <user> zimbraZimletUserProperties` shows the expected JSON; send a test mail → reply as in Task 8.
- [ ] **Step 4:** Commit `feat(ui): classic UI zimlet`.

### Task 12: Modern UI zimlet

**Files:** Create `zimlet-modern/` via `zimlet create` (in a `node:18` podman container, `--cpus=4`), name `zimbra-zimlet-personaooo`; `src/components/persona-ooo-settings/` component; `shared/personaooo-config.js` imported by relative path.

- [ ] **Step 1:** Register in the slot found in Task 2 Step 8. Load via `jsonRequest` `GetInfoRequest` (`sections: 'idents,props,prefs'`); identities except `DEFAULT`; config from props with zimlet `ch_oetiker_personaooo`, name `config`; time zone from `zimbraPrefTimeZoneId`; hint when `zimbraPrefOutOfOfficeReplyEnabled` is TRUE. Save via `ModifyPropertiesRequest` `{prop: [{zimlet: 'ch_oetiker_personaooo', name: 'config', _content: json}]}` after `removeMissing`/`updateEntry`/`validate`. Same fields and strings (en, de) as Task 11.
- [ ] **Step 2:** `zimlet build` → zip in `pkg/`. Deploy to the dev container. Edit a persona in the Modern UI, reload the Classic UI → same values shown; edit in Classic → Modern shows it.
- [ ] **Step 3:** Commit `feat(ui): modern UI zimlet`.

### Task 13: End-to-end check and README

**Files:** Create `README.md`

- [ ] **Step 1:** Install the `.deb` (Ubuntu container) from Task 9 on a freshly reset dev container, follow `docs/INSTALL.md` literally, repeat Task 8 Step 2 cases (a)–(e) with configuration made in the UI. Fix INSTALL.md wherever it was wrong.
- [ ] **Step 2:** `README.md`: what it does, components, link to INSTALL.md, the known limitation (built-in out-of-office reply can still answer in parallel).
- [ ] **Step 3:** Commit `docs: README`.

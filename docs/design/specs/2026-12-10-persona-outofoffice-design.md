# Per-persona out-of-office replies for Zimbra (Classic and Modern UI)

> Superseded by [docs/DESIGN.md](../../DESIGN.md), which describes the design
> as built. This file is kept as the original specification; package and directory
> names are updated to the current ones.

Date: 2026-12-10
Target: Zimbra Collaboration 10.1.x Network Edition

## Intent

A Zimbra user who has several personas (identities), each with its own
sender address, wants a separate out-of-office reply per persona. Mail sent
to a persona's address is answered with that persona's text, from that
persona's address.

Zimbra itself has one out-of-office reply per account
(`zimbraPrefOutOfOfficeReply`). It always answers from the account's primary
address and tracks "already answered" per account. The sieve `reply` action
answers every matching mail, from the primary address, without an
`Auto-Submitted` header and without per-sender deduplication. Neither covers
this need.

## Goals

- Per persona: enabled flag, reply text, optional start and end date/time.
- A persona's reply is triggered by mail whose envelope recipient is one of
  that persona's addresses: its From address (`zimbraPrefFromAddress`) and
  its "when sent to" addresses (`zimbraPrefWhenSentToAddresses`).
  (Designer's call.)
- The default identity (primary address) is not offered as a persona; mail
  to it stays with Zimbra's built-in out-of-office reply. Persona addresses are either addresses of the account
  (primary address or alias) or plus-extended addresses that land in the same
  mailbox (`manuel+test@oetiker.ch` next to `manuel@oetiker.ch`).
- The reply is sent with the persona's From address and display name.
- Each sender gets at most one reply per persona within the cache period.
  The cache period is the account's `zimbraPrefOutOfOfficeCacheDuration`
  (Zimbra default 7 days).
- No reply to: mailing lists, bulk/junk mail, `Auto-Submitted` mail other
  than `no`, delivery status notifications, `mailer-daemon`/`owner-`/
  `-request` senders, and the user's own addresses; no reply either unless
  the account is a direct recipient (one of its addresses, or a
  `zimbraPrefOutOfOfficeDirectAddress` value, among the first 10 header
  recipients). The rules follow
  `com.zimbra.cs.mailbox.Notification#outOfOfficeIfNecessary` (10.1.21).
  (Final review, I1.)
- Replies carry `Auto-Submitted: auto-replied`, `Precedence: bulk`,
  `In-Reply-To`/`References` to the original message, and the persona
  identity's Reply-To when it has one enabled.
- Configured by the user in both the Classic UI and the Modern UI, with
  the same settings and the same stored configuration; a change made in one
  UI is visible in the other. A save re-reads the stored configuration and
  applies only the personas changed in that session, so it never reverts a
  change made meanwhile in the other UI. (Final review, I3.)

## Non-goals

- Separate texts for internal and external senders (possible later).
- Admin UI for the feature; the admin enables it with `zmprov`.
- Changing or replacing Zimbra's built-in out-of-office reply.

## Anti-goals

- Anything that patches or replaces Zimbra files, adds database tables,
  or otherwise makes Zimbra upgrades harder.
- Mail loss or delayed delivery when the extension is missing, broken or
  incompatible after an upgrade. Delivery must never depend on it.
- Reply storms: replying more than once per sender per persona within the
  cache period, or replying to other auto-responders.

## Constraints

- Minimal footprint on the Zimbra server; survive upgrades with at most a
  rebuild of the extension JAR against the new Zimbra version.
- Install as a `.deb` and an `.rpm` package (server extension), plus the
  Zimlet package(s) deployed with `zmzimletctl`.

## Approaches considered

**A) Zimlet only, generating normal Zimbra filter rules with `reply`.**
Nothing on the server. Rejected: replies come from the primary address,
every mail gets a reply, no `Auto-Submitted` header (loop risk with other
auto-responders), no automatic date range.

**B) Zimlet + one small server extension JAR registering one sieve action.
(Chosen.)** Smallest addition that meets the goals. Risk: the JAR uses
internal Zimbra Java classes and may need a rebuild on a major upgrade.

**C) Zimlet + server extension with its own SOAP API and database table.**
Rejected: more code and more upgrade surface for no extra capability.
Patching Zimbra itself is ruled out by the anti-goals.

## Design

### Components

1. **Server extension** `persona-ooo` (Java JAR, its own directory under
   `/opt/zimbra/lib/ext/`). Its `ZimbraExtension.init()` calls
   `JsieveConfigMapHandler.registerCommand("personaooo", <ActionClass>)`.
   No SOAP handlers, no LDAP schema changes, no database changes.
2. **Admin sieve hook.** Manual step, not done by the package (decided):
   the admin sets once per COS (or account) with `zmprov`:
   `zimbraAdminSieveScriptBefore` containing `personaooo;` (plus any
   needed `require`). "Before" runs regardless of user filter `stop`s.
   Since the action only sends a reply and never changes delivery, running
   before user filters is safe.
3. **UI Zimlets, one per UI.** Both offer the same settings: a list of the
   user's personas with, per persona: enabled, text, from/until.
   - **Modern UI Zimlet** (Preact, built with `zimlet-cli`), as a settings
     section.
   - **Classic UI Zimlet** (JavaScript + zimlet XML), as a Preferences
     section or dialog.
   Both store the configuration in the same place: the user's Zimlet
   properties (`zimbraZimletUserProperties`, written via
   `ModifyPropertiesRequest`) under one shared zimlet name and property
   key, so no server code is needed for storage. Both must read and write
   the identical JSON format (see Data) and keep unknown fields.
   Whether one zip can carry both the Classic and Modern parts, or two
   packages are needed, is for the builder to find out; if two, the shared
   property key must be accepted by `ModifyPropertiesRequest` from both.

### Data

- Configuration: one Zimlet user property holding JSON, keyed by identity
  id, with the persona address copied in at save time:
  `{ "<identityId>": { "addresses": ["..."], "enabled": true, "text": "...",
  "from": "<ISO8601>|null", "until": "<ISO8601>|null" } }`.
  The extension reads it from the account attribute. The persona's display
  name and From address are read from the identity at send time; if the
  identity no longer exists, the entry is ignored.
- Dedup state: stored in the mailbox's own metadata
  (`Mailbox` config section, e.g. key `persona-ooo`), map of
  `persona address -> sender -> last reply timestamp`, entries older than
  the cache period pruned on write. Disabling or editing a persona's entry
  in the Zimlet resets its dedup state (Zimlet bumps a per-entry `rev`
  value; the extension drops state when `rev` changes), matching what
  Zimbra does for its own reply when the text changes.

### Delivery-time flow (inside `personaooo` action)

1. Read the envelope recipient(s) for this mailbox delivery, including any
   plus extension. Fall back to To/Cc headers only if the envelope is not
   available.
2. Find an enabled persona entry with a matching address (case-insensitive),
   inside its from/until window. If several envelope recipients match
   different personas, only the first match (envelope order) replies: at
   most one persona reply per incoming message. (Designer's call.)
3. Apply the skip rules from Goals. On any skip, return silently.
4. Check dedup state; if replied within the cache period, return.
5. Send the reply via the mailbox's `MailSender`, From = persona,
   To = the envelope sender (Return-Path), as in `Notification` and
   RFC 3834; the same address the skip rules and the dedup key use
   (user decision, final review I2). Subject prefixed like Zimbra's own reply,
   headers from Goals. Record the timestamp.
6. Any exception is caught and logged (`ZimbraLog.filter`); the action never
   throws into the sieve engine, so delivery is unaffected.

### Interaction with the built-in out-of-office reply

The extension cannot silence Zimbra's own out-of-office reply without
patching Zimbra. If a user enables both, a sender who writes to a persona
address may get both replies. The Zimlet shows a hint when the built-in
reply is active. (Designer's call; revisit if it causes complaints.)

### Failure behaviour (to verify in implementation)

- Extension JAR missing or failing to load: the admin script line
  `personaooo;` becomes an unknown sieve command. It must be verified that
  Zimbra then still delivers the mail (expected: sieve error, implicit keep).
  This is the first thing to verify. If delivery is affected, the
  operations documentation must require removing the line before every
  Zimbra upgrade and before uninstalling. The package never edits LDAP.
  Delivery was verified unaffected, but all user filter rules are skipped;
  so the package refuses removal (not upgrade) while the line is set on any
  COS, domain or account, checked read-only in LDAP; override
  `PERSONAOOO_FORCE_REMOVE=1` (user decision, final review I5).

### Dates and times

`from` and `until` are date-times entered in the user's Zimbra time zone
(`zimbraPrefTimeZoneId`) and stored as ISO 8601 with offset; the extension
compares instants. The UI defaults to whole days (from 00:00, until 23:59
inclusive). Dedup is keyed on the envelope sender, as in `Notification`.
Replies are plain text. (Designer's calls.)

## Open verification items for the builder

- Whether the sieve context exposes the envelope recipient with the plus
  extension intact (`LmtpAddress` honours `zimbraMtaRecipientDelimiter`).
- Exact attribute name and size limits of Zimlet user properties in
  Zimbra 10, and that both the Modern UI and Classic UI Zimlet APIs can
  read/write the same property (same zimlet name and key).
- That `/opt/zimbra/lib/ext/<own-dir>` is left untouched by Zimbra upgrades.
- Mailbox metadata write cost/locking during LMTP delivery.

## Left to the builder

- Package names, Java/Node build tooling, repo layout, CI.
- Exact UI placement in each UI (persona settings section vs own settings
  page) and wording; German and English strings.
- Exact sieve `require` line, logging format, unit test approach (jsieve
  tests in the style of zm-mailbox `ReplyTest`).

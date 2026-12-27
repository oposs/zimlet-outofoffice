# Design rationale

This document explains why personaooo is built the way it is on Zimbra, and
which alternatives were rejected. [HOW-IT-WORKS.md](HOW-IT-WORKS.md)
describes what the parts do; [spike-findings.md](spike-findings.md) holds the
measurements behind the statements here. Everything was checked on Zimbra
10.1.21 Network Edition.

## The problem in Zimbra terms

Zimbra has one out-of-office reply per account (`zimbraPrefOutOfOfficeReply`).
It always answers from the primary address and remembers per account whom it
has answered. A user with several personas (identities with their own alias
or plus address) cannot give each persona its own text, time window or sender
address.

The requirements that shape the design:

- A reply per persona, sent from the persona's address, at most once per
  sender and persona within the cache period.
- The same protection against loops and mailing lists as Zimbra's own reply.
- Settings in both web clients, Classic and Modern.
- No patched Zimbra files, no schema change, no own database table. A Zimbra
  upgrade must at most need a rebuild of the JAR.
- Mail delivery must never depend on the extension.

## Where Zimbra lets code run

| Place | What runs there | Can it send a reply at delivery time? |
|---|---|---|
| Browser | zimlets (JavaScript in the Classic or Modern client) | No. It runs only while the user has the web client open. |
| mailboxd | server extensions (JARs in `/opt/zimbra/lib/ext`), Sieve filters | Yes. Delivery (LMTP) and filtering happen here. |
| MTA | Postfix, amavis | Only with an external component that knows nothing about identities or the user's settings. |
| LDAP | account, COS and domain attributes | Stores data, runs no code. |

A reply that depends on the persona, the user's settings and the mailbox's
memory of earlier replies has to be decided inside mailboxd. Editing the
settings belongs in the web client. That gives the split into two parts: a
server extension that sends, and zimlets that edit.

## Chosen architecture

One small server extension registers one Sieve action, `personaooo`. The
admin activates it with the line `personaooo;` in
`zimbraAdminSieveScriptBefore` on a COS, domain or account. Two zimlets, one
per web client, write the settings as JSON into a zimlet user property, and
the extension reads that property on every delivery.

### Alternatives considered

- `Zimlet only, generating user filter rules with reply`: Rejected. Zimbra's
  Sieve `reply` answers from the primary address, answers every matching
  message, sets no `Auto-Submitted` header (loop risk with other
  auto-responders) and has no time window.
- `Extension with its own SOAP API and database table`: Rejected. More code
  and more surface to break on upgrades, for no capability the chosen design
  lacks. Zimbra already offers storage for both the settings and the reply
  memory.
- `Patching Zimbra (Notification or the out-of-office code)`: Rejected. Every
  Zimbra patch release would overwrite it.
- `MTA-side autoresponder (milter, Postfix transport)`: Not pursued. It would
  have to read identities and settings from LDAP itself and repeat the skip
  rules, the spam verdict and the reply memory outside mailboxd. It was not
  tested.
- `personaooo replaces the built-in reply, including the primary address`:
  Rejected for now. It needs the primary address as a persona, a migration of
  users' texts and the built-in feature switched off per COS
  (`zimbraFeatureOutOfOfficeReplyEnabled`). The coexistence described below
  solves the practical problem with much less change.

## Hooking into delivery

`zimbraAdminSieveScriptBefore` runs on every delivery before the user's own
filter rules, and a `stop` in a user rule cannot skip it. Users cannot change
it. The action only sends a reply and never changes where the
message is filed, so running before the user's rules is safe.

The action catches every error, logs it as a warning and returns. A failure
in the extension never stops delivery.

The admin line is set by hand with `zmprov`, never by the package. Setting
it on a COS or domain is an organizational decision, and the attribute holds
a single value that may already contain other Sieve code.

### The cost of the admin line

If the line is set and the JAR is missing, Zimbra still delivers the message
to Inbox, but the Sieve parser fails on the unknown command and the whole
filter run is skipped, including all of the user's own rules
(`spike-findings.md`, Step 5). Hence:

- The package refuses removal while `personaooo` is set on any COS, domain or
  account. It checks read-only in LDAP and can be overridden with
  `PERSONAOOO_FORCE_REMOVE=1`.
- On several mailbox servers, the JAR must be loaded on all of them before
  the line is set on a COS or domain.

## Finding the persona

Postfix rewrites aliases and plus addresses to the primary address before
LMTP, and Zimbra's Sieve envelope test then only shows the primary address
(`spike-findings.md`, Step 3). The envelope cannot tell a persona from the
primary address.

The persona is therefore matched on headers: the `for <address>` of every
`Received` header from top to bottom, then `To`, then `Cc`. With amavis in
the path the original address is in the lowest local `Received` header.

Headers can be forged. The design limits what a forged header can do:

- The reply goes only to the envelope sender, never to `From` or `Reply-To`
  of the message, as in Zimbra's own reply and RFC 3834.
- One of the account's addresses, or a value of
  `zimbraPrefOutOfOfficeDirectAddress`, must be among the first 10 header
  recipients (`To`, `Cc` and `Bcc`, Zimbra's "not direct" rule).
- The reply memory limits each sender to one reply per persona and cache
  period.

A forger can at most get the reply they would get by writing to the persona
directly.

A forged envelope sender has one more effect: the persona reply writes that
address into the built-in reply's memory (see Coexistence with the built-in
reply), so the real owner of the address gets no built-in reply from this
account for the cache period, also for mail to the primary address. They get
the persona reply instead. This is accepted: forging the sender of a single
message to the primary address already uses up the built-in reply in the
same way.

## Following Zimbra's own reply

The skip rules, the reply target, the `Auto-Submitted: auto-replied` header,
the subject prefix and the null return path setting
(`zimbraAutoSubmittedNullReturnPath`) are taken from
`Notification.outOfOfficeIfNecessary` in 10.1.21. A user who knows Zimbra's
out-of-office gets the same behaviour per persona, and an admin can reason
about loops and mailing lists in the same way. personaooo adds checks for
list headers, the spam verdict and `X-Zimbra-Forwarded`.

## Where state lives

| State | Where | Why there |
|---|---|---|
| User settings | `zimbraZimletUserProperties`, entry `ch_oetiker_ooo_persona:config` | Users can write it themselves with `ModifyPropertiesRequest`, from both clients, with no server code. The extension reads it from the account. No schema change. |
| Reply memory per persona | mailbox metadata section `personaooo` (`Mailbox.getConfig/setConfig`) | Belongs to the mailbox, survives restarts, works inside LMTP delivery (`spike-findings.md`, Step 4). No own table. At most 5000 senders per mailbox, oldest dropped first, so a busy shared address cannot grow the metadata without bound. |
| Built-in reply's memory | Zimbra's table `out_of_office`, written through `DbOutOfOffice` | See the next section. |
| Activation | `zimbraAdminSieveScriptBefore` | See above. |

The settings value is limited to about 51 KB per account
(`zimbraZimletUserProperties`, max 51200 characters per value). Each entry
carries a revision number `rev`; a changed text raises it and the extension
forgets whom that persona has answered, as Zimbra does for its own reply.

## Coexistence with the built-in reply

Users want both: Zimbra's normal reply for the primary address and a persona
reply for each persona. Zimbra treats aliases and `zimbraAllowFromAddress`
values as the account's own addresses, so its reply also answers mail to a
persona. Version 0.1.0 accepted that both replies went out and showed a hint.
In use, the double reply proved unacceptable.

Zimbra's reply runs after the admin Sieve script. Before it sends, it asks
`DbOutOfOffice.alreadySent` whether the envelope sender got a reply within
`zimbraPrefOutOfOfficeCacheDuration`, and skips with
`outofoffice not sent (already sent)` if so. While the user's normal reply
is on, the extension writes the same entry with `DbOutOfOffice.setSentTime`,
on its own database connection, for every message a persona owns: after a
persona reply, and also when the persona skips the sender as already
answered. The entry gets the time of the persona reply, so both replies use
the same window. A failure there is logged and changes nothing else.

Writing on a skip as well closes two gaps. A persona that answered while the
normal reply was off wrote no entry, so after the user turned the normal
reply on, the next mail from that sender got Zimbra's reply. And a change to
the normal reply settings clears the table (`OutOfOfficeCallback`), while
the persona's own record survives.

The trade-off: a sender who got a persona reply gets no normal reply within
the cache period, also not for mail to the primary address. The alternative,
a second reply from the primary address, was the reason for the change.

This writes into a Zimbra table through Zimbra's own class and its own key
(envelope sender, lower case). It adds no table and changes no schema, which
keeps it within the constraint above.

## Two zimlets

A zimlet zip has one definition XML, and the attribute
`zimbraXZimletCompatibleSemVer` marks it as Modern. One zip cannot serve both
clients; Zimbra ships its own zimlets in pairs for the same reason
(`spike-findings.md`, Step 8). personaooo ships `ch_oetiker_ooo_persona`
(Classic) and `oetikerch-zimlet-ooo-persona` (Modern). Both write the property of
the zimlet name `ch_oetiker_ooo_persona`, which works without that zimlet
being deployed for the user (Step 6).

The validation, the date conversion and the JSON format live in one shared
module, `shared/personaooo-config.js`, used by both zimlets and covered by
`node --test`. Zimbra compiles Classic zimlet code with a tool that only
accepts ES3, and one syntax error there breaks all zimlets of the user. The
shared module and the Classic code are therefore ES3, checked in CI.

Before saving, both zimlets read the stored settings again and write only the
personas changed in the current session, so a save in one client never
reverts a change made in the other.

The Modern zimlet is plain JavaScript calling the client's `zimlet()` global
and adds an item to the gear menu ("Settings and more") that opens a dialog.
The spike also found a `settings` plugin for a tab in the Settings dialog;
the gear menu was its documented fallback.

The Modern zimlet is not built with `zimlet-cli`:

- `build.sh` concatenates `shared/personaooo-config.js` and the zimlet code
  into one `index.js`. The shared module stays one file for the Classic
  zimlet, the Modern zimlet and `node --test`, with no npm dependencies.
- `zimlet-cli` 20 (Modern UI 5.0.0, Zimbra 10.1.23) needs Node 24 and
  packages a zimlet for the range `^5.0.0`; the 4.x Modern client of earlier
  10.1 releases does not load such a zimlet. The plain zimlet declares
  `>=1.0.0` and runs on both, reading `zimletRedux` from `context.store`
  (5.0.0) or from the zimlet context (4.x).
- The `zimlet-cli` breaking changes for 5.0.0 are mostly build tooling and
  removed npm libraries (recompose, wiretie, preact-i18n), none of which
  the zimlet uses. It uses only what the client hands over in
  `context.shims`: Preact, its hooks and `@zimbra-client/components`.
- Tested on Zimbra 10.1.23 with Modern UI 5.0.0: the plain zimlet loads
  and runs. One difference to 4.x: `ActionMenuItem` renders its `icon` with
  `createElement`, so the icon is passed as a component; an element there
  dropped the gear menu entry in 0.9.1.

## Packaging and upgrades

- The package is called `oposs-personaooo-zimbra`: Zimbra's installer removes
  every package named `zimbra-*` on upgrade, and the `oposs-` prefix matches
  the extension directory.
- The JAR lives in its own directory `/opt/zimbra/lib/ext/oposs-personaooo/`.
  That directory belongs to no Zimbra package and survives Zimbra upgrades
  and patches; only a full uninstall with data removal deletes it (Step 7).
  The `oposs-` prefix keeps it apart from other vendors' extensions.
- The package deploys both zimlets on install and undeploys them on removal,
  so the JAR and the zimlets of one version go together. A newly deployed
  zimlet is taken out of COS `default` again, where `zmzimletctl` enables it:
  users there would see settings that do nothing without the admin hook.
  A redeploy leaves the COS settings alone, so an upgrade keeps the admin's
  choice of who sees the zimlets. Upgrade and first deploy are told apart by
  `zmzimletctl listZimlets`. If that listing fails, the package deploys
  nothing: a guess of "first deploy" would take zimlets the admin enabled
  out of COS `default`. The deploy commands the package prints for this case
  and for a stopped Zimbra end in the same state as the automatic path.
- On removal the package also deletes the zimlets from
  `zimbraZimletAvailableZimlets` of every COS and account: `zmzimletctl
  undeploy` leaves those values (seen on 10.1.21), and a later install would
  find the zimlets enabled again. The values are written through mailboxd
  (plain `zmprov`), since a direct LDAP write (`zmprov -l`) left mailboxd's
  cached copy, which the next change through mailboxd wrote back.
- A removal with `PERSONAOOO_FORCE_REMOVE=1` undeploys nothing. The override
  is meant for a hook that is still set, for example for another mailbox
  server that keeps the package, and an undeploy is global: it would take
  the zimlets from the servers still using them. The removal prints the
  undeploy commands instead.
- The package restarts no service and sets no admin hook. A mailboxd restart
  interrupts every user, and the hook decides who gets persona replies; both
  are the admin's decisions. The install output names the restart command.
- The JAR contains personaooo's classes and org.json, moved to the package
  `ch.oetiker.zimbra.personaooo.shaded.json`. Zimbra 10.1 ships org.json
  20090211, which is open to CVE-2022-45688 and CVE-2023-5072, and the persona
  config it would parse is written by the user. A new org.json release reaches
  the servers only with a new personaooo release. Everything else
  (javax.mail, apache-jsieve) comes from Zimbra at runtime.

## Upgrade risk

The extension uses Zimbra's internal Java classes, not a published API:
`ZimbraExtension`, `JsieveConfigMapHandler`, `ZimbraMailAdapter`, `Mailbox`
with `Metadata`, `MailSender`, `JMSession`, `AccountUtil`, `SpamHandler`,
`DbOutOfOffice` and `DbPool`, plus `Account`, `Identity` and `Provisioning`.
A Zimbra release may change them. After every Zimbra update, check
`mailbox.log` for `Initialized extension personaooo` and send one test
message to a persona; rebuild against the new Zimbra jars if needed.

The decisions are kept in `server/core` as plain Java with unit tests; only
`server/extension` touches Zimbra. A changed Zimbra API therefore affects a
small part of the code.

## When to revisit

- Zimbra gains per-identity out-of-office replies: personaooo becomes
  unnecessary.
- The trade-off of the built-in coexistence (no normal reply after a persona
  reply within the cache period) turns out to be wrong for users: replacing
  the built-in reply entirely is the next step.
- A multi-server installation shows problems with the order of installing
  the JAR and setting the admin line: the line could then be set per account
  instead of per COS.

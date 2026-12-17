# How per-persona out-of-office works

Each persona of a Zimbra account gets its own out-of-office reply, with its
own text, its own time window and its own sender address.

A persona is a Zimbra identity with its own address: an alias such as
`info@example.com` or a plus address such as `jane+sales@example.com`.
Zimbra's built-in out-of-office has one text per account and always replies
from the primary address. This extension fills that gap.

Example: mail to `info@` gets "The office is closed until 6 January" from
`Info Desk <info@…>`, while mail to `sales@` gets a different text from
`Sales Team <…>`. Mail to the primary address triggers no persona reply.

## Components

```mermaid
flowchart TB
    user(["User edits settings"])
    classic["Classic UI zimlet<br>ch_oetiker_ooo_persona<br>uses shared/personaooo-config.js"]
    modern["Modern UI zimlet<br>oetikerch-zimlet-ooo-persona<br>uses shared/personaooo-config.js"]
    config[("Account attribute zimbraZimletUserProperties<br>ch_oetiker_ooo_persona:config = JSON")]
    mail(["Incoming mail"])
    mta["Postfix, amavis, LMTP"]
    sieve["Admin sieve script<br>zimbraAdminSieveScriptBefore: personaooo;"]
    ext["Server extension personaooo.jar<br>/opt/zimbra/lib/ext/oposs-personaooo/<br>match, skip rules, dedup, send reply"]
    ooo[("Table out_of_office<br>dedup of Zimbra's own reply")]
    builtin["Zimbra's own out-of-office reply"]

    user --> classic & modern
    classic & modern -- save --> config
    mail --> mta --> sieve --> ext
    config -- read on every delivery --> ext
    ext -- "sender answered by a persona" --> ooo
    ooo -- "checked before each reply:<br>already sent, skip" --> builtin
    mta -- after delivery --> builtin
```

| Part | Where | What it does |
|---|---|---|
| Server extension | `server/extension`, `server/core` (Java 17, Maven) | Registers the sieve command `personaooo`; decides and sends the reply |
| Shared config module | `shared/personaooo-config.js` (ES3) | Reads, updates and validates the stored JSON; converts dates between the user's time zone and ISO |
| Classic UI zimlet | `zimlet-classic/` | Preferences section for the Classic web client |
| Modern UI zimlet | `zimlet-modern/` | Dialog in the gear menu of the Modern web client |
| Package | `packaging/` (nfpm) | `oposs-personaooo-zimbra` .deb and .rpm: the JAR plus both zimlet zips |
| Dev container | `devenv/` | Local Zimbra 10.1 in podman for testing |

The `core` module holds all decisions as plain, unit-tested Java
(`PersonaConfig`, `RecipientCandidates`, `RecipientMatcher`, `SkipRules`,
`DedupState`, `ReplyBuilder`). The `extension` module only connects them to
Zimbra (`PersonaOooAction`, `ZimbraFacts`).

## Technical design and dependencies

### On the Zimbra server (runtime)

Nothing is installed besides the package; everything else is already part of
Zimbra 10.1 (developed and tested on 10.1.21 Network Edition).

| Needed | Provided by | Used for |
|---|---|---|
| Zimbra 10.1 mailbox server, its Java 17 JVM | Zimbra | runs the extension inside mailboxd |
| `zimbrastore`, `zimbracommon`, `zimbrasoap`, `zimbraclient` jars | Zimbra (`zimbra-common-core-jar`) | extension API, mailbox, accounts, MailSender |
| apache-jsieve 0.5 | Zimbra (`zimbra-common-core-libs`) | sieve command registration |
| javax.mail 1.4.7, org.json 20090211 | Zimbra (`zimbra-common-core-libs`) | MIME messages, JSON parsing |
| Postfix + amavis mail path | Zimbra MTA | delivery; the original recipient is read from headers it writes |
| Classic and Modern web clients | Zimbra | host the two zimlets |

The extension JAR (`personaooo.jar`, built with the Maven shade plugin)
contains only this project's own classes (`core` + `extension`); all
libraries above are `provided`/`system` scope and taken from Zimbra at
runtime. Its manifest names `Zimbra-Extension-Class:
ch.oetiker.zimbra.personaooo.PersonaOooExtension`.

The zimlets have no third-party JavaScript libraries. The Classic zimlet uses
Zimbra's own Ajax toolkit (`ZmZimletBase`, `ZmPref`, `AjxStringUtil`); the
Modern zimlet uses the components Zimbra's Modern client passes to zimlets
(Preact, `ModalDialog`, `zimbraBatchClient`). Both use
`shared/personaooo-config.js`, which only needs the browser's
`Intl.DateTimeFormat` with time-zone support.

No LDAP schema change, no database table, no own SOAP service, no cron job.
State lives in two places Zimbra already has:

| State | Where |
|---|---|
| User configuration | account attribute `zimbraZimletUserProperties`, entry `ch_oetiker_ooo_persona:config` |
| "Already replied" memory | mailbox metadata section `personaooo` (`Mailbox.getConfig/setConfig`) |
| Activation | `zimbraAdminSieveScriptBefore` on COS or account: `personaooo;` |

### For building (developer machine)

Only podman is required on the host; every tool runs in a container,
limited to 4 CPUs.

| Tool | How it runs | Used for |
|---|---|---|
| podman | host | runs everything below |
| Maven 3, Eclipse Temurin JDK 17 | `docker.io/library/maven:3-eclipse-temurin-17` via `server/build.sh` | compile, unit tests (JUnit 5.10), shaded JAR |
| Zimbra jars to compile against | `server/fetch-zimbra-jars.sh` downloads them from the public apt repo `repo.zimbra.com/apt/1010-ne` into `server/zimbra-jars/` (not committed) | `system` scope dependencies |
| nfpm | `goreleaser/nfpm` image via `packaging/build-packages.sh` | .deb and .rpm |
| Node.js | host or container | tests of the shared JS module (`node --test`) |
| zip | host | zimlet packages (`zimlet-classic/build.sh`, `zimlet-modern/build.sh`) |
| Zimbra dev container | `devenv/setup.sh` (Ubuntu 22.04, systemd, Zimbra NE installer + license key) | integration tests, browser checks |

Classic zimlet code is checked for ES3 with Zimbra's own
`yuicompressor-2.4.2-zimbra.jar` inside the dev container.

## What happens when mail arrives

On every delivery Zimbra runs the sieve command `personaooo` before the
user's own filter rules. The command goes through these steps and stops
quietly at the first "no":

1. **Read the configuration.** The user's settings are a JSON value in a
   zimlet user property. Missing or broken: nothing happens.
2. **Find the recipient addresses.** They come from the message headers:
   every `Received: … for <address>` from top to bottom, then `To`, then
   `Cc`.
3. **Match a persona.** The first address that belongs to an enabled persona
   whose time window is open wins. At most one reply per message.
4. **Apply the skip rules.** No reply to mailing lists, bulk mail
   (`Precedence: bulk`/`junk`/`list`), automatic mail (`Auto-Submitted`),
   delivery status notifications, senders such as `mailer-daemon`,
   `owner-…` or `…-request`, the user's own addresses, and spam. No reply
   either when none of the account's addresses is among the first 10
   recipients in the headers (persona reached only by Bcc or a redirect);
   addresses in `zimbraPrefOutOfOfficeDirectAddress` also count; the address
   of a distribution list that forwards to the account does not. These are
   the rules of Zimbra's own out-of-office
   (`Notification.outOfOfficeIfNecessary` in 10.1.21), plus the list
   headers, spam verdict and `X-Zimbra-Forwarded` checks. All sender rules
   look at the envelope sender (Return-Path), the address the reply goes to.
5. **Already replied?** Per persona the mailbox remembers whom it answered
   and when. The same sender gets the next reply only after the cache period,
   the account's `zimbraPrefOutOfOfficeCacheDuration` (default 7 days). When
   the user changes the text, the memory is reset. The memory holds at most
   5000 senders over all personas of the mailbox; beyond that the oldest
   entries are dropped, and such a sender can get a reply again.
6. **Send the reply.** From is the persona with its display name. To is
   the envelope sender, as for Zimbra's own reply and as RFC 3834 asks; the
   `Reply-To` and `From` of the message are not used, so a forged header
   cannot direct the reply to someone else. When the persona has a Reply-To
   set in its identity settings, the reply carries it. The reply carries `Auto-Submitted:
   auto-replied`, `Precedence: bulk` and `In-Reply-To`/`References`. The
   subject prefix is Zimbra's own (`Re:`, `AW:` for German). The envelope
   sender is `<>` when the global `zimbraAutoSubmittedNullReturnPath` is
   TRUE, as for Zimbra's own reply; otherwise it is the account's primary
   address. On the tested 10.1.21 installation the value is FALSE.
7. **Silence the built-in reply.** When the user's built-in out-of-office
   is on, the sender is written into its cache (`DbOutOfOffice`, the table
   `out_of_office` of the mailbox), with the same key Zimbra uses: the
   envelope sender, lower case, and the time of the persona reply. This also
   happens when step 5 found the sender already answered. Zimbra's own reply
   runs after the admin script and skips with `already sent`. Within the cache period the sender
   gets no built-in reply for mail to the primary address either.

Any error is logged as a warning; the message is still delivered normally.
A sent reply is logged as `personaooo sent persona=<id> to=<addr>`.

## How the user configures it

The user sets everything in the web client, Classic or Modern. Both
write the same configuration, so a change in one shows up in the other.
Right before saving, both read the stored configuration and the personas
again and write only the personas changed in this session on top of it, so
a save never undoes a change made meanwhile in the other client or another
tab. Settings of a persona deleted meanwhile are dropped.

- **Classic:** its own section under *Preferences*, right after
  *Out of Office*.
- **Modern:** *Persona Out of Office* in the gear menu (*Settings and
  more*) opens a dialog with the same fields.

Fields per persona:

| Field | Meaning |
|---|---|
| Enabled | reply on or off |
| Text | the reply text |
| From, date and time | start of replies; empty = now |
| Until, date and time | end of replies; empty = open-ended |

Times are in the user's time zone, both ends inclusive. An enabled persona
with an empty text shows an error and is not saved. When Zimbra's built-in
out-of-office is also on, a hint says that a sender with a persona reply gets
no normal reply.

The default identity is never a persona and is not listed.

Storage: one JSON value in the zimlet user property
`ch_oetiker_ooo_persona` / `config`, one entry per identity id. An entry
holds the persona's addresses (its From address, plus its "When sent to"
addresses while that option is on), enabled, text, from, until and a version
number `rev`. `rev` increases on every change to the reply; the extension
then forgets whom it already answered. Usable size is about 51 KB per
account.

## Decisions and findings

Tested in a local Zimbra 10.1.21 Network Edition container.

| Topic | Finding | Consequence |
|---|---|---|
| Recipient address | Postfix rewrites aliases and plus addresses to the primary address before delivery; the envelope recipient never shows the persona. The original address survives in the lowest local `Received … for` header and in `To`/`Cc`. | Personas are matched on headers, not on the envelope. |
| Bcc only | A persona reached only by Bcc or a redirect has no account address in `To`/`Cc`. | No reply ("not direct"), as for Zimbra's own reply. |
| Forged headers | A sender can forge a `Received` header. | The reply still goes only to the envelope sender and needs an account address among the header recipients: at most the reply they would get by mailing the persona directly, limited by dedup. |
| Forged envelope sender | A sender can use someone else's address as envelope sender. | That address gets one persona reply, and the built-in reply then skips it for the cache period, also for mail to the primary address. Accepted; the built-in reply has the same exposure to forged senders. |
| Activation | The extension registers the sieve command `personaooo`; the admin enables it with the line `personaooo;` in `zimbraAdminSieveScriptBefore`. | No LDAP schema, no database, no own SOAP API. |
| Plus address as sender | Zimbra replaces a From address that is not allowed with the primary address. | Plus addresses must be listed in `zimbraAllowFromAddress`; Zimbra's anti-spoofing stays on. |
| Missing JAR | If the admin line is set but the JAR is missing, mail is still delivered, but all of the user's own filter rules are skipped. | Remove the admin line before removing the JAR; the package refuses removal while the line is set anywhere. On several mailbox servers, load the JAR on all of them before setting the line. |
| Package name | Zimbra's installer removes every `zimbra-*` package on upgrade. | The package is named `oposs-personaooo-zimbra`. |
| Two clients | A zimlet package serves either Classic or Modern, never both. | Two zimlets writing the same property. |
| Classic JavaScript | Zimbra compiles Classic zimlets with a tool that only accepts ES3; one syntax error breaks all zimlets of the account. | Classic code and the shared module are ES3, checked with Zimbra's own yuicompressor. |
| Concurrent mail | Two messages from the same sender to the same persona at the same moment can both get a reply. | Accepted; Zimbra's own out-of-office has the same gap. |

## What the admin does

Details and copy-paste commands are in [INSTALL.md](INSTALL.md).

1. Install the package `oposs-personaooo-zimbra` and restart mailboxd
   (`zmmailboxdctl restart`). The package deploys both zimlets; on a first
   install it enables them in no COS.
2. Enable both zimlets in `zimbraZimletAvailableZimlets` of the COS and
   flush the zimlet and COS caches (`zmprov fc`).
3. Add the line `personaooo;` to `zimbraAdminSieveScriptBefore` of the COS,
   domain or account, appending to any existing script.
4. For personas with a plus address, add that address to
   `zimbraAllowFromAddress`.
5. Check `mailbox.log` for `Initialized extension personaooo`.

Uninstall: remove the admin line first, restart mailboxd, check with a test
message, then remove the package, which undeploys both zimlets and removes
them from `zimbraZimletAvailableZimlets` of every COS and account. The package
refuses removal while the line is still set on a COS, domain or account, or
while LDAP cannot be checked (override: `PERSONAOOO_FORCE_REMOVE=1`). With the
override the zimlets stay deployed and the removal prints the undeploy
commands, since other mailbox servers may still use them.

## Limits and status

- A sender who got a persona reply gets no built-in reply within the cache
  period, also not for mail to the primary address.
- A user filter that later files the message into Junk or Trash is not seen;
  the reply is already sent.
- The reply matches the persona by the configured addresses saved with the
  settings; after editing a persona's addresses, save the out-of-office
  settings again.
- Done and reviewed: server extension, shared config module, Classic
  zimlet, Modern zimlet, packaging, INSTALL.md, README, final review of the
  whole branch and its fixes.
- End-to-end test done on Zimbra 10.1.21: the .deb installed, removed and
  installed again as in INSTALL.md, settings made in both web clients,
  replies checked (see `spike-findings.md`, "End-to-end (Task 13)" and
  "Final review fixes").
- Not tested: the .rpm, a multi-server installation.

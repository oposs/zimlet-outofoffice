# Spike findings: Zimbra 10.1 dev container

Date: 2026-12-10. Environment: `devenv/` container `zimbra-dev` (rootless
podman, `--cpus=4 --memory=8g`), Zimbra Network Edition, single server,
hostname `zimbra-dev.local`. Unless noted, commands run on the host;
`zx` stands for `podman exec zimbra-dev su - zimbra -c`.

Package and directory names below are the current ones. During the spike the
package was called `personaooo-zimbra` and the extension directory was
`/opt/zimbra/lib/ext/personaooo/`.

Test accounts: `user1@zimbra-dev.local` (alias `info@zimbra-dev.local`),
`user2@zimbra-dev.local` (sender). Test mail is sent with swaks inside the
container through Postfix on port 25:

```sh
podman exec zimbra-dev swaks --server 127.0.0.1 --from user2@zimbra-dev.local \
    --to <rcpt> --header 'Subject: spike <tag>' --body 'spike <tag>'
```

Screenshots are in `$ZIMBRA_DEV_STATE/screens/`
(local only, not committed).

## Contradictions

1. **Aliases are not visible in the envelope recipient (Step 3).** Postfix
   rewrites `info@zimbra-dev.local` to `user1@zimbra-dev.local` through
   `virtual_alias_maps` before the mail reaches LMTP. The original address is
   only in the Postfix log (`orig_to=<info@...>`) and in the first `Received:`
   header (`for <info+test@zimbra-dev.local>`, present only when the message
   has exactly one recipient). Zimbra's LMTP server does not announce DSN, so
   Postfix sends no `ORCPT`. The probe therefore logs
   `envelope to=[user1@zimbra-dev.local]` for the primary address, the
   alias, and both plus forms. If the plan matches personas on the envelope
   recipient, it cannot tell an alias from the primary address.
2. **The `+test` extension is not preserved (Step 3).** With the default
   `zimbraMtaPropagateUnmatchedExtensions=canonical`, Postfix strips the
   extension. With `virtual` added, LMTP gets `RCPT TO:<user1+test@...>`,
   but `ZimbraMailAdapter.getEnvelope("to")` still returns
   `user1@zimbra-dev.local`. It only returns LMTP recipients that start
   with the account's primary address or an alias, and it reports the address
   normalized. (This is from `javap` of `getMatchingEnvelope`; the probe does
   not log `LmtpAddress.getLocalPart()`.)
3. **A missing extension disables all of the user's filters (Step 5).** With
   the JAR removed and the admin script still set, mail is still delivered, to
   Inbox. However, the whole filter run fails at parse time, so the user's own
   rules are skipped too: a `fileinto "/spike"` rule did not fire. This has to
   go into INSTALL.md: remove `zimbraAdminSieveScriptBefore` before you
   remove the JAR.

## Step 0: container, install, logins

**Installer and license.** The installer is
`zcs-NETWORK-10.1.0_GA_4655.UBUNTU22_64.20240819064312.tgz`. It ran
non-interactively as `install.sh /root/zmsetup.conf </dev/null`, with
answers from `devenv/zmsetup.conf.in`; `setup.sh` appends `LICENSEKEY=` from
the key file at run time. The key is activated online by `zmsetup.pl`
(`LICENSEACTIVATIONOPTION=1` runs `zmlicense -a <key>`). Log: `Looking for
valid license to activate...license successfully activated.` `zmlicense -p`
shows it valid from 20261210 to 20270208. `zimbra-license-daemon` must be in
`INSTALL_PACKAGES`; 10.1 requires it before `zimbra-store`.

**Container fixes needed.**
- `--pid=private`, because the host `containers.conf` sets `pidns="host"`.
- A dummy `resolvconf` package: the real one's postinst fails on podman's
  bind-mounted `/etc/resolv.conf` and blocks `zimbra-os-requirements`.
- Removing `/usr/sbin/policy-rc.d`.

**Version.** The installer, with temporary apt pins, installed 10.1.16. The
pins were then removed and `setup.sh upgrade` ran (`apt-get update &&
apt-get -y dist-upgrade`, then `zmcontrol restart`):

| | `zmcontrol -v` | `dpkg -l 'zimbra-patch*'` (plus `zimbra-*patch`) |
|---|---|---|
| before | Release 10.1.16.GA.4655.UBUNTU22_64 NETWORK edition. | zimbra-patch 10.1.16.1770142646-2.u22; ldap/lds/mta/proxy-patch 10.1.16.1767758060-1.u22 |
| after | Release 10.1.22.GA.4655.UBUNTU22_64 NETWORK edition. | zimbra-patch 10.1.21.1789536217-2.u22; ldap-patch and mta-patch 10.1.21.1789536217-1.u22; lds-patch 10.1.21.1789990689-1.u22; **proxy-patch 10.1.22.1795848496-1.u22** |

10.1.22 is not fully in `repo.zimbra.com/apt/1010-ne` yet: only
`zimbra-proxy-patch` has a 10.1.22 build. `zmcontrol -v` reports 10.1.22
because of it, but the mailbox runs 10.1.21. The admin console shows
`10.1.21_GA_4899.NETWORK` and stack traces show `zimbrastore.jar:10.1.21_GA_4899`.
`setup.sh` takes the newest build and has no pins.

**Status.** `zx 'zmcontrol status'`: amavis, ldap, license-daemon, logger,
mailbox, memcached, mta, proxy, service/zimbra/zimbraAdmin/zimlet webapps,
stats and zmconfigd are all Running.

**Logins, checked in Chrome through DevTools.** The certificate warning is
expected and was bypassed.
- Modern UI at https://localhost:8443/ as user1 (login page "Web App Version:
  Modern"): the inbox loads. Screenshot `step0-modern-inbox-user1.png`.
- Classic UI at https://localhost:8443/?client=advanced: the inbox loads.
  Screenshot `step0-classic-inbox-user1.png`.
- Admin console at https://localhost:7071/zimbraAdmin/ as admin: the home
  page shows the version. Screenshot `step0-admin-console-home.png`.
- `curl -sk -o /dev/null -w '%{http_code}' https://localhost:8443/` returns
  200.

**Recipient delimiter.** `zmprov gcf zimbraMtaRecipientDelimiter` was empty
(`postconf recipient_delimiter =` was also empty). It was set with
`zx 'zmprov mcf zimbraMtaRecipientDelimiter +'`, after which postconf shows
`recipient_delimiter = +`.

**Snapshot.** `podman commit` produced a 90.6 GB image, because LDAP's
`/opt/zimbra/data/ldap/mdb/db/data.mdb` is an 80 GB sparse file. The image
was removed. `setup.sh snapshot` now writes a `tar --sparse` of the root to
`$ZIMBRA_DEV_SNAPSHOT` (default `$ZIMBRA_DEV_STATE/snapshot.tar.zst`), which is 1.7 GB (`du -h`). `setup.sh restore` is
written but has not been run.

## Step 1: probe extension loads

```sh
server/build.sh -q clean package -DskipTests
podman exec zimbra-dev mkdir -p /opt/zimbra/lib/ext/oposs-personaooo
podman cp server/extension/target/personaooo.jar zimbra-dev:/opt/zimbra/lib/ext/oposs-personaooo/personaooo.jar
zx 'zmmailboxdctl restart'
podman exec zimbra-dev grep personaooo /opt/zimbra/log/mailbox.log
```

Result on 10.1.21:

```
extensions - extension ch.oetiker.zimbra.personaooo.PersonaOooExtension found in /opt/zimbra/lib/ext/oposs-personaooo/personaooo.jar
filter - personaooo: registered sieve command 'personaooo'
extensions - Initialized extension personaooo: ...
```

The JAR was compiled against the 10.1.16 jars and runs unchanged on 10.1.21.

## Step 2: minimal admin sieve script

```sh
zx "zmprov ma user1@zimbra-dev.local zimbraAdminSieveScriptBefore 'personaooo;'"
```

With `zimbraSieveRequireControlEnabled: TRUE` (default COS), a bare
`personaooo;` runs; the probe logs envelope and counter. `require
"personaooo"; personaooo;` also runs. **Minimal working script:
`personaooo;`**, with no `require` needed. Zimbra checks `require` only for
its own known extensions.

## Step 3: envelope recipient per address

The admin script was `personaooo;`; one message was sent to each address
(see Contradictions 1 and 2).

| RCPT (swaks `--to`) | Postfix log | probe `envelope to=` |
|---|---|---|
| user1@zimbra-dev.local | to=<user1@...> | [user1@zimbra-dev.local] |
| info@zimbra-dev.local (alias) | to=<user1@...>, orig_to=<info@...> | [user1@zimbra-dev.local] |
| user1+test@zimbra-dev.local | to=<user1@...>, orig_to=<user1+test@...> | [user1@zimbra-dev.local] |
| info+test@zimbra-dev.local | to=<user1@...>, orig_to=<info+test@...> | [user1@zimbra-dev.local] |
| USER1@Zimbra-Dev.Local | to=<user1@...> | [user1@zimbra-dev.local] |

`envelope from=` is `[user2@zimbra-dev.local]` in every case. Raw headers
(`curl -sk -u user1@zimbra-dev.local:DevOnly-User-1
'https://localhost:8443/service/home/~/?auth=ba&id=265'`) keep the original
address only in the first `Received: ... for <info+test@zimbra-dev.local>`
and in `To:`.

Variant: `zx 'zmprov mcf +zimbraMtaPropagateUnmatchedExtensions virtual'`
makes Postfix deliver `to=<user1+test@...>` over LMTP for both
`user1+test@` and `info+test@`, but the probe still sees
`[user1@zimbra-dev.local]`. The change was reverted with
`zmprov mcf -zimbraMtaPropagateUnmatchedExtensions virtual`.

## Step 4: setConfig during LMTP delivery

Across 12 deliveries (including mailboxd restarts) the probe logged
`counter=0` through `counter=11`, increasing by one each time. The counter
survives restarts. No `personaooo probe failed`, lock or deadlock messages
appeared in `mailbox.log` (`grep -E "probe failed|LockFailed|deadlock"`).
`mbox.setConfig` inside the filter action works.

## Step 5: JAR removed, admin script kept

```sh
podman exec zimbra-dev mv /opt/zimbra/lib/ext/oposs-personaooo/personaooo.jar /root/personaooo.jar.off
zx 'zmmailboxdctl restart'
```

At startup: `WARN extensions - no Zimbra-Extension-Class found, ignored:
/opt/zimbra/lib/ext/oposs-personaooo`. Mail is **delivered to Inbox** with:

```
filter - An error occurred while processing filter rules. Filing message to /Inbox.
org.apache.jsieve.parser.generated.ParseException: Command named 'personaooo' not mapped.
```

With `require "personaooo";` in the script the error is `Test named
'personaooo' not mapped.`, and the mail is still delivered. User filters are
skipped (Contradiction 3): with the user rule `if header :contains subject
"spike" { fileinto "/spike"; }`, the message went to Inbox (folderId=2).
With the JAR back, the same rule filed it to `/spike` (folderId=303).

## Step 6: zimlet user properties via SOAP

This was run as user1 with JSON SOAP to `https://localhost:8443/service/soap`
(script `$ZIMBRA_DEV_STATE/spike/soap.py`, run with
`python3 -I soap.py`).

- `ModifyPropertiesRequest` with `prop zimlet="ch_oetiker_personaooo"
  name="config"` and an 8192-byte JSON value returns
  `ModifyPropertiesResponse`, with no fault. A zimlet named
  `ch_oetiker_personaooo` is **not deployed**, and an arbitrary
  `com_example_not_deployed` works too. Deployment or enablement is not
  required.
- `GetInfoRequest sections="props"` returns it under `props.prop[]` as
  `{zimlet: "ch_oetiker_personaooo", name: "config", _content: <8192 chars>}`.
- Value size limit: the stored LDAP value is `zimlet:name:value` in
  `zimbraZimletUserProperties` (max 51200). A 51150-byte value works; 51190
  fails with `account.INVALID_ATTR_VALUE: zimbraZimletUserProperties value
  length(51216) larger than max allowed: 51200`. Usable value size is
  therefore 51200 − len(zimlet) − len(name) − 2, which is 51172 bytes for
  `ch_oetiker_personaooo:config:`.
- Entry count: `zimbraZimletUserPropertiesMaxNumEntries` is 150 (default
  COS), counting all zimlets' properties on the account.

## Step 7: third-party dirs under /opt/zimbra/lib/ext on upgrade

- In the installer (`util/utilfunc.sh`, `removeExistingInstall`), an upgrade
  runs `removeExistingPackages` (package removal through dpkg) and deletes
  only `jetty/webapps/{zimbra,zimbraAdmin,service}` and `jetty/work`.
  `/opt/zimbra` is wiped only with `REMOVE=yes` (uninstall, or reinstall
  choosing to delete data).
- `zmupgrade.pm` and `zmsetup.pl` refer to `lib/ext` only for Zimbra's own
  `backup/zimbrabackup.jar`.
- `dpkg -S /opt/zimbra/lib/ext` lists only Zimbra packages. A directory such
  as `lib/ext/oposs-personaooo/` belongs to no package, so dpkg leaves it alone on
  package upgrades (`apt-get dist-upgrade` above kept it).
- `zmfixperms` resets every file under `lib/ext` to `root:root 0444`, which
  is harmless for a JAR.

Third-party extension dirs survive upgrades and patches. They are lost only on
a full uninstall or reinstall with data removal.

## Step 8: Modern UI settings slot

Evidence comes from the deployed bundle
`/opt/zimbra/jetty/webapps/zimbra/modern/**/*.js` (Modern UI shipped with
10.1.21), from the zimlet-cli wiki, and from the running UI.

- Settings tabs come from the `settings` plugin, not a slot. The Settings
  modal calls `this.context.zimlets.invokePlugin("settings")` and passes the
  result to `addSettings`. The zimlet-cli wiki ("Working With Preferences")
  documents `plugins.register('settings', { id, title, component, fields,
  hide })`. Field types in the bundle are `mailboxMetadata`,
  `archiveMetadata`, `userPref`, `accountData`, `userAttribute`,
  `whiteBlacklist`, `filterRules`, **`modifyProperties`**, `zimletPrefs` and
  `desktopPrefLocal`. `modifyProperties` matches our storage (Step 6).
- Slot `dynamic-settings` (rendered inside the Settings modal, with props
  `onEditSettings`, `onAddZimletDataSource`, `onRegisterFieldTypeMethod`) is
  the lower-level hook.
- Other slot names in the bundle include `gear-menu`, `header-menu-item`,
  `menu`, `mail-sidebar-footer`, `additional-signature-settings`,
  `additional-filter-settings`, `mail-folder-context-menu` and
  `action-menu-mail-more`.
- In the running UI, "Settings and more" then "Settings" opens a modal with
  tabs including "Out of Office" and "Add-ons (Zimlets)". Screenshot
  `step8-modern-settings-out-of-office.png`.

**Recommendation:** register a Settings tab with `plugins.register('settings',
{ id: 'ch_oetiker_personaooo', title: ..., component, fields: { config: {
type: 'modifyProperties', ... } } })`. Fallback: an item in the `gear-menu`
slot ("Settings and more") that opens a modal.

**One zip for Classic and Modern: no.** A zimlet zip has one definition XML,
and the `zimbraXZimletCompatibleSemVer` attribute on `<zimlet>` marks it as
Modern (`ZimletUtil` reads `getZimbraXCompatibleSemVer`). Zimbra itself ships
separate zips for the two clients: `zimbra-zimlet-classic-set-default-client`
(no attribute) and `zimbra-zimlet-set-default-client`
(`zimbraXZimletCompatibleSemVer="^4.41.0"`), and likewise
`zimbra-zimlet-classic-document-editor` and `zimbra-zimlet-document-editor`.
Plan for two zips with different zimlet names. Both can share the property
namespace by passing `zimlet="ch_oetiker_personaooo"` explicitly.

## Notes on the run

- Mailboxd restarted at 15:42 UTC, and the admin script was the `require`
  form from 15:43 to 15:53 UTC. Both came from a parallel worker, not from
  Zimbra. Steps 1-5 were re-checked after it stopped (15:53 onwards).
- `amavis` runs although `RUNAV=no` and `RUNSA=no`; mail passes through it
  (port 10026), with no effect on the results.

## Integration (Task 8)

Date: 2026-12-10. The real action JAR replaced the probe in
`/opt/zimbra/lib/ext/oposs-personaooo/`, then `zmmailboxdctl restart`. Admin
script: `personaooo;`. Filter debug logging for user1:
`zx 'zmprov aal user1@zimbra-dev.local zimbra.filter debug'` (left on).

**Recipient candidates.** The Sieve envelope recipient is always the primary
address (Step 3), so the action matches personas against every `Received:`
`for <addr>` clause from top to bottom, then To, then Cc. With amavis in the
path, the original recipient is in the *lowest* local `Received:` header;
the amavis hop, the reinjection and LMTP all show `for <user1@...>` or no `for`.

**Setup.** Two identities on user1, created with `zmprov cid`:

| Identity | id | From |
|---|---|---|
| Info Desk | 9c63479c-2fcb-4702-be82-11a800c108e3 | `Info Desk <info@zimbra-dev.local>` (alias) |
| Sales | efd00631-3833-4bdc-9cb9-dde0a34072ae | `Sales Team <user1+sales@zimbra-dev.local>` |

The config was set with `ModifyPropertiesRequest` as user1 (zimlet
`ch_oetiker_personaooo`, name `config`): Info Desk with addresses
`[info@zimbra-dev.local]` and no window; Sales with addresses
`[user1+sales@zimbra-dev.local]` and a window from 2026-12-01 to 2027-01-31.
Both are enabled, rev 1.

**Sender.** `user2@zimbra-dev.local`. It is not an address of user1, so no
skip rule applies, and replies are delivered to user2's mailbox, where they
can be checked (`curl -sk -u user2@...:DevOnly-User-2
'https://localhost:8443/service/home/~/inbox?fmt=json'`). swaks as in the
header of this file.

| Case | Sent to | Result |
|---|---|---|
| (a) | info@ | INFO `personaooo sent persona=9c63479c-... to=user2@zimbra-dev.local`; user2 got `From: Info Desk <info@zimbra-dev.local>`, `Subject: Re: t8 a`, `In-Reply-To`/`References` = original Message-Id, `Auto-Submitted: auto-replied`, `Precedence: bulk`, UTF-8 text intact, `Return-Path: <user1@zimbra-dev.local>`, no Sender header |
| (b) | info@ again | DEBUG `personaooo skip: already sent persona=9c63479c-... sender=user2@zimbra-dev.local`; no reply |
| (c) | user1+sales@ | INFO `sent persona=efd00631-...`; reply with the Sales text, **but `From: User One <user1@zimbra-dev.local>`** (see below) |
| (c') | user1+sales@, after `zmprov ma user1 +zimbraAllowFromAddress user1+sales@zimbra-dev.local` and rev bumped to 2 | reply `From: Sales Team <user1+sales@zimbra-dev.local>`; the rev bump also reset dedup |
| (d) | info@ with `Precedence: bulk` | DEBUG `skip: precedence bulk`; no reply |
| (e) | user1@ (primary) | DEBUG `skip: no persona matched [user1@zimbra-dev.local]`; no reply |
| (f) | info@ with the property set to `{invalid` | DEBUG `skip: no usable persona config`; message delivered to Inbox (folder 2); no reply; no WARN, no filter error |

`grep 'personaooo failed' mailbox.log` stays at 0. The mail of every case was
delivered to user1's Inbox.

**From rewriting.** `MailSender` replaces a From address the account may not
send as with the account's own address. Aliases may be used as From, but plus
addresses may not unless they are listed in `zimbraAllowFromAddress`. A
persona whose From is a plus address therefore needs that attribute (an admin
step), or the reply goes out from the primary address.

**Fix round 1.** The JAR was rebuilt with an `in spam` skip and the null
return path read as Notification does.
- Null return path: `zimbraAutoSubmittedNullReturnPath` exists only in the
  global config, where it is explicitly `FALSE`. A reply to info@ came back
  with `Return-Path: <user1@zimbra-dev.local>`. With
  `zmprov mcf zimbraAutoSubmittedNullReturnPath TRUE` set temporarily (and
  reverted), the reply had `Return-Path: <>` and Postfix logged `from=<>`.
- Spam: `zimbraSpamApplyUserFilters TRUE` was set on user1 temporarily (and
  reverted), and a message with `X-Spam-Flag: YES` was sent to info@. The
  DEBUG log shows `personaooo skip: in spam persona=...` and no reply was sent.
  The same message without the header got a reply. With the default
  `FALSE`, Zimbra runs no filters on spam at all, so the action does not run.
- Reply prefix: with `zimbraPrefLocale de` set temporarily, the reply subject
  was `AW: t8 ...`, so the reflective `L10nUtil` lookup resolves. The log
  never shows `no localized reply prefix`.
- Account loggers (`zmprov aal`) are lost when mailboxd restarts.

**State left behind.** The real JAR is installed. user1 keeps both identities,
`zimbraAllowFromAddress: user1+sales@zimbra-dev.local`, the valid config
(Info Desk at rev 8, Sales at rev 2). The filter debug logger is off again. user2 holds the replies.

## End-to-end (Task 13)

Date: 2026-12-11. Container `zimbra-dev` (Zimbra 10.1.21 NE), brought to a
clean state in place, not reset from the snapshot.

**Uninstall (INSTALL.md, Uninstall).** The JAR and both zimlets from earlier
tasks were installed; the admin line was set on user1 only. `hook remove ga
user1@zimbra-dev.local`, `zmmailboxdctl restart`, then a message with
subject `spike ...` to info@: no `personaooo` line in `mailbox.log`, and
user1's own rule filed it into `/spike`. Both zimlets undeployed. `dpkg -r
oposs-personaooo-zimbra` reported the package as not installed (the JAR had been
copied by hand in Task 8), so `/opt/zimbra/lib/ext/oposs-personaooo` was removed by
hand, then `zmmailboxdctl restart`. user1's identities,
`zimbraAllowFromAddress` and the stored config were left in place.

**Build and install.** `server/build.sh package`, `zimlet-classic/build.sh`,
`zimlet-modern/build.sh`, `packaging/build-packages.sh`. `dpkg-deb -c` of
`oposs-personaooo-zimbra_0.0.0+a70f5d9_all.deb`: the JAR and both zimlet zips, no
other file. Install as in INSTALL.md: `dpkg -i`, restart (the three
`personaooo` lines of Verify appear), deploy loop (both zimlets added to COS
`default`), `zmprov fc zimlet`, `fc cos`, `fc account`, `hook add ga
user1@zimbra-dev.local`. A second `hook add` printed `already set`. `hook add
gc default`, the two "where is it set" commands of Uninstall step 1 and `hook
remove gc default` were also run once; the commands listed user1 and
`default`, and the COS value was empty again afterwards.

**Configuration in the UI.** Fresh browser profiles (no cache). Classic:
*Preferences* > *Persona Out of Office*, Info Desk text changed and saved
(rev 12 to 13). Modern: gear menu > *Persona Out of Office*, Sales text
changed and saved (rev 4 to 5). Each client showed the other's change.

**Cases.** Sender `user2+t13@zimbra-dev.local`, new to the dedup state; the
text changes had also reset it (rev bump). Filter debug logging on for user1
during the run.

| Case | Sent to | Result |
|---|---|---|
| (a) | info@ | INFO `personaooo sent persona=9c63479c-... to=user2+t13@zimbra-dev.local`; reply `From: Info Desk <info@zimbra-dev.local>`, `Subject: Re: t13 a`, `In-Reply-To`/`References` = original Message-Id, `Auto-Submitted: auto-replied`, `Precedence: bulk`, body = the text saved in Classic (UTF-8 intact) |
| (b) | info@ again | DEBUG `personaooo skip: already sent persona=9c63479c-... sender=user2+t13@zimbra-dev.local`; no reply |
| (c) | user1+sales@ | INFO `personaooo sent persona=efd00631-...`; reply `From: Sales Team <user1+sales@zimbra-dev.local>`, body = the text saved in Modern |
| (d) | info@ with `Precedence: bulk` | DEBUG `personaooo skip: precedence bulk`; no reply |
| (e) | user1@ | DEBUG `personaooo skip: no persona matched [user1@zimbra-dev.local]`; no reply |

user2 received exactly two replies (a, c). All five messages were delivered
to user1's Inbox. `grep -c 'personaooo failed' mailbox.log`: 0.

**Package removal and reinstall.** The revised Uninstall section was then
run as written against the installed package: step 1 in a `zimbra` shell
(the list commands showed user1, then nothing), restart, a test message to
info@ (no `personaooo` line, filed into `/spike` by user1's rule), both
zimlets undeployed, `dpkg -r oposs-personaooo-zimbra` (`Removing oposs-personaooo-zimbra
(0.0.0+a70f5d9)`), restart. Afterwards `/opt/zimbra/lib/ext/oposs-personaooo` and
`/usr/share/oposs-personaooo-zimbra` were gone, no zimlet named `*persona*` was
listed, the admin line was empty on user1 and COS `default`, mailboxd was
running, and a second test message was filed into `/spike`. Reinstall as in
INSTALL.md (`dpkg -i`, restart, deploy loop, cache flush, `hook add ga
user1@zimbra-dev.local`): the Verify lines appeared, and a message from the
new sender `user2+t13r@zimbra-dev.local` to info@ got the reply `From: Info
Desk <info@zimbra-dev.local>` with the demo text (`personaooo sent
persona=9c63479c-... to=user2+t13r@zimbra-dev.local`).

**State left behind.** Package `oposs-personaooo-zimbra` installed, both zimlets
deployed, admin line on user1, filter debug logger removed. The persona texts
were set to demo values through the Modern dialog (Info Desk rev 14, Sales
rev 6). Screenshots: `task13-*.png` in
`$ZIMBRA_DEV_STATE/screens/`.

## Final review fixes

Date: 2026-12-11. Same container, package `0.0.0+6370ce4`.

**Zimbra semantics (javap, 10.1.21 `zimbrastore.jar`).**
`Notification.outOfOfficeIfNecessary` calls
`AccountUtil.isDirectRecipient(account,
account.getMultiAttr("zimbraPrefOutOfOfficeDirectAddress"), mm, 10)`
unconditionally and skips with "not direct" when it returns false.
`zimbraPrefOutOfOfficeDirectAddress` is a list of extra addresses, not a
switch. `isDirectRecipient` looks at the first 10 of
`MimeMessage.getAllRecipients()` (To, Cc, Bcc headers) and accepts an
address matched by `AccountAddressMatcher` (primary name, canonical address,
aliases, `zimbraAllowFromAddress`, alias domains) or equal, ignoring case, to
a direct address. The reply goes to the envelope sender
(`setRecipient(TO, new JavaMailInternetAddress(envSender, true))`), with the
account's Reply-To when `zimbraPrefReplyToEnabled` is TRUE.

**Package upgrade and removal guard.** `dpkg -i` of the new package over
`0.0.0+a70f5d9` (dpkg reports a "downgrade": untagged versions are sha
based), `zmmailboxdctl restart`, deploy loop, `zmprov fc`. With the hook on
user1, COS `default` and domain `zimbra-dev.local`, `dpkg -r` was refused and
named all three DNs; the package stayed installed (`ri`). With LDAP stopped
the removal was refused with "could not check"; `PERSONAOOO_FORCE_REMOVE=1`
printed the warning and passed. `prerm upgrade` and `prerm 1` (rpm upgrade)
exit 0 without a check. Then the documented Uninstall: three list commands,
`hook remove` for account, COS and domain, lists empty, restart, test
message without `personaooo sent`, undeploy, `dpkg -r` succeeded, JAR gone.
Reinstalled as in Install, `hook add account user1@zimbra-dev.local`.

**hook helper.** With `personaooo;` on COS `default`: `zmprov ga user2`
showed it (inherited), `zmprov ga -e user2` did not; `hook add account user2`
set the account's own value instead of reporting "already set"; `hook remove
account user2` cleared it and left the COS value.

**Replies** (filter debug logger on user1 during the run):

| Case | Message | Result |
|---|---|---|
| Envelope target | envelope `user2+env…`, `From: user2+hdr…`, `Reply-To: user2+rt…`, To info@ | `personaooo sent … to=user2+env…`; delivered reply has `To: user2+env…` |
| Dedup | same envelope again | `skip: already sent … sender=user2+env…` |
| Bcc only | envelope to info@, `To: someone@example.org` | `skip: not direct` |
| Persona Reply-To | Info Desk identity with Reply-To `Help Desk <helpdesk@…>` | reply carries `Reply-To: Help Desk <helpdesk@zimbra-dev.local>` |

**Two clients.** Classic opened on *Persona Out of Office*. In Modern, Info
Desk text changed and saved (rev 14 to 15). In the still open Classic page,
which showed the old Info Desk text, Sales changed and saved: stored Info Desk
kept the Modern text (rev 15), Sales got the Classic text (rev 6 to 7).
Screenshots `final-fix-*.png` in `$ZIMBRA_DEV_STATE/screens/`.

**State left behind.** Package `0.0.0+6370ce4` installed, both zimlets
deployed, admin line on user1 only, filter debug logger removed, Info Desk
Reply-To off again, demo texts set through Classic (Info Desk rev 16, Sales
rev 8).

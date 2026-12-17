# Installation

Install, Activate, Uninstall and a reinstall were run as written with the
.deb on a single-server Zimbra 10.1.21 Network Edition (Ubuntu 22.04, see
`devenv/`). Not yet tested: a production host, a multi-server installation,
the .rpm, the Upgrade section. Run `dpkg`/`rpm` as root and `zm*` commands
as the `zimbra` user on the mailbox server.

## Multi-server installations

The admin hook is set on a COS, a domain or an account, and a COS or domain
spans all mailbox servers. On a server without the loaded JAR, every user
under the hook loses all own filter rules. So:

- Install: install the package, restart mailboxd and check the
  `Initialized extension personaooo` line (see Verify) on every mailbox
  server first. Set the hook only after that.
- Upgrade: upgrade and restart one server at a time; the hook can stay.
- Uninstall: remove the hook first (Uninstall, steps 1-3, on one server;
  restart mailboxd on every mailbox server), then remove the package on every
  mailbox server. The first removal undeploys the zimlets for all servers.
  To remove the package from only some servers while others keep it, the hook
  stays set and the removal needs `PERSONAOOO_FORCE_REMOVE=1`; the zimlets
  then stay deployed (see Uninstall, step 4).

The package contains this file as
`/usr/share/doc/oposs-personaooo-zimbra/INSTALL.md`.

## Build the packages

```sh
server/fetch-zimbra-jars.sh      # once
server/build.sh package          # builds server/extension/target/personaooo.jar
zimlet-classic/build.sh          # writes dist/ch_oetiker_ooo_persona.zip
zimlet-modern/build.sh           # writes dist/oetikerch-zimlet-ooo-persona.zip
packaging/build-packages.sh      # writes dist/*.deb and dist/*.rpm
```

`build-packages.sh` does not build the JAR or the zimlets; run the steps in
this order. It packages exactly the two zimlet zips named above and fails if
one is missing. Check the result:

```sh
dpkg-deb -c dist/oposs-personaooo-zimbra_*_all.deb
```

It lists `/opt/zimbra/lib/ext/oposs-personaooo/personaooo.jar`,
`/usr/share/oposs-personaooo-zimbra/ch_oetiker_ooo_persona.zip`,
`/usr/share/oposs-personaooo-zimbra/oetikerch-zimlet-ooo-persona.zip`, and
`INSTALL.md`, `README.md` and `copyright` in `/usr/share/doc/oposs-personaooo-zimbra/`.
`dpkg-deb -I` shows the `prerm` script (see Uninstall).

## Install

Install `oposs-personaooo-zimbra` from the oposs package repository on
gitea.oetiker.ch (`apt install` or `dnf install`, see the README), download the
.deb or .rpm of the latest release from
<https://github.com/oposs/zimlet-outofoffice/releases/latest>, or build it as
above. As root, with a downloaded or built package:

```sh
dpkg -i oposs-personaooo-zimbra_<version>_all.deb      # or: rpm -i oposs-personaooo-zimbra-<version>-1.noarch.rpm
su - zimbra -c 'zmmailboxdctl restart'
```

The package installs `/opt/zimbra/lib/ext/oposs-personaooo/personaooo.jar` and
the zimlet zips in `/usr/share/oposs-personaooo-zimbra/`, and deploys both zimlets:
`ch_oetiker_ooo_persona` (Classic web client) and `oetikerch-zimlet-ooo-persona`
(Modern web client). It restarts nothing and sets no admin hook; its output
ends with the restart command and the next steps.

A zimlet that was not deployed before is enabled in no COS: `zmzimletctl
deploy` enables a new zimlet in COS `default`, and the package takes it out
again. On an upgrade, or on a further mailbox server, the zimlets are only
updated and the COS and account settings stay as they are. If Zimbra is not
running, or the deployed zimlets cannot be listed, the package deploys nothing
and prints the commands to run later:

```sh
for z in /usr/share/oposs-personaooo-zimbra/*.zip; do su - zimbra -c "zmzimletctl deploy $z"; done
```

If a zimlet was not deployed before, take it out of COS `default` again:

```sh
for z in ch_oetiker_ooo_persona oetikerch-zimlet-ooo-persona; do
    su - zimbra -c "zmprov mc default -zimbraZimletAvailableZimlets +$z"
done
```

Enable the zimlets for each COS that gets the admin hook, as `zimbra`:

```sh
zmprov mc <cos> +zimbraZimletAvailableZimlets +ch_oetiker_ooo_persona \
                +zimbraZimletAvailableZimlets +oetikerch-zimlet-ooo-persona
zmprov fc zimlet && zmprov fc cos <cos>
```

An account can also get its own value of `zimbraZimletAvailableZimlets`, but
that value replaces the whole list of its COS: copy the COS list and add the
two zimlets. During development, `zmprov fc zimlet` alone did not make a
newly deployed zimlet appear for a user; `fc cos` and `fc account` were
needed as well.

Version 0.1.0 was packaged as `personaooo-zimbra`, with the JAR in
`/opt/zimbra/lib/ext/personaooo/`. Remove that package before installing
`oposs-personaooo-zimbra` (`PERSONAOOO_FORCE_REMOVE=1` while the admin hook is
set, see Uninstall), so mailboxd does not load two copies of the extension.

Users see the zimlets after their next login. During development, a user
already logged in to the Modern web client needed a hard reload
(Ctrl+Shift+R) to get a new zimlet.

- Classic: *Preferences* > *Persona Out of Office*, below *Out of Office*.
- Modern: gear menu (*Settings and more*) > *Persona Out of Office*.

## Activate the admin hook

`zimbraAdminSieveScriptBefore` is single-valued: setting it replaces the whole
value. The hook line is exactly `personaooo;` (no `require`). Set it per COS,
domain or account, only after the JAR is loaded on every mailbox server (see
Verify and Multi-server installations).

The `hook` function below reads the entry's own value and appends
`personaooo;` as its own line (nothing is changed if the line is already
there), or removes only that line (an empty result clears the attribute).
Other lines of an existing script are kept. It reads accounts and domains with
`-e`: plain `zmprov ga` also prints values inherited from the COS, and writing
those back would copy the COS script into the account. Open a shell as the
`zimbra` user (`su - zimbra`), paste the function, then run the commands.

```sh
# usage: hook add|remove cos|domain|account <name>
hook() {
    local op=$1 kind=$2 obj=$3 attr=zimbraAdminSieveScriptBefore get set cur new
    case $kind in
    cos)     get=gc;      set=mc ;;
    domain)  get="gd -e"; set=md ;;
    account) get="ga -e"; set=ma ;;
    *) echo "usage: hook add|remove cos|domain|account <name>" >&2; return 1 ;;
    esac
    cur="$(zmprov $get "$obj" $attr | awk -v p="$attr: " '/^# name /{next} index($0,p)==1{$0=substr($0,length(p)+1); on=1} on')"
    case $op in
    add)
        if printf '%s\n' "$cur" | grep -qx 'personaooo;'; then echo "already set"; return; fi
        if [ -z "$cur" ]; then new='personaooo;'; else new="$cur
personaooo;"; fi ;;
    remove)
        new="$(printf '%s\n' "$cur" | grep -vx 'personaooo;')" ;;
    esac
    zmprov "$set" "$obj" $attr "$new"
}
```

```sh
hook add cos default                 # COS "default"
hook add domain example.com          # one domain
hook add account user@example.com    # one account
hook remove cos default
hook remove domain example.com
hook remove account user@example.com
```

Set the hook on the same COS (or domain, or account) for which the zimlets
are enabled. Without it, users can save personas in the web client, but no
persona reply is sent. Users of that COS without a saved persona are not
affected: the extension finds no configuration and does nothing.

Check the result with `zmprov gc default zimbraAdminSieveScriptBefore`,
`zmprov gd -e example.com zimbraAdminSieveScriptBefore` or
`zmprov ga -e user@example.com zimbraAdminSieveScriptBefore` (own values
only; without `-e`, `ga` also shows the value of the COS).

## Persona addresses

A persona answers mail to the From address of its identity (and to its "When
sent to" addresses while that option is on). As with Zimbra's own
out-of-office, a reply is sent only when one of the first 10 recipients in the
headers is an address of the account (primary or alias) or is listed in
`zimbraPrefOutOfOfficeDirectAddress`.

- Alias of the account: works without further settings.
- Distribution list that forwards to the account: its address is not an
  address of the account, so no reply is sent. Make the address an alias of
  the account, or add it to the account's direct addresses (this also lets the
  built-in out-of-office answer mail to it):

  ```sh
  zmprov ma user@example.com +zimbraPrefOutOfOfficeDirectAddress list@example.com
  ```

- Plus address (`user+x@domain`): needs that address in
  `zimbraAllowFromAddress` of the account or COS. Otherwise Zimbra rewrites
  the From of the reply to the primary address.

  ```sh
  zmprov ma user@example.com +zimbraAllowFromAddress user+x@example.com
  ```

## Verify

After the restart, `/opt/zimbra/log/mailbox.log` contains:

```
extensions - extension ch.oetiker.zimbra.personaooo.PersonaOooExtension found in /opt/zimbra/lib/ext/oposs-personaooo/personaooo.jar
filter - personaooo: registered sieve command 'personaooo'
extensions - Initialized extension personaooo: ...
```

```sh
grep personaooo /opt/zimbra/log/mailbox.log
```

Send a message to a persona address. Each reply is logged as:

```
personaooo sent persona=<id> to=<addr>
```

A message that gets no reply leaves no line at the default log level. To see
the reason, turn on debug logging of the filter for one account, send a test
message, and turn it off again:

```sh
zmprov aal user@example.com zimbra.filter debug
grep 'personaooo skip' /opt/zimbra/log/mailbox.log | tail -3
zmprov ral user@example.com zimbra.filter
```

Typical reasons: `not direct` (see Persona addresses), `no persona matched`
(the address is not one of an enabled persona, or its time window is
closed), `already sent` (the sender got a reply within the cache period).

## Upgrade

Zimbra upgrades and patches keep `/opt/zimbra/lib/ext/oposs-personaooo`; it is
lost only by a full uninstall or a reinstall that removes data. The package is
named `oposs-personaooo-zimbra` and not `zimbra-*` on purpose: the Zimbra
installer runs a package removal on `zimbra-*` during an upgrade, which would
delete the JAR.

Danger: while the admin line is set and the JAR is missing or not loaded, mail
is still delivered, but ALL of the user's own filter rules are skipped (the log
shows `Command named 'personaooo' not mapped`).

Upgrading the package itself: install the new package and restart mailboxd
right away, so there is no period where an old or half-replaced JAR is in use.
The package updates the deployed zimlets itself:

```sh
dpkg -i oposs-personaooo-zimbra_<new>_all.deb && su - zimbra -c 'zmmailboxdctl restart'
```

After every Zimbra upgrade or package upgrade, check:

```sh
ls -l /opt/zimbra/lib/ext/oposs-personaooo/personaooo.jar
grep 'Initialized extension personaooo' /opt/zimbra/log/mailbox.log | tail -1
```

If either is missing, remove the admin line (see Uninstall, steps 1-2) until
the JAR is back.

Then check that the built-in reply is still silenced. On an account with the
admin line, a persona and the normal Out of Office reply on, send a message
to the persona from an address that has not had a reply yet:

```sh
grep -E 'personaooo sent|outofoffice (not )?sent|could not suppress' /opt/zimbra/log/mailbox.log | tail -3
```

Expected: `personaooo sent` and `outofoffice not sent (already sent)`. A
`could not suppress` warning or `outofoffice sent` means the sender got two
replies: the Zimbra upgrade changed the table or class the extension writes
to (`DbOutOfOffice`).

### Zimbra 10.1.23 and later (Modern UI 5.0.0)

The Modern zimlet needs personaooo 0.9.2 or later; with older versions the
gear menu entry is missing.

The Modern client starts the zimlets of an account together: when one of them
fails to load, none of them starts, Zimbra's own included. If the entry is
still missing, look in the browser console for:

```
[ZimletSDK "serverConsolidatedZimlets"]: Failed to construct handlerObject: Error: [ZimletCli]: Export recompose.compose was not found ...
```

Old zimlets built for Modern UI 4 fail this way. Disable or undeploy them
(`zmzimletctl disable <name>`); `zmzimletctl listZimlets` lists the deployed
ones.

### From 0.1.x

0.8.0 renamed the zimlets (`ch_oetiker_personaooo` to `ch_oetiker_ooo_persona`,
`ch-oetiker-personaooo` to `oetikerch-zimlet-ooo-persona`) and the settings
property (now `ch_oetiker_ooo_persona:config`). The upgrade deploys the new
zimlets in no COS and leaves the old ones deployed; settings saved with 0.1.x
are not carried over, so users enter their persona texts again. As zimbra:

```sh
zmzimletctl undeploy ch_oetiker_personaooo
zmzimletctl undeploy ch-oetiker-personaooo
zmprov mc <cos> -zimbraZimletAvailableZimlets +ch_oetiker_personaooo \
                -zimbraZimletAvailableZimlets +ch-oetiker-personaooo \
                +zimbraZimletAvailableZimlets +ch_oetiker_ooo_persona \
                +zimbraZimletAvailableZimlets +oetikerch-zimlet-ooo-persona
```

Do the same with `zmprov ma <account>` for accounts with their own zimlet
list, then restart mailboxd.

## Uninstall

Step 1 runs in a shell as the `zimbra` user, the others as root.

On a multi-server installation, do steps 1 and 3 once and step 2 on every
mailbox server, then step 4 on every mailbox server.

1. Remove the admin line from every COS, domain and account where it was set,
   keeping other lines of the script. Open a shell as `zimbra`
   (`su - zimbra`), paste the `hook` function from above, and list where the
   line is set:

   ```sh
   zmprov sa '(zimbraAdminSieveScriptBefore=*personaooo*)'
   for c in $(zmprov gac); do zmprov gc "$c" zimbraAdminSieveScriptBefore | grep -q personaooo && echo "cos $c"; done
   for d in $(zmprov gad); do zmprov gd -e "$d" zimbraAdminSieveScriptBefore | grep -q personaooo && echo "domain $d"; done
   ```

   The first command lists accounts with their own value; values on a COS or
   a domain are found by the loops. Run `hook remove account <account>`,
   `hook remove cos <cos>` and `hook remove domain <domain>` for each entry
   listed, run the three list commands again (they must print nothing), then
   `exit`.
2. As root, make the change effective:

   ```sh
   su - zimbra -c 'zmmailboxdctl restart'
   ```

3. Send a test message to a persona address and confirm that
   `grep personaooo /opt/zimbra/log/mailbox.log` shows no new activity
   (no `personaooo sent`) and that the user's own filter rules run again.
   Only then continue.
4. As root, remove the package, restart and check:

   ```sh
   dpkg -r oposs-personaooo-zimbra          # or: rpm -e oposs-personaooo-zimbra
   su - zimbra -c 'zmmailboxdctl restart'
   ls /opt/zimbra/lib/ext/oposs-personaooo  # must fail: No such file or directory
   ```

   The package refuses the removal (an upgrade is not affected) while
   `personaooo` is still in `zimbraAdminSieveScriptBefore` of any COS, domain
   or account, and names those entries. It also refuses when LDAP cannot be
   searched (Zimbra stopped): start Zimbra and retry. The check only reads
   LDAP. If you are sure the hook is gone everywhere, or other mailbox
   servers keep the package, override with
   `PERSONAOOO_FORCE_REMOVE=1 dpkg -r oposs-personaooo-zimbra` (with sudo:
   `sudo env PERSONAOOO_FORCE_REMOVE=1 dpkg -r ...`). After a refused
   `dpkg -r` the package stays installed and in use; `dpkg -l` shows it as
   `ri` until the removal succeeds.

   Once the check has passed, the removal undeploys both zimlets and removes
   them from `zimbraZimletAvailableZimlets` of every COS and account, and
   prints `zimlets removed from zimbraZimletAvailableZimlets of N
   COS/accounts.` If either step fails, for example with Zimbra stopped, it
   prints the `zmzimletctl undeploy` or `zmprov` commands to run by hand and
   removes the package anyway.

   With `PERSONAOOO_FORCE_REMOVE=1` the zimlets stay deployed and in the COS
   and account lists, because an undeploy affects all servers. The removal
   prints the `zmzimletctl undeploy` commands; run them once the package is
   gone from every mailbox server.

The user settings (zimlet property `ch_oetiker_ooo_persona:config` in
`zimbraZimletUserProperties`) and the "already replied" state in the
mailboxes stay; they are not used without the extension.

Never remove the package first: users' filter rules would be skipped until the
admin line is gone.

## Built-in out-of-office

When a persona replies, or skips a sender it already answered, and the user
has Zimbra's built-in out-of-office on, the sender is entered into the
built-in reply's cache, and the built-in reply skips the message.
`mailbox.log` shows `outofoffice not sent (already sent)`. Within
`zimbraPrefOutOfOfficeCacheDuration` (default 7 days), that sender gets no
built-in reply for mail to the primary address either.

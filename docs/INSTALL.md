# Installation

Install, Activate, Uninstall and a reinstall were run as written with the
.deb on a single-server Zimbra 10.1.21 Network Edition (Ubuntu 22.04, see
`devenv/`). Not yet tested: a production host, a multi-server installation,
the .rpm, the Upgrade section. Run `dpkg`/`rpm` as root and `zm*` commands
as the `zimbra` user on the mailbox server.

## Build the packages

```sh
server/fetch-zimbra-jars.sh      # once
server/build.sh package          # builds server/extension/target/personaooo.jar
zimlet-classic/build.sh          # writes dist/ch_oetiker_personaooo.zip
zimlet-modern/build.sh           # writes dist/zimbra-zimlet-personaooo.zip
packaging/build-packages.sh      # writes dist/*.deb and dist/*.rpm
```

`build-packages.sh` does not build the JAR or the zimlets; run the steps in
this order. Every zip in `dist/*.zip` is included; with none present the
package contains only the JAR. Check the result:

```sh
dpkg-deb -c dist/personaooo-zimbra_*_all.deb
```

It lists `/opt/zimbra/lib/ext/personaooo/personaooo.jar`,
`/usr/share/personaooo-zimbra/ch_oetiker_personaooo.zip` and
`/usr/share/personaooo-zimbra/zimbra-zimlet-personaooo.zip`.

## Install

As root:

```sh
dpkg -i personaooo-zimbra_<version>_all.deb      # or: rpm -i personaooo-zimbra-<version>.noarch.rpm
su - zimbra -c 'zmmailboxdctl restart'
for z in /usr/share/personaooo-zimbra/*.zip; do su - zimbra -c "zmzimletctl deploy $z"; done
su - zimbra -c 'zmprov fc zimlet && zmprov fc cos && zmprov fc account'
```

The package installs `/opt/zimbra/lib/ext/personaooo/personaooo.jar` and the
zimlet zips in `/usr/share/personaooo-zimbra/`. It changes no LDAP data and
restarts nothing.

The loop deploys both zimlets: `ch_oetiker_personaooo` (Classic web client)
and `zimbra-zimlet-personaooo` (Modern web client). `zmzimletctl deploy`
enables them in the COS `default` only; for another COS run
`zmzimletctl acl <zimlet name> <cos> grant` for each zimlet (untested).
During development, `zmprov fc zimlet` alone did not make a newly deployed
zimlet appear for a user; `fc cos` and `fc account` were needed as well.
Without names, they flush every COS and account.

Users see the zimlets after their next login. During development, a user
already logged in to the Modern web client needed a hard reload
(Ctrl+Shift+R) to get a new zimlet.

- Classic: *Preferences* > *Persona Out of Office*, below *Out of Office*.
- Modern: gear menu (*Settings and more*) > *Persona Out of Office*.

## Activate the admin hook

`zimbraAdminSieveScriptBefore` is single-valued: setting it replaces the whole
value. The hook line is exactly `personaooo;` (no `require`). Set it per COS
(or per account) only after the JAR is loaded (see Verify).

The `hook` function below reads the current value and appends `personaooo;`
as its own line (nothing is changed if the line is already there), or removes
only that line (an empty result clears the attribute). Other lines of an
existing script are kept. Open a shell as the `zimbra` user (`su - zimbra`),
paste the function, then run the commands.

```sh
# usage: hook add|remove gc|ga <cos-or-account>   (gc/mc for a COS, ga/ma for an account)
hook() {
    local op=$1 kind=$2 obj=$3 attr=zimbraAdminSieveScriptBefore cur new set
    [ "$kind" = gc ] && set=mc || set=ma
    cur="$(zmprov "$kind" "$obj" $attr | awk -v p="$attr: " '/^# name /{next} index($0,p)==1{$0=substr($0,length(p)+1); on=1} on')"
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
hook add gc default                  # COS "default"
hook add ga user@example.com         # one account
hook remove gc default
hook remove ga user@example.com
```

Check the result with `zmprov gc default zimbraAdminSieveScriptBefore` or
`zmprov ga user@example.com zimbraAdminSieveScriptBefore`.

## Plus-address personas

A persona whose address is a plus address (`user+x@domain`) needs that address
in `zimbraAllowFromAddress` of the account or COS. Otherwise Zimbra rewrites
the From of the reply to the primary address. Aliases need nothing.

```sh
zmprov ma user@example.com +zimbraAllowFromAddress user+x@example.com
```

## Verify

After the restart, `/opt/zimbra/log/mailbox.log` contains:

```
extensions - extension ch.oetiker.zimbra.personaooo.PersonaOooExtension found in /opt/zimbra/lib/ext/personaooo/personaooo.jar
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

## Upgrade

Zimbra upgrades and patches keep `/opt/zimbra/lib/ext/personaooo`; it is lost
only by a full uninstall or a reinstall that removes data. The package is
named `personaooo-zimbra` and not `zimbra-*` on purpose: the Zimbra installer
runs a package removal on `zimbra-*` during an upgrade, which would delete the
JAR.

Danger: while the admin line is set and the JAR is missing or not loaded, mail
is still delivered, but ALL of the user's own filter rules are skipped (the log
shows `Command named 'personaooo' not mapped`).

Upgrading the package itself: install the new package and restart mailboxd
right away, so there is no period where an old or half-replaced JAR is in use:

```sh
dpkg -i personaooo-zimbra_<new>_all.deb && su - zimbra -c 'zmmailboxdctl restart'
```

After every Zimbra upgrade or package upgrade, check:

```sh
ls -l /opt/zimbra/lib/ext/personaooo/personaooo.jar
grep 'Initialized extension personaooo' /opt/zimbra/log/mailbox.log | tail -1
```

If either is missing, remove the admin line (see Uninstall, steps 1-2) until
the JAR is back.

## Uninstall

Step 1 runs in a shell as the `zimbra` user, the others as root.

1. Remove the admin line from every COS and account where it was set, keeping
   other lines of the script. Open a shell as `zimbra` (`su - zimbra`), paste
   the `hook` function from above, and list where the line is set:

   ```sh
   zmprov sa '(zimbraAdminSieveScriptBefore=*personaooo*)'
   for c in $(zmprov gac); do zmprov gc "$c" zimbraAdminSieveScriptBefore | grep -q personaooo && echo "$c"; done
   ```

   The first command lists accounts with their own value; a value inherited
   from the COS is found by the loop. Run `hook remove ga <account>` for each
   account and `hook remove gc <cos>` for each COS listed, run both list
   commands again (they must print nothing), then `exit`.
2. As root, make the change effective:

   ```sh
   su - zimbra -c 'zmmailboxdctl restart'
   ```

3. Send a test message to a persona address and confirm that
   `grep personaooo /opt/zimbra/log/mailbox.log` shows no new activity
   (no `personaooo sent`) and that the user's own filter rules run again.
   Only then continue.
4. As root, remove the zimlets:

   ```sh
   su - zimbra -c 'zmzimletctl undeploy ch_oetiker_personaooo'
   su - zimbra -c 'zmzimletctl undeploy zimbra-zimlet-personaooo'
   ```

5. As root, remove the package, restart and check:

   ```sh
   dpkg -r personaooo-zimbra          # or: rpm -e personaooo-zimbra
   su - zimbra -c 'zmmailboxdctl restart'
   ls /opt/zimbra/lib/ext/personaooo  # must fail: No such file or directory
   ```

The user settings (zimlet property `ch_oetiker_personaooo:config` in
`zimbraZimletUserProperties`) and the "already replied" state in the
mailboxes stay; they are not used without the extension.

Never remove the package first: users' filter rules would be skipped until the
admin line is gone.

## Known limitation

Zimbra's built-in out-of-office can still answer in parallel when a user has
it enabled; the extension does not suppress it.

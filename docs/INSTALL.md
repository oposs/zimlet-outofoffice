# Installation

The server extension was spike-tested on Zimbra 10.1.21; installing the
package on a live host is not yet tested. Run `zm*` commands as the `zimbra` user on the
mailbox server.

## Build the packages

```sh
server/fetch-zimbra-jars.sh      # once
server/build.sh package          # builds server/extension/target/personaooo.jar
packaging/build-packages.sh      # writes dist/*.deb and dist/*.rpm
```

`build-packages.sh` needs the JAR from `server/build.sh package`; it does not
build it. Zimlet zips found in `dist/*.zip` are included; with none present
the package contains only the JAR. Rebuild the package after the zimlets exist.

## Install

```sh
dpkg -i personaooo-zimbra_<version>_all.deb      # or: rpm -i personaooo-zimbra-<version>.noarch.rpm
su - zimbra -c 'zmmailboxdctl restart'
for z in /usr/share/personaooo-zimbra/*.zip; do su - zimbra -c "zmzimletctl deploy $z"; done
```

The package installs `/opt/zimbra/lib/ext/personaooo/personaooo.jar` and the
zimlet zips in `/usr/share/personaooo-zimbra/`. It changes no LDAP data and
restarts nothing.

## Activate the admin hook

`zimbraAdminSieveScriptBefore` is single-valued: setting it replaces the whole
value, so read the current value first and append to it. The hook line is
exactly `personaooo;` (no `require`). Set it per COS (or per account) only
after the JAR is loaded (see Verify).

```sh
COS=default        # for one account use: zmprov ga <user> ... / zmprov ma <user> ...
CUR="$(zmprov gc $COS zimbraAdminSieveScriptBefore | sed -n '1s/^zimbraAdminSieveScriptBefore: //p;2,$p')"
# Inspect $CUR. If it is empty:
zmprov mc $COS zimbraAdminSieveScriptBefore 'personaooo;'
# If it already holds a script, keep it and add the line:
zmprov mc $COS zimbraAdminSieveScriptBefore "$CUR
personaooo;"
```

Check the result with `zmprov gc $COS zimbraAdminSieveScriptBefore`.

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

1. Remove the admin line from every COS and account where it was set, keeping
   other lines of the script: read the value as above, then set it again
   without the `personaooo;` line, or set it empty if that was the only line:
   `zmprov mc <cos> zimbraAdminSieveScriptBefore ''`.
2. Make the change effective: `su - zimbra -c 'zmmailboxdctl restart'`.
3. Send a test message to a persona address and confirm that
   `grep personaooo /opt/zimbra/log/mailbox.log` shows no new activity
   (no `personaooo sent`) and that the user's own filter rules run again.
   Only then continue.
4. Remove the zimlets: `zmzimletctl undeploy <zimlet name>`.
5. Remove the package and restart: `dpkg -r personaooo-zimbra` (or
   `rpm -e personaooo-zimbra`), then `su - zimbra -c 'zmmailboxdctl restart'`.

Never remove the package first: users' filter rules would be skipped until the
admin line is gone.

## Known limitation

Zimbra's built-in out-of-office can still answer in parallel when a user has
it enabled; the extension does not suppress it.

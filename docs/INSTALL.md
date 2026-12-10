# Installation

Tested on Zimbra 10.1.21. Run `zm*` commands as the `zimbra` user on the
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
dpkg -i zimbra-personaooo_<version>_all.deb      # or: rpm -i zimbra-personaooo-<version>.noarch.rpm
su - zimbra -c 'zmmailboxdctl restart'
for z in /usr/share/zimbra-personaooo/*.zip; do su - zimbra -c "zmzimletctl deploy $z"; done
```

The package installs `/opt/zimbra/lib/ext/personaooo/personaooo.jar` and the
zimlet zips in `/usr/share/zimbra-personaooo/`. It changes no LDAP data and
restarts nothing.

## Activate the admin hook

Check for an existing value first, and append instead of overwriting:

```sh
zmprov gc <cos> zimbraAdminSieveScriptBefore
```

The hook line is exactly:

```
personaooo;
```

Set it per COS (or per account) only after the JAR is loaded (see Verify):

```sh
zmprov mc <cos> zimbraAdminSieveScriptBefore 'personaooo;'
# or for one account:
zmprov ma user@example.com zimbraAdminSieveScriptBefore 'personaooo;'
```

If the attribute already holds a script, keep it and add `personaooo;` as an
additional line. No `require` is needed.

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
only by a full uninstall or a reinstall that removes data.

Danger: while the admin line is set and the JAR is missing or not loaded, mail
is still delivered, but ALL of the user's own filter rules are skipped (the log
shows `Command named 'personaooo' not mapped`).

Upgrading the package itself: install the new package and restart mailboxd
right away, so there is no period where an old or half-replaced JAR is in use:

```sh
dpkg -i zimbra-personaooo_<new>_all.deb && su - zimbra -c 'zmmailboxdctl restart'
```

Then check the log lines under Verify. If the package or the JAR may be absent
for longer (for example a Zimbra reinstall with data removal), remove the admin
line first, as described under Uninstall, and set it again afterwards.

## Uninstall

1. Remove the admin line from every COS and account where it was set, keeping
   other lines of the script:
   `zmprov mc <cos> zimbraAdminSieveScriptBefore ''` (or set the remaining
   script).
2. Flush the caches so the change takes effect: `zmprov fc account` (or
   `zmmailboxdctl restart`). Check with a test message that the user's own
   filter rules run again.
3. Remove the zimlets: `zmzimletctl undeploy <zimlet name>`.
4. Remove the package and restart: `dpkg -r zimbra-personaooo` (or
   `rpm -e zimbra-personaooo`), then `su - zimbra -c 'zmmailboxdctl restart'`.

Never remove the package first: users' filter rules would be skipped until the
admin line is gone.

## Known limitation

Zimbra's built-in out-of-office can still answer in parallel when a user has
it enabled; the extension does not suppress it.

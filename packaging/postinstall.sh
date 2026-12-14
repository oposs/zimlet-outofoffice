#!/bin/sh
# Deploys both zimlets and prints the remaining manual steps. Never fails the
# package installation: a step that does not work prints the command to run
# by hand instead. Silent when dpkg calls it after a refused removal
# (abort-remove).
#
# A zimlet that is new in LDAP is taken out of COS "default" again, where
# zmzimletctl enables every newly deployed zimlet: users would see settings
# that do nothing until the admin sets the hook. A redeploy (upgrade, or a
# further mailbox server) leaves the COS and account settings alone; checked
# on 10.1.21, zmzimletctl only adds a zimlet to COS "default" the first time.
#
# Changes no admin hook and restarts no service.
case "${1:-}" in abort-*) exit 0 ;; esac

DIR=/usr/share/oposs-personaooo-zimbra
DOC=/usr/share/doc/oposs-personaooo-zimbra/INSTALL.md
ZIMLETS="ch_oetiker_ooo_persona oetikerch-zimlet-ooo-persona"

# The manual steps end in the same state as the automatic path: deployed,
# enabled in no COS.
manual_deploy() {
    cat <<MSG
Deploy the zimlets by hand once Zimbra is running:
  for z in $DIR/*.zip; do su - zimbra -c "zmzimletctl deploy \$z"; done
If a zimlet was not deployed before, zmzimletctl enabled it in COS default.
Take it out there until the admin hook is set:
  for z in $ZIMLETS; do su - zimbra -c "zmprov mc default -zimbraZimletAvailableZimlets +\$z"; done
MSG
}

next_steps() {
    cat <<MSG

Restart mailboxd to load the server extension (interrupts all users briefly):
  su - zimbra -c 'zmmailboxdctl restart'

Then, per COS (see $DOC):
  enable the zimlets:  zmprov mc <cos> +zimbraZimletAvailableZimlets +ch_oetiker_ooo_persona \\
                                       +zimbraZimletAvailableZimlets +oetikerch-zimlet-ooo-persona
  set the admin hook:  section "Activate the admin hook"

On a multi-server installation, install the package and restart mailboxd on
every mailbox server before setting the admin hook on a COS or domain.
MSG
}

echo "oposs-personaooo-zimbra installed."

if [ ! -x /opt/zimbra/bin/zmzimletctl ] || ! id zimbra >/dev/null 2>&1; then
    echo "No Zimbra installation found; zimlets not deployed."
    manual_deploy
    exit 0
fi

# Zimlets already deployed in LDAP. Only a complete listing tells an upgrade
# from a first deploy; without one, a deploy here could take zimlets the admin
# enabled out of COS default. Then deploy nothing and print the steps.
if ! listing="$(su - zimbra -c 'zmzimletctl listZimlets' 2>/dev/null)" ||
    ! printf '%s\n' "$listing" | grep -q '^Installed Zimlets in LDAP:'; then
    echo "Could not list the deployed zimlets (is Zimbra running?); zimlets not deployed."
    manual_deploy
    next_steps
    exit 0
fi
in_ldap="$(printf '%s\n' "$listing" |
    awk '/^Installed Zimlets in LDAP:/ { s = 1; next } /^[^ \t]/ { s = 0 } s { print $1 }')"

failed=
for name in $ZIMLETS; do
    if ! su - zimbra -c "zmzimletctl deploy $DIR/$name.zip" >/dev/null 2>&1; then
        echo "Could not deploy zimlet $name (is Zimbra running?)."
        failed=1
        continue
    fi
    if printf '%s\n' "$in_ldap" | grep -qx "$name"; then
        echo "Zimlet $name updated; COS and account settings unchanged."
    elif su - zimbra -c "zmprov mc default -zimbraZimletAvailableZimlets +$name" >/dev/null 2>&1; then
        echo "Zimlet $name deployed; enabled in no COS yet."
    else
        echo "Zimlet $name deployed and enabled in COS default; could not disable it, run:"
        echo "  su - zimbra -c 'zmprov mc default -zimbraZimletAvailableZimlets +$name'"
    fi
done
[ -z "$failed" ] || manual_deploy
su - zimbra -c 'zmprov fc zimlet' >/dev/null 2>&1 || true
next_steps
exit 0

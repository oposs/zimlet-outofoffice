#!/bin/sh
# Deploys both zimlets and prints the remaining manual steps. Never fails the
# package installation: a step that does not work prints the command to run
# by hand instead. Silent when dpkg calls it after a refused removal
# (abort-remove).
#
# zmzimletctl deploy enables the zimlet in COS "default" on a first deploy
# and whenever the zimlet's version changes (seen on Zimbra 10.1; a redeploy of
# the same version leaves it alone): users would see settings that do
# nothing until the admin sets the hook. So a zimlet that is new in LDAP is
# taken out of COS default again, and on a redeploy (upgrade, or a further
# mailbox server) COS default gets back the values it had for the zimlet
# before. COS default is read from LDAP (zmprov -l): the server's cached copy
# can still lack a value the deploy just added.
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

# The values for zimlet $1 in $2, COS default's zimlet list with one value
# per line (+name, -name, !name).
values_for() {
    printf '%s\n' "$2" | grep -x -e "+$1" -e "-$1" -e "!$1" || true
}

# Puts back COS default's values for an updated zimlet $1 as they were before
# the deploy ($2). Prints what it did, or the command to run by hand.
restore_default() {
    if [ -z "$default_known" ]; then
        echo "Zimlet $1 updated; could not read COS default before the deploy. If the zimlet"
        echo "was not enabled there, run: su - zimbra -c 'zmprov mc default -zimbraZimletAvailableZimlets +$1'"
        return
    fi
    if ! now="$(su - zimbra -c 'zmprov -l gc default zimbraZimletAvailableZimlets' 2>/dev/null)"; then
        echo "Zimlet $1 updated; could not read COS default after the deploy. If the zimlet"
        echo "was not enabled there, run: su - zimbra -c 'zmprov mc default -zimbraZimletAvailableZimlets +$1'"
        return
    fi
    after="$(values_for "$1" "$(printf '%s\n' "$now" | sed -n 's/^zimbraZimletAvailableZimlets: //p')")"
    if [ "$2" = "$after" ]; then
        echo "Zimlet $1 updated; COS and account settings unchanged."
        return
    fi
    args=
    for v in $after; do args="$args -zimbraZimletAvailableZimlets $v"; done
    for v in $2; do args="$args +zimbraZimletAvailableZimlets $v"; done
    if su - zimbra -c "zmprov mc default$args" >/dev/null 2>&1; then
        echo "Zimlet $1 updated; COS default reset to its value before the deploy, other settings unchanged."
    else
        echo "Zimlet $1 updated, and the deploy changed it in COS default; could not undo that, run:"
        echo "  su - zimbra -c 'zmprov mc default$args'"
    fi
}

default_known=
if default_before="$(su - zimbra -c 'zmprov -l gc default zimbraZimletAvailableZimlets' 2>/dev/null)"; then
    default_known=1
    default_before="$(printf '%s\n' "$default_before" | sed -n 's/^zimbraZimletAvailableZimlets: //p')"
fi

failed=
for name in $ZIMLETS; do
    if ! su - zimbra -c "zmzimletctl deploy $DIR/$name.zip" >/dev/null 2>&1; then
        echo "Could not deploy zimlet $name (is Zimbra running?)."
        failed=1
        continue
    fi
    if printf '%s\n' "$in_ldap" | grep -qx "$name"; then
        restore_default "$name" "$(values_for "$name" "$default_before")"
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

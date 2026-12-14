#!/bin/sh
# Refuses to remove the package while the admin Sieve hook still calls
# personaooo: without the JAR, every user under that hook loses all own filter
# rules at the next mailboxd restart. The check is read-only: one LDAP search
# as the zimbra user. Restarts no service.
#
# Runs on removal only, not on upgrade:
#   deb prerm:   $1 = remove (upgrade, failed-upgrade, deconfigure: no check)
#   rpm %preun:  $1 = 0 on erase (1 on upgrade: no check)
#
# PERSONAOOO_FORCE_REMOVE=1 skips the check and leaves the zimlets deployed:
# FORCE is what an admin uses when the hook is still set somewhere, for example
# for another mailbox server that keeps the package, and an undeploy is global.
# The undeploy commands are printed instead.
#
# Once the check has passed, both zimlets are undeployed (zmzimletctl undeploy:
# the LDAP entry, on all servers). zmzimletctl leaves the zimlets in the
# zimbraZimletAvailableZimlets lists of COS and accounts (seen on 10.1.21), so
# those values are removed as well; a later install would otherwise find the
# zimlets enabled again. A failure there does not stop the removal; the
# commands to run by hand are printed. Users' saved settings
# (zimbraZimletUserProperties) stay.

case "${1:-}" in
    remove|0) ;;
    *) exit 0 ;;
esac

DOC=/usr/share/doc/oposs-personaooo-zimbra/INSTALL.md
ATTR=zimbraAdminSieveScriptBefore
ZIMLETS="ch_oetiker_ooo_persona oetikerch-zimlet-ooo-persona"

have_zimbra() {
    [ -x /opt/zimbra/bin/zmshutil ] && [ -x /opt/zimbra/bin/zmzimletctl ] && id zimbra >/dev/null 2>&1
}

# LDAP search as the zimbra user: ldap_search <filter> <attr>...
# The password goes to ldapsearch on stdin, not on its command line.
ldap_search() {
    # shellcheck disable=SC2016 # expands in the zimbra shell, after zmsetvars
    su - zimbra -c '
        . /opt/zimbra/bin/zmshutil || exit 90
        zmsetvars || exit 90
        printf %s "$zimbra_ldap_password" |
            ldapsearch -x -LLL -o ldif-wrap=no -o nettimeout=10 -l 30 \
                -H "$ldap_url" -D "$zimbra_ldap_userdn" -y /dev/stdin -b "" "$@"
    ' sh "$@"
}

undeploy_commands() {
    for name in $ZIMLETS; do
        echo "  su - zimbra -c 'zmzimletctl undeploy $name'"
    done
}

# Removes the zimlets from the zimbraZimletAvailableZimlets lists of every COS
# and account (values +name, -name, !name); never fails.
remove_zimlet_settings() {
    filter="(|$(for name in $ZIMLETS; do printf '(zimbraZimletAvailableZimlets=*%s)' "$name"; done))"
    if ! entries="$(ldap_search "$filter" zimbraId objectClass zimbraZimletAvailableZimlets 2>&1)"; then
        echo "oposs-personaooo-zimbra: could not search COS and account zimlet lists; see section Uninstall in $DOC" >&2
        return 0
    fi
    # One zmprov command per value: "mc|ma <zimbraId> -zimbraZimletAvailableZimlets <value>".
    cmds="$(printf '%s\n\n' "$entries" | awk -v names="$ZIMLETS" '
        BEGIN { n = split(names, z, " ") }
        /^zimbraId: / { id = $2 }
        /^objectClass: zimbraCOS$/ { cmd = "mc" }
        /^objectClass: zimbraAccount$/ { if (cmd == "") cmd = "ma" }
        /^zimbraZimletAvailableZimlets: / {
            v = $2
            for (i = 1; i <= n; i++) if (substr(v, 2) == z[i]) vals[++m] = v
        }
        /^$/ {
            if (id != "" && cmd != "") for (j = 1; j <= m; j++) print cmd, id, "-zimbraZimletAvailableZimlets", vals[j]
            id = ""; cmd = ""; m = 0
        }')"
    [ -n "$cmds" ] || return 0
    # Through mailboxd, not zmprov -l: a direct LDAP write leaves mailboxd's cached
    # copy, and the next zmprov ma/mc through mailboxd wrote the old list back (10.1.21).
    if printf '%s\n' "$cmds" | su - zimbra -c 'zmprov' >/dev/null 2>&1; then
        n="$(printf '%s\n' "$cmds" | awk '{ print $2 }' | sort -u | wc -l)"
        echo "oposs-personaooo-zimbra: zimlets removed from zimbraZimletAvailableZimlets of $n COS/accounts."
    else
        echo "oposs-personaooo-zimbra: could not remove the zimlets from COS and account lists; run as zimbra:" >&2
        printf '%s\n' "$cmds" | sed 's/^/  zmprov /' >&2
    fi
}

# Undeploys the zimlets that are deployed in LDAP; never fails.
undeploy_zimlets() {
    have_zimbra || return 0
    in_ldap="$(su - zimbra -c 'zmzimletctl listZimlets' 2>/dev/null |
        awk '/^Installed Zimlets in LDAP:/ { s = 1; next } /^[^ \t]/ { s = 0 } s { print $1 }')"
    for name in $ZIMLETS; do
        printf '%s\n' "$in_ldap" | grep -qx "$name" || continue
        if su - zimbra -c "zmzimletctl undeploy $name" >/dev/null 2>&1; then
            echo "oposs-personaooo-zimbra: zimlet $name undeployed."
        else
            echo "oposs-personaooo-zimbra: could not undeploy zimlet $name; run: su - zimbra -c 'zmzimletctl undeploy $name'" >&2
        fi
    done
    remove_zimlet_settings
}

if [ "${PERSONAOOO_FORCE_REMOVE:-}" = 1 ]; then
    cat >&2 <<MSG
oposs-personaooo-zimbra: WARNING: PERSONAOOO_FORCE_REMOVE=1, removing without checking
$ATTR. If 'personaooo;' is still set on a COS, domain or account, those
users' filter rules are skipped after the next mailboxd restart.
The zimlets stay deployed: other mailbox servers may still use them. Once the
package is gone from every server, undeploy them:
$(undeploy_commands)
See section Uninstall in $DOC
MSG
    exit 0
fi

# No Zimbra on this host: no mailboxd can load the extension, nothing to protect.
if ! have_zimbra; then
    echo "oposs-personaooo-zimbra: no Zimbra installation found, removing without hook check." >&2
    exit 0
fi

OUT="$(ldap_search "(zimbraAdminSieveScriptBefore=*personaooo*)" 1.1 2>&1)"
RC=$?

if [ "$RC" -ne 0 ]; then
    cat >&2 <<MSG
oposs-personaooo-zimbra: removal refused: could not check $ATTR
(LDAP search failed, exit $RC):
$OUT

The hook may still be set; removing the JAR would then skip users' filter
rules. Start Zimbra (LDAP) and retry, or, if you are sure that no COS, domain
or account has 'personaooo;' in $ATTR, run the removal with
PERSONAOOO_FORCE_REMOVE=1 in the environment. See section Uninstall in
$DOC
MSG
    exit 1
fi

FOUND="$(printf '%s\n' "$OUT" | sed -n 's/^dn:: */(base64) /p; s/^dn: *//p')"
if [ -n "$FOUND" ]; then
    cat >&2 <<MSG
oposs-personaooo-zimbra: removal refused: 'personaooo' is still set in $ATTR of:
$(printf '%s\n' "$FOUND" | sed 's/^/  /')

Remove the hook line from each of them and restart mailboxd first, then
remove the package. See section Uninstall, steps 1-3, in
$DOC
To remove it anyway, set PERSONAOOO_FORCE_REMOVE=1 in the environment.
MSG
    exit 1
fi
undeploy_zimlets
exit 0

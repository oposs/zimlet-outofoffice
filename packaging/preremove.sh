#!/bin/sh
# Refuses to remove the package while the admin Sieve hook still calls
# personaooo: without the JAR, every user under that hook loses all own filter
# rules at the next mailboxd restart. Read-only: one LDAP search as the zimbra
# user, no change to LDAP or services.
#
# Runs on removal only, not on upgrade:
#   deb prerm:   $1 = remove (upgrade, failed-upgrade, deconfigure: no check)
#   rpm %preun:  $1 = 0 on erase (1 on upgrade: no check)
#
# PERSONAOOO_FORCE_REMOVE=1 skips the check.

case "${1:-}" in
    remove|0) ;;
    *) exit 0 ;;
esac

DOC=/usr/share/doc/personaooo-zimbra/INSTALL.md
ATTR=zimbraAdminSieveScriptBefore

if [ "${PERSONAOOO_FORCE_REMOVE:-}" = 1 ]; then
    cat >&2 <<MSG
personaooo-zimbra: WARNING: PERSONAOOO_FORCE_REMOVE=1, removing without checking
$ATTR. If 'personaooo;' is still set on a COS, domain or account, those
users' filter rules are skipped after the next mailboxd restart.
See section Uninstall in $DOC
MSG
    exit 0
fi

# No Zimbra on this host: no mailboxd can load the extension, nothing to protect.
if [ ! -x /opt/zimbra/bin/zmshutil ] || ! id zimbra >/dev/null 2>&1; then
    echo "personaooo-zimbra: no Zimbra installation found, removing without hook check." >&2
    exit 0
fi

# The password goes to ldapsearch on stdin, not on its command line.
OUT="$(su - zimbra -c '
    . /opt/zimbra/bin/zmshutil || exit 90
    zmsetvars || exit 90
    printf %s "$zimbra_ldap_password" |
        ldapsearch -x -LLL -o ldif-wrap=no -o nettimeout=10 -l 30 \
            -H "$ldap_url" -D "$zimbra_ldap_userdn" -y /dev/stdin \
            -b "" "(zimbraAdminSieveScriptBefore=*personaooo*)" 1.1
' 2>&1)"
RC=$?

if [ "$RC" -ne 0 ]; then
    cat >&2 <<MSG
personaooo-zimbra: removal refused: could not check $ATTR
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
personaooo-zimbra: removal refused: 'personaooo' is still set in $ATTR of:
$(printf '%s\n' "$FOUND" | sed 's/^/  /')

Remove the hook line from each of them and restart mailboxd first, then
remove the package. See section Uninstall, steps 1-3, in
$DOC
To remove it anyway, set PERSONAOOO_FORCE_REMOVE=1 in the environment.
MSG
    exit 1
fi
exit 0

#!/bin/sh
# Prints the manual steps only: no LDAP changes, no service restart.
# Silent when dpkg calls it after a refused removal (abort-remove).
case "${1:-}" in abort-*) exit 0 ;; esac
cat <<MSG
personaooo-zimbra installed.

Next steps (see /usr/share/doc/personaooo-zimbra/INSTALL.md):
  su - zimbra -c 'zmmailboxdctl restart'
  su - zimbra -c 'zmzimletctl deploy /usr/share/personaooo-zimbra/<zimlet>.zip'   (for each zip)

On a multi-server installation, install the package and restart mailboxd on
every mailbox server before setting the admin hook on a COS or domain.
MSG
exit 0

#!/bin/sh
# Prints the manual steps only: no LDAP changes, no service restart.
cat <<MSG
zimbra-personaooo installed.

Next steps (see INSTALL.md):
  su - zimbra -c 'zmmailboxdctl restart'
  su - zimbra -c 'zmzimletctl deploy /usr/share/zimbra-personaooo/<zimlet>.zip'   (for each zip)
MSG
exit 0

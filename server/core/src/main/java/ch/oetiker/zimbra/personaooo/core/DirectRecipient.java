package ch.oetiker.zimbra.personaooo.core;

import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

/**
 * Zimbra's "not direct" rule for out-of-office replies, as in {@code AccountUtil.isDirectRecipient}
 * called by {@code Notification.outOfOfficeIfNecessary} (10.1): a reply is sent only when one of
 * the first {@link #LIMIT} header recipients (To, Cc, Bcc in that order) is an address of the
 * account or equals, ignoring case, a value of {@code zimbraPrefOutOfOfficeDirectAddress}.
 */
public final class DirectRecipient {

    /** Number of header recipients Notification looks at. */
    public static final int LIMIT = 10;

    private DirectRecipient() {
    }

    /**
     * @param recipients header recipient addresses in {@code MimeMessage.getAllRecipients} order;
     *     entries may be null
     * @param isAccountAddress true for an address of the account (Zimbra's AccountAddressMatcher)
     * @param directAddresses values of {@code zimbraPrefOutOfOfficeDirectAddress}; may be null
     * @param limit how many recipients to look at; 0 or less means all
     */
    public static boolean isDirect(List<String> recipients, Predicate<String> isAccountAddress,
            Collection<String> directAddresses, int limit) {
        if (recipients == null) {
            return false;
        }
        int n = limit <= 0 ? recipients.size() : Math.min(recipients.size(), limit);
        for (int i = 0; i < n; i++) {
            String addr = recipients.get(i);
            if (addr == null || addr.isEmpty()) {
                continue;
            }
            if (isAccountAddress.test(addr)) {
                return true;
            }
            if (directAddresses != null) {
                for (String d : directAddresses) {
                    if (d != null && d.equalsIgnoreCase(addr)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}

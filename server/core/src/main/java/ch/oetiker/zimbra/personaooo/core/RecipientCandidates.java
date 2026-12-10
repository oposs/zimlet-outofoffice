package ch.oetiker.zimbra.personaooo.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.mail.internet.AddressException;
import javax.mail.internet.InternetAddress;

/**
 * Collects the addresses a message may have been sent to, for persona matching.
 *
 * <p>The envelope recipient Zimbra exposes to Sieve is always the account's primary address:
 * Postfix rewrites aliases and strips the {@code +ext} before amavis and LMTP. The original
 * recipient survives only in the {@code for <addr>} clause of the earliest local
 * {@code Received:} header, and in To/Cc.
 */
public final class RecipientCandidates {

    private static final Pattern FOR_CLAUSE =
            Pattern.compile("(?i)(?:^|\\s)for\\s+<?([^\\s<>;,]+@[^\\s<>;,]+)>?");

    private RecipientCandidates() {
    }

    /**
     * Returns lower-case addresses: every {@code Received} {@code for} clause from top to bottom,
     * then all To addresses, then all Cc addresses, each in header order, without duplicates.
     */
    public static List<String> fromHeaders(List<String> received, List<String> to, List<String> cc) {
        Set<String> out = new LinkedHashSet<>();
        if (received != null) {
            for (String r : received) {
                String a = forAddress(r);
                if (a != null) {
                    out.add(a);
                }
            }
        }
        addAddresses(out, to);
        addAddresses(out, cc);
        return new ArrayList<>(out);
    }

    /** The address in a Received header's {@code for} clause, or null. */
    static String forAddress(String received) {
        if (received == null) {
            return null;
        }
        String s = stripComments(received);
        int semi = s.lastIndexOf(';');
        if (semi >= 0) {
            s = s.substring(0, semi);
        }
        Matcher m = FOR_CLAUSE.matcher(s);
        return m.find() ? m.group(1).toLowerCase(Locale.ROOT) : null;
    }

    private static String stripComments(String s) {
        StringBuilder b = new StringBuilder(s.length());
        int depth = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && depth > 0 && i + 1 < s.length()) {
                i++;
            } else if (c == '(') {
                depth++;
            } else if (c == ')' && depth > 0) {
                depth--;
                b.append(' ');
            } else if (depth == 0) {
                b.append(c);
            }
        }
        return b.toString();
    }

    private static void addAddresses(Set<String> out, List<String> headers) {
        if (headers == null) {
            return;
        }
        for (String h : headers) {
            if (h == null || h.trim().isEmpty()) {
                continue;
            }
            try {
                for (InternetAddress a : InternetAddress.parseHeader(h, false)) {
                    addAddress(out, a);
                }
            } catch (AddressException e) {
                // skip unparsable header
            }
        }
    }

    private static void addAddress(Set<String> out, InternetAddress a) throws AddressException {
        if (a.isGroup()) {
            InternetAddress[] members = a.getGroup(false);
            if (members != null) {
                for (InternetAddress m : members) {
                    addAddress(out, m);
                }
            }
            return;
        }
        String addr = a.getAddress();
        if (addr != null && addr.indexOf('@') > 0) {
            out.add(addr.trim().toLowerCase(Locale.ROOT));
        }
    }
}

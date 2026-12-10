package ch.oetiker.zimbra.personaooo.core;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Finds the persona entry that applies to a message's envelope recipients. */
public final class RecipientMatcher {

    private RecipientMatcher() {}

    public static Optional<Match> match(
            List<String> envelopeRecipients,
            Collection<PersonaEntry> entries,
            Set<String> existingIdentityIds,
            Instant now,
            String delimiter) {
        for (String raw : envelopeRecipients) {
            String rcpt = normalize(raw);
            if (rcpt.isEmpty()) {
                continue;
            }
            Optional<Match> hit = find(rcpt, entries, existingIdentityIds, now);
            if (hit.isEmpty()) {
                String stripped = stripExtension(rcpt, delimiter);
                if (!stripped.equals(rcpt)) {
                    hit = find(stripped, entries, existingIdentityIds, now);
                }
            }
            if (hit.isPresent()) {
                return hit;
            }
        }
        return Optional.empty();
    }

    private static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        if (s.length() >= 2 && s.startsWith("<") && s.endsWith(">")) {
            s = s.substring(1, s.length() - 1).trim();
        }
        return s;
    }

    private static String stripExtension(String addr, String delimiter) {
        if (delimiter == null || delimiter.isEmpty()) {
            return addr;
        }
        int at = addr.lastIndexOf('@');
        if (at < 0) {
            return addr;
        }
        String local = addr.substring(0, at);
        int cut = -1;
        for (int i = 0; i < local.length(); i++) {
            if (delimiter.indexOf(local.charAt(i)) >= 0) {
                cut = i;
                break;
            }
        }
        return cut < 0 ? addr : local.substring(0, cut) + addr.substring(at);
    }

    private static Optional<Match> find(
            String address, Collection<PersonaEntry> entries, Set<String> existingIdentityIds, Instant now) {
        for (PersonaEntry e : entries) {
            if (e.enabled()
                    && existingIdentityIds.contains(e.identityId())
                    && inWindow(e, now)
                    && e.addresses().contains(address)) {
                return Optional.of(new Match(e, address));
            }
        }
        return Optional.empty();
    }

    private static boolean inWindow(PersonaEntry e, Instant now) {
        return (e.from() == null || !now.isBefore(e.from())) && (e.until() == null || !now.isAfter(e.until()));
    }
}

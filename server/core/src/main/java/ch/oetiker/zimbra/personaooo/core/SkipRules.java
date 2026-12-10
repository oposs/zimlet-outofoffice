package ch.oetiker.zimbra.personaooo.core;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Decides whether an auto-reply must be suppressed, mirroring Zimbra's own out-of-office checks. */
public final class SkipRules {

    private SkipRules() {}

    /** Returns the reason why no reply must be sent, or empty when a reply may be sent. */
    public static Optional<String> check(MessageFacts f) {
        String sender = normalizeSender(f.envelopeSender());
        if (sender.isEmpty()) {
            return Optional.of("no sender");
        }

        if (isAutoSubmitted(values(f, "Auto-Submitted"))) {
            return Optional.of("auto-submitted");
        }

        List<String> precedence = values(f, "Precedence");
        for (String kind : new String[] {"bulk", "junk", "list"}) {
            if (containsIgnoreCase(precedence, kind)) {
                return Optional.of("precedence " + kind);
            }
        }

        int at = sender.lastIndexOf('@');
        String local = at < 0 ? sender : sender.substring(0, at);
        if (local.startsWith("owner-") || local.endsWith("-owner")) {
            return Optional.of("sender has owner- or -owner");
        }
        if (local.contains("-request")) {
            return Optional.of("sender contains -request");
        }
        if (local.equals("mailer-daemon") || local.equals("majordomo") || local.equals("listserv")) {
            return Optional.of("sender is " + local);
        }

        if (f.ownAddresses() != null && f.ownAddresses().contains(sender)) {
            return Optional.of("sender is own address");
        }

        for (String h : new String[] {"List-Id", "List-Unsubscribe", "List-Post"}) {
            if (!values(f, h).isEmpty()) {
                return Optional.of("mailing list header " + h);
            }
        }

        if (!values(f, "X-Zimbra-Forwarded").isEmpty()) {
            return Optional.of("forwarded by Zimbra");
        }

        String ct = f.contentType();
        if (ct != null) {
            int semi = ct.indexOf(';');
            String type = (semi < 0 ? ct : ct.substring(0, semi)).trim();
            if (type.equalsIgnoreCase("multipart/report")) {
                return Optional.of("content-type multipart/report");
            }
        }
        return Optional.empty();
    }

    private static String normalizeSender(String s) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        if (t.startsWith("<")) {
            t = t.substring(1);
        }
        if (t.endsWith(">")) {
            t = t.substring(0, t.length() - 1);
        }
        return t.trim().toLowerCase(Locale.ROOT);
    }

    private static List<String> values(MessageFacts f, String name) {
        List<String> v = f.headers() == null ? null : f.headers().apply(name);
        return v == null ? List.of() : v;
    }

    private static boolean containsIgnoreCase(List<String> values, String wanted) {
        for (String v : values) {
            if (v != null && v.trim().equalsIgnoreCase(wanted)) {
                return true;
            }
        }
        return false;
    }

    /** Auto-Submitted present with any value other than "no" (parameters after ';' ignored). */
    private static boolean isAutoSubmitted(List<String> values) {
        for (String v : values) {
            if (v == null) {
                continue;
            }
            int semi = v.indexOf(';');
            String token = (semi < 0 ? v : v.substring(0, semi)).trim();
            if (!token.equalsIgnoreCase("no")) {
                return true;
            }
        }
        return false;
    }
}

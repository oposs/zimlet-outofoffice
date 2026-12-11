package ch.oetiker.zimbra.personaooo.core;

import java.io.UnsupportedEncodingException;
import java.util.Locale;
import javax.mail.MessagingException;
import javax.mail.Session;
import javax.mail.internet.AddressException;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;

/** Builds the auto-reply message and picks the address it is sent to. */
public final class ReplyBuilder {

    private ReplyBuilder() {
    }

    /**
     * Builds the reply: From is the persona, To the envelope sender, Reply-To the persona's
     * Reply-To when set (may be null), marked as an automatic bulk reply so other
     * auto-responders stay quiet.
     */
    public static MimeMessage build(Session session, InternetAddress from, InternetAddress replyTo,
            InternetAddress to, String originalSubject, String originalMessageId,
            String originalReferences, String text, String subjectPrefix) throws MessagingException {
        MimeMessage msg = new MimeMessage(session);
        msg.setFrom(from);
        if (replyTo != null) {
            msg.setReplyTo(new InternetAddress[] {replyTo});
        }
        msg.setRecipient(MimeMessage.RecipientType.TO, to);
        msg.setSubject(prefixed(originalSubject, subjectPrefix), "UTF-8");
        msg.setText(text, "UTF-8");
        msg.setHeader("Auto-Submitted", "auto-replied");
        msg.setHeader("Precedence", "bulk");

        String id = blankToNull(originalMessageId);
        String refs = blankToNull(originalReferences);
        if (id != null) {
            msg.setHeader("In-Reply-To", id);
        }
        String references = refs == null ? id : (id == null ? refs : refs + " " + id);
        if (references != null) {
            msg.setHeader("References", references);
        }
        return msg;
    }

    /**
     * The reply goes to the envelope sender, as in Zimbra's own reply (Notification) and RFC 3834:
     * the address the skip rules and the dedup key look at. Null when it is empty or does not
     * parse strictly as one address.
     */
    public static InternetAddress envelopeTarget(String envelopeSender) {
        if (envelopeSender == null) {
            return null;
        }
        String s = envelopeSender.trim();
        if (s.startsWith("<") && s.endsWith(">")) {
            s = s.substring(1, s.length() - 1).trim();
        }
        if (s.isEmpty()) {
            return null;
        }
        try {
            return new InternetAddress(s, true);
        } catch (AddressException e) {
            return null;
        }
    }

    /**
     * The Reply-To of the persona identity, built as Zimbra's {@code AccountUtil.getReplyToAddress}
     * does for the account: only when enabled and an address is set. Null otherwise.
     */
    public static InternetAddress replyTo(boolean enabled, String address, String display) {
        if (!enabled || address == null || address.trim().isEmpty()) {
            return null;
        }
        try {
            return new InternetAddress(address.trim(), blankToNull(display), "UTF-8");
        } catch (UnsupportedEncodingException e) {
            InternetAddress a = new InternetAddress();
            a.setAddress(address.trim());
            return a;
        }
    }

    private static String prefixed(String subject, String prefix) {
        String s = subject == null ? "" : stripLeadingWhitespace(subject);
        if (!prefix.isEmpty()
                && s.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) {
            return s;
        }
        return prefix + " " + s;
    }

    private static String stripLeadingWhitespace(String s) {
        int i = 0;
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return s.substring(i);
    }

    private static String blankToNull(String s) {
        return s == null || s.trim().isEmpty() ? null : s.trim();
    }
}

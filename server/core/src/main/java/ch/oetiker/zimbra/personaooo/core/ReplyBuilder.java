package ch.oetiker.zimbra.personaooo.core;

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
     * Builds the reply: From is the persona, To the original sender, marked as an
     * automatic bulk reply so other auto-responders stay quiet.
     */
    public static MimeMessage build(Session session, InternetAddress from, InternetAddress to,
            String originalSubject, String originalMessageId, String originalReferences,
            String text, String subjectPrefix) throws MessagingException {
        MimeMessage msg = new MimeMessage(session);
        msg.setFrom(from);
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

    /** First address of Reply-To, else From, else the envelope sender; null if none parses. */
    public static InternetAddress replyTarget(String replyToHeader, String fromHeader,
            String envelopeSender) {
        for (String candidate : new String[] {replyToHeader, fromHeader, envelopeSender}) {
            InternetAddress first = firstAddress(candidate);
            if (first != null) {
                return first;
            }
        }
        return null;
    }

    private static InternetAddress firstAddress(String header) {
        if (header == null || header.trim().isEmpty()) {
            return null;
        }
        try {
            InternetAddress[] parsed = InternetAddress.parseHeader(header, true);
            return parsed.length > 0 ? parsed[0] : null;
        } catch (AddressException e) {
            return null;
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

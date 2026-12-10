package ch.oetiker.zimbra.personaooo.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Properties;
import javax.mail.Session;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;

class ReplyBuilderTest {

    private static final Session SESSION = Session.getInstance(new Properties());

    private static MimeMessage build(String subject, String id, String refs, String text)
            throws Exception {
        return ReplyBuilder.build(SESSION, new InternetAddress("persona@example.org", "Persona"),
                new InternetAddress("sender@example.org"), subject, id, refs, text, "Re:");
    }

    @Test
    void headersSet() throws Exception {
        MimeMessage m = build("Hello", "<id2@x>", "<id0@x> <id1@x>", "away");
        assertEquals("auto-replied", m.getHeader("Auto-Submitted", null));
        assertEquals("bulk", m.getHeader("Precedence", null));
        assertEquals("<id2@x>", m.getHeader("In-Reply-To", null));
        assertEquals("<id0@x> <id1@x> <id2@x>", m.getHeader("References", null));
    }

    @Test
    void referencesIsIdWhenNoOriginalReferences() throws Exception {
        MimeMessage m = build("Hello", "<id2@x>", null, "away");
        assertEquals("<id2@x>", m.getHeader("References", null));
    }

    @Test
    void noMessageIdKeepsOnlyOriginalReferences() throws Exception {
        MimeMessage m = build("Hello", null, "<id0@x>", "away");
        assertNull(m.getHeader("In-Reply-To", null));
        assertEquals("<id0@x>", m.getHeader("References", null));
        MimeMessage none = build("Hello", null, null, "away");
        assertNull(none.getHeader("In-Reply-To", null));
        assertNull(none.getHeader("References", null));
    }

    @Test
    void subjectPrefixedOnce() throws Exception {
        assertEquals("Re: Hello", build("Hello", null, null, "x").getSubject());
        assertEquals("re: Hello", build("re: Hello", null, null, "x").getSubject());
        assertEquals("Re: Hello", build("  Hello", null, null, "x").getSubject());
    }

    @Test
    void nullSubject() throws Exception {
        assertEquals("Re:", build(null, null, null, "x").getSubject().trim());
    }

    @Test
    void utf8BodyAndSubject() throws Exception {
        String body = "Abwesend bis Mitte Dezember – Grüsse";
        MimeMessage m = build("Anfrage Müller", null, null, body);
        m.saveChanges();
        assertEquals(body, m.getContent());
        assertEquals("Re: Anfrage Müller", m.getSubject());
    }

    @Test
    void fromIsPersona() throws Exception {
        InternetAddress from = (InternetAddress) build("Hi", null, null, "x").getFrom()[0];
        assertEquals("persona@example.org", from.getAddress());
        assertEquals("Persona", from.getPersonal());
    }

    @Test
    void replyTargetPrefersReplyTo() {
        assertEquals("r@x.org", ReplyBuilder.replyTarget("r@x.org", "f@x.org", "e@x.org").getAddress());
    }

    @Test
    void replyTargetFirstOfSeveral() {
        assertEquals("a@x.org",
                ReplyBuilder.replyTarget("A <a@x.org>, b@x.org", null, null).getAddress());
    }

    @Test
    void replyTargetFallsBack() {
        assertEquals("f@x.org", ReplyBuilder.replyTarget(null, "f@x.org", "e@x.org").getAddress());
        assertEquals("e@x.org", ReplyBuilder.replyTarget(" ", null, "e@x.org").getAddress());
    }

    @Test
    void replyTargetNullWhenUnparsable() {
        assertNull(ReplyBuilder.replyTarget("<<bad", null, "@@"));
        assertNull(ReplyBuilder.replyTarget(null, null, null));
    }
}

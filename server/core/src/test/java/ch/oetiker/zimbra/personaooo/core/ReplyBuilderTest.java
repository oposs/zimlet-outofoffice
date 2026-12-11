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
                null, new InternetAddress("sender@example.org"), subject, id, refs, text, "Re:");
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
    void noReplyToByDefault() throws Exception {
        assertNull(build("Hi", null, null, "x").getHeader("Reply-To"));
    }

    @Test
    void replyToSetWhenGiven() throws Exception {
        InternetAddress rt = ReplyBuilder.replyTo(true, "desk@example.org", "Service Desk");
        MimeMessage m = ReplyBuilder.build(SESSION, new InternetAddress("persona@example.org"), rt,
                new InternetAddress("sender@example.org"), "Hi", null, null, "x", "Re:");
        m.saveChanges();
        InternetAddress got = (InternetAddress) m.getReplyTo()[0];
        assertEquals(1, m.getHeader("Reply-To").length);
        assertEquals("desk@example.org", got.getAddress());
        assertEquals("Service Desk", got.getPersonal());
    }

    @Test
    void replyToOnlyWhenEnabledAndSet() {
        assertNull(ReplyBuilder.replyTo(false, "desk@example.org", "Desk"));
        assertNull(ReplyBuilder.replyTo(true, null, "Desk"));
        assertNull(ReplyBuilder.replyTo(true, " ", "Desk"));
        InternetAddress a = ReplyBuilder.replyTo(true, "desk@example.org", " ");
        assertEquals("desk@example.org", a.getAddress());
        assertNull(a.getPersonal());
    }

    @Test
    void toIsEnvelopeSender() throws Exception {
        assertEquals("bounce@x.org", ReplyBuilder.envelopeTarget("bounce@x.org").getAddress());
        assertEquals("bounce@x.org", ReplyBuilder.envelopeTarget(" <bounce@x.org> ").getAddress());
        MimeMessage m = ReplyBuilder.build(SESSION, new InternetAddress("persona@example.org"), null,
                ReplyBuilder.envelopeTarget("<bounce@x.org>"), "Hi", null, null, "x", "Re:");
        assertEquals("bounce@x.org", m.getHeader("To", null));
    }

    @Test
    void envelopeTargetNullWhenEmptyOrInvalid() {
        assertNull(ReplyBuilder.envelopeTarget(null));
        assertNull(ReplyBuilder.envelopeTarget(""));
        assertNull(ReplyBuilder.envelopeTarget("<>"));
        assertNull(ReplyBuilder.envelopeTarget("a@x.org, b@x.org"));
        assertNull(ReplyBuilder.envelopeTarget("<<bad"));
    }
}

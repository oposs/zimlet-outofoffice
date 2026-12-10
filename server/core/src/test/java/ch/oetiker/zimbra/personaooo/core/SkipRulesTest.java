package ch.oetiker.zimbra.personaooo.core;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SkipRulesTest {

    private static final Set<String> OWN = Set.of("me@example.org");

    private static MessageFacts facts(String sender, Map<String, List<String>> headers, String ct) {
        return new MessageFacts(sender, n -> headers.getOrDefault(n, List.of()), ct, OWN);
    }

    private static MessageFacts from(String sender) {
        return facts(sender, Map.of(), "text/plain");
    }

    private static MessageFacts withHeader(String name, String value) {
        return facts("alice@example.org", Map.of(name, List.of(value)), "text/plain");
    }

    @Test
    void ordinaryMailPasses() {
        assertTrue(SkipRules.check(from("alice@example.org")).isEmpty());
    }

    @Test
    void nullSenderSkipped() {
        assertTrue(SkipRules.check(from(null)).isPresent());
    }

    @Test
    void emptySenderSkipped() {
        assertTrue(SkipRules.check(from("")).isPresent());
        assertTrue(SkipRules.check(from("<>")).isPresent());
    }

    @Test
    void mailerDaemonSkipped() {
        assertTrue(SkipRules.check(from("MAILER-DAEMON@example.org")).isPresent());
    }

    @Test
    void majordomoSkipped() {
        assertTrue(SkipRules.check(from("majordomo@example.org")).isPresent());
    }

    @Test
    void listservSkipped() {
        assertTrue(SkipRules.check(from("listserv@example.org")).isPresent());
    }

    @Test
    void ownerPrefixSkipped() {
        assertTrue(SkipRules.check(from("owner-list@example.org")).isPresent());
    }

    @Test
    void ownerSuffixSkipped() {
        assertTrue(SkipRules.check(from("list-owner@example.org")).isPresent());
    }

    @Test
    void requestSkipped() {
        assertTrue(SkipRules.check(from("list-request@example.org")).isPresent());
    }

    @Test
    void ownAddressSkipped() {
        assertTrue(SkipRules.check(from("Me@Example.org")).isPresent());
        assertTrue(SkipRules.check(from("<me@example.org>")).isPresent());
    }

    @Test
    void precedenceBulkJunkListSkipped() {
        assertTrue(SkipRules.check(withHeader("Precedence", "bulk")).isPresent());
        assertTrue(SkipRules.check(withHeader("Precedence", "junk")).isPresent());
        assertTrue(SkipRules.check(withHeader("Precedence", "list")).isPresent());
    }

    @Test
    void autoSubmittedSkipped() {
        assertTrue(SkipRules.check(withHeader("Auto-Submitted", "auto-replied")).isPresent());
    }

    @Test
    void autoSubmittedNoPasses() {
        assertTrue(SkipRules.check(withHeader("Auto-Submitted", "no")).isEmpty());
    }

    @Test
    void listHeadersSkipped() {
        assertTrue(SkipRules.check(withHeader("List-Id", "<l.example.org>")).isPresent());
        assertTrue(SkipRules.check(withHeader("List-Unsubscribe", "<mailto:u@example.org>")).isPresent());
        assertTrue(SkipRules.check(withHeader("List-Post", "<mailto:l@example.org>")).isPresent());
    }

    @Test
    void zimbraForwardedSkipped() {
        assertTrue(SkipRules.check(withHeader("X-Zimbra-Forwarded", "someone@example.org")).isPresent());
    }

    @Test
    void multipartReportSkipped() {
        assertTrue(SkipRules.check(facts("alice@example.org", Map.of(),
                "multipart/report; report-type=delivery-status")).isPresent());
    }

    @Test
    void headerNamesCaseInsensitive() {
        assertTrue(SkipRules.check(withHeader("Precedence", "Bulk")).isPresent());
        assertTrue(SkipRules.check(withHeader("Auto-Submitted", "Auto-Replied")).isPresent());
        assertTrue(SkipRules.check(withHeader("Auto-Submitted", "NO")).isEmpty());
    }
}

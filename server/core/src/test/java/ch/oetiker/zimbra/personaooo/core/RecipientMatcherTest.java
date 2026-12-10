package ch.oetiker.zimbra.personaooo.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RecipientMatcherTest {
    private static final Instant NOW = Instant.parse("2026-06-15T12:00:00Z");

    private static PersonaEntry p(String id, boolean enabled, Instant from, Instant until, String... addrs) {
        return new PersonaEntry(id, List.of(addrs), enabled, "t", from, until, 1);
    }

    private static PersonaEntry p(String id, String... addrs) {
        return p(id, true, null, null, addrs);
    }

    private static Optional<Match> m(List<String> rcpts, List<PersonaEntry> es, Set<String> ids) {
        return RecipientMatcher.match(rcpts, es, ids, NOW, "+");
    }

    @Test
    void exactMatch() {
        Optional<Match> r = m(List.of("a@x"), List.of(p("1", "a@x")), Set.of("1"));
        assertEquals("1", r.get().entry().identityId());
        assertEquals("a@x", r.get().matchedAddress());
    }

    @Test
    void caseInsensitive() {
        assertTrue(m(List.of(" <A@X> "), List.of(p("1", "a@x")), Set.of("1")).isPresent());
    }

    @Test
    void plusExactBeatsStripped() {
        Optional<Match> r =
                m(List.of("info+sales@x"), List.of(p("1", "info@x"), p("2", "info+sales@x")), Set.of("1", "2"));
        assertEquals("2", r.get().entry().identityId());
    }

    @Test
    void plusFallsBackToBase() {
        Optional<Match> r = m(List.of("info+foo@x"), List.of(p("1", "info@x")), Set.of("1"));
        assertEquals("1", r.get().entry().identityId());
        assertEquals("info@x", r.get().matchedAddress());
    }

    @Test
    void noMatchForOtherPlusVariant() {
        assertTrue(m(List.of("info+b@x"), List.of(p("1", "info+a@x")), Set.of("1")).isEmpty());
    }

    @Test
    void emptyDelimiterDisablesStripping() {
        assertTrue(RecipientMatcher.match(List.of("info+foo@x"), List.of(p("1", "info@x")), Set.of("1"), NOW, "")
                .isEmpty());
    }

    @Test
    void disabledIgnored() {
        assertTrue(m(List.of("a@x"), List.of(p("1", false, null, null, "a@x")), Set.of("1")).isEmpty());
    }

    @Test
    void deletedIdentityIgnored() {
        assertTrue(m(List.of("a@x"), List.of(p("1", "a@x")), Set.of("2")).isEmpty());
    }

    @Test
    void beforeFromIgnored() {
        assertTrue(m(List.of("a@x"), List.of(p("1", true, NOW.plusSeconds(1), null, "a@x")), Set.of("1")).isEmpty());
    }

    @Test
    void afterUntilIgnored() {
        assertTrue(m(List.of("a@x"), List.of(p("1", true, null, NOW.minusSeconds(1), "a@x")), Set.of("1")).isEmpty());
    }

    @Test
    void boundariesInclusive() {
        assertTrue(m(List.of("a@x"), List.of(p("1", true, NOW, null, "a@x")), Set.of("1")).isPresent());
        assertTrue(m(List.of("a@x"), List.of(p("1", true, null, NOW, "a@x")), Set.of("1")).isPresent());
    }

    @Test
    void firstRecipientWins() {
        Optional<Match> r = m(List.of("b@x", "a@x"), List.of(p("1", "a@x"), p("2", "b@x")), Set.of("1", "2"));
        assertEquals("2", r.get().entry().identityId());
    }

    @Test
    void emptyRecipientsGivesEmpty() {
        assertTrue(m(List.of(), List.of(p("1", "a@x")), Set.of("1")).isEmpty());
    }
}

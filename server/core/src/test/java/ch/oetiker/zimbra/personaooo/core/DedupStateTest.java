package ch.oetiker.zimbra.personaooo.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DedupStateTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final Duration CACHE = Duration.ofDays(7);

    @Test
    void freshStateNotSent() {
        assertFalse(DedupState.parse(null).alreadySent("a", 1, "x@y.org", NOW, CACHE));
    }

    @Test
    void recordedIsSent() {
        DedupState s = DedupState.parse(null);
        s.record("a", 1, "x@y.org", NOW, CACHE);
        assertTrue(s.alreadySent("a", 1, "x@y.org", NOW.plusSeconds(60), CACHE));
    }

    @Test
    void expiredIsNotSent() {
        DedupState s = DedupState.parse(null);
        s.record("a", 1, "x@y.org", NOW.minus(Duration.ofDays(8)), CACHE);
        assertFalse(s.alreadySent("a", 1, "x@y.org", NOW, CACHE));
    }

    @Test
    void exactlyCacheOldIsExpired() {
        DedupState s = DedupState.parse(null);
        s.record("a", 1, "x@y.org", NOW.minus(CACHE), CACHE);
        assertFalse(s.alreadySent("a", 1, "x@y.org", NOW, CACHE));
    }

    @Test
    void revChangeResets() {
        DedupState s = DedupState.parse(null);
        s.record("a", 1, "x@y.org", NOW, CACHE);
        assertFalse(s.alreadySent("a", 2, "x@y.org", NOW, CACHE));
        s.record("a", 2, "z@y.org", NOW, CACHE);
        assertFalse(s.alreadySent("a", 2, "x@y.org", NOW, CACHE));
        assertTrue(s.alreadySent("a", 2, "z@y.org", NOW, CACHE));
    }

    @Test
    void sendersAreCaseInsensitive() {
        DedupState s = DedupState.parse(null);
        s.record("a", 1, " <X@Y.org> ", NOW, CACHE);
        assertTrue(s.alreadySent("a", 1, "x@y.ORG", NOW, CACHE));
    }

    @Test
    void personasIndependent() {
        DedupState s = DedupState.parse(null);
        s.record("a", 1, "x@y.org", NOW, CACHE);
        assertFalse(s.alreadySent("b", 1, "x@y.org", NOW, CACHE));
    }

    @Test
    void roundTripJson() {
        DedupState s = DedupState.parse(null);
        s.record("a", 3, "x@y.org", NOW, CACHE);
        s.record("b", 1, "q@y.org", NOW, CACHE);
        DedupState t = DedupState.parse(s.toJson());
        assertTrue(t.alreadySent("a", 3, "x@y.org", NOW, CACHE));
        assertTrue(t.alreadySent("b", 1, "q@y.org", NOW, CACHE));
        assertEquals(s.toJson().length(), t.toJson().length());
    }

    @Test
    void pruneDropsExpired() {
        DedupState s = DedupState.parse(null);
        s.record("a", 1, "old@y.org", NOW.minus(Duration.ofDays(8)), CACHE);
        s.record("b", 1, "new@y.org", NOW, CACHE);
        assertFalse(s.toJson().contains("old@y.org"));
        assertFalse(s.toJson().contains("\"a\""));
        assertTrue(s.toJson().contains("new@y.org"));
    }

    @Test
    void invalidJsonGivesEmpty() {
        assertEquals("{}", DedupState.parse("not json").toJson());
        assertEquals("{}", DedupState.parse("").toJson());
        assertEquals("{}", DedupState.parse("{\"a\":{\"rev\":\"x\",\"sent\":{\"s\":\"bad\"}}}").toJson());
    }

    @Test
    void sentAtGivesRecordedTime() {
        DedupState s = DedupState.parse(null);
        Instant sent = NOW.minus(Duration.ofDays(2));
        s.record("a", 1, "x@y.org", sent, CACHE);
        assertEquals(Optional.of(sent), s.sentAt("a", 1, "X@Y.org", NOW, CACHE));
    }

    @Test
    void sentAtEmptyWhenExpiredOrOtherRev() {
        DedupState s = DedupState.parse(null);
        s.record("a", 1, "x@y.org", NOW.minus(Duration.ofDays(8)), CACHE);
        assertEquals(Optional.empty(), s.sentAt("a", 1, "x@y.org", NOW, CACHE));
        s.record("a", 1, "z@y.org", NOW, CACHE);
        assertEquals(Optional.empty(), s.sentAt("a", 2, "z@y.org", NOW, CACHE));
        assertEquals(Optional.empty(), s.sentAt("b", 1, "z@y.org", NOW, CACHE));
    }

    @Test
    void sizeIsCappedByDroppingTheOldest() {
        DedupState s = DedupState.parse(null);
        int max = DedupState.MAX_SENDERS;
        for (int i = 0; i <= max; i++) {
            String persona = i % 2 == 0 ? "a" : "b";
            s.record(persona, 1, "s" + i + "@y.org", NOW.plusSeconds(i), CACHE);
        }
        Instant later = NOW.plusSeconds(max + 1);
        assertFalse(s.alreadySent("a", 1, "s0@y.org", later, CACHE));
        assertTrue(s.alreadySent("b", 1, "s1@y.org", later, CACHE));
        assertTrue(s.alreadySent("a", 1, "s" + max + "@y.org", later, CACHE));
        assertEquals(max, s.size());
    }
}

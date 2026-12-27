package ch.oetiker.zimbra.personaooo.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PersonaConfigTest {

    @Test
    void parsesValidEntry() {
        String json = "{\"id1\":{\"addresses\":[\"info@x.ch\",\"sales@x.ch\"],\"enabled\":true,"
                + "\"text\":\"Away\",\"from\":\"2026-12-20T00:00:00+01:00\","
                + "\"until\":\"2027-01-05T00:00:00+01:00\",\"rev\":7}}";
        Map<String, PersonaEntry> m = PersonaConfig.parse(json);
        assertEquals(1, m.size());
        PersonaEntry e = m.get("id1");
        assertEquals("id1", e.identityId());
        assertEquals(List.of("info@x.ch", "sales@x.ch"), e.addresses());
        assertTrue(e.enabled());
        assertEquals("Away", e.text());
        assertEquals(Instant.parse("2026-12-19T23:00:00Z"), e.from());
        assertEquals(Instant.parse("2027-01-04T23:00:00Z"), e.until());
        assertEquals(7L, e.rev());
    }

    @Test
    void nullDatesAreNull() {
        String json = "{\"id1\":{\"addresses\":[\"a@x.ch\"],\"enabled\":true,\"text\":\"t\","
                + "\"from\":null,\"until\":null,\"rev\":1}}";
        PersonaEntry e = PersonaConfig.parse(json).get("id1");
        assertNull(e.from());
        assertNull(e.until());
    }

    @Test
    void addressesLowerCased() {
        String json = "{\"id1\":{\"addresses\":[\"Info@X.CH\"],\"enabled\":true,\"text\":\"t\"}}";
        assertEquals(List.of("info@x.ch"), PersonaConfig.parse(json).get("id1").addresses());
    }

    @Test
    void invalidJsonGivesEmptyMap() {
        assertTrue(PersonaConfig.parse("{not json").isEmpty());
    }

    @Test
    void nullOrEmptyGivesEmptyMap() {
        assertTrue(PersonaConfig.parse(null).isEmpty());
        assertTrue(PersonaConfig.parse("").isEmpty());
        assertTrue(PersonaConfig.parse("   ").isEmpty());
    }

    @Test
    void entryWithoutAddressesSkipped() {
        String json = "{\"bad\":{\"enabled\":true,\"text\":\"t\"},"
                + "\"good\":{\"addresses\":[\"a@x.ch\"],\"enabled\":true,\"text\":\"t\"}}";
        Map<String, PersonaEntry> m = PersonaConfig.parse(json);
        assertEquals(1, m.size());
        assertTrue(m.containsKey("good"));
    }

    @Test
    void entryWithBadDateSkipped() {
        String json = "{\"bad\":{\"addresses\":[\"a@x.ch\"],\"enabled\":true,\"text\":\"t\","
                + "\"from\":\"yesterday\"}}";
        assertTrue(PersonaConfig.parse(json).isEmpty());
    }

    @Test
    void unknownFieldsIgnored() {
        String json = "{\"id1\":{\"addresses\":[\"a@x.ch\"],\"enabled\":false,\"text\":\"t\","
                + "\"color\":\"red\"}}";
        PersonaEntry e = PersonaConfig.parse(json).get("id1");
        assertEquals(false, e.enabled());
    }

    @Test
    void missingRevIsZero() {
        String json = "{\"id1\":{\"addresses\":[\"a@x.ch\"],\"enabled\":true,\"text\":\"t\"}}";
        assertEquals(0L, PersonaConfig.parse(json).get("id1").rev());
    }

    @Test
    void enabledEntryWithBlankTextSkipped() {
        String json = "{\"a\":{\"addresses\":[\"a@x.ch\"],\"enabled\":true,\"text\":\"  \\n \"},"
                + "\"b\":{\"addresses\":[\"b@x.ch\"],\"enabled\":true,\"text\":\"\"},"
                + "\"c\":{\"addresses\":[\"c@x.ch\"],\"enabled\":false,\"text\":\"\"}}";
        Map<String, PersonaEntry> m = PersonaConfig.parse(json);
        assertEquals(List.of("c"), List.copyOf(m.keySet()));
    }

    // The org.json 20090211 that Zimbra 10.1 ships ends in an OutOfMemoryError here.
    @Test
    void objectsAsKeysAreRejected() {
        int depth = 40;
        String json = "{".repeat(depth) + "\"\\\\\":0" + "}:0".repeat(depth - 1) + "}";
        assertTrue(PersonaConfig.parse(json).isEmpty());
    }

    // The org.json 20090211 that Zimbra 10.1 ships ends in a StackOverflowError here.
    @Test
    void deepNestingIsRejected() {
        assertTrue(PersonaConfig.parse("{\"a\":".repeat(100_000)).isEmpty());
    }
}

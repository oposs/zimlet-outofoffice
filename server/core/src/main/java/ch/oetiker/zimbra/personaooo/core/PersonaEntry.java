package ch.oetiker.zimbra.personaooo.core;

import java.time.Instant;
import java.util.List;

/** One persona's out-of-office settings. Addresses are lower-case; from/until may be null. */
public record PersonaEntry(
        String identityId,
        List<String> addresses,
        boolean enabled,
        String text,
        Instant from,
        Instant until,
        long rev) {}

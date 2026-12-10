package ch.oetiker.zimbra.personaooo.core;

/** A persona entry together with the recipient address that matched it. */
public record Match(PersonaEntry entry, String matchedAddress) {}

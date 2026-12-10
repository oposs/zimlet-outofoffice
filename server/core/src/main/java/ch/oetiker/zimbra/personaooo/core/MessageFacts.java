package ch.oetiker.zimbra.personaooo.core;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * The facts about an incoming message that the skip rules need.
 *
 * @param envelopeSender the envelope sender, possibly null, empty or wrapped in angle brackets
 * @param headers returns all values of the named header; empty list when absent
 * @param contentType the message content type, possibly null
 * @param ownAddresses lower-case addresses of the receiving account
 */
public record MessageFacts(
        String envelopeSender,
        Function<String, List<String>> headers,
        String contentType,
        Set<String> ownAddresses) {}

package ch.oetiker.zimbra.personaooo.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class RecipientCandidatesTest {

    /** Received chain of a real delivery to an alias through Postfix and amavis (top first). */
    private static final List<String> CHAIN = List.of(
            "from zimbra-dev.local (LHLO zimbra-dev.local) (10.0.2.100) by\r\n"
                    + " zimbra-dev.local with LMTP; Thu, 10 Dec 2026 15:40:51 +0000 (GMT)",
            "from localhost (localhost [127.0.0.1])\r\n\tby zimbra-dev.local (Postfix) with ESMTP id 24C1\r\n"
                    + "\tfor <user1@zimbra-dev.local>; Thu, 10 Dec 2026 15:40:51 +0000 (UTC)",
            "from zimbra-dev.local ([127.0.0.1])\r\n by localhost (zimbra-dev.local [127.0.0.1]) (amavis, port 10026)"
                    + " with ESMTP\r\n id fjGa for <user1@zimbra-dev.local>;\r\n Thu, 10 Dec 2026 15:40:51 +0000 (UTC)",
            "from zimbra-dev.local (localhost [127.0.0.1])\r\n\tby zimbra-dev.local (Postfix) with ESMTP id F3ED\r\n"
                    + "\tfor <Info+Test@zimbra-dev.local>; Thu, 10 Dec 2026 15:40:50 +0000 (UTC)");

    @Test
    void receivedTopToBottomThenToThenCcDeduplicated() {
        List<String> r = RecipientCandidates.fromHeaders(
                CHAIN,
                List.of("\"Info\" <info@zimbra-dev.local>, USER1@zimbra-dev.local"),
                List.of("c@x.org"));
        assertEquals(List.of(
                "user1@zimbra-dev.local",
                "info+test@zimbra-dev.local",
                "info@zimbra-dev.local",
                "c@x.org"), r);
    }

    @Test
    void forWithoutAngleBrackets() {
        assertEquals(List.of("a@x.org"),
                RecipientCandidates.fromHeaders(List.of("from h by m with ESMTP id 1 for a@x.org; Thu, 1 Jan 2026"),
                        List.of(), List.of()));
    }

    @Test
    void forInsideCommentIgnored() {
        assertEquals(List.of(),
                RecipientCandidates.fromHeaders(List.of("from h (looking for <z@x.org>) by m; Thu, 1 Jan 2026"),
                        List.of(), List.of()));
    }

    @Test
    void noReceivedFallsBackToToThenCcInHeaderOrder() {
        assertEquals(List.of("b@x", "a@x", "d@x", "c@x"),
                RecipientCandidates.fromHeaders(List.of(),
                        List.of("b@x, A@X", "d@x"), List.of("c@x, b@x")));
    }

    @Test
    void groupSyntaxExpanded() {
        assertEquals(List.of("a@x", "b@x"),
                RecipientCandidates.fromHeaders(null, List.of("team: a@x, b@x;"), null));
    }

    @Test
    void unparsableHeaderSkipped() {
        assertEquals(List.of("c@x"),
                RecipientCandidates.fromHeaders(List.of(), List.of("<<<garbage"), List.of("c@x")));
    }

    @Test
    void nullsAndBlanksYieldEmpty() {
        assertEquals(List.of(), RecipientCandidates.fromHeaders(null, null, null));
        java.util.ArrayList<String> withNull = new java.util.ArrayList<>();
        withNull.add(null);
        withNull.add(" ");
        assertEquals(List.of(), RecipientCandidates.fromHeaders(withNull, withNull, withNull));
    }
}

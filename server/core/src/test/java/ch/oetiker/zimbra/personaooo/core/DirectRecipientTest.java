package ch.oetiker.zimbra.personaooo.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

class DirectRecipientTest {

    private static final Set<String> ACCOUNT = Set.of("user1@x.ch", "sales@x.ch");
    private static final Predicate<String> MATCHER =
            a -> ACCOUNT.contains(a.toLowerCase(Locale.ROOT));

    private static boolean direct(List<String> rcpts, List<String> extra) {
        return DirectRecipient.isDirect(rcpts, MATCHER, extra, DirectRecipient.LIMIT);
    }

    @Test
    void accountAddressInHeadersIsDirect() {
        assertTrue(direct(List.of("other@y.ch", "Sales@X.ch"), List.of()));
    }

    @Test
    void onlyOtherRecipientsIsNotDirect() {
        // Persona reached by Bcc or a redirect: To/Cc name someone else.
        assertFalse(direct(List.of("other@y.ch", "third@y.ch"), List.of()));
    }

    @Test
    void noRecipientsIsNotDirect() {
        assertFalse(direct(null, List.of()));
        assertFalse(direct(List.of(), List.of()));
        assertFalse(direct(Arrays.asList((String) null, ""), null));
    }

    @Test
    void directAddressListMatchesIgnoringCase() {
        assertTrue(direct(List.of("Team@Y.ch"), List.of("team@y.ch")));
        assertFalse(direct(List.of("team@y.ch"), null));
    }

    @Test
    void onlyFirstTenRecipientsCount() {
        List<String> r = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            r.add("o" + i + "@y.ch");
        }
        r.add("user1@x.ch");
        assertFalse(direct(r, List.of()));
        assertTrue(DirectRecipient.isDirect(r, MATCHER, List.of(), 0));
        r.add(9, "user1@x.ch");
        assertTrue(direct(r, List.of()));
    }
}

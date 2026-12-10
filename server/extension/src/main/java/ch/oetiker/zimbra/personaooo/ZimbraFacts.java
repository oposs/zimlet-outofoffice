package ch.oetiker.zimbra.personaooo;

import ch.oetiker.zimbra.personaooo.core.MessageFacts;
import ch.oetiker.zimbra.personaooo.core.RecipientCandidates;
import com.zimbra.common.util.L10nUtil;
import com.zimbra.common.util.ZimbraLog;
import com.zimbra.cs.account.Account;
import com.zimbra.cs.account.Identity;
import com.zimbra.cs.account.Provisioning;
import com.zimbra.cs.filter.ZimbraMailAdapter;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.mail.MessagingException;
import javax.mail.internet.MimeMessage;

/** Reads what the action needs from Zimbra's account, config and the message being filtered. */
final class ZimbraFacts {

    static final String ZIMLET = "ch_oetiker_personaooo";
    static final String CONFIG_PROPERTY = "config";
    private static final String DEFAULT_IDENTITY = "DEFAULT";
    private static final long DEFAULT_CACHE_MILLIS = 7L * 24 * 60 * 60 * 1000;

    private ZimbraFacts() {
    }

    /**
     * Addresses the message may have been sent to: all Received {@code for} clauses, then To, then Cc.
     * The Sieve envelope recipient cannot be used: it is always the account's primary address.
     */
    static List<String> recipientCandidates(ZimbraMailAdapter adapter) throws MessagingException {
        MimeMessage mm = adapter.getMimeMessage();
        return RecipientCandidates.fromHeaders(
                headerValues(mm, "Received"), headerValues(mm, "To"), headerValues(mm, "Cc"));
    }

    static MessageFacts messageFacts(ZimbraMailAdapter adapter, Account account) throws Exception {
        MimeMessage mm = adapter.getMimeMessage();
        List<String> from = adapter.getEnvelope("from");
        String sender = from == null || from.isEmpty() ? null : from.get(0);
        Set<String> own = new HashSet<>();
        for (String a : account.getAllAddrsSet()) {
            own.add(a.toLowerCase(Locale.ROOT));
        }
        return new MessageFacts(sender, name -> headerValues(mm, name), mm.getContentType(), own);
    }

    /** All identities of the account except the default one, keyed by identity id. */
    static Map<String, Identity> personaIdentities(Account account) throws Exception {
        Map<String, Identity> result = new LinkedHashMap<>();
        for (Identity i : Provisioning.getInstance().getAllIdentities(account)) {
            if (!DEFAULT_IDENTITY.equals(i.getName())) {
                result.put(i.getId(), i);
            }
        }
        return result;
    }

    /** The zimlet property {@code ch_oetiker_personaooo:config}, or null when not set. */
    static String configJson(Account account) {
        String prefix = ZIMLET + ":" + CONFIG_PROPERTY + ":";
        String[] props = account.getZimletUserProperties();
        if (props == null) {
            return null;
        }
        for (String p : props) {
            if (p != null && p.startsWith(prefix)) {
                return p.substring(prefix.length());
            }
        }
        return null;
    }

    static Duration cacheDuration(Account account) {
        long millis = account.getPrefOutOfOfficeCacheDuration();
        return Duration.ofMillis(millis > 0 ? millis : DEFAULT_CACHE_MILLIS);
    }

    /** {@code zimbraMtaRecipientDelimiter} values joined; {@code +} when unset. */
    static String recipientDelimiter() throws Exception {
        String[] values = Provisioning.getInstance().getConfig().getMtaRecipientDelimiter();
        String joined = values == null ? "" : String.join("", Arrays.asList(values));
        return joined.isEmpty() ? "+" : joined;
    }

    /**
     * Zimbra's localized reply prefix ({@code replySubjectPrefix}), as its own out-of-office reply uses.
     * Called through reflection: the overloads of {@code L10nUtil.getMessage} mention servlet
     * classes, which are not on the compile classpath.
     */
    static String replySubjectPrefix(Account account) {
        try {
            Method m = L10nUtil.class.getMethod("getMessage", L10nUtil.MsgKey.class, Locale.class, Object[].class);
            Object v = m.invoke(null, L10nUtil.MsgKey.replySubjectPrefix, account.getLocale(), new Object[0]);
            if (v instanceof String && !((String) v).trim().isEmpty()) {
                return ((String) v).trim();
            }
        } catch (Exception e) {
            ZimbraLog.filter.debug("personaooo: no localized reply prefix", e);
        }
        return "Re:";
    }

    /**
     * {@code zimbraAutoSubmittedNullReturnPath}, read exactly as Notification does for Zimbra's own
     * reply: from the global config (the attribute exists only there), default true when unset.
     */
    static boolean nullReturnPath() throws Exception {
        return Provisioning.getInstance().getConfig()
                .getBooleanAttr(Provisioning.A_zimbraAutoSubmittedNullReturnPath, true);
    }

    static List<String> headerValues(MimeMessage mm, String name) {
        try {
            String[] v = mm.getHeader(name);
            return v == null ? List.of() : Arrays.asList(v);
        } catch (MessagingException e) {
            return List.of();
        }
    }
}

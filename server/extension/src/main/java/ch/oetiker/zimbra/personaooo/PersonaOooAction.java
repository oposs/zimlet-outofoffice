package ch.oetiker.zimbra.personaooo;

import ch.oetiker.zimbra.personaooo.core.DedupState;
import ch.oetiker.zimbra.personaooo.core.Match;
import ch.oetiker.zimbra.personaooo.core.MessageFacts;
import ch.oetiker.zimbra.personaooo.core.PersonaConfig;
import ch.oetiker.zimbra.personaooo.core.PersonaEntry;
import ch.oetiker.zimbra.personaooo.core.RecipientMatcher;
import ch.oetiker.zimbra.personaooo.core.ReplyBuilder;
import ch.oetiker.zimbra.personaooo.core.SkipRules;
import com.zimbra.common.util.ZimbraLog;
import com.zimbra.cs.account.Account;
import com.zimbra.cs.db.DbOutOfOffice;
import com.zimbra.cs.db.DbPool;
import com.zimbra.cs.account.Identity;
import com.zimbra.cs.account.Provisioning;
import com.zimbra.cs.filter.ZimbraMailAdapter;
import com.zimbra.cs.mailbox.MailSender;
import com.zimbra.cs.mailbox.Mailbox;
import com.zimbra.cs.mailbox.Metadata;
import com.zimbra.cs.mailbox.OperationContext;
import com.zimbra.cs.mime.Mime;
import com.zimbra.cs.service.util.SpamHandler;
import com.zimbra.cs.util.JMSession;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import org.apache.jsieve.Arguments;
import org.apache.jsieve.Block;
import org.apache.jsieve.SieveContext;
import org.apache.jsieve.commands.AbstractActionCommand;
import org.apache.jsieve.mail.MailAdapter;

/**
 * The "personaooo" Sieve action: sends the out-of-office reply of the persona the message
 * was addressed to. It never throws and never changes how the message is delivered.
 */
public class PersonaOooAction extends AbstractActionCommand {

    static final String DEDUP_KEY = "personaooo";
    private static final String DEDUP_FIELD = "state";

    @Override
    protected Object executeBasic(MailAdapter mail, Arguments arguments, Block block,
            SieveContext context) {
        try {
            if (mail instanceof ZimbraMailAdapter) {
                run((ZimbraMailAdapter) mail);
            }
        } catch (Throwable t) {
            ZimbraLog.filter.warn("personaooo failed", t);
        }
        return null;
    }

    private void run(ZimbraMailAdapter adapter) throws Exception {
        Account account = adapter.getAccount();
        Mailbox mbox = adapter.getMailbox();
        if (account == null || mbox == null) {
            skip("no account or mailbox");
            return;
        }

        Map<String, PersonaEntry> config = PersonaConfig.parse(ZimbraFacts.configJson(account));
        if (config.isEmpty()) {
            skip("no usable persona config");
            return;
        }

        Map<String, Identity> identities = ZimbraFacts.personaIdentities(account);
        Instant now = Instant.now();
        List<String> candidates = ZimbraFacts.recipientCandidates(adapter);
        Optional<Match> match = RecipientMatcher.match(candidates, config.values(),
                identities.keySet(), now, ZimbraFacts.recipientDelimiter());
        if (match.isEmpty()) {
            skip("no persona matched " + candidates);
            return;
        }
        PersonaEntry persona = match.get().entry();

        MessageFacts facts = ZimbraFacts.messageFacts(adapter, account);
        Optional<String> reason = SkipRules.check(facts);
        if (reason.isPresent()) {
            skip(reason.get() + " persona=" + persona.identityId());
            return;
        }

        // Zimbra's own reply skips messages in Junk. Only the spam header verdict is visible
        // here: the admin script runs before filing, so a later user filter that files the
        // message into Junk or Trash cannot be seen.
        if (SpamHandler.isSpam(adapter.getMimeMessage())) {
            skip("in spam persona=" + persona.identityId());
            return;
        }

        // Zimbra's "not direct" rule: one of the account's addresses must be in the headers.
        if (!ZimbraFacts.isDirectRecipient(account, adapter.getMimeMessage())) {
            skip("not direct persona=" + persona.identityId());
            return;
        }

        // The reply goes to the envelope sender, the same address the skip rules checked and
        // the dedup key uses, as in Zimbra's own reply.
        InternetAddress to = ReplyBuilder.envelopeTarget(facts.envelopeSender());
        if (to == null) {
            skip("envelope sender invalid persona=" + persona.identityId());
            return;
        }
        String sender = to.getAddress();
        Duration cache = ZimbraFacts.cacheDuration(account);
        OperationContext octxt = new OperationContext(mbox);
        Optional<Instant> sentAt = loadDedup(mbox, octxt)
                .sentAt(persona.identityId(), persona.rev(), sender, now, cache);
        if (sentAt.isPresent()) {
            skip("already sent persona=" + persona.identityId() + " sender=" + sender);
            // The persona owns this message, so Zimbra's own reply must stay silent too. The
            // row may be missing: the normal reply was off when the persona replied, or a
            // change to it cleared the table. The persona's time keeps both windows equal.
            suppressBuiltInReply(account, mbox, sender, sentAt.get());
            return;
        }

        MimeMessage original = adapter.getMimeMessage();
        Identity identity = identities.get(persona.identityId());
        String fromAddress = identity.getAttr(Provisioning.A_zimbraPrefFromAddress);
        if (fromAddress == null || fromAddress.trim().isEmpty()) {
            skip("identity has no From address persona=" + persona.identityId());
            return;
        }
        InternetAddress from = new InternetAddress(fromAddress,
                identity.getAttr(Provisioning.A_zimbraPrefFromDisplay), "UTF-8");
        InternetAddress replyTo = ReplyBuilder.replyTo(
                identity.getBooleanAttr(Provisioning.A_zimbraPrefReplyToEnabled, false),
                identity.getAttr(Provisioning.A_zimbraPrefReplyToAddress),
                identity.getAttr(Provisioning.A_zimbraPrefReplyToDisplay));
        String prefix = ZimbraFacts.replySubjectPrefix(account);
        MimeMessage reply = ReplyBuilder.build(JMSession.getSmtpSession(account), from, replyTo, to,
                Mime.getSubject(original), original.getMessageID(),
                original.getHeader("References", " "), persona.text(), prefix);

        // Mirrors Notification.outOfOfficeIfNecessary: no Sent copy, no DSN.
        MailSender ms = mbox.getMailSender();
        ms.setSaveToSent(false);
        ms.setReplyType(MailSender.MSGTYPE_REPLY);
        ms.setDsnNotifyOptions(MailSender.DsnNotifyOption.NEVER);
        ms.setEnvelopeFrom(ZimbraFacts.nullReturnPath() ? "<>" : account.getName());
        ms.sendMimeMessage(null, mbox, reply);

        recordDedup(mbox, octxt, persona, sender, now, cache);
        ZimbraLog.filter.info("personaooo sent persona=%s to=%s", persona.identityId(), to.getAddress());
        suppressBuiltInReply(account, mbox, sender, now);
    }

    /**
     * Marks the sender as answered in the table Zimbra's own out-of-office reply checks, so
     * Notification.outOfOfficeIfNecessary, which runs after this admin script, skips with
     * "already sent". Without it, a user with the normal reply on got two replies for one
     * message to a persona: the persona's and Zimbra's from the primary address. Same table,
     * key and cache duration as Zimbra's own reply (10.1.21:
     * DbOutOfOffice.alreadySent/setSentTime with the envelope sender). Called for every
     * message a persona owns, replied to now or earlier; {@code sentAt} is the persona's reply
     * time. The cost: the same sender gets no normal reply within the cache duration either.
     */
    private static void suppressBuiltInReply(Account account, Mailbox mbox, String sender,
            Instant sentAt) {
        if (!account.isPrefOutOfOfficeReplyEnabled()) {
            return;
        }
        DbPool.DbConnection conn = null;
        try {
            conn = DbPool.getConnection(mbox);
            DbOutOfOffice.setSentTime(conn, mbox, sender, sentAt.toEpochMilli());
            conn.commit();
        } catch (Exception | LinkageError e) {
            // LinkageError: a Zimbra upgrade that changes DbOutOfOffice or DbPool shows up as
            // NoSuchMethodError here, not as an Exception. The persona reply is already out;
            // log under this message so the upgrade check in INSTALL.md finds it.
            ZimbraLog.filter.warn("personaooo could not suppress the built-in reply to=%s", sender, e);
        } finally {
            DbPool.quietClose(conn);
        }
    }

    private static DedupState loadDedup(Mailbox mbox, OperationContext octxt) throws Exception {
        mbox.lock.lock(true);
        try {
            Metadata md = mbox.getConfig(octxt, DEDUP_KEY);
            return DedupState.parse(md == null ? null : md.get(DEDUP_FIELD, null));
        } finally {
            mbox.lock.release();
        }
    }

    /** Re-reads the state under the lock so concurrent deliveries do not drop each other's entries. */
    private static void recordDedup(Mailbox mbox, OperationContext octxt, PersonaEntry persona,
            String sender, Instant now, Duration cache) throws Exception {
        mbox.lock.lock(true);
        try {
            Metadata md = mbox.getConfig(octxt, DEDUP_KEY);
            DedupState state = DedupState.parse(md == null ? null : md.get(DEDUP_FIELD, null));
            state.record(persona.identityId(), persona.rev(), sender, now, cache);
            mbox.setConfig(octxt, DEDUP_KEY, new Metadata().put(DEDUP_FIELD, state.toJson()));
        } finally {
            mbox.lock.release();
        }
    }

    private static void skip(String reason) {
        ZimbraLog.filter.debug("personaooo skip: %s", reason);
    }
}

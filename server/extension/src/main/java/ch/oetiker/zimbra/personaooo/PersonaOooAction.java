package ch.oetiker.zimbra.personaooo;

import com.zimbra.common.util.ZimbraLog;
import com.zimbra.cs.account.Account;
import com.zimbra.cs.filter.ZimbraMailAdapter;
import com.zimbra.cs.mailbox.Mailbox;
import com.zimbra.cs.mailbox.Metadata;
import java.util.List;
import org.apache.jsieve.Arguments;
import org.apache.jsieve.Block;
import org.apache.jsieve.SieveContext;
import org.apache.jsieve.commands.AbstractActionCommand;
import org.apache.jsieve.mail.MailAdapter;

/**
 * Probe version of the "personaooo" Sieve action. It only logs what the
 * filter engine hands to an extension command and exercises the mailbox
 * config store; it never throws and never changes message handling.
 */
public class PersonaOooAction extends AbstractActionCommand {

    private static final String PROBE_KEY = "personaooo-probe";
    private static final String COUNTER = "counter";

    @Override
    protected Object executeBasic(MailAdapter mail, Arguments arguments, Block block,
            SieveContext context) {
        try {
            probe(mail);
        } catch (Throwable t) {
            ZimbraLog.filter.warn("personaooo probe failed", t);
        }
        return null;
    }

    private void probe(MailAdapter mail) throws Exception {
        if (!(mail instanceof ZimbraMailAdapter)) {
            ZimbraLog.filter.info("personaooo probe: unexpected adapter %s", mail.getClass());
            return;
        }
        ZimbraMailAdapter adapter = (ZimbraMailAdapter) mail;

        List<String> to = adapter.getEnvelope("to");
        List<String> from = adapter.getEnvelope("from");
        Account account = adapter.getAccount();
        ZimbraLog.filter.info("personaooo probe: envelope to=%s from=%s account=%s",
                to, from, account == null ? null : account.getName());

        Mailbox mbox = adapter.getMailbox();
        if (mbox == null) {
            ZimbraLog.filter.info("personaooo probe: no mailbox");
            return;
        }
        Metadata md = mbox.getConfig(null, PROBE_KEY);
        long counter = md == null ? 0 : md.getLong(COUNTER, 0) + 1;
        Metadata updated = new Metadata();
        updated.put(COUNTER, counter);
        mbox.setConfig(null, PROBE_KEY, updated);
        ZimbraLog.filter.info("personaooo probe: counter=%d", counter);
    }
}

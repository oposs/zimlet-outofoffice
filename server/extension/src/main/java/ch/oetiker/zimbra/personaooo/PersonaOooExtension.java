package ch.oetiker.zimbra.personaooo;

import com.zimbra.common.util.ZimbraLog;
import com.zimbra.cs.extension.ZimbraExtension;
import com.zimbra.cs.filter.JsieveConfigMapHandler;

/** Registers the "personaooo" Sieve command with the Zimbra filter engine. */
public class PersonaOooExtension implements ZimbraExtension {

    public static final String NAME = "personaooo";

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public void init() {
        JsieveConfigMapHandler.registerCommand(NAME, PersonaOooAction.class.getName());
        ZimbraLog.filter.info("personaooo: registered sieve command '%s'", NAME);
    }

    @Override
    public void destroy() {
    }
}

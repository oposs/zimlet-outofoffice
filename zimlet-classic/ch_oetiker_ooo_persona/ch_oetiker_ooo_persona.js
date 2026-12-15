/*
 * Classic UI zimlet: out-of-office replies per persona.
 *
 * Adds a Preferences section listing the account's personas (all identities
 * except the default one). The settings are stored as JSON in the zimlet user
 * property "config" (format and helpers in personaooo-config.js); the server
 * extension reads that property and sends the replies.
 *
 * ES3 only: Zimbra compiles Classic zimlet JS with a Rhino-based compressor.
 */

function ch_oetiker_ooo_persona_HandlerObject() {
}

ch_oetiker_ooo_persona_HandlerObject.prototype = new ZmZimletBase();
ch_oetiker_ooo_persona_HandlerObject.prototype.constructor = ch_oetiker_ooo_persona_HandlerObject;

var PersonaOooClassic = {
    SECTION_ID: 'PERSONAOOO',
    Page: null
};

ch_oetiker_ooo_persona_HandlerObject.prototype.init = function () {
    var handler = this;
    ZmPref.registerPrefSection(PersonaOooClassic.SECTION_ID, {
        title: this.getMessage('sectionTitle'),
        icon: 'OutOfOffice',
        priority: 56,
        precondition: ZmSetting.MAIL_PREFERENCES_ENABLED,
        manageChanges: false,
        manageDirty: true,
        prefs: [],
        createView: function (parent, section, controller) {
            PersonaOooClassic.definePage();
            return new PersonaOooClassic.Page(parent, section, controller, handler);
        }
    });
};

/* Time zone id usable with Intl, or undefined (browser zone) if unknown. */
PersonaOooClassic.safeTz = function (tzId) {
    var fmt;
    if (!tzId) {
        return undefined;
    }
    try {
        fmt = new Intl.DateTimeFormat('en-US', { timeZone: tzId });
        return fmt ? tzId : undefined;
    } catch (e) {
        return undefined;
    }
};

/*
 * All identities except the default one and those of external accounts (data
 * sources: their mail is fetched, not delivered, and their From address is not
 * ours), sorted as Zimbra sorts them. Same test as ZmAccountsPage uses for its
 * persona list.
 */
PersonaOooClassic.personas = function () {
    var coll = appCtxt.getIdentityCollection();
    var all = coll ? coll.getIdentities(true) : [];
    var out = [];
    var i;
    for (i = 0; i < all.length; i++) {
        if (all[i] && !all[i].isDefault && !all[i].isFromDataSource) {
            out.push(all[i]);
        }
    }
    return out;
};

PersonaOooClassic.addresses = function (identity) {
    return PersonaOooConfig.identityAddresses(identity.sendFromAddress,
        identity.whenSentToAddresses || [], !!identity.useWhenSentTo);
};

PersonaOooClassic.vacationOn = function () {
    return !!(ZmSetting.VACATION_MSG_ENABLED && appCtxt.get(ZmSetting.VACATION_MSG_ENABLED));
};

/* Footer line with the zimlet version (from the zimlet XML, which the release sets)
 * and the vendor link. */
PersonaOooClassic.footerHtml = function (handler) {
    var ctx = handler && handler._zimletContext;
    var version = (ctx && ctx.version) || '';
    return "<div class='PersonaOoo-footer'>personaooo" +
        (version ? ' ' + AjxStringUtil.htmlEncode(version) : '') +
        " &middot; made by <a href='https://www.oetiker.ch' target='_blank' rel='noopener noreferrer' title='Oetiker+Partner AG'>OP</a></div>";
};

/* Defined on first use: ZmPreferencesPage is in the lazily loaded Preferences package. */
PersonaOooClassic.definePage = function () {
    var P;
    if (PersonaOooClassic.Page) {
        return;
    }

    P = function (parent, section, controller, handler) {
        ZmPreferencesPage.call(this, parent, section, controller);
        this._handler = handler;
        this._rows = [];
        this._stored = {};
        this._tz = undefined;
    };
    P.prototype = new ZmPreferencesPage();
    P.prototype.constructor = P;

    P.prototype.toString = function () {
        return 'PersonaOooClassic.Page';
    };

    P.prototype._msg = function (key) {
        return this._handler.getMessage(key);
    };

    P.prototype._el = function (row, field) {
        return document.getElementById(row.prefix + field);
    };

    P.prototype._createPageTemplate = function () {
        this._render();
    };

    /* Re-read personas and the stored config when the page is shown again unchanged. */
    P.prototype.showMe = function () {
        var rerender = this.hasRendered && !this.isDirty();
        ZmPreferencesPage.prototype.showMe.call(this);
        if (rerender) {
            this._render();
        }
    };

    P.prototype.reset = function () {
        if (this.hasRendered) {
            this._render();
        }
    };

    P.prototype._render = function () {
        var personas = PersonaOooClassic.personas();
        var base = this.getHTMLElId() + '_pooo_';
        var html = [];
        var enc = AjxStringUtil.htmlEncode;
        var tzName = appCtxt.get(ZmSetting.DEFAULT_TIMEZONE) || '';
        var i;
        var p;
        var prefix;
        var heading;

        this._tz = PersonaOooClassic.safeTz(tzName);
        this._stored = PersonaOooConfig.parse(this._handler.getUserProperty(PersonaOooConfig.PROP));
        this._rows = [];

        html.push("<div class='prefHeader'>", enc(this._msg('sectionTitle')), '</div>');
        html.push("<table role='presentation' class='ZOptionsSectionTable' width='100%'><tr><td class='ZOptionsSectionMain'>");
        html.push("<div class='PersonaOoo-intro'>", enc(this._msg('intro')), '</div>');
        if (PersonaOooClassic.vacationOn()) {
            html.push("<div class='PersonaOoo-hint' id='", base, "hint'>", enc(this._msg('vacationHint')), '</div>');
        }
        if (!personas.length) {
            html.push("<div class='PersonaOoo-empty'>", enc(this._msg('noPersonas')), '</div>');
        } else {
            html.push("<div class='PersonaOoo-note'>",
                enc(AjxMessageFormat.format(this._msg('timeZoneNote'), [tzName])), '</div>');
        }
        html.push('</td></tr></table>');

        for (i = 0; i < personas.length; i++) {
            p = personas[i];
            prefix = base + i + '_';
            this._rows.push({ identity: p, id: p.id, prefix: prefix });
            heading = p.name + (p.sendFromAddress ? ' <' + p.sendFromAddress + '>' : '');
            html.push("<div class='prefHeader'>", enc(heading), '</div>');
            html.push("<table role='presentation' class='ZOptionsSectionTable' width='100%'><tr><td class='ZOptionsSectionMain'>");
            html.push("<table role='presentation' class='ZPropertySheet' cellspacing='6' width='100%'>");
            html.push("<tr><td class='ZOptionsLabel'>", enc(this._msg('addressesLabel')),
                "</td><td class='ZOptionsField'>", enc(PersonaOooClassic.addresses(p).join(', ')), '</td></tr>');
            html.push("<tr><td class='ZOptionsLabel'></td><td class='ZOptionsField'><input type='checkbox' id='",
                prefix, "enabled'> <label for='", prefix, "enabled'>", enc(this._msg('enabledLabel')), '</label></td></tr>');
            html.push("<tr><td class='ZOptionsLabel' style='vertical-align:top'><label for='", prefix, "text'>",
                enc(this._msg('textLabel')), "</label></td><td class='ZOptionsField'><textarea id='",
                prefix, "text' rows='6' cols='70'></textarea></td></tr>");
            html.push("<tr><td class='ZOptionsLabel'><label for='", prefix, "fromDate'>", enc(this._msg('fromLabel')),
                "</label></td><td class='ZOptionsField'><input type='date' id='", prefix,
                "fromDate'> <input type='time' id='", prefix, "fromTime'></td></tr>");
            html.push("<tr><td class='ZOptionsLabel'><label for='", prefix, "untilDate'>", enc(this._msg('untilLabel')),
                "</label></td><td class='ZOptionsField'><input type='date' id='", prefix,
                "untilDate'> <input type='time' id='", prefix, "untilTime'></td></tr>");
            html.push("<tr><td class='ZOptionsLabel'></td><td class='ZOptionsField'><div class='PersonaOoo-error' id='",
                prefix, "error' role='alert'></div></td></tr>");
            html.push('</table></td></tr></table>');
        }

        html.push(PersonaOooClassic.footerHtml(this._handler));
        this.getContentHtmlElement().innerHTML = html.join('');
        for (i = 0; i < this._rows.length; i++) {
            this._fillRow(this._rows[i]);
        }
        this._updateTabGroup();
    };

    /* Native form fields are not Dwt controls; add them to the page's tab group by hand. */
    P.prototype._updateTabGroup = function () {
        var fields = ['enabled', 'text', 'fromDate', 'fromTime', 'untilDate', 'untilTime'];
        var i;
        var j;
        var el;
        this._tabGroup.removeAllMembers();
        for (i = 0; i < this._rows.length; i++) {
            for (j = 0; j < fields.length; j++) {
                el = this._el(this._rows[i], fields[j]);
                if (el) {
                    this._tabGroup.addMember(el);
                }
            }
        }
    };

    /* Puts the stored values of a persona into its fields and remembers them. */
    P.prototype._fillRow = function (row) {
        var e = this._stored[row.id];
        var f = PersonaOooConfig.fieldsFromEntry(e, this._tz);
        this._el(row, 'enabled').checked = f.enabled;
        this._el(row, 'text').value = f.text;
        this._el(row, 'fromDate').value = f.fromDate;
        this._el(row, 'fromTime').value = f.fromTime;
        this._el(row, 'untilDate').value = f.untilDate;
        this._el(row, 'untilTime').value = f.untilTime;
        this._el(row, 'error').innerHTML = '';
        row.stored = e;
        row.orig = this._readFields(row);
    };

    P.prototype._readFields = function (row) {
        return {
            enabled: !!this._el(row, 'enabled').checked,
            text: this._el(row, 'text').value,
            fromDate: this._el(row, 'fromDate').value,
            fromTime: this._el(row, 'fromTime').value,
            untilDate: this._el(row, 'untilDate').value,
            untilTime: this._el(row, 'untilTime').value
        };
    };

    P.prototype._rowChanged = function (row) {
        var now = this._readFields(row);
        var k;
        for (k in now) {
            if (now.hasOwnProperty(k) && now[k] !== row.orig[k]) {
                return true;
            }
        }
        return false;
    };

    /* Entry values from the fields (rules in PersonaOooConfig.entryFromFields). */
    P.prototype._rowValues = function (row) {
        return PersonaOooConfig.entryFromFields(this._readFields(row), row.orig, row.stored,
            PersonaOooClassic.addresses(row.identity), this._tz);
    };

    /*
     * New config (rules in PersonaOooConfig.mergeConfig): the rows changed in
     * this session applied on top of the config and identities read right
     * before saving.
     */
    P.prototype._buildConfig = function (fresh) {
        var edits = [];
        var i;
        for (i = 0; i < this._rows.length; i++) {
            if (this._rowChanged(this._rows[i])) {
                edits.push({ id: this._rows[i].id, values: this._rowValues(this._rows[i]) });
            }
        }
        return PersonaOooConfig.mergeConfig(fresh.stored, fresh.identities, edits);
    };

    P.prototype.isDirty = function () {
        var i;
        if (!this.hasRendered) {
            return false;
        }
        for (i = 0; i < this._rows.length; i++) {
            if (this._rowChanged(this._rows[i])) {
                return true;
            }
        }
        return false;
    };

    /* Shows errors next to each persona; blocks the save if there are any. */
    P.prototype.validate = function () {
        var ok = true;
        var i;
        var j;
        var row;
        var errors;
        var msgs;
        if (!this.isDirty()) {
            return true;
        }
        for (i = 0; i < this._rows.length; i++) {
            row = this._rows[i];
            errors = PersonaOooConfig.validate(this._rowValues(row));
            msgs = [];
            for (j = 0; j < errors.length; j++) {
                msgs.push(AjxStringUtil.htmlEncode(this._msg(errors[j] === 'textRequired' ?
                    'errorTextRequired' : 'errorUntilBeforeFrom')));
            }
            this._el(row, 'error').innerHTML = msgs.join('<br>');
            if (errors.length) {
                ok = false;
            }
        }
        return ok;
    };

    P.prototype.getErrorMessage = function () {
        return this._msg('errorsBlockSave');
    };

    /*
     * Runs before the save: re-reads the stored config and the identities, so
     * the save does not overwrite changes made meanwhile in the Modern UI or
     * in another tab. A failed read cancels the whole save; the fields stay
     * edited for a retry.
     */
    P.prototype.getPreSaveCallback = function () {
        this._fresh = null;
        return this.isDirty() ? new AjxCallback(this, this._preSave) : null;
    };

    P.prototype._preSave = function (continueCallback) {
        var jsonObj = { GetInfoRequest: { _jsns: 'urn:zimbraAccount', sections: 'props,idents' } };
        appCtxt.getAppController().sendRequest({
            jsonObj: jsonObj,
            asyncMode: true,
            noBusyOverlay: true,
            callback: new AjxCallback(this, this._preSaveRead, [continueCallback]),
            errorCallback: new AjxCallback(this, this._preSaveFailed, [continueCallback])
        });
    };

    P.prototype._preSaveRead = function (continueCallback, result) {
        var resp = result && result.getResponse ? result.getResponse() : null;
        var info = resp && resp.GetInfoResponse;
        if (!info || !info.identities) {
            /* Every account has an identity; without any, the read failed. */
            this._preSaveFailed(continueCallback);
            return;
        }
        this._fresh = {
            stored: PersonaOooConfig.infoConfig(info),
            identities: PersonaOooConfig.infoIdentities(info)
        };
        continueCallback.run(true);
    };

    P.prototype._preSaveFailed = function (continueCallback, ex) {
        this._fresh = null;
        appCtxt.setStatusMsg(this._msg('saveFailed'), ZmStatusView.LEVEL_CRITICAL);
        continueCallback.run(false);
        return !(ex && (ex.code === ZmCsfeException.SVC_AUTH_EXPIRED ||
            ex.code === ZmCsfeException.SVC_AUTH_REQUIRED));
    };

    /*
     * Called by the save flow for every page after validation and after the
     * pre-save read. The property write joins the Preferences batch, so a
     * fault keeps the Preferences view open with the edited (still dirty)
     * fields for a retry. Own request instead of
     * ZmZimletBase.saveUserProperties, which has no error callback.
     */
    P.prototype.addCommand = function (batchCmd) {
        var json;
        var soapDoc;
        var prop;
        var fresh = this._fresh;
        this._fresh = null;
        if (!batchCmd || !this.isDirty()) {
            return;
        }
        if (!fresh) {
            /* No fresh state (save path without pre-save): never write a stale base. */
            appCtxt.setStatusMsg(this._msg('saveFailed'), ZmStatusView.LEVEL_CRITICAL);
            return;
        }
        json = PersonaOooConfig.serialize(this._buildConfig(fresh));
        soapDoc = AjxSoapDoc.create('ModifyPropertiesRequest', 'urn:zimbraAccount');
        prop = soapDoc.set('prop', json);
        prop.setAttribute('zimlet', PersonaOooConfig.ZIMLET);
        prop.setAttribute('name', PersonaOooConfig.PROP);
        batchCmd.addNewRequestParams(soapDoc, new AjxCallback(this, this._saved, [json]),
            new AjxCallback(this, this._saveFailed));
    };

    P.prototype._saved = function (json) {
        this._handler.setUserProperty(PersonaOooConfig.PROP, json, false);
        this._render();
    };

    /* Returns true (handled: no error dialog) except for expired logins. */
    P.prototype._saveFailed = function (ex) {
        var code = ex && ex.code;
        appCtxt.setStatusMsg(this._msg('saveFailed'), ZmStatusView.LEVEL_CRITICAL);
        return !(code === ZmCsfeException.SVC_AUTH_EXPIRED || code === ZmCsfeException.SVC_AUTH_REQUIRED);
    };

    PersonaOooClassic.Page = P;
};

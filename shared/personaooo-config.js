/*
 * Shared configuration helpers for the persona out-of-office zimlets.
 * Plain ES3 syntax: Zimbra compiles Classic zimlet JS with an old Rhino-based
 * compressor. Usable as a <script> (global PersonaOooConfig) or via require().
 */
var PersonaOooConfig = (function () {
    var ZIMLET = 'ch_oetiker_ooo_persona';
    var PROP = 'config';
    var ISO_RE = /^(\d{4})-(\d\d)-(\d\d)T(\d\d):(\d\d)(?::(\d\d))?(?:\.\d+)?(Z|[+-]\d\d:?\d\d)?$/;

    function isArray(v) {
        return Object.prototype.toString.call(v) === '[object Array]';
    }

    function isObject(v) {
        return v !== null && typeof v === 'object' && !isArray(v);
    }

    function pad2(n) {
        return (n < 10 ? '0' : '') + n;
    }

    function parse(str) {
        var o;
        if (!str) {
            return {};
        }
        try {
            o = JSON.parse(str);
        } catch (e) {
            return {};
        }
        return isObject(o) ? o : {};
    }

    function serialize(obj) {
        return JSON.stringify(obj);
    }

    function normDate(v) {
        return (v === undefined || v === null || v === '') ? null : String(v);
    }

    function updateEntry(cfg, identityId, values) {
        var out = {};
        var old = null;
        var entry = {};
        var k;
        var changed;
        for (k in cfg) {
            if (Object.prototype.hasOwnProperty.call(cfg, k)) {
                out[k] = cfg[k];
            }
        }
        if (isObject(out[identityId])) {
            old = out[identityId];
            for (k in old) {
                if (Object.prototype.hasOwnProperty.call(old, k)) {
                    entry[k] = old[k];
                }
            }
        }
        entry.addresses = values.addresses || [];
        entry.enabled = !!values.enabled;
        entry.text = values.text || '';
        entry.from = normDate(values.from);
        entry.until = normDate(values.until);
        if (!old) {
            entry.rev = 1;
        } else {
            changed = !!old.enabled !== entry.enabled ||
                (old.text || '') !== entry.text ||
                normDate(old.from) !== entry.from ||
                normDate(old.until) !== entry.until;
            entry.rev = (typeof old.rev === 'number' ? old.rev : 0) + (changed ? 1 : 0);
            if (entry.rev < 1) {
                entry.rev = 1;
            }
        }
        out[identityId] = entry;
        return out;
    }

    function removeMissing(cfg, existingIdentityIds) {
        var out = {};
        var keep = {};
        var i;
        var k;
        for (i = 0; i < existingIdentityIds.length; i++) {
            keep[existingIdentityIds[i]] = true;
        }
        for (k in cfg) {
            if (Object.prototype.hasOwnProperty.call(cfg, k) &&
                Object.prototype.hasOwnProperty.call(keep, k)) {
                out[k] = cfg[k];
            }
        }
        return out;
    }

    /*
     * An identity's addresses: its From address, plus its "when sent to"
     * addresses only while that option is on (zimbraPrefWhenSentToEnabled;
     * true or "TRUE"). Zimbra ignores the list while the option is off, and
     * counting it would give two personas the same address.
     */
    function identityAddresses(fromAddress, whenSentToList, whenSentToEnabled) {
        var on = whenSentToEnabled === true ||
            String(firstOf(whenSentToEnabled)).toUpperCase() === 'TRUE';
        var all = [fromAddress].concat(on ? (whenSentToList || []) : []);
        var seen = {};
        var out = [];
        var i;
        var a;
        for (i = 0; i < all.length; i++) {
            a = all[i];
            if (a === undefined || a === null) {
                continue;
            }
            a = String(a).replace(/^\s+|\s+$/g, '').toLowerCase();
            if (a !== '' && !Object.prototype.hasOwnProperty.call(seen, a)) {
                seen[a] = true;
                out.push(a);
            }
        }
        return out;
    }

    /* Milliseconds since epoch for an ISO string with offset, or NaN. */
    function isoToMillis(iso) {
        var m = ISO_RE.exec(String(iso || ''));
        var ms;
        var sign;
        var digits;
        if (!m) {
            return NaN;
        }
        ms = Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4], +m[5], m[6] ? +m[6] : 0);
        if (m[7] && m[7] !== 'Z') {
            sign = m[7].charAt(0) === '-' ? -1 : 1;
            digits = m[7].replace(/[^0-9]/g, '');
            ms -= sign * (+digits.substring(0, 2) * 60 + +digits.substring(2, 4)) * 60000;
        }
        return ms;
    }

    function validate(entry) {
        var errors = [];
        var from;
        var until;
        if (entry.enabled && !(entry.text && /\S/.test(entry.text))) {
            errors.push('textRequired');
        }
        if (entry.from && entry.until) {
            from = isoToMillis(entry.from);
            until = isoToMillis(entry.until);
            if (until < from) {
                errors.push('untilBeforeFrom');
            }
        }
        return errors;
    }

    /* Wall-clock fields of an instant in the given time zone. */
    function zonedParts(ms, tzId) {
        var fmt = new Intl.DateTimeFormat('en-US', {
            timeZone: tzId,
            hour12: false,
            year: 'numeric',
            month: '2-digit',
            day: '2-digit',
            hour: '2-digit',
            minute: '2-digit',
            second: '2-digit'
        });
        var parts = fmt.formatToParts(new Date(ms));
        var p = {};
        var i;
        for (i = 0; i < parts.length; i++) {
            p[parts[i].type] = parseInt(parts[i].value, 10);
        }
        if (p.hour === 24) {
            p.hour = 0;
        }
        return p;
    }

    /* Offset of the zone from UTC at the given instant, in minutes. */
    function offsetMinutes(ms, tzId) {
        var p = zonedParts(ms, tzId);
        var asUtc = Date.UTC(p.year, p.month - 1, p.day, p.hour, p.minute, p.second);
        return Math.round((asUtc - Math.floor(ms / 1000) * 1000) / 60000);
    }

    function formatOffset(minutes) {
        var abs = minutes < 0 ? -minutes : minutes;
        return (minutes < 0 ? '-' : '+') + pad2(Math.floor(abs / 60)) + ':' + pad2(abs % 60);
    }

    function zonedToIso(dateStr, timeStr, tzId) {
        var d = /^(\d{4})-(\d\d)-(\d\d)$/.exec(dateStr || '');
        var t = /^(\d\d):(\d\d)/.exec(timeStr || '');
        var guess;
        var off;
        if (!d) {
            return '';
        }
        guess = Date.UTC(+d[1], +d[2] - 1, +d[3], t ? +t[1] : 0, t ? +t[2] : 0, 0);
        off = offsetMinutes(guess, tzId);
        off = offsetMinutes(guess - off * 60000, tzId);
        return d[1] + '-' + d[2] + '-' + d[3] + 'T' + pad2(t ? +t[1] : 0) + ':' +
            pad2(t ? +t[2] : 0) + ':00' + formatOffset(off);
    }

    function isoToZoned(iso, tzId) {
        var ms = isoToMillis(iso);
        var p;
        if (isNaN(ms)) {
            return { date: '', time: '' };
        }
        p = zonedParts(ms, tzId);
        return {
            date: p.year + '-' + pad2(p.month) + '-' + pad2(p.day),
            time: pad2(p.hour) + ':' + pad2(p.minute)
        };
    }

    /*
     * Form fields of a stored entry, in the given time zone:
     * {enabled, text, fromDate, fromTime, untilDate, untilTime}.
     */
    function fieldsFromEntry(entry, tzId) {
        var e = isObject(entry) ? entry : {};
        var from = e.from ? isoToZoned(e.from, tzId) : { date: '', time: '' };
        var until = e.until ? isoToZoned(e.until, tzId) : { date: '', time: '' };
        return {
            enabled: !!e.enabled,
            text: e.text || '',
            fromDate: from.date,
            fromTime: from.time,
            untilDate: until.date,
            untilTime: until.time
        };
    }

    /*
     * Entry values (for validate and updateEntry) from the edited form fields.
     * orig are the fields as loaded from stored; a date+time pair that is
     * unchanged keeps the stored string, so another client's offset survives.
     * An until date without a time lasts until 23:59.
     */
    function entryFromFields(fields, orig, stored, addresses, tzId) {
        var s = isObject(stored) ? stored : {};
        var o = orig || {};
        var from;
        var until;
        if (fields.fromDate === o.fromDate && fields.fromTime === o.fromTime) {
            from = s.from || null;
        } else {
            from = zonedToIso(fields.fromDate, fields.fromTime, tzId);
        }
        if (fields.untilDate === o.untilDate && fields.untilTime === o.untilTime) {
            until = s.until || null;
        } else {
            until = zonedToIso(fields.untilDate, fields.untilTime || '23:59', tzId);
        }
        return {
            addresses: addresses || [],
            enabled: !!fields.enabled,
            text: fields.text || '',
            from: from,
            until: until
        };
    }

    function asList(v) {
        if (v === undefined || v === null || v === '') {
            return [];
        }
        return isArray(v) ? v : [v];
    }

    function firstOf(v) {
        return isArray(v) ? v[0] : v;
    }

    /* The stored config from a GetInfoResponse (JSON, section props). */
    function infoConfig(info) {
        var props = asList(info && info.props && info.props.prop);
        var i;
        for (i = 0; i < props.length; i++) {
            if (props[i] && props[i].zimlet === ZIMLET && props[i].name === PROP) {
                return parse(props[i]._content);
            }
        }
        return {};
    }

    /*
     * The identities from a GetInfoResponse (JSON, section idents) except the
     * default one, as [{id, addresses}].
     */
    function infoIdentities(info) {
        var idents = asList(info && info.identities && info.identities.identity);
        var out = [];
        var i;
        var a;
        for (i = 0; i < idents.length; i++) {
            if (!idents[i] || !idents[i].id || idents[i].name === 'DEFAULT') {
                continue;
            }
            a = idents[i]._attrs || {};
            out.push({
                id: idents[i].id,
                addresses: identityAddresses(firstOf(a.zimbraPrefFromAddress),
                    asList(a.zimbraPrefWhenSentToAddresses), a.zimbraPrefWhenSentToEnabled)
            });
        }
        return out;
    }

    /*
     * New config to save, built on the config and identities read right
     * before saving (fresh, identities as from infoIdentities) so that changes
     * made meanwhile in the other UI or another tab survive. Only the edited
     * rows ([{id, values}], values as from entryFromFields, rows the user
     * changed in this session) are applied, with the current addresses of
     * their identity. Entries of identities that no longer exist are dropped,
     * as are edits of such identities; all other entries stay as stored. An
     * edited row without an entry is written only if it has a value set.
     */
    function mergeConfig(fresh, identities, edits) {
        var addrs = {};
        var ids = [];
        var cfg;
        var i;
        var id;
        var v;
        var k;
        var values;
        for (i = 0; i < identities.length; i++) {
            ids.push(identities[i].id);
            addrs[identities[i].id] = identities[i].addresses || [];
        }
        cfg = removeMissing(isObject(fresh) ? fresh : {}, ids);
        for (i = 0; i < edits.length; i++) {
            id = edits[i].id;
            v = edits[i].values;
            if (!Object.prototype.hasOwnProperty.call(addrs, id)) {
                continue;
            }
            if (cfg[id] || v.enabled || /\S/.test(v.text || '') || v.from || v.until) {
                values = {};
                for (k in v) {
                    if (Object.prototype.hasOwnProperty.call(v, k)) {
                        values[k] = v[k];
                    }
                }
                values.addresses = addrs[id];
                cfg = updateEntry(cfg, id, values);
            }
        }
        return cfg;
    }

    return {
        ZIMLET: ZIMLET,
        PROP: PROP,
        parse: parse,
        serialize: serialize,
        updateEntry: updateEntry,
        removeMissing: removeMissing,
        identityAddresses: identityAddresses,
        validate: validate,
        zonedToIso: zonedToIso,
        isoToZoned: isoToZoned,
        fieldsFromEntry: fieldsFromEntry,
        entryFromFields: entryFromFields,
        infoConfig: infoConfig,
        infoIdentities: infoIdentities,
        mergeConfig: mergeConfig
    };
}());

if (typeof module !== 'undefined' && module.exports) {
    module.exports = PersonaOooConfig;
}

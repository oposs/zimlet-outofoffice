/*
 * Modern UI zimlet: out-of-office replies per persona.
 *
 * Adds "Persona Out of Office" to the "Settings and more" (gear) menu. It
 * opens a dialog listing the account's personas (all identities except the
 * default one and those of external accounts) with the same fields as the
 * Classic zimlet. The settings are stored as JSON in the user property
 * "config" of zimlet "ch_oetiker_ooo_persona" (format and helpers in
 * personaooo-config.js, which build.sh puts in front of this file), so both
 * zimlets edit the same data. The server extension reads that property.
 *
 * Plain ES5 calling the client's global zimlet(): the 10.1.21 Modern client
 * runs `new fn(context)`, so fn must be an ordinary function.
 */
zimlet(function (context) {
    var C = PersonaOooConfig;
    var h = context.shims.preact.createElement;
    var hooks = context.shims['preact/hooks'];
    var components = context.shims['@zimbra-client/components'];
    var ModalDialog = components.ModalDialog;
    var ActionMenuItem = components.ActionMenuItem;
    var MODAL_ID = 'oetikerch-zimlet-ooo-persona';
    var FIELDS = ['enabled', 'text', 'fromDate', 'fromTime', 'untilDate', 'untilTime'];

    /* Same texts as the Classic zimlet's .properties files, plus loadFailed. */
    var STRINGS = {
        en: {
            sectionTitle: 'Persona Out of Office',
            intro: 'Mail sent to a persona\'s address is answered with that persona\'s text, from that persona\'s address. Mail to your primary address is handled by the normal Out of Office reply.',
            vacationHint: 'Your normal Out of Office reply is on. A sender who gets a persona reply gets no normal reply for the same message, nor for the next ones within the reply interval.',
            noPersonas: 'You have no personas. Add one under Accounts first.',
            timeZoneNote: 'Dates and times are in your time zone ({0}). Leave them empty for no limit. A start without a time begins at 00:00, an end without a time lasts until 23:59.',
            addressesLabel: 'Answers mail to:',
            enabledLabel: 'Send an automatic reply',
            textLabel: 'Reply text:',
            fromLabel: 'From:',
            untilLabel: 'Until:',
            errorTextRequired: 'Enter a reply text, or turn the reply off.',
            errorUntilBeforeFrom: 'The end lies before the start.',
            errorsBlockSave: 'Persona Out of Office: please correct the marked entries.',
            saveFailed: 'Persona Out of Office: your persona settings were NOT saved. Please try again.',
            loadFailed: 'Persona Out of Office: your persona settings could not be loaded. Please try again later.'
        },
        de: {
            sectionTitle: 'Abwesenheit pro Persona',
            intro: 'E-Mails an die Adresse einer Persona werden mit deren Text und von deren Adresse beantwortet. E-Mails an Ihre Hauptadresse beantwortet die normale Abwesenheitsnotiz.',
            vacationHint: 'Ihre normale Abwesenheitsnotiz ist eingeschaltet. Wer eine Persona-Antwort erhält, bekommt dafür keine normale Antwort, auch nicht auf weitere Nachrichten innerhalb des Antwortintervalls.',
            noPersonas: 'Sie haben keine Personas. Legen Sie zuerst unter Konten eine an.',
            timeZoneNote: 'Datum und Uhrzeit gelten in Ihrer Zeitzone ({0}). Leer lassen für keine Begrenzung. Ein Beginn ohne Uhrzeit gilt ab 00:00, ein Ende ohne Uhrzeit bis 23:59.',
            addressesLabel: 'Beantwortet E-Mails an:',
            enabledLabel: 'Automatische Antwort senden',
            textLabel: 'Antworttext:',
            fromLabel: 'Von:',
            untilLabel: 'Bis:',
            errorTextRequired: 'Geben Sie einen Antworttext ein oder schalten Sie die Antwort aus.',
            errorUntilBeforeFrom: 'Das Ende liegt vor dem Beginn.',
            errorsBlockSave: 'Abwesenheit pro Persona: Bitte korrigieren Sie die markierten Einträge.',
            saveFailed: 'Abwesenheit pro Persona: Ihre Persona-Einstellungen wurden NICHT gespeichert. Bitte versuchen Sie es erneut.',
            loadFailed: 'Abwesenheit pro Persona: Ihre Persona-Einstellungen konnten nicht geladen werden. Bitte versuchen Sie es später erneut.'
        }
    };

    var CSS = [
        '.PersonaOoo-dialog.PersonaOoo-dialog { width: 46em; max-width: 95vw; height: calc(100vh - 80px); max-height: 56em; }',
        '.PersonaOoo-dialog .PersonaOoo-content { max-width: none; }',
        '.PersonaOoo-content p { margin: 0 0 var(--spacing-sm, 8px); }',
        '.PersonaOoo-hint { padding: 6px 8px; border: 1px solid #d9b300; background: #fff6cc; color: #333; }',
        '.PersonaOoo-persona { margin-top: var(--spacing-md, 16px); }',
        '.PersonaOoo-persona h3 { margin: 0 0 var(--spacing-sm, 8px); font-size: 1.05em; }',
        '.PersonaOoo-banner { position: sticky; top: 0; z-index: 1; padding: 6px 8px; margin: 0 0 var(--spacing-sm, 8px);',
        '  border: 1px solid #c00000; background: #fde8e8; color: #c00000; }',
        '.PersonaOoo-row { display: flex; align-items: center; margin: 4px 0; }',
        '.PersonaOoo-row-top { align-items: flex-start; }',
        '.PersonaOoo-label { flex: 0 0 11em; }',
        '.PersonaOoo-field { flex: 1 1 auto; min-width: 0; }',
        '.PersonaOoo-field textarea { width: 100%; box-sizing: border-box; font: inherit; }',
        '.PersonaOoo-field input[type=date], .PersonaOoo-field input[type=time] { margin-right: 6px; font: inherit; }',
        '.PersonaOoo-error { color: #c00000; }',
        '.PersonaOoo-footer { margin-top: var(--spacing-md, 16px); color: var(--gray-500, #888); font-size: 0.9em; }',
        '.PersonaOoo-icon { width: 16px; height: 16px; flex: none; }'
    ].join('\n');

    function extend(target, src) {
        var k;
        for (k in src) {
            if (Object.prototype.hasOwnProperty.call(src, k)) {
                target[k] = src[k];
            }
        }
        return target;
    }

    /* UI locale from <html lang> of the client page (the zimlet runs in a frame). */
    function uiLang() {
        var lang = '';
        try {
            lang = window.top.document.documentElement.lang || '';
        } catch (e) {
            lang = '';
        }
        if (!lang) {
            lang = document.documentElement.lang || '';
        }
        return lang.toLowerCase().substring(0, 2) === 'de' ? 'de' : 'en';
    }

    var S = STRINGS[uiLang()];

    function format(str, args) {
        return str.replace(/\{(\d+)\}/g, function (m, i) {
            return args[+i] !== undefined ? String(args[+i]) : m;
        });
    }

    function asList(v) {
        if (v === undefined || v === null || v === '') {
            return [];
        }
        return Object.prototype.toString.call(v) === '[object Array]' ? v : [v];
    }

    function attr(obj, name) {
        var v = obj && obj._attrs ? obj._attrs[name] : undefined;
        return Object.prototype.toString.call(v) === '[object Array]' ? v[0] : v;
    }

    /* Time zone id usable with Intl, or undefined (browser zone) if unknown. */
    function safeTz(tzId) {
        if (!tzId) {
            return undefined;
        }
        try {
            return new Intl.DateTimeFormat('en-US', { timeZone: tzId }) ? tzId : undefined;
        } catch (e) {
            return undefined;
        }
    }

    /*
     * Ids of the data sources (external accounts) in GetInfo's dsrcs section.
     * Classic gives each data source a pseudo-identity with the data source's
     * id and isFromDataSource set (ZmDataSource.reset); such ids are excluded.
     */
    function dataSourceIds(dataSources) {
        var ids = {};
        var k;
        var list;
        var i;
        if (!dataSources) {
            return ids;
        }
        for (k in dataSources) {
            if (Object.prototype.hasOwnProperty.call(dataSources, k)) {
                list = asList(dataSources[k]);
                for (i = 0; i < list.length; i++) {
                    if (list[i] && list[i].id) {
                        ids[list[i].id] = true;
                    }
                }
            }
        }
        return ids;
    }

    /*
     * All identities except the default one and those of data sources, sorted
     * by name as Classic sorts them (ZmIdentityCollection._comparator).
     */
    function personasFromInfo(info) {
        var idents = asList(info.identities && info.identities.identity);
        var dsIds = dataSourceIds(info.dataSources);
        var out = [];
        var i;
        var id;
        for (i = 0; i < idents.length; i++) {
            id = idents[i];
            if (!id || id.name === 'DEFAULT' || Object.prototype.hasOwnProperty.call(dsIds, id.id)) {
                continue;
            }
            out.push({
                id: id.id,
                name: attr(id, 'zimbraPrefIdentityName') || id.name || '',
                from: attr(id, 'zimbraPrefFromAddress') || '',
                addresses: C.identityAddresses(attr(id, 'zimbraPrefFromAddress'),
                    asList(id._attrs && id._attrs.zimbraPrefWhenSentToAddresses),
                    attr(id, 'zimbraPrefWhenSentToEnabled'))
            });
        }
        out.sort(function (a, b) {
            return a.name === b.name ? 0 : (a.name < b.name ? -1 : 1);
        });
        return out;
    }

    /* Everything the dialog needs from a GetInfoResponse. */
    function modelFromInfo(info) {
        var tzName = attr(info.prefs, 'zimbraPrefTimeZoneId') || '';
        var tz = safeTz(tzName);
        var stored = C.infoConfig(info);
        var personas = personasFromInfo(info);
        var fields = {};
        var i;
        for (i = 0; i < personas.length; i++) {
            fields[personas[i].id] = C.fieldsFromEntry(stored[personas[i].id], tz);
        }
        return {
            tzName: tzName,
            tz: tz,
            vacationOn: String(attr(info.prefs, 'zimbraPrefOutOfOfficeReplyEnabled') || '').toUpperCase() === 'TRUE',
            stored: stored,
            personas: personas,
            orig: fields,
            fields: fields
        };
    }

    function rowChanged(f, o) {
        var i;
        for (i = 0; i < FIELDS.length; i++) {
            if (f[FIELDS[i]] !== o[FIELDS[i]]) {
                return true;
            }
        }
        return false;
    }

    function isDirty(model) {
        var i;
        var id;
        for (i = 0; i < model.personas.length; i++) {
            id = model.personas[i].id;
            if (rowChanged(model.fields[id], model.orig[id])) {
                return true;
            }
        }
        return false;
    }

    /* Entry values from the fields (rules in PersonaOooConfig.entryFromFields). */
    function rowValues(model, persona) {
        return C.entryFromFields(model.fields[persona.id], model.orig[persona.id],
            model.stored[persona.id], persona.addresses, model.tz);
    }

    /*
     * New config (rules in PersonaOooConfig.mergeConfig): the rows changed in
     * this dialog applied on top of the config and identities in fresh, a
     * GetInfoResponse read right before saving.
     */
    function buildConfig(model, fresh) {
        var edits = [];
        var i;
        var p;
        for (i = 0; i < model.personas.length; i++) {
            p = model.personas[i];
            if (rowChanged(model.fields[p.id], model.orig[p.id])) {
                edits.push({ id: p.id, values: rowValues(model, p) });
            }
        }
        return C.mergeConfig(C.infoConfig(fresh), C.infoIdentities(fresh), edits);
    }

    /* Validation messages per persona id; empty object if all are valid. */
    function validateAll(model) {
        var errors = {};
        var i;
        var j;
        var p;
        var keys;
        var msgs;
        for (i = 0; i < model.personas.length; i++) {
            p = model.personas[i];
            keys = C.validate(rowValues(model, p));
            if (keys.length) {
                msgs = [];
                for (j = 0; j < keys.length; j++) {
                    msgs.push(keys[j] === 'textRequired' ? S.errorTextRequired : S.errorUntilBeforeFrom);
                }
                errors[p.id] = msgs;
            }
        }
        return errors;
    }

    function hasKeys(o) {
        var k;
        for (k in o) {
            if (Object.prototype.hasOwnProperty.call(o, k)) {
                return true;
            }
        }
        return false;
    }

    function request(name, body) {
        return context.zimbraBatchClient.jsonRequest({
            name: name,
            namespace: 'urn:zimbraAccount',
            body: body,
            singleRequest: true
        });
    }

    /* Modern UI 5.0.0 (Zimbra 10.1.23) moved zimletRedux from the zimlet context to
     * context.store; reading the old path there throws "Cannot read properties of
     * undefined (reading 'actions')" and the dialog never opens. 10.1.21 has only the
     * old path. */
    function modalActions() {
        return (context.store.zimletRedux || context.zimletRedux).actions.zimlets;
    }

    function closeDialog() {
        context.store.dispatch(modalActions().addModal({ id: MODAL_ID }));
    }

    function openDialog() {
        context.store.dispatch(modalActions().addModal({
            id: MODAL_ID,
            modal: h(PersonaDialog, null)
        }));
    }

    function PersonaRow(props) {
        var p = props.persona;
        var f = props.fields;
        var pre = 'personaooo-' + props.index + '-';
        var errors = props.errors || [];
        var errorLines = [];
        var i;

        function change(field, isCheckbox) {
            return function (ev) {
                props.onChange(p.id, field, isCheckbox ? !!ev.target.checked : ev.target.value);
            };
        }

        for (i = 0; i < errors.length; i++) {
            errorLines.push(h('div', { key: i }, errors[i]));
        }

        return h('div', { class: 'PersonaOoo-persona' },
            h('h3', null, p.name + (p.from ? ' <' + p.from + '>' : '')),
            h('div', { class: 'PersonaOoo-row' },
                h('div', { class: 'PersonaOoo-label' }, S.addressesLabel),
                h('div', { class: 'PersonaOoo-field' }, p.addresses.join(', '))),
            h('div', { class: 'PersonaOoo-row' },
                h('div', { class: 'PersonaOoo-label' }),
                h('div', { class: 'PersonaOoo-field' },
                    h('input', { type: 'checkbox', id: pre + 'enabled', checked: f.enabled,
                        onChange: change('enabled', true) }),
                    ' ',
                    h('label', { for: pre + 'enabled' }, S.enabledLabel))),
            h('div', { class: 'PersonaOoo-row PersonaOoo-row-top' },
                h('label', { class: 'PersonaOoo-label', for: pre + 'text' }, S.textLabel),
                h('div', { class: 'PersonaOoo-field' },
                    h('textarea', { id: pre + 'text', rows: 6, value: f.text, onInput: change('text') }))),
            h('div', { class: 'PersonaOoo-row' },
                h('label', { class: 'PersonaOoo-label', for: pre + 'fromDate' }, S.fromLabel),
                h('div', { class: 'PersonaOoo-field' },
                    h('input', { type: 'date', id: pre + 'fromDate', value: f.fromDate, onInput: change('fromDate') }),
                    h('input', { type: 'time', id: pre + 'fromTime', value: f.fromTime, onInput: change('fromTime') }))),
            h('div', { class: 'PersonaOoo-row' },
                h('label', { class: 'PersonaOoo-label', for: pre + 'untilDate' }, S.untilLabel),
                h('div', { class: 'PersonaOoo-field' },
                    h('input', { type: 'date', id: pre + 'untilDate', value: f.untilDate, onInput: change('untilDate') }),
                    h('input', { type: 'time', id: pre + 'untilTime', value: f.untilTime, onInput: change('untilTime') }))),
            h('div', { class: 'PersonaOoo-row' },
                h('div', { class: 'PersonaOoo-label' }),
                h('div', { class: 'PersonaOoo-field PersonaOoo-error', role: 'alert' }, errorLines)));
    }

    /*
     * The dialog. state.phase: loading | ready | loadFailed. A failed save
     * keeps the dialog open with the edited fields, so Save can be retried.
     */
    function PersonaDialog() {
        var st = hooks.useState({ phase: 'loading', model: null, errors: {}, banner: null, saving: false });
        var state = st[0];
        var setState = st[1];

        function patch(p) {
            setState(function (prev) {
                return extend(extend({}, prev), p);
            });
        }

        hooks.useEffect(function () {
            request('GetInfo', { sections: 'idents,props,prefs,dsrcs' }).then(function (info) {
                patch({ phase: 'ready', model: modelFromInfo(info || {}) });
            }, function (err) {
                if (window.console) {
                    window.console.warn('personaooo: GetInfo failed', err);
                }
                patch({ phase: 'loadFailed', banner: 'loadFailed' });
            });
        }, []);

        function onChange(id, field, value) {
            setState(function (prev) {
                var model = extend({}, prev.model);
                model.fields = extend({}, model.fields);
                model.fields[id] = extend({}, model.fields[id]);
                model.fields[id][field] = value;
                return extend(extend({}, prev), { model: model });
            });
        }

        function save() {
            var model = state.model;
            var errors;
            var json;
            if (state.phase !== 'ready' || state.saving) {
                return;
            }
            if (!isDirty(model)) {
                closeDialog();
                return;
            }
            errors = validateAll(model);
            if (hasKeys(errors)) {
                patch({ errors: errors, banner: 'errorsBlockSave' });
                return;
            }
            patch({ errors: {}, banner: null, saving: true });
            /* Re-read right before writing, so changes made meanwhile elsewhere survive. */
            request('GetInfo', { sections: 'idents,props' }).then(function (fresh) {
                if (!fresh || !fresh.identities) {
                    /* Every account has an identity; without any, the read failed. */
                    throw new Error('GetInfo returned no identities');
                }
                json = C.serialize(buildConfig(model, fresh));
                return request('ModifyProperties', {
                    prop: [{ zimlet: C.ZIMLET, name: C.PROP, _content: json }]
                });
            }).then(function () {
                closeDialog();
            }, function (err) {
                if (window.console) {
                    window.console.warn('personaooo: save failed', err);
                }
                patch({ saving: false, banner: 'saveFailed' });
            });
        }

        var model = state.model;
        var body = [];
        var i;
        var p;
        /* Own banner instead of ModalDialog's error prop, which the scrolling content covers. */
        if (state.banner) {
            body.push(h('div', { key: 'banner', class: 'PersonaOoo-banner', role: 'alert' }, S[state.banner]));
        }
        body.push(h('p', { key: 'intro' }, S.intro));
        if (model) {
            if (model.vacationOn) {
                body.push(h('p', { key: 'hint', class: 'PersonaOoo-hint' }, S.vacationHint));
            }
            if (!model.personas.length) {
                body.push(h('p', { key: 'none' }, S.noPersonas));
            } else {
                body.push(h('p', { key: 'tz' }, format(S.timeZoneNote, [model.tzName])));
            }
            for (i = 0; i < model.personas.length; i++) {
                p = model.personas[i];
                body.push(h(PersonaRow, {
                    key: p.id,
                    index: i,
                    persona: p,
                    fields: model.fields[p.id],
                    errors: state.errors[p.id],
                    onChange: onChange
                }));
            }
        }
        body.push(Footer());

        return h(ModalDialog, {
            title: S.sectionTitle,
            actionLabel: 'buttons.save',
            onAction: save,
            onClose: closeDialog,
            pending: state.phase === 'loading' || state.saving,
            disablePrimary: state.phase !== 'ready',
            scrollable: true,
            'class': 'PersonaOoo-dialog',
            contentClass: 'PersonaOoo-content'
        }, body);
    }

    /* PERSONAOOO_VERSION comes from build.sh, which copies it from the zimlet XML. */
    function Footer() {
        var version = typeof PERSONAOOO_VERSION === 'string' ? PERSONAOOO_VERSION : '';
        return h('p', { key: 'footer', class: 'PersonaOoo-footer' },
            'personaooo' + (version ? ' ' + version : '') + ' \u00b7 made by ',
            h('a', { href: 'https://www.oetiker.ch', target: '_blank', rel: 'noopener noreferrer', title: 'Oetiker+Partner AG' },
                'OP'));
    }

    /*
     * Suitcase icon for the gear menu, drawn like the client's own menu icons
     * (24px grid, 1.5px stroke, round caps, currentColor). Passed to
     * ActionMenuItem as a component, not as an element: Modern UI 5.0.0
     * (Zimbra 10.1.23) renders the icon with createElement(icon), and an
     * element there fails with "createElementNS ... '[object Object]'", which
     * dropped the whole gear menu entry.
     */
    function SuitcaseIcon() {
        return h('svg', {
            xmlns: 'http://www.w3.org/2000/svg',
            viewBox: '0 0 24 24',
            width: 24,
            height: 24,
            fill: 'none',
            stroke: 'currentColor',
            'stroke-width': 1.5,
            'stroke-linecap': 'round',
            'stroke-linejoin': 'round',
            'aria-hidden': 'true',
            'class': 'PersonaOoo-icon'
        },
            h('rect', { x: 3, y: 8, width: 18, height: 12, rx: 2 }),
            h('path', { d: 'M9 8V6a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v2' }),
            h('path', { d: 'M8 8v12M16 8v12' }));
    }

    function GearMenuItem() {
        return h(ActionMenuItem, { onClick: openDialog, icon: SuitcaseIcon }, S.sectionTitle);
    }

    return {
        init: function () {
            context.styles.set(CSS);
            context.plugins.register('slot::gear-menu', GearMenuItem);
        }
    };
});

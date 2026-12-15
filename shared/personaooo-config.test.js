'use strict';
const test = require('node:test');
const assert = require('node:assert');
const C = require('./personaooo-config.js');

test('constants', () => {
  assert.strictEqual(C.ZIMLET, 'ch_oetiker_ooo_persona');
  assert.strictEqual(C.PROP, 'config');
});

test('parse/serialize round trip', () => {
  const cfg = { a: { addresses: ['x@y.z'], enabled: true, text: 't', from: null, until: null, rev: 1 } };
  assert.deepStrictEqual(C.parse(C.serialize(cfg)), cfg);
});

test('parse invalid input yields empty object', () => {
  assert.deepStrictEqual(C.parse('not json'), {});
  assert.deepStrictEqual(C.parse(''), {});
  assert.deepStrictEqual(C.parse(undefined), {});
  assert.deepStrictEqual(C.parse('[1]'), {});
  assert.deepStrictEqual(C.parse('"s"'), {});
});

const base = { addresses: ['a@b.c'], enabled: true, text: 'away', from: '2026-12-20T00:00:00+01:00', until: null };

test('new entry gets rev 1', () => {
  const cfg = C.updateEntry({}, 'id1', base);
  assert.strictEqual(cfg.id1.rev, 1);
  assert.strictEqual(cfg.id1.text, 'away');
});

test('unknown fields survive updateEntry', () => {
  const cfg = { id1: { addresses: [], enabled: false, text: 'x', from: null, until: null, rev: 3, future: 'keep' } };
  const out = C.updateEntry(cfg, 'id1', base);
  assert.strictEqual(out.id1.future, 'keep');
});

test('rev unchanged when nothing changes', () => {
  const once = C.updateEntry({}, 'id1', base);
  const twice = C.updateEntry(once, 'id1', base);
  assert.strictEqual(twice.id1.rev, 1);
});

test('rev unchanged when only addresses change', () => {
  const once = C.updateEntry({}, 'id1', base);
  const twice = C.updateEntry(once, 'id1', Object.assign({}, base, { addresses: ['q@r.s'] }));
  assert.strictEqual(twice.id1.rev, 1);
  assert.deepStrictEqual(twice.id1.addresses, ['q@r.s']);
});

test('rev increments on text, enabled, from, until change', () => {
  let cfg = C.updateEntry({}, 'id1', base);
  cfg = C.updateEntry(cfg, 'id1', Object.assign({}, base, { text: 'other' }));
  assert.strictEqual(cfg.id1.rev, 2);
  cfg = C.updateEntry(cfg, 'id1', Object.assign({}, base, { text: 'other', enabled: false }));
  assert.strictEqual(cfg.id1.rev, 3);
  cfg = C.updateEntry(cfg, 'id1', Object.assign({}, base, { text: 'other', enabled: false, until: '2026-12-31T00:00:00+01:00' }));
  assert.strictEqual(cfg.id1.rev, 4);
  cfg = C.updateEntry(cfg, 'id1', Object.assign({}, base, { text: 'other', enabled: false, until: '2026-12-31T00:00:00+01:00', from: null }));
  assert.strictEqual(cfg.id1.rev, 5);
});

test('empty from/until are stored as null (Java parser rejects empty strings)', () => {
  const cfg = C.updateEntry({}, 'id1', Object.assign({}, base, { from: '', until: undefined }));
  assert.strictEqual(cfg.id1.from, null);
  assert.strictEqual(cfg.id1.until, null);
});

test('updateEntry does not mutate its input', () => {
  const cfg = {};
  C.updateEntry(cfg, 'id1', base);
  assert.deepStrictEqual(cfg, {});
});

test('removeMissing', () => {
  const cfg = { a: { rev: 1 }, b: { rev: 1 }, c: { rev: 1 } };
  assert.deepStrictEqual(Object.keys(C.removeMissing(cfg, ['a', 'c'])), ['a', 'c']);
});

test('identityAddresses lower-cases and de-duplicates', () => {
  assert.deepStrictEqual(
    C.identityAddresses('Me@Example.COM', ['me@example.com', ' Other@x.org ', '', 'other@x.org'], true),
    ['me@example.com', 'other@x.org']);
  assert.deepStrictEqual(C.identityAddresses('a@b.c', null, true), ['a@b.c']);
});

test('identityAddresses ignores the when-sent-to list while that option is off', () => {
  assert.deepStrictEqual(C.identityAddresses('a@b.c', ['d@b.c'], false), ['a@b.c']);
  assert.deepStrictEqual(C.identityAddresses('a@b.c', ['d@b.c'], 'FALSE'), ['a@b.c']);
  assert.deepStrictEqual(C.identityAddresses('a@b.c', ['d@b.c']), ['a@b.c']);
  assert.deepStrictEqual(C.identityAddresses('a@b.c', ['d@b.c'], 'TRUE'), ['a@b.c', 'd@b.c']);
  assert.deepStrictEqual(C.identityAddresses('a@b.c', ['d@b.c'], ['TRUE']), ['a@b.c', 'd@b.c']);
});

test('validate', () => {
  assert.deepStrictEqual(C.validate({ enabled: true, text: '  ' }), ['textRequired']);
  assert.deepStrictEqual(C.validate({ enabled: false, text: '' }), []);
  assert.deepStrictEqual(
    C.validate({ enabled: true, text: 'x', from: '2026-12-20T00:00:00+01:00', until: '2026-12-19T00:00:00+01:00' }),
    ['untilBeforeFrom']);
  assert.deepStrictEqual(
    C.validate({ enabled: true, text: '', from: '2026-12-20T00:00:00+01:00', until: '2026-12-19T00:00:00+01:00' }),
    ['textRequired', 'untilBeforeFrom']);
  assert.deepStrictEqual(C.validate({ enabled: true, text: 'x', from: null, until: '2026-12-19T00:00:00+01:00' }), []);
});

test('zonedToIso winter and summer', () => {
  assert.strictEqual(C.zonedToIso('2026-12-20', '00:00', 'Europe/Zurich'), '2026-12-20T00:00:00+01:00');
  assert.strictEqual(C.zonedToIso('2026-07-01', '23:59', 'Europe/Zurich'), '2026-07-01T23:59:00+02:00');
});

test('zonedToIso other zones and empty date', () => {
  assert.strictEqual(C.zonedToIso('2026-12-20', '08:30', 'America/New_York'), '2026-12-20T08:30:00-05:00');
  assert.strictEqual(C.zonedToIso('2026-12-20', '08:30', 'UTC'), '2026-12-20T08:30:00+00:00');
  assert.strictEqual(C.zonedToIso('', '08:30', 'UTC'), '');
});

test('isoToZoned round trip', () => {
  assert.deepStrictEqual(C.isoToZoned('2026-07-01T23:59:00+02:00', 'Europe/Zurich'), { date: '2026-07-01', time: '23:59' });
  const iso = C.zonedToIso('2026-12-20', '00:00', 'Europe/Zurich');
  assert.deepStrictEqual(C.isoToZoned(iso, 'Europe/Zurich'), { date: '2026-12-20', time: '00:00' });
  assert.deepStrictEqual(C.isoToZoned('2026-12-20T00:00:00+01:00', 'UTC'), { date: '2026-12-19', time: '23:00' });
  assert.deepStrictEqual(C.isoToZoned(null, 'UTC'), { date: '', time: '' });
});

const SALES = { addresses: ['s@x.y'], enabled: true, text: 'away', from: '2026-12-01T00:00:00+01:00', until: '2027-01-31T23:59:00+01:00', rev: 2 };

test('fieldsFromEntry', () => {
  assert.deepStrictEqual(C.fieldsFromEntry(SALES, 'UTC'),
    { enabled: true, text: 'away', fromDate: '2026-11-30', fromTime: '23:00', untilDate: '2027-01-31', untilTime: '22:59' });
  const empty = { enabled: false, text: '', fromDate: '', fromTime: '', untilDate: '', untilTime: '' };
  assert.deepStrictEqual(C.fieldsFromEntry(undefined, 'UTC'), empty);
  assert.deepStrictEqual(C.fieldsFromEntry('junk', 'UTC'), empty);
});

test('entryFromFields keeps stored strings of unchanged dates', () => {
  const orig = C.fieldsFromEntry(SALES, 'UTC');
  const v = C.entryFromFields(Object.assign({}, orig, { text: 'new' }), orig, SALES, ['s@x.y'], 'UTC');
  assert.deepStrictEqual(v, { addresses: ['s@x.y'], enabled: true, text: 'new', from: SALES.from, until: SALES.until });
});

test('entryFromFields converts changed dates; until without time is 23:59', () => {
  const orig = C.fieldsFromEntry(SALES, 'UTC');
  const f = Object.assign({}, orig, { fromTime: '', untilDate: '2027-02-05', untilTime: '' });
  const v = C.entryFromFields(f, orig, SALES, [], 'Europe/Zurich');
  assert.strictEqual(v.from, '2026-11-30T00:00:00+01:00');
  assert.strictEqual(v.until, '2027-02-05T23:59:00+01:00');
});

test('entryFromFields with cleared dates and no stored entry', () => {
  const orig = C.fieldsFromEntry(SALES, 'UTC');
  const f = Object.assign({}, orig, { fromDate: '', fromTime: '', untilDate: '', untilTime: '' });
  const v = C.entryFromFields(f, orig, SALES, [], 'UTC');
  assert.strictEqual(v.from, '');
  assert.strictEqual(v.until, '');
  const blank = C.fieldsFromEntry(null, 'UTC');
  const w = C.entryFromFields(blank, blank, undefined, ['a@b.c'], 'UTC');
  assert.deepStrictEqual(w, { addresses: ['a@b.c'], enabled: false, text: '', from: null, until: null });
});

test('mergeConfig: untouched rows keep the fresh value, edits apply on top', () => {
  // Displayed (stale) state had sales and info disabled; meanwhile the other UI
  // enabled info. This session edits only sales.
  const infoFresh = { addresses: ['i@x.y'], enabled: true, text: 'modern', from: null, until: null, rev: 4 };
  const salesFresh = Object.assign({ extra: 'keep' }, SALES);
  const fresh = { sales: salesFresh, info: infoFresh };
  const ids = [{ id: 'sales', addresses: ['s@x.y'] }, { id: 'info', addresses: ['i@x.y'] }];
  const edit = { id: 'sales', values: { addresses: ['stale@x.y'], enabled: true, text: 'classic', from: null, until: null } };
  const cfg = C.mergeConfig(fresh, ids, [edit]);
  assert.deepStrictEqual(cfg.info, infoFresh);
  assert.strictEqual(cfg.sales.text, 'classic');
  assert.strictEqual(cfg.sales.enabled, true);
  assert.deepStrictEqual(cfg.sales.addresses, ['s@x.y']);
  assert.strictEqual(cfg.sales.rev, SALES.rev + 1);
  assert.strictEqual(cfg.sales.extra, 'keep');
  assert.deepStrictEqual(fresh.sales, Object.assign({ extra: 'keep' }, SALES));
  assert.deepStrictEqual(edit.values.addresses, ['stale@x.y']);
});

test('mergeConfig keeps entries of identities that were not displayed', () => {
  const later = { addresses: ['l@x.y'], enabled: true, text: 'later', from: null, until: null, rev: 1 };
  const cfg = C.mergeConfig({ later: later }, [{ id: 'sales', addresses: [] }, { id: 'later', addresses: ['l@x.y'] }],
    [{ id: 'sales', values: { enabled: true, text: 't', from: null, until: null } }]);
  assert.deepStrictEqual(cfg.later, later);
  assert.strictEqual(cfg.sales.rev, 1);
});

test('mergeConfig drops entries and edits of identities that are gone', () => {
  const cfg = C.mergeConfig({ gone: { enabled: true, text: 'x', rev: 1 }, sales: SALES },
    [{ id: 'sales', addresses: SALES.addresses }],
    [{ id: 'deleted', values: { enabled: true, text: 't', from: null, until: null } }]);
  assert.deepStrictEqual(Object.keys(cfg), ['sales']);
  assert.deepStrictEqual(cfg.sales, SALES);
});

test('mergeConfig writes an edited row without entry only if a value is set', () => {
  const ids = [{ id: 'a', addresses: [] }, { id: 'b', addresses: [] }];
  const blank = { enabled: false, text: ' ', from: null, until: null };
  const cfg = C.mergeConfig({}, ids, [{ id: 'a', values: blank },
    { id: 'b', values: Object.assign({}, blank, { until: '2027-01-01T23:59:00+00:00' }) }]);
  assert.deepStrictEqual(Object.keys(cfg), ['b']);
});

test('mergeConfig with an unchanged row keeps the entry as it is', () => {
  const orig = C.fieldsFromEntry(SALES, 'UTC');
  const v = C.entryFromFields(orig, orig, SALES, SALES.addresses, 'UTC');
  const cfg = C.mergeConfig({ sales: SALES }, [{ id: 'sales', addresses: SALES.addresses }], [{ id: 'sales', values: v }]);
  assert.deepStrictEqual(cfg.sales, SALES);
});

test('infoConfig and infoIdentities read a GetInfoResponse', () => {
  const info = {
    props: { prop: [{ zimlet: 'other', name: 'config', _content: '{"x":1}' },
      { zimlet: 'ch_oetiker_ooo_persona', name: 'config', _content: '{"a":{"rev":2}}' }] },
    identities: { identity: [
      { id: 'def', name: 'DEFAULT', _attrs: { zimbraPrefFromAddress: 'u@x.y' } },
      { id: 'a', name: 'Sales', _attrs: { zimbraPrefFromAddress: 'Sales@x.y',
        zimbraPrefWhenSentToEnabled: 'TRUE',
        zimbraPrefWhenSentToAddresses: ['s2@x.y', 'sales@x.y'] } },
      { id: 'b', name: 'Info', _attrs: { zimbraPrefFromAddress: ['i@x.y'], zimbraPrefWhenSentToEnabled: 'TRUE',
        zimbraPrefWhenSentToAddresses: 'i2@x.y' } },
      { id: 'c', name: 'Club', _attrs: { zimbraPrefFromAddress: 'c@x.y', zimbraPrefWhenSentToEnabled: 'FALSE',
        zimbraPrefWhenSentToAddresses: 'i2@x.y' } }
    ] }
  };
  assert.deepStrictEqual(C.infoConfig(info), { a: { rev: 2 } });
  assert.deepStrictEqual(C.infoIdentities(info), [
    { id: 'a', addresses: ['sales@x.y', 's2@x.y'] },
    { id: 'b', addresses: ['i@x.y', 'i2@x.y'] },
    { id: 'c', addresses: ['c@x.y'] }
  ]);
  assert.deepStrictEqual(C.infoConfig({}), {});
  assert.deepStrictEqual(C.infoIdentities({ identities: { identity: { id: 'c', name: 'C', _attrs: {} } } }),
    [{ id: 'c', addresses: [] }]);
});

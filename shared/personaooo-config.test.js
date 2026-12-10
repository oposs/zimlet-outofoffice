'use strict';
const test = require('node:test');
const assert = require('node:assert');
const C = require('./personaooo-config.js');

test('constants', () => {
  assert.strictEqual(C.ZIMLET, 'ch_oetiker_personaooo');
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
    C.identityAddresses('Me@Example.COM', ['me@example.com', ' Other@x.org ', '', 'other@x.org']),
    ['me@example.com', 'other@x.org']);
  assert.deepStrictEqual(C.identityAddresses('a@b.c', null), ['a@b.c']);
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

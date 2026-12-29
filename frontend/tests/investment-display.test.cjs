const assert = require('node:assert/strict');
const { test } = require('node:test');
const load = require('./investment-display-loader.cjs');
const f = load();
test('exact financial display rounds with fixed unit precision and preserves large decimals', () => {
  assert.equal(f.formatMoney('9007199254740993.125'), '9007199254740993.13');
  assert.equal(f.formatMoney('-2.345'), '-2.35');
  assert.equal(f.formatPrice('10.12345'), '10.1235');
  assert.equal(f.formatNav('1'), '1.0000');
  assert.equal(f.formatDecimal('-0.00001'), '0.0000');
  assert.equal(f.formatNav('1.23456e-1'), '0.1235');
  assert.equal(f.formatRatio('0.123456789'), '12.35%');
  assert.equal(f.formatPercent('12.3456789'), '12.35');
  assert.equal(f.ratioNumber('0.501988071570576541', '0.5'), '0.20');
  assert.equal(f.formatQuantity('100.123456789012000'), '100.123456789012');
  assert.equal(f.formatQuantity('1000'), '1000');
  for (const value of [null, undefined, '', 'invalid', Infinity]) {
    assert.equal(f.formatMoney(value), '—');
    assert.equal(f.formatRatio(value), '—');
  }
});
test('draft comparison treats decimal tails equally and detects exact edits, order and undo', () => {
  const { draftContentKey: key } = load('portfolioDraft');
  const original = [
    {
      assetType: 'STOCK',
      assetCode: '600000.SH',
      assetName: '旧名称',
      weightPercent: '50.000000000000',
    },
  ];
  const edited = structuredClone(original);
  edited[0].assetName = '新名称';
  edited[0].weightPercent = '50';
  assert.equal(key(edited), key(original));
  edited[0].weightPercent = '50.000000000001';
  assert.notEqual(key(edited), key(original));
  edited[0].weightPercent = '50.0';
  assert.equal(key(edited), key(original));
  const two = [...original, { ...original[0], assetCode: '000001.SZ' }];
  assert.notEqual(key(two), key([...two].reverse()));
  edited[0].weightPercent = '50x';
  assert.notEqual(key(edited), key(original));
});

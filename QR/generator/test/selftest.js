'use strict';
/** node test/selftest.js: signs a license and an activation with dev key 1 and checks them like the app does. */
const crypto = require('crypto');
const path = require('path');
const assert = require('assert');
const L = require('../lib/license');

const keyFile = path.resolve(__dirname, '..', '..', 'dev-keys', 'gpi_license_key1_private_pkcs8.b64');
const key = L.loadPrivateKey(keyFile);
assert.strictEqual(L.matchingAppKey(key), 1, 'dev key 1 must match the app public key 1');
const pub = crypto.createPublicKey({ key: Buffer.from(L.APP_PUBLIC_KEYS[1], 'base64'), format: 'der', type: 'spki' });

function verify(text, prefix) {
  const all = Buffer.from(text.slice(prefix.length), 'base64');
  const payload = all.slice(0, all.length - 256), sig = all.slice(all.length - 256);
  assert.ok(crypto.verify('sha256', payload, pub, sig), 'signature');
  return payload;
}

const machine = 'GPI1M:1a2b-3c4d-5e6f-7081-92a3-b4c5-d6e7-f809';
const text = L.buildLicense({ keyId: 1, id: 'GPI-TEST-1', owner: '吉林 Coop', category: 0, crop: 'rice', varieties: [1004, 1005],
  modules: 31 | L.PART_PEST, issue: '2026-12-11', expiry: '2027-12-11', machineId: machine }, key);
const p = verify(text, L.PREFIX);
assert.strictEqual(p[0], 2, 'payload version 2');
assert.ok(p.slice(p.length - 32).toString('ascii') === '1A2B3C4D5E6F708192A3B4C5D6E7F809', 'machine ID at the end');
const a = L.buildActivation('GPI1A:GPI-TEST-1:1A2B3C4D5E6F708192A3B4C5D6E7F809', 1, key, '2026-12-11');
assert.strictEqual(verify(a.text, L.ACT_RESP)[0], 1);
assert.throws(() => L.normalizeMachineId('1234'), /32 hexadecimal/);
assert.throws(() => L.normalizeMachineId('GPI1M:ZZZZ'), /contains/);
assert.strictEqual(L.epochDay('2000-01-01'), 10957);

// shared helpers and the stricter checks
L.verifyText(text, L.PREFIX, 1);
L.verifyText(a.text, L.ACT_RESP, 1);
assert.throws(() => L.verifyText(text.slice(0, -8) + 'AAAAAAA=', L.PREFIX, 1), /does not verify/);
assert.throws(() => L.epochDay('2026-02-30'), /does not exist/);
assert.throws(() => L.epochDay('2026-13-01'), /does not exist/);
assert.strictEqual(L.addDays('2028-02-28', 1), '2028-02-29');
assert.strictEqual(L.addDays('2026-12-31', 365), '2027-12-31');
assert.strictEqual(L.partsMask('pdw'), L.PART_PEST | L.PART_DISEASE | L.PART_WEED);
assert.throws(() => L.partsMask('px'), /p, d and w/);
assert.ok(/^GPI-\d{12}-1A2B$/.test(L.defaultLicenseId(machine)));
assert.strictEqual(L.normalizeSpec({ keyId: 1, id: 'X', owner: '', crop: 'rice', varieties: [], modules: 31 | L.PART_PEST, issue: '2026-12-11', expiry: '2027-12-11', machineId: machine }).owner, '');   // owner is optional
const base = { keyId: 1, id: 'X', owner: 'O', crop: 'rice', varieties: [], modules: 31 | L.PART_WEED, issue: '2026-12-11', expiry: '2027-12-11', machineId: machine };
assert.throws(() => L.normalizeSpec({ ...base, keyId: 3 }), /Key number/);
assert.throws(() => L.normalizeSpec({ ...base, category: 7 }), /Category/);
assert.throws(() => L.normalizeSpec({ ...base, varieties: ['abc'] }), /Variety ID/);
assert.throws(() => L.normalizeSpec({ ...base, crop: '*', varieties: [5] }), /Choose a crop/);
assert.throws(() => L.normalizeSpec({ ...base, modules: 31 | L.PART_WEED | (1 << 20) }), /unknown bits/);
assert.deepStrictEqual(L.normalizeSpec({ ...base, varieties: [9, 3, 9] }).varieties, [3, 9]);
assert.strictEqual(L.parseActivationRequest('gpi1a:ID-1:1a2b3c4d5e6f708192a3b4c5d6e7f809').licenseId, 'ID-1');

// key cache: second get() reuses the parsed key
const ring = new L.KeyRing();
assert.strictEqual(ring.get(keyFile), ring.get(keyFile));

// BMP writer: 24-bit, bottom-up, rows padded to 4 bytes, alpha flattened onto white
const B = require('../lib/bmp');
const px = Buffer.from([255, 0, 0, 255, 0, 0, 0, 0, 0, 0, 255, 255, 0, 255, 0, 255]);   // 2x2: red, transparent / blue, green
const bmp = B.encodeBmp(2, 2, px);
assert.strictEqual(bmp.length, 54 + 8 * 2, 'rows of 6 bytes padded to 8');
assert.strictEqual(bmp.readUInt16LE(28), 24);
assert.deepStrictEqual([...bmp.slice(54, 62)], [255, 0, 0, 0, 255, 0, 0, 0], 'bottom row first: blue, green (BGR) + padding');
assert.deepStrictEqual([...bmp.slice(62, 68)], [0, 0, 255, 255, 255, 255], 'top row: red, transparent -> white');
assert.throws(() => B.encodeBmp(2, 2, Buffer.alloc(3)), /does not match/);
assert.throws(() => B.encodeBmp(0, 2, Buffer.alloc(0)), /not valid/);
assert.strictEqual(B.safeBmpName('..\\..\\evil:name'), 'evil_name.bmp');
assert.strictEqual(B.safeBmpName('CON'), 'license.bmp');
// QR layout: a matrix whose finder-like data would fool the phone's ZXing reader is not used
const C = require('../lib/qrcheck');
const qm = L.qrMatrix(text);
assert.ok(qm.scannerSafe, 'scanner-safe layout');
assert.strictEqual(C.falseFinderCount(qm.size, qm.data, qm.scale, qm.quiet), 0);
assert.strictEqual(qm.data.length, qm.size * qm.size);
assert.strictEqual(qm.scale, Math.max(4, Math.floor(720 / (qm.size + 8))));
const QR = require('qrcode');
const plain = QR.create(text, { errorCorrectionLevel: 'M', maskPattern: 2 });   // mask 2 of this text has false finders (seen with ZXing)
const ffPlain = C.falseFinderCount(plain.modules.size, Array.from(plain.modules.data), qm.scale, 4);

// Licence cost: sum of variety prices in the scope (same rule the issue log uses)
const P = require('../lib/price');
const cat = { currency: 'USD', crops: [
  { code: 'rice', cat: 'crop', varieties: [{ id: 1, price: 20 }, { id: 2, price: 12.5 }] },
  { code: 'wheat', cat: 'crop', varieties: [{ id: 3, price: 0.1 }, { id: 4 }] },
  { code: 'apple', cat: 'fruit', varieties: [{ id: 5, price: 30 }] }] };
assert.deepStrictEqual(P.licenceCost(cat, 'crop', 'rice', [2]), { count: 1, total: 12.5, currency: 'USD', unpriced: 0 });
assert.strictEqual(P.licenceCost(cat, 'crop', 'rice', []).total, 32.5, 'no ticks = whole crop');
assert.deepStrictEqual(P.licenceCost(cat, 'crop', '*', []), { count: 4, total: 32.6, currency: 'USD', unpriced: 1 });
assert.strictEqual(P.licenceCost(cat, '*', '*', []).total, 62.6, 'all categories');
assert.strictEqual(P.licenceCost(cat, 'crop', 'nope', []).count, 0);
assert.strictEqual(P.formatPrice(12.5, 'USD'), 'USD 12.50');
assert.strictEqual(P.formatPrice(20, 'USD'), 'USD 20');
const real = JSON.parse(require('fs').readFileSync(path.join(__dirname, '..', 'catalog.json'), 'utf8'));
const all = P.licenceCost(real, '*', '*', []);
assert.ok(real.currency && all.count > 0 && all.unpriced === 0, 'catalog.json: every variety has a price');

// signed update packages (.gpipkg): self-check, round trip, tamper, refusals, CSV with quotes
const G = require('../lib/package');
assert.ok(G.selfCheck(key).ok, 'signing self-check');
assert.ok(!G.selfCheck(crypto.generateKeyPairSync('rsa', { modulusLength: 2048 }).privateKey).ok, 'foreign key fails the self-check');
const csvRows = G.parseCsv('product_name,phi_days\n"Prod, ""A""",14\r\nB,\n');
assert.deepStrictEqual(csvRows, [['product_name', 'phi_days'], ['Prod, "A"', '14'], ['B', '']]);
const pk = G.buildPackage({ type: 'registrations', seq: 3, country: 'kr', items: [{ product_name: 'Prod, "A"', phi_days: '14' }] }, key);
const back = G.readPackage(pk.text);
assert.strictEqual(back.keyId, 1);
assert.strictEqual(back.manifest.country, 'KR');
assert.strictEqual(back.manifest.items[0].phi_days, 14);
const raw = Buffer.from(pk.text.slice(G.PREFIX.length), 'base64');
raw[20] ^= 1;
assert.throws(() => G.readPackage(G.PREFIX + raw.toString('base64')), /Signature/);
assert.throws(() => G.buildPackage({ type: 'registrations', seq: 1, items: [{ product_name: 'x' }] }, key), /country/);
assert.throws(() => G.buildPackage({ type: 'revocations', seq: 0, items: [{ license_id: 'x' }] }, key), /sequence/);
assert.throws(() => G.buildPackage({ type: 'other', seq: 1, items: [{}] }, key), /Unknown package type/);
assert.throws(() => G.buildPackage({ type: 'knowledge', seq: 1, items: [{ title: 't' }] }, key), /body/);
// registrations keep the pollinator risk and its source (DEC-66)
const pol = G.buildPackage({ type: 'registrations', seq: 4, country: 'CN', items: [{ product_name: 'P', pollinator_risk: 'High', pollinator_source: 'ICAMA label' }] }, key);
assert.strictEqual(G.readPackage(pol.text).manifest.items[0].pollinator_risk, 'High');
assert.strictEqual(G.readPackage(pol.text).manifest.items[0].pollinator_source, 'ICAMA label');
// resistance cases (DEC-66): group, system, organism and source are required; the year is a whole number
const resItem = { pest_code: 'ALOPJA', moa_system: 'hrac', moa_group: '1', country: 'cn', first_year: '2015', source: 'HRAC survey 2024' };
const res = G.buildPackage({ type: 'resistance', seq: 1, country: 'cn', items: [resItem] }, key);
const rb = G.readPackage(res.text).manifest;
assert.strictEqual(rb.type, 'resistance');
assert.strictEqual(rb.country, 'CN');
assert.deepStrictEqual(rb.items[0], { pest_code: 'ALOPJA', moa_system: 'HRAC', moa_group: '1', country: 'CN', first_year: 2015, source: 'HRAC survey 2024' });
assert.ok(/^PKG-RES-CN-/.test(rb.id), 'resistance package id');
assert.throws(() => G.buildPackage({ type: 'resistance', seq: 1, items: [Object.assign({}, resItem, { source: '' })] }, key), /source/);
assert.throws(() => G.buildPackage({ type: 'resistance', seq: 1, items: [Object.assign({}, resItem, { moa_system: 'XYZ' })] }, key), /moa_system/);
assert.throws(() => G.buildPackage({ type: 'resistance', seq: 1, items: [Object.assign({}, resItem, { first_year: '15' })] }, key), /first_year/);
assert.throws(() => G.buildPackage({ type: 'resistance', seq: 1, items: [Object.assign({}, resItem, { pest_code: '' })] }, key), /pest_code/);

console.log('self-test OK: license ' + text.length + ' chars, activation ' + a.text.length + ' chars; QR ' + qm.version + '-' + qm.ecc + ' mask ' + qm.mask + ' (mask 2 false finders: ' + ffPlain + ')');

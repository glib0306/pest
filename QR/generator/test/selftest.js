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
const text = L.buildLicense({ keyId: 1, id: 'GPI-TEST-1', type: 0, owner: '吉林 Coop', category: 0, crop: 'rice', varieties: [1004, 1005],
  modules: 63 | L.PART_PEST, jurisdiction: 'Northeast Asia', issue: '2026-12-11', expiry: '2027-12-11', machineId: machine }, key);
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
assert.ok(/^GPI-\d{10}-1A2B$/.test(L.defaultLicenseId(machine)));
const base = { keyId: 1, id: 'X', owner: 'O', crop: 'rice', varieties: [], modules: 63 | L.PART_WEED, issue: '2026-12-11', expiry: '2027-12-11', machineId: machine };
assert.throws(() => L.normalizeSpec({ ...base, keyId: 3 }), /Key number/);
assert.throws(() => L.normalizeSpec({ ...base, type: 99 }), /Licence type/);
assert.throws(() => L.normalizeSpec({ ...base, category: 7 }), /Category/);
assert.throws(() => L.normalizeSpec({ ...base, varieties: ['abc'] }), /Variety ID/);
assert.throws(() => L.normalizeSpec({ ...base, crop: '*', varieties: [5] }), /Choose a crop/);
assert.throws(() => L.normalizeSpec({ ...base, modules: 63 | L.PART_WEED | (1 << 20) }), /unknown bits/);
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

console.log('self-test OK: license ' + text.length + ' chars, activation ' + a.text.length + ' chars; QR ' + qm.version + '-' + qm.ecc + ' mask ' + qm.mask + ' (mask 2 false finders: ' + ffPlain + ')');

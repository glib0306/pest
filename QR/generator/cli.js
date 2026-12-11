#!/usr/bin/env node
'use strict';
/**
 * Command-line license generator (same format as the window app), for scripts and batch issuing.
 *
 *   node cli.js --machine GPI1M:XXXX-... --owner "Jilin Rice Coop" [--crop rice] [--category 0]
 *               [--varieties 1001,1002] [--parts pdw] [--modules 63] [--until 2027-12-31] [--from 2026-12-11]
 *               [--type 0] [--id GPI-...] [--jurisdiction "Northeast Asia"] [--key 1] [--keyfile path] [--out file.bmp]
 *   node cli.js --activate "GPI1A:<license id>:<device id>" [--key 1] [--keyfile path] [--out file.bmp]
 */
const path = require('path');
const L = require('./lib/license');
const { qrToRgba, safeBmpName, writeQrFiles } = require('./lib/bmp');

const KNOWN = ['machine', 'owner', 'crop', 'category', 'varieties', 'parts', 'modules', 'until', 'from', 'type', 'id',
  'jurisdiction', 'key', 'keyfile', 'out', 'activate', 'help'];

function args() {
  const a = {}, v = process.argv.slice(2);
  for (let i = 0; i < v.length; i++) {
    if (!v[i].startsWith('--')) throw new Error(`Unexpected argument "${v[i]}".`);
    const name = v[i].slice(2);
    if (!KNOWN.includes(name)) throw new Error(`Unknown option --${name}.`);
    a[name] = v[i + 1] !== undefined && !v[i + 1].startsWith('--') ? v[++i] : true;
  }
  return a;
}
const need = (a, name) => { if (a[name] === undefined || a[name] === true) throw new Error(`--${name} needs a value.`); return a[name]; };

/** Writes the plain QR (no caption) as .bmp + .txt; returns {file, version}. */
function writeQr(text, out) {
  const qr = L.qrMatrix(text), s = qr.size;
  const img = qrToRgba(s, (x, y) => qr.data[y * s + x], qr.scale, qr.quiet);
  if (!qr.scannerSafe) console.warn('warning: no scanner-safe QR layout found; test the .bmp on a phone.');
  return { file: writeQrFiles(out, img, text), version: `${qr.version}-${qr.ecc}` };
}

function main() {
  const a = args();
  if (a.help || !process.argv[2]) { console.log(require('fs').readFileSync(__filename, 'utf8').split('*/')[0].split('\n').slice(3).join('\n')); return; }
  const keyId = L.checkKeyId(a.key || 1);
  const keyFile = a.keyfile ? need(a, 'keyfile') : path.resolve(__dirname, '..', 'dev-keys', `gpi_license_key${keyId}_private_pkcs8.b64`);
  const { key, match } = new L.KeyRing().get(keyFile);
  if (match !== keyId) throw new Error(`${keyFile} does not match app public key ${keyId}.`);

  if (a.activate) {
    const r = L.buildActivation(need(a, 'activate'), keyId, key, L.todayYmd());
    L.verifyText(r.text, L.ACT_RESP, keyId);
    const w = writeQr(r.text, a.out ? need(a, 'out') : safeBmpName(`ACT_${r.licenseId}_${r.machineId.slice(0, 8)}`));
    console.log(`activation ${r.licenseId} for ${L.groupMachineId(r.machineId)} -> ${w.file} (QR v${w.version})`);
    return;
  }
  const modules = (a.modules !== undefined ? Number(need(a, 'modules')) : 63) | L.partsMask(a.parts === undefined ? 'pdw' : need(a, 'parts'));
  const machine = L.normalizeMachineId(need(a, 'machine'));
  const from = a.from ? need(a, 'from') : L.todayYmd();
  const spec = L.normalizeSpec({
    keyId, id: a.id ? need(a, 'id') : L.defaultLicenseId(machine), type: a.type || 0, owner: a.owner === true ? '' : a.owner,
    category: a.category !== undefined ? need(a, 'category') : L.CATEGORY_ALL, crop: a.crop ? need(a, 'crop') : '*',
    varieties: a.varieties ? String(need(a, 'varieties')).split(',').filter((x) => x.trim()) : [], modules,
    jurisdiction: a.jurisdiction ? need(a, 'jurisdiction') : 'Northeast Asia', issue: from,
    expiry: a.until ? need(a, 'until') : L.addDays(from, 365), machineId: machine,
  });
  const text = L.buildLicense(spec, key);
  L.verifyText(text, L.PREFIX, keyId);
  const w = writeQr(text, a.out ? need(a, 'out') : safeBmpName(`${spec.id}_${machine.slice(0, 8)}`));
  console.log(`license ${spec.id} for ${L.groupMachineId(machine)} -> ${w.file} (QR v${w.version}, ${text.length} chars)`);
}

try { main(); } catch (e) { console.error('error: ' + e.message); process.exit(1); }

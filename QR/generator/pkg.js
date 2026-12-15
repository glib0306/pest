#!/usr/bin/env node
'use strict';
/**
 * Signed update packages (.gpipkg) for the GPI app: licence revocations, national pesticide registrations, library updates,
 * documented resistance cases.
 *
 *   node pkg.js --type revocations   --in revoked.csv   --seq 1 [--out file.gpipkg]
 *   node pkg.js --type registrations --in products.csv  --seq 1 --country CN [--valid-until 2027-12-31]
 *   node pkg.js --type knowledge     --in docs.json     --seq 1
 *   node pkg.js --type resistance    --in cases.csv     --seq 1 [--country CN]
 *   node pkg.js --verify file.gpipkg            # check a package the way the app does
 *   node pkg.js --selfcheck                     # sign and verify a test message with the key
 *   options: [--id PKG-...] [--key 1] [--keyfile path]
 *
 * CSV columns (header row): revocations license_id, day | registrations product_name, active_ingredient, moa_group,
 * registration_no, target_pests, crops, phi_days, rei_hours, valid_until, pollinator_risk, pollinator_source | knowledge
 * title, category, body, source | resistance pest_code, moa_system (HRAC, FRAC or IRAC), moa_group, country, first_year,
 * active_ingredient, note, source (moa_group and source required).
 * --seq must be higher than the last package of the same type (and country): the app refuses older packages.
 */
const fs = require('fs');
const path = require('path');
const L = require('./lib/license');
const P = require('./lib/package');

const KNOWN = ['type', 'in', 'seq', 'country', 'valid-until', 'id', 'key', 'keyfile', 'out', 'verify', 'selfcheck', 'help'];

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

function key(a) {
  const keyId = Number(a.key || 1);
  const file = a.keyfile && a.keyfile !== true ? a.keyfile : path.resolve(__dirname, '..', 'dev-keys', `gpi_license_key${keyId}_private_pkcs8.b64`);
  if (!fs.existsSync(file)) throw new Error(`Private key not found: ${file}`);
  return L.loadPrivateKey(file);
}

function main() {
  const a = args();
  if (a.help || !process.argv[2]) { console.log(fs.readFileSync(__filename, 'utf8').split('*/')[0].split('\n').slice(3).join('\n')); return; }
  if (a.verify) {
    const { keyId, manifest } = P.readPackage(fs.readFileSync(a.verify, 'utf8'));
    console.log(`OK: signature valid (key ${keyId}). ${manifest.type} ${manifest.id} seq ${manifest.seq}${manifest.country ? ' ' + manifest.country : ''}, ${manifest.items.length} items, created ${manifest.created}.`);
    return;
  }
  const k = key(a);
  if (a.selfcheck) {
    const r = P.selfCheck(k);
    console.log(r.message);
    if (!r.ok) process.exitCode = 1;
    return;
  }
  const type = a.type;
  const items = P.readItems(type, a.in);
  const res = P.buildPackage({ type, items, seq: a.seq, country: a.country === true ? '' : a.country,
    valid_until: a['valid-until'] === true ? '' : a['valid-until'], id: a.id === true ? '' : a.id }, k);
  const out = a.out && a.out !== true ? a.out : path.resolve(process.cwd(), `${res.manifest.id}.gpipkg`);
  fs.writeFileSync(out, res.text + '\n');
  console.log(`Signed with key ${res.keyId}; self-check passed. ${res.manifest.items.length} items, ${res.bytes} bytes -> ${out}`);
}

try { main(); } catch (e) { console.error('error: ' + e.message); process.exitCode = 1; }

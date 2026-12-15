'use strict';
/**
 * Signed offline update packages (.gpipkg) for the GPI app (DEC-44): licence revocations, national pesticide
 * registrations, library (knowledge) updates and documented resistance cases. Same keys and signature as licences: SHA256withRSA (RSA-2048),
 * checked by the app against its built-in public keys.
 *
 * File text: "GPIPKG1:" + Base64(payload || signature), payload = [format 1][key id][UTF-8 JSON manifest].
 * Manifest: {type, id, seq, created, country?, valid_until?, items[]}. The app installs a package only if seq is higher
 * than every installed package of the same type (and country, for registrations and resistance), so old packages
 * cannot be replayed.
 *
 * Signing self-check: before signing, a random test message is signed and verified with the app's public key for
 * that key id; after signing, the finished package is verified and parsed back exactly as the app does. Nothing is
 * written if either check fails.
 */
const crypto = require('crypto');
const fs = require('fs');
const L = require('./license');

const PREFIX = 'GPIPKG1:';
const TYPES = ['revocations', 'registrations', 'knowledge', 'resistance'];
const FIELDS = {
  revocations: ['license_id', 'day'],
  // pollinator_risk and pollinator_source: as stated by the registration authority; the app shows them with the product (DEC-66)
  registrations: ['product_name', 'active_ingredient', 'moa_group', 'registration_no', 'target_pests', 'crops', 'phi_days', 'rei_hours',
    'valid_until', 'pollinator_risk', 'pollinator_source'],
  knowledge: ['title', 'category', 'body', 'source'],
  // documented resistance of an organism (GPI code) to a mode-of-action group (DEC-66); every case needs its source
  resistance: ['pest_code', 'moa_system', 'moa_group', 'country', 'first_year', 'active_ingredient', 'note', 'source'],
};
const REQUIRED = { revocations: 'license_id', registrations: 'product_name', knowledge: 'title', resistance: 'moa_group' };
const MOA_SYSTEMS = ['HRAC', 'FRAC', 'IRAC'];
const YMD = /^\d{4}-\d{2}-\d{2}$/;

/** Signs a random message and verifies it with the app's built-in public key: {ok, keyId, message}. */
function selfCheck(privateKey) {
  const keyId = L.matchingAppKey(privateKey);
  if (!keyId) return { ok: false, keyId: 0, message: 'This private key does not match any public key built into the GPI app.' };
  try {
    const msg = crypto.randomBytes(32);
    const sig = crypto.sign('sha256', msg, privateKey);
    const ok = sig.length === 256 && crypto.verify('sha256', msg, crypto.createPublicKey({
      key: Buffer.from(L.APP_PUBLIC_KEYS[keyId], 'base64'), format: 'der', type: 'spki' }), sig);
    return ok ? { ok, keyId, message: `Signing self-check passed: key ${keyId} signs and the app's public key ${keyId} verifies.` }
      : { ok, keyId, message: `Signing self-check failed: the app's public key ${keyId} does not verify a test signature.` };
  } catch (e) {
    return { ok: false, keyId, message: 'Signing self-check failed: ' + e.message };
  }
}

/** Parses CSV text (RFC 4180: quotes, doubled quotes, commas and newlines inside quotes). */
function parseCsv(text) {
  const rows = [];
  let row = [], cell = '', q = false;
  text = String(text).replace(/^﻿/, '');
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (q) {
      if (c === '"' && text[i + 1] === '"') { cell += '"'; i++; } else if (c === '"') q = false; else cell += c;
    } else if (c === '"') q = true;
    else if (c === ',') { row.push(cell); cell = ''; }
    else if (c === '\n' || c === '\r') {
      if (c === '\r' && text[i + 1] === '\n') i++;
      row.push(cell); cell = '';
      if (row.some((x) => x !== '')) rows.push(row);
      row = [];
    } else cell += c;
  }
  row.push(cell);
  if (row.some((x) => x !== '')) rows.push(row);
  return rows;
}

/** Items from a .csv (header row with the field names) or a .json file (array, or {items: [...]}). */
function readItems(type, file) {
  if (!TYPES.includes(type)) throw new Error(`Unknown package type "${type}". Use ${TYPES.join(', ')}.`);
  const text = fs.readFileSync(file, 'utf8');
  let items;
  if (/\.json$/i.test(file)) {
    const j = JSON.parse(text);
    items = Array.isArray(j) ? j : j.items;
    if (!Array.isArray(items)) throw new Error('The JSON file must be an array of items or {"items": [...]}.');
  } else {
    const rows = parseCsv(text);
    if (rows.length < 2) throw new Error('The CSV file needs a header row and at least one item.');
    const head = rows[0].map((h) => h.trim().toLowerCase());
    if (!head.includes(REQUIRED[type])) throw new Error(`The CSV header must include "${REQUIRED[type]}". Columns: ${FIELDS[type].join(', ')}.`);
    items = rows.slice(1).map((r) => { const o = {}; head.forEach((h, k) => { if (FIELDS[type].includes(h) && r[k] !== undefined && r[k].trim() !== '') o[h] = r[k].trim(); }); return o; });
  }
  return items.map((o, k) => cleanItem(type, o, k + 1));
}

function cleanItem(type, o, n) {
  const out = {};
  for (const f of FIELDS[type]) if (o[f] !== undefined && o[f] !== null && String(o[f]).trim() !== '') out[f] = f === 'body' ? String(o[f]) : String(o[f]).trim();
  if (!out[REQUIRED[type]]) throw new Error(`Item ${n}: "${REQUIRED[type]}" is missing.`);
  if (type === 'knowledge' && !out.body) throw new Error(`Item ${n}: "body" is missing.`);
  if (type === 'resistance') {
    if (!out.source) throw new Error(`Item ${n}: "source" is missing: the app shows no resistance case without its source.`);
    if (!out.pest_code) throw new Error(`Item ${n}: "pest_code" is missing (the organism's GPI code, for example ALOPJA).`);
    out.moa_system = (out.moa_system || '').toUpperCase();
    if (!MOA_SYSTEMS.includes(out.moa_system)) throw new Error(`Item ${n}: "moa_system" must be ${MOA_SYSTEMS.join(', ')}.`);
    if (out.country !== undefined) out.country = out.country.toUpperCase();
    if (out.first_year !== undefined) {
      const y = Number(out.first_year);
      if (!Number.isInteger(y) || y < 1900 || y > 2100) throw new Error(`Item ${n}: first_year must be a year, for example 2015.`);
      out.first_year = y;
    }
  }
  for (const f of ['phi_days', 'rei_hours']) if (out[f] !== undefined) {
    const v = Number(out[f]);
    if (!Number.isInteger(v) || v < 0 || v > 3650) throw new Error(`Item ${n}: ${f} must be a whole number of ${f === 'phi_days' ? 'days' : 'hours'}.`);
    out[f] = v;
  }
  for (const f of ['day', 'valid_until']) if (out[f] !== undefined && !YMD.test(out[f])) throw new Error(`Item ${n}: ${f} must be YYYY-MM-DD.`);
  return out;
}

/**
 * Builds and signs a package. spec: {type, id?, seq, country?, valid_until?, created?, items[]}.
 * Returns {text, manifest, keyId, bytes}. Throws with a sentence the issuer can act on.
 */
function buildPackage(spec, privateKey) {
  const type = String(spec.type || '');
  if (!TYPES.includes(type)) throw new Error(`Unknown package type "${type}". Use ${TYPES.join(', ')}.`);
  const seq = Number(spec.seq);
  if (!Number.isInteger(seq) || seq < 1) throw new Error('The sequence number must be a whole number of at least 1, higher than the last package of this kind.');
  const country = String(spec.country || '').trim().toUpperCase();
  if (type === 'registrations' && !/^[A-Z]{2,4}$/.test(country)) throw new Error('A registration package needs a country code, for example CN or KR.');
  const created = spec.created || L.todayYmd();
  if (spec.valid_until && !YMD.test(spec.valid_until)) throw new Error('"Valid until" must be YYYY-MM-DD.');
  const items = (spec.items || []).map((o, k) => cleanItem(type, o, k + 1));
  if (!items.length) throw new Error('The package has no items.');
  const id = String(spec.id || `PKG-${type.slice(0, 3).toUpperCase()}${country ? '-' + country : ''}-${created.replace(/-/g, '')}-${seq}`);
  const check = selfCheck(privateKey);
  if (!check.ok) throw new Error(check.message);
  const manifest = { type, id, seq, created };
  if (country) manifest.country = country;
  if (spec.valid_until) manifest.valid_until = spec.valid_until;
  manifest.items = items;
  const json = Buffer.from(JSON.stringify(manifest), 'utf8');
  const payload = Buffer.concat([Buffer.from([1, check.keyId]), json]);
  const sig = crypto.sign('sha256', payload, privateKey);
  const text = PREFIX + Buffer.concat([payload, sig]).toString('base64');
  const back = readPackage(text);                       // verify exactly as the app does
  if (back.manifest.id !== id || back.manifest.items.length !== items.length) throw new Error('Self-check failed: the signed package does not read back.');
  return { text, manifest, keyId: check.keyId, bytes: text.length };
}

/** Verifies a package text with the app's public key and returns {keyId, manifest}. */
function readPackage(text) {
  text = String(text).trim();
  if (!text.startsWith(PREFIX)) throw new Error('Not a GPI update package.');
  const all = Buffer.from(text.slice(PREFIX.length), 'base64');
  if (all.length <= 258) throw new Error('Package too short.');
  const keyId = all[1];
  if (all[0] !== 1) throw new Error(`Unsupported package format ${all[0]}.`);
  if (!L.APP_PUBLIC_KEYS[keyId]) throw new Error(`Unknown key ${keyId}.`);
  const payload = L.verifyText(text, PREFIX, keyId);
  return { keyId, manifest: JSON.parse(payload.slice(2).toString('utf8')) };
}

module.exports = { PREFIX, TYPES, FIELDS, selfCheck, parseCsv, readItems, buildPackage, readPackage };

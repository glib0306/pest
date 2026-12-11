'use strict';
/**
 * GPI QR license format: must match apk/app/src/main/java/com/gpi/app/license/LicenseCodec.java.
 *
 *   License QR:     "GPI1:"  + Base64( payload | RSA-2048 SHA256withRSA signature (256 bytes) )
 *   Activation req: "GPI1A:" + licenseId + ":" + deviceHash           (shown by the phone)
 *   Activation:     "GPI1R:" + Base64( payload | signature )
 *   Machine ID:     "GPI1M:" + 32 hex digits (grouped XXXX-XXXX-… for people)
 *
 * License payload v2 (Java DataOutputStream, big-endian, writeUTF = modified UTF-8):
 *   byte 2, byte keyId, UTF licenseId, byte type, UTF owner, byte category, UTF crop, short n, int[n] catalogIds,
 *   int modules, UTF jurisdiction, int issueEpochDay, int expiryEpochDay, short deviceLimit, UTF machineId
 * Activation payload v1: byte 1, byte keyId, UTF licenseId, UTF deviceHash, int activatedEpochDay
 */
const crypto = require('crypto');
const fs = require('fs');

const PREFIX = 'GPI1:', ACT_REQ = 'GPI1A:', ACT_RESP = 'GPI1R:', MACHINE = 'GPI1M:';
/** Licence type byte: no longer chosen by the issuer; the payload keeps the field (always 0) so existing apps parse it. */
const LICENSE_TYPE = 0;
const CATEGORIES = ['Field crops', 'Vegetables', 'Fruits', 'Sericulture', 'All categories', 'Trees', 'Flowers'];
const CATEGORY_CODES = ['crop', 'vegetable', 'fruit', 'sericulture', '*', 'tree', 'flower'];
const CATEGORY_ALL = 4;
const MODULES = ['Variety intelligence', 'Pest screening', 'Pest prediction', 'Sensor monitoring', 'Reports & analytics'];
// Bit 5 (32) was 'Geographic maps'; it is retired because GPI no longer uses GPS. Do not reuse it.
const PART_PEST = 1 << 8, PART_DISEASE = 1 << 9, PART_WEED = 1 << 10;

/** Public keys built into the app (LicenseCodec.KEYS); a private key is checked against them before signing. */
const APP_PUBLIC_KEYS = {
  1: 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA2nfbm4jcSL/a99ntsAZA/89KvCdKQwAiaePrP7m59u0nLLQk0AbZOtWgWBzyS1UwAQ+Y8tBy+QuyR9Qv9GFUNdKDO75KD54oMSkTPZlKDpkLI7TvfElbHSZX2Tt/xVSr6wf8itkoeCqp8LmbikTZzc2YGrGfCnMXaADZvSrS8d7lONn4NfZECKxPNZDQw12nrLO9bSon+rhTwHRyfADhHGQHar1wl3uQoOvHlPJEkWCcidaN/mkAyRLduzlCcrXIYF602tZrUg5bdP+UIlk/R8P2ANMOSKn5McQbOdk1mfJJeNhmeK51cEPzCkJ6xZZXIXWlM65SHIwub+BxukfWfwIDAQAB',
  2: 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAw4yBodKSHqDY0KYqsi0VtFNjBt4pHv7dvre5zSOFlOAagPtbYqjhAi02A7zgHDuAL40K2Hav+x+eAVwkhh2Xfqe/nmy5KzyXFGd62p3omOBn5/Bq+HYHjweuA26k8Rz4vuvHPqxTRG0OwWn8VrPVQSQhJPwkGTdpsNxCLQkKIFm/JAevTZcICF7iSPpM2pKSnPdaPChRARxOj9Q3QFRkhrfGkurPtMSkUaTDWIfwXlkKdgH+oL95rz3zdyDDKxVGyFdJ2cNyHxwdkcG76lTm9IZof5AxMrTSAM53+kRj59HW0fQ/J5Rz6TnBZFglXhGTQX37GaIh6GPtiDLyqhFBTQIDAQAB',
};

/** "GPI1M:1a2b-…" / "1A2B 3C4D …" -> 32 upper-case hex digits. Throws with a readable message otherwise. */
function normalizeMachineId(s) {
  s = String(s || '').trim();
  if (s.toUpperCase().startsWith(MACHINE)) s = s.slice(MACHINE.length);
  const bad = s.replace(/[0-9a-fA-F\s:-]/g, '');
  if (bad) throw new Error(`Machine ID contains "${bad[0]}". It must be 32 hexadecimal characters (0-9, A-F).`);
  const hex = s.replace(/[^0-9a-fA-F]/g, '').toUpperCase();
  if (hex.length !== 32) throw new Error(`Machine ID must have 32 hexadecimal characters; this one has ${hex.length}.`);
  return hex;
}

const groupMachineId = (id) => id.match(/.{1,4}/g).join('-');

/** Days since 1970-01-01 for a real calendar date "YYYY-MM-DD" (2026-02-30 is rejected, not rolled over). */
function epochDay(ymd) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(ymd == null ? '' : ymd).trim());
  if (!m) throw new Error(`Date "${ymd}" must be YYYY-MM-DD.`);
  const y = +m[1], mo = +m[2], d = +m[3];
  const t = Date.UTC(y, mo - 1, d);
  const back = new Date(t);
  if (y < 2000 || y > 2199 || back.getUTCMonth() !== mo - 1 || back.getUTCDate() !== d) throw new Error(`Date "${ymd}" does not exist.`);
  return Math.floor(t / 86400000);
}

/** Local calendar date as YYYY-MM-DD (the issuer's day, as shown in the window). */
function todayYmd(now) {
  const d = now || new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** "YYYY-MM-DD" + n days (calendar arithmetic in UTC, so no DST surprises). */
function addDays(ymd, n) {
  return new Date((epochDay(ymd) + (n | 0)) * 86400000).toISOString().slice(0, 10);
}

/** Licence ID proposed for a machine: GPI-yyMMddHHmm-XXXX (same rule in the window and on the command line). */
function defaultLicenseId(machineHex, now) {
  const d = now || new Date(), p = (v) => String(v).padStart(2, '0');
  const m = String(machineHex || '').replace(/^GPI1M:/i, '').replace(/[^0-9a-f]/gi, '').toUpperCase().slice(0, 4) || 'XXXX';
  return `GPI-${String(d.getFullYear()).slice(2)}${p(d.getMonth() + 1)}${p(d.getDate())}${p(d.getHours())}${p(d.getMinutes())}-${m}`;
}

/** "pdw" style letters -> part bits (p = pests, d = diseases, w = weeds). */
function partsMask(letters) {
  const s = String(letters || '').toLowerCase();
  if (/[^pdw]/.test(s)) throw new Error(`Parts "${letters}" may only use the letters p, d and w.`);
  return (s.includes('p') ? PART_PEST : 0) | (s.includes('d') ? PART_DISEASE : 0) | (s.includes('w') ? PART_WEED : 0);
}

const isKeyId = (k) => Object.prototype.hasOwnProperty.call(APP_PUBLIC_KEYS, String(k)) && Number.isInteger(Number(k));
function checkKeyId(k) {
  if (!isKeyId(k)) throw new Error(`Key number must be one of ${Object.keys(APP_PUBLIC_KEYS).join(', ')}.`);
  return Number(k);
}

/** Integer in [lo, hi] or a readable error. */
function intIn(v, lo, hi, what) {
  const n = Number(v);
  if (!Number.isInteger(n) || n < lo || n > hi) throw new Error(`${what} must be a whole number from ${lo} to ${hi}.`);
  return n;
}

class JavaWriter {
  constructor() { this.parts = []; }
  byte(v) { this.parts.push(Buffer.from([v & 0xff])); }
  short(v) { const b = Buffer.alloc(2); b.writeUInt16BE(v & 0xffff); this.parts.push(b); }
  int(v) { const b = Buffer.alloc(4); b.writeInt32BE(v | 0); this.parts.push(b); }
  utf(s) {                                    // Java modified UTF-8, per UTF-16 code unit
    const out = [], str = String(s || '');
    for (let i = 0; i < str.length; i++) {
      const c = str.charCodeAt(i);
      if (c >= 0x01 && c <= 0x7f) out.push(c);
      else if (c > 0x7ff) out.push(0xe0 | ((c >> 12) & 0x0f), 0x80 | ((c >> 6) & 0x3f), 0x80 | (c & 0x3f));
      else out.push(0xc0 | ((c >> 6) & 0x1f), 0x80 | (c & 0x3f));
    }
    if (out.length > 65535) throw new Error('Text field too long.');
    this.short(out.length);
    this.parts.push(Buffer.from(out));
  }
  buffer() { return Buffer.concat(this.parts); }
}

/** Loads an RSA private key: PKCS#8 or PKCS#1, as Base64 DER (dev-keys/*.b64) or PEM. */
function loadPrivateKey(file) {
  const text = fs.readFileSync(file, 'utf8');
  if (text.includes('-----BEGIN')) return crypto.createPrivateKey(text);
  const der = Buffer.from(text.replace(/\s+/g, ''), 'base64');
  try { return crypto.createPrivateKey({ key: der, format: 'der', type: 'pkcs8' }); }
  catch (e) { return crypto.createPrivateKey({ key: der, format: 'der', type: 'pkcs1' }); }
}

const PUBLIC_KEY_OBJECTS = {};
const appPublicKey = (keyId) => PUBLIC_KEY_OBJECTS[keyId] || (PUBLIC_KEY_OBJECTS[keyId] =
  crypto.createPublicKey({ key: Buffer.from(APP_PUBLIC_KEYS[keyId], 'base64'), format: 'der', type: 'spki' }));

/** App key number (1, 2) whose public key matches this private key, or 0. */
function matchingAppKey(privateKey) {
  const pub = crypto.createPublicKey(privateKey).export({ format: 'der', type: 'spki' }).toString('base64');
  for (const id of Object.keys(APP_PUBLIC_KEYS)) if (APP_PUBLIC_KEYS[id] === pub) return Number(id);
  return 0;
}

/**
 * Loaded private keys, cached by file + size + modification time, so a key file is read, parsed and matched
 * against the app keys once instead of on every signature. get() returns {key, match}; it throws if unreadable.
 */
class KeyRing {
  constructor() { this.cache = new Map(); }
  get(file) {
    const st = fs.statSync(file);
    const stamp = `${st.size}:${st.mtimeMs}`;
    const hit = this.cache.get(file);
    if (hit && hit.stamp === stamp) return hit;
    const key = loadPrivateKey(file);
    const entry = { stamp, key, match: matchingAppKey(key) };
    this.cache.set(file, entry);
    return entry;
  }
}

function signed(payload, privateKey) {
  const sig = crypto.sign('sha256', payload, privateKey);       // PKCS#1 v1.5 = Java SHA256withRSA
  if (sig.length !== 256) throw new Error('The signing key must be RSA-2048.');
  return Buffer.concat([payload, sig]).toString('base64');
}

/** Checks a signed text the way the app does (built-in public key). Returns the payload or throws. */
function verifyText(text, prefix, keyId) {
  const all = Buffer.from(String(text).slice(prefix.length), 'base64');
  if (all.length <= 256) throw new Error('Signed text is too short.');
  const payload = all.slice(0, all.length - 256), sig = all.slice(all.length - 256);
  if (!crypto.verify('sha256', payload, appPublicKey(keyId), sig)) throw new Error(`Signature does not verify with app public key ${keyId}.`);
  return payload;
}

/** Known bits of the modules field: 6 modules (bits 0-5) + 3 parts (bits 8-10). */
/** GPI covers Northeast Asia as one region; the payload still carries this field so existing apps parse it. */
const JURISDICTION = 'Northeast Asia';
const MODULE_MASK = (1 << MODULES.length) - 1, PART_MASK = PART_PEST | PART_DISEASE | PART_WEED;

/**
 * Checks and normalises a licence request; every error is a sentence the issuer can act on.
 * spec: {keyId, id, owner, category, crop, varieties[], modules, issue, expiry, machineId}
 */
function normalizeSpec(spec) {
  spec = spec || {};
  const id = String(spec.id || '').trim(), owner = String(spec.owner || '').trim();
  if (!id) throw new Error('License ID is empty.');
  if (/[:\s]/.test(id)) throw new Error('License ID must not contain spaces or ":".');
  if (id.length > 64) throw new Error('License ID is longer than 64 characters.');
  if (!owner) throw new Error('Owner is empty.');
  if (owner.length > 200) throw new Error('Owner is longer than 200 characters.');
  const issue = epochDay(spec.issue), expiry = epochDay(spec.expiry);
  if (expiry < issue) throw new Error('"Valid until" is before "Valid from".');
  const modules = Number(spec.modules);
  if (!Number.isInteger(modules) || (modules & ~(MODULE_MASK | PART_MASK)) !== 0) throw new Error('Modules value has unknown bits.');
  if ((modules & PART_MASK) === 0) throw new Error('Select at least one part (pests, diseases or weeds).');
  if ((modules & MODULE_MASK) === 0) throw new Error('Select at least one module.');
  const category = intIn(spec.category == null ? CATEGORY_ALL : spec.category, 0, CATEGORIES.length - 1, 'Category');
  const crop = String(spec.crop || '*').trim() || '*';
  if (crop.length > 64) throw new Error('Crop code is too long.');
  const varieties = Array.from(new Set((spec.varieties || []).map((v) => intIn(v, 1, 0x7fffffff, 'Variety ID')))).sort((a, b) => a - b);
  if (varieties.length && crop === '*') throw new Error('Choose a crop before limiting the licence to single varieties.');
  if (varieties.length > 400) throw new Error('At most 400 varieties per license (QR size).');
  return {
    keyId: checkKeyId(spec.keyId), id, owner, category, crop,
    varieties, modules, issue: addDays(spec.issue, 0), expiry: addDays(spec.expiry, 0), issueDay: issue, expiryDay: expiry,
    machineId: normalizeMachineId(spec.machineId),
  };
}

/** Returns the license QR text "GPI1:…". */
function buildLicense(spec, privateKey) {
  const s = normalizeSpec(spec);
  const w = new JavaWriter();
  w.byte(2); w.byte(s.keyId);
  w.utf(s.id); w.byte(LICENSE_TYPE); w.utf(s.owner); w.byte(s.category); w.utf(s.crop);
  w.short(s.varieties.length); s.varieties.forEach((v) => w.int(v));
  w.int(s.modules); w.utf(JURISDICTION);   // fixed field kept for app compatibility
  w.int(s.issueDay); w.int(s.expiryDay); w.short(1);
  w.utf(s.machineId);
  return PREFIX + signed(w.buffer(), privateKey);
}

/** Parses "GPI1A:<licenseId>:<deviceId>" -> {licenseId, machineId}. */
function parseActivationRequest(request) {
  request = String(request || '').trim();
  if (!request.toUpperCase().startsWith(ACT_REQ)) throw new Error('An activation request starts with GPI1A:');
  const p = request.slice(ACT_REQ.length).split(':');
  if (p.length !== 2 || !p[0].trim()) throw new Error('Activation request must be GPI1A:<license id>:<device id>.');
  return { licenseId: p[0].trim(), machineId: normalizeMachineId(p[1]) };
}

/** Signed activation for an app request "GPI1A:<licenseId>:<deviceId>". Returns {text "GPI1R:…", licenseId, machineId}. */
function buildActivation(request, keyId, privateKey, dayYmd) {
  const r = parseActivationRequest(request);
  const w = new JavaWriter();
  w.byte(1); w.byte(checkKeyId(keyId)); w.utf(r.licenseId); w.utf(r.machineId); w.int(epochDay(dayYmd));
  return { text: ACT_RESP + signed(w.buffer(), privateKey), licenseId: r.licenseId, machineId: r.machineId };
}

/**
 * QR module matrix for a signed text, chosen so the phone's ZXing reader finds it (see lib/qrcheck.js):
 * error correction M with the library's preferred mask first, then the other masks, then levels Q and L.
 * Returns {size, data, version, ecc, mask, scale, quiet, scannerSafe}; draw it at `scale` px a module with a
 * `quiet`-module white border (the check was made for exactly that picture).
 */
function qrMatrix(text) {
  const QRCode = require('qrcode');
  const { falseFinderCount, scaleFor } = require('./qrcheck');
  const quiet = 4;
  let first = null;
  for (const ecc of ['M', 'Q', 'L']) {
    const preferred = QRCode.create(text, { errorCorrectionLevel: ecc }).maskPattern;
    for (const mask of [preferred, 0, 1, 2, 3, 4, 5, 6, 7].filter((m, i, a) => a.indexOf(m) === i)) {
      const qr = QRCode.create(text, { errorCorrectionLevel: ecc, maskPattern: mask });
      const size = qr.modules.size, data = Array.from(qr.modules.data), scale = scaleFor(size, quiet);
      const r = { size, data, version: qr.version, ecc, mask, scale, quiet, scannerSafe: true };
      if (!first) first = r;
      if (falseFinderCount(size, data, scale, quiet) === 0) return r;
    }
  }
  return Object.assign(first, { scannerSafe: false });     // not seen in tests; the caller warns
}

module.exports = {
  PREFIX, ACT_REQ, ACT_RESP, MACHINE, CATEGORIES, CATEGORY_CODES, CATEGORY_ALL, MODULES,
  PART_PEST, PART_DISEASE, PART_WEED, APP_PUBLIC_KEYS,
  normalizeMachineId, groupMachineId, epochDay, todayYmd, addDays, defaultLicenseId, partsMask, isKeyId, checkKeyId,
  loadPrivateKey, matchingAppKey, KeyRing, verifyText, normalizeSpec, buildLicense, parseActivationRequest, buildActivation, qrMatrix,
};

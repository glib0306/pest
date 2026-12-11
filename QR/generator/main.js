'use strict';
/**
 * GPI License Generator: Electron main process. Everything is offline; private keys never leave this machine.
 *
 * Trust boundary: the window (renderer) only collects the form and draws the QR picture. The main process owns
 * the key files, signs, checks every signature against the public key built into the app, remembers what it
 * signed, and writes files only into the output folder (or where the user picks in a Save dialog).
 */
const { app, BrowserWindow, ipcMain, dialog, shell, clipboard } = require('electron');
const path = require('path');
const fs = require('fs');
const L = require('./lib/license');
const { safeBmpName, writeQrFiles } = require('./lib/bmp');

// ------------------------------------------------------------------------------------------------ settings
let SETTINGS = null;
const settingsFile = () => path.join(app.getPath('userData'), 'settings.json');
function settings() {
  if (!SETTINGS) { try { SETTINGS = JSON.parse(fs.readFileSync(settingsFile(), 'utf8')) || {}; } catch (e) { SETTINGS = {}; } }
  return SETTINGS;
}
function saveSettings(patch) {
  Object.assign(settings(), patch);
  try { fs.writeFileSync(settingsFile(), JSON.stringify(SETTINGS, null, 1)); } catch (e) { /* settings are a convenience only */ }
}

/** Folder of the .exe (packaged) or of the project (npm start). */
const baseDir = () => (app.isPackaged ? path.dirname(process.execPath) : __dirname);

/** Output folder: the chosen one, else QR/output next to the generator, else Documents/GPI Licenses. Cached. */
let OUT_DIR = null;
function outputDir() {
  if (OUT_DIR && fs.existsSync(OUT_DIR)) return OUT_DIR;
  const s = settings();
  const candidates = [s.outputDir, path.resolve(baseDir(), '..', 'output'), path.join(app.getPath('documents'), 'GPI Licenses')];
  for (const d of candidates) {
    if (!d) continue;
    try { fs.mkdirSync(d, { recursive: true }); return (OUT_DIR = d); } catch (e) { /* next */ }
  }
  return (OUT_DIR = app.getPath('documents'));
}

// ------------------------------------------------------------------------------------------------ keys
const KEYS = new L.KeyRing();
const keyFiles = {};          // keyId -> file chosen in this session (main process only; the window never names files)

/** Looks for dev-keys/gpi_license_key<N>_private_pkcs8.b64 near the program. */
function findKey(keyId) {
  const name = `gpi_license_key${keyId}_private_pkcs8.b64`;
  const dirs = [path.resolve(baseDir(), '..', 'dev-keys'), path.resolve(baseDir(), 'dev-keys'), path.resolve(baseDir(), '..', '..', 'dev-keys'),
    path.resolve(process.cwd(), 'dev-keys'), path.resolve(process.cwd(), '..', 'dev-keys')];
  for (const d of dirs) { const f = path.join(d, name); if (fs.existsSync(f)) return f; }
  return '';
}

function keyFileFor(keyId) {
  if (keyFiles[keyId] && fs.existsSync(keyFiles[keyId])) return keyFiles[keyId];
  const saved = settings()[`key${keyId}`];
  return (keyFiles[keyId] = saved && fs.existsSync(saved) ? saved : findKey(keyId));
}

function keyInfo(file, keyId) {
  if (!file) return { ok: false, file: '', message: `No private key ${keyId} found. Use "Key file…" to choose it.` };
  try {
    const { match } = KEYS.get(file);
    const ok = match === keyId;
    return {
      ok, file, match,
      message: ok ? `Key ${keyId} matches the public key built into the GPI app.`
        : match ? `This file is private key ${match}, not key ${keyId}. Choose key ${match} or another file.`
          : 'This private key does not match any public key in the GPI app. Licenses signed with it will be rejected.',
    };
  } catch (e) {
    return { ok: false, file, message: 'Cannot read the key: ' + e.message };
  }
}

/** The ready private key for keyId, or a readable error. */
function signingKey(keyId) {
  const info = keyInfo(keyFileFor(keyId), keyId);
  if (!info.ok) throw new Error(info.message);
  return KEYS.get(info.file).key;
}

// ------------------------------------------------------------------------------------------------ issue log
const logFile = () => path.join(outputDir(), 'issued_licenses.csv');
const LOG_HEAD = 'issued_at,kind,license_id,machine_id,owner,type,category,crop,varieties,parts_modules,valid_from,valid_until,key,file\n';

function logIssue(row) {
  const esc = (v) => { v = String(v == null ? '' : v).replace(/[\r\n]+/g, ' '); return /[",]/.test(v) ? '"' + v.replace(/"/g, '""') + '"' : v; };
  const f = logFile();
  if (!fs.existsSync(f)) fs.writeFileSync(f, '﻿' + LOG_HEAD);
  fs.appendFileSync(f, row.map(esc).join(',') + '\n');
}

function readLog() {
  const f = logFile();
  if (!fs.existsSync(f)) return [];
  const rows = [];
  for (const line of fs.readFileSync(f, 'utf8').replace(/^﻿/, '').split(/\r?\n/).slice(1)) {
    if (!line.trim()) continue;
    const cells = []; let cur = '', q = false;
    for (let i = 0; i < line.length; i++) {
      const ch = line[i];
      if (q) { if (ch === '"' && line[i + 1] === '"') { cur += '"'; i++; } else if (ch === '"') q = false; else cur += ch; }
      else if (ch === '"') q = true; else if (ch === ',') { cells.push(cur); cur = ''; } else cur += ch;
    }
    cells.push(cur);
    rows.push(cells);
  }
  return rows.reverse();
}

/** Machines that already hold this licence ID in the log (an ID should name one licence). */
function idUsedFor(licenseId, machineGrouped) {
  return readLog().filter((r) => r[1] === 'license' && r[2] === licenseId && r[3] !== machineGrouped).map((r) => r[3]);
}

// ------------------------------------------------------------------------------------------------ signed results
/** Results signed in this session: token -> {text, fileName, logRow}. The window refers to them by token only. */
const ISSUED = new Map();
let nextToken = 1;
function remember(entry) {
  const token = nextToken++;
  ISSUED.set(token, entry);
  if (ISSUED.size > 50) ISSUED.delete(ISSUED.keys().next().value);
  return token;
}
const SAVED = new Set();      // files written in this session (the only files "show in folder" will reveal)

// ------------------------------------------------------------------------------------------------ window
function createWindow() {
  const win = new BrowserWindow({
    width: 1240, height: 860, minWidth: 1040, minHeight: 720,
    title: 'GPI License Generator', backgroundColor: '#F4F7F5', autoHideMenuBar: true,
    icon: path.join(__dirname, 'assets', 'icon.png'),
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false, sandbox: true },
  });
  win.removeMenu();
  win.loadFile(path.join(__dirname, 'renderer', 'index.html'));
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  win.webContents.on('will-navigate', (e) => e.preventDefault());
  if (process.env.GPI_SMOKE) smoke(win, process.env.GPI_SMOKE);
}

/** Development check: fills the form, generates and saves a license, writes a screenshot (GPI_SMOKE=<png path>). */
function smoke(win, png) {
  win.webContents.once('did-finish-load', () => setTimeout(async () => {
    try {
      await win.webContents.executeJavaScript(`
        document.getElementById('machine').value = 'GPI1M:1A2B-3C4D-5E6F-7081-92A3-B4C5-D6E7-F809';
        document.getElementById('machine').dispatchEvent(new Event('input'));
        document.getElementById('owner').value = '吉林水稻合作社 Jilin Rice Cooperative';
        document.getElementById('crop').value = 'rice';
        document.getElementById('crop').dispatchEvent(new Event('change'));
        document.querySelectorAll('.var').forEach((c, i) => { c.checked = i < 3; });
        document.getElementById('licForm').requestSubmit(); true;`);
      await new Promise((r) => setTimeout(r, 1500));
      if (process.env.GPI_SMOKE_SAVE) {                    // GPI_SMOKE_SAVE=<scratch folder>: also save, never into the real output folder
        OUT_DIR = process.env.GPI_SMOKE_SAVE; fs.mkdirSync(OUT_DIR, { recursive: true });
        await win.webContents.executeJavaScript(`document.getElementById('saveBmp').click(); true;`);
        await new Promise((r) => setTimeout(r, 1000));
      }
      const result = await win.webContents.executeJavaScript(
        `[document.getElementById('formMsg').textContent, document.getElementById('qrInfo').textContent, document.getElementById('saveMsg').textContent].join(' | ')`);
      fs.writeFileSync(png, (await win.webContents.capturePage()).toPNG());
      console.log('SMOKE: ' + result);
    } catch (e) { console.log('SMOKE ERROR: ' + e.message); }
    app.quit();
  }, 800));
}

// ------------------------------------------------------------------------------------------------ IPC
/** Wraps a handler: arguments are checked by the handler, any error becomes {ok:false, message}. */
const handle = (channel, fn) => ipcMain.handle(channel, async (e, ...a) => {
  try { return await fn(...a); } catch (err) { return { ok: false, message: err.message }; }
});
const str = (v, max) => { if (typeof v !== 'string' || v.length > max) throw new Error('Invalid input.'); return v; };

let CATALOG = null;
handle('init', () => {
  const s = settings();
  const keyId = L.isKeyId(s.keyId) ? Number(s.keyId) : 1;
  if (!CATALOG) CATALOG = JSON.parse(fs.readFileSync(path.join(__dirname, 'catalog.json'), 'utf8'));
  return {
    version: app.getVersion(),
    catalog: CATALOG,
    lists: { types: L.TYPES, categories: L.CATEGORIES, categoryCodes: L.CATEGORY_CODES, modules: L.MODULES,
      parts: { pest: L.PART_PEST, disease: L.PART_DISEASE, weed: L.PART_WEED }, keyIds: Object.keys(L.APP_PUBLIC_KEYS).map(Number) },
    keyId, key: keyInfo(keyFileFor(keyId), keyId), outputDir: outputDir(), today: L.todayYmd(),
    defaults: { owner: s.lastOwner || '', jurisdiction: s.jurisdiction || 'Northeast Asia' },
  };
});

handle('key:find', (keyId) => {
  keyId = L.checkKeyId(keyId);
  saveSettings({ keyId });
  return keyInfo(keyFileFor(keyId), keyId);
});

handle('key:browse', async (keyId) => {
  keyId = L.checkKeyId(keyId);
  const r = await dialog.showOpenDialog({
    title: `Private key ${keyId}`, properties: ['openFile'],
    filters: [{ name: 'Private key', extensions: ['b64', 'pem', 'key', 'txt'] }, { name: 'All files', extensions: ['*'] }],
  });
  if (r.canceled || !r.filePaths.length) return null;
  const info = keyInfo(r.filePaths[0], keyId);
  if (info.ok) { keyFiles[keyId] = info.file; saveSettings({ [`key${keyId}`]: info.file, keyId }); }
  return info;
});

handle('machine:check', (text) => {
  const id = L.normalizeMachineId(str(text, 200));
  return { ok: true, id, grouped: L.groupMachineId(id) };
});

handle('license:newId', (machine) => L.defaultLicenseId(str(machine || '', 200)));

handle('license:sign', (spec) => {
  if (!spec || typeof spec !== 'object') throw new Error('Invalid input.');
  const s = L.normalizeSpec(spec);                         // validates every field before the key is touched
  const text = L.buildLicense(s, signingKey(s.keyId));
  L.verifyText(text, L.PREFIX, s.keyId);                   // exactly the check the phone will do
  const qr = L.qrMatrix(text);
  const grouped = L.groupMachineId(s.machineId);
  const others = idUsedFor(s.id, grouped);
  saveSettings({ lastOwner: s.owner, jurisdiction: s.jurisdiction });
  const token = remember({
    text, fileName: safeBmpName(`${s.id}_${s.machineId.slice(0, 8)}`),
    logRow: ['license', s.id, grouped, s.owner, L.TYPES[s.type], L.CATEGORIES[s.category], s.crop,
      s.varieties.length ? s.varieties.join(' ') : 'all', '0x' + s.modules.toString(16), s.issue, s.expiry, s.keyId],
  });
  return {
    ok: true, token, text, qr, spec: { ...s, machineGrouped: grouped },
    warning: [others.length ? `License ID ${s.id} was already issued to ${others[0]}. Use "New ID" if this is a different licence.` : '',
      qr.scannerSafe ? '' : 'No scanner-safe QR layout was found; test this .bmp on the phone before sending it.'].filter(Boolean).join(' '),
  };
});

handle('activation:sign', (request, keyId) => {
  keyId = L.checkKeyId(keyId);
  const day = L.todayYmd();
  const a = L.buildActivation(str(request, 400), keyId, signingKey(keyId), day);
  L.verifyText(a.text, L.ACT_RESP, keyId);
  const grouped = L.groupMachineId(a.machineId);
  const token = remember({
    text: a.text, fileName: safeBmpName(`ACT_${a.licenseId}_${a.machineId.slice(0, 8)}`),
    logRow: ['activation', a.licenseId, grouped, '', '', '', '', '', '', day, '', keyId],
  });
  const qr = L.qrMatrix(a.text);
  return { ok: true, token, text: a.text, licenseId: a.licenseId, machineId: a.machineId, grouped, issued: day, qr,
    warning: qr.scannerSafe ? '' : 'No scanner-safe QR layout was found; test this .bmp on the phone before sending it.' };
});

/** Saves the rendered QR (RGBA from the canvas) of a signed result as .bmp + .txt, and logs it. */
handle('bmp:save', async (token, img, ask) => {
  const entry = ISSUED.get(token);
  if (!entry) throw new Error('Generate the QR again before saving.');
  if (!img || typeof img !== 'object') throw new Error('Invalid image.');
  let file = path.join(outputDir(), entry.fileName);
  if (ask) {
    const r = await dialog.showSaveDialog({ title: 'Save QR license', defaultPath: file, filters: [{ name: 'Bitmap', extensions: ['bmp'] }] });
    if (r.canceled || !r.filePath) return { ok: false, canceled: true };
    file = r.filePath;
  }
  file = writeQrFiles(file, { width: img.width, height: img.height, rgba: img.rgba }, entry.text);
  if (!entry.logged) { logIssue([new Date().toISOString(), ...entry.logRow, path.basename(file)]); entry.logged = true; }
  SAVED.add(file);
  return { ok: true, file };
});

handle('output:choose', async () => {
  const r = await dialog.showOpenDialog({ title: 'Output folder', properties: ['openDirectory', 'createDirectory'], defaultPath: outputDir() });
  if (r.canceled || !r.filePaths.length) return outputDir();
  OUT_DIR = null;
  saveSettings({ outputDir: r.filePaths[0] });
  return outputDir();
});

handle('log:read', () => readLog());
handle('shell:show', (file) => {
  if (typeof file === 'string' && SAVED.has(file) && fs.existsSync(file)) shell.showItemInFolder(file);
  else shell.openPath(outputDir());
  return true;
});
handle('clipboard:write', (text) => { clipboard.writeText(str(text, 8000)); return true; });
handle('clipboard:read', () => clipboard.readText().slice(0, 8000));

app.whenReady().then(createWindow);
app.on('window-all-closed', () => app.quit());

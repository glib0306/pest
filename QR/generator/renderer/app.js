'use strict';
/* GPI License Generator: renderer. Talks to the main process only through window.gpi (preload). */
const $ = (id) => document.getElementById(id);
let INIT, PART, key = { ok: false }, current = null;

const today = () => { const d = new Date(); return ymd(d); };
const ymd = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
const addDays = (s, n) => { const [y, m, d] = s.split('-').map(Number); return ymd(new Date(y, m - 1, d + n)); };
const el = (tag, attrs, ...kids) => {
  const e = document.createElement(tag);
  Object.entries(attrs || {}).forEach(([k, v]) => { if (k === 'class') e.className = v; else if (k in e) e[k] = v; else e.setAttribute(k, v); });
  kids.forEach((k) => e.append(k));
  return e;
};
const msg = (id, text, kind) => { const m = $(id); m.textContent = text || ''; m.className = 'msg ' + (kind || '') + (m.classList.contains('center') ? ' center' : ''); };

// ------------------------------------------------------------------------------------------ start
(async function start() {
  INIT = await window.gpi.init();
  if (INIT.ok === false) { document.body.textContent = 'Cannot start: ' + INIT.message; return; }
  PART = INIT.lists.parts;
  $('version').textContent = `GPI License Generator ${INIT.version}`;
  // categories: specific ones first, "All categories" last
  const order = [0, 1, 2, 5, 6, 3, 4];
  order.forEach((i) => $('category').append(el('option', { value: i, textContent: INIT.lists.categories[i] })));
  $('category').value = '0';
  INIT.lists.modules.forEach((m, i) => $('modules').append(el('label', { class: 'chip' }, el('input', { type: 'checkbox', checked: true, value: 1 << i, className: 'mod' }), ' ' + m)));
  $('issue').value = today();
  $('expiry').value = addDays(today(), 365);
  key = INIT.key || { ok: false };
  fillCrops();
  $('outDir').textContent = INIT.outputDir;
})();

// ------------------------------------------------------------------------------------------ tabs
document.querySelectorAll('#tabs button').forEach((b) => b.addEventListener('click', () => {
  document.querySelectorAll('#tabs button').forEach((x) => x.classList.toggle('active', x === b));
  document.querySelectorAll('.tab').forEach((t) => t.classList.toggle('active', t.id === 'tab-' + b.dataset.tab));
  if (b.dataset.tab === 'history') loadHistory();
  if (b.dataset.tab === 'packages') pkgSelfCheck();
}));

// ------------------------------------------------------------------------------------------ machine ID
let machineSeq = 0;
async function checkMachine() {
  const v = $('machine').value.trim(), seq = ++machineSeq;
  if (!v) { $('machine').className = ''; msg('machineMsg', ''); return null; }
  const r = await window.gpi.checkMachine(v);
  if (seq !== machineSeq) return r.ok ? r : null;       // a newer keystroke is being checked; don't show stale state
  $('machine').className = r.ok ? 'ok' : 'bad';
  msg('machineMsg', r.ok ? '✓ ' + r.grouped : r.message, r.ok ? 'ok' : 'err');
  return r.ok ? r : null;
}
$('machine').addEventListener('input', () => { checkMachine(); });
$('pasteMachine').addEventListener('click', async () => { $('machine').value = (await window.gpi.paste()).trim(); checkMachine(); });


// ------------------------------------------------------------------------------------------ scope
function fillCrops() {
  const cat = Number($('category').value);
  const code = INIT.lists.categoryCodes[cat];
  const sel = $('crop');
  sel.innerHTML = '';
  sel.append(el('option', { value: '*', textContent: cat === 4 ? '* All crops (every category)' : `* All ${INIT.lists.categories[cat].toLowerCase()}` }));
  INIT.catalog.crops.filter((c) => code === '*' || c.cat === code)
    .forEach((c) => sel.append(el('option', { value: c.code, textContent: `${c.name}  ·  ${c.varieties.length} varieties` })));
  fillVarieties();
}

function fillVarieties() {
  const crop = INIT.catalog.crops.find((c) => c.code === $('crop').value);
  const box = $('varieties');
  box.innerHTML = '';
  box.classList.toggle('disabled', !crop);
  $('varHint').textContent = crop ? 'none ticked = all varieties of the crop' : 'all varieties in the selected scope';
  if (!crop) { box.append(el('div', { class: 'none', id: 'scopeNote', textContent: 'Choose a crop to license single varieties.' })); updateCost(); return; }
  const f = $('varFilter').value.trim().toLowerCase();
  crop.varieties.filter((v) => !f || v.name.toLowerCase().includes(f) || String(v.id).includes(f)).forEach((v) =>
    box.append(el('label', { title: v.kind }, el('input', { type: 'checkbox', value: v.id, className: 'var' }), v.name,
      el('span', { class: 'id', textContent: '#' + v.id }), el('span', { class: 'price', textContent: money(v.price) }))));
  updateCost();
}

// ------------------------------------------------------------------------------------------ cost
/** Price as the app shows it: "USD 20" or "USD 12.50". */
function money(amount) {
  if (typeof amount !== 'number') return '';
  const opts = amount === Math.round(amount) ? {} : { minimumFractionDigits: 2, maximumFractionDigits: 2 };
  return (INIT.catalog.currency ? INIT.catalog.currency + ' ' : '') + amount.toLocaleString('en-US', opts);
}

/** Licence cost of the current scope, computed by the main process (lib/price.js, the same rule it logs). */
let costSeq = 0;
async function updateCost() {
  const seq = ++costSeq;
  const c = await window.gpi.licenceCost({ category: Number($('category').value), crop: $('crop').value,
    varieties: Array.from(document.querySelectorAll('.var:checked')).map((x) => Number(x.value)) });
  if (seq !== costSeq) return;                      // a newer change is on its way
  const n = `${c.count} ${c.count === 1 ? 'variety' : 'varieties'}`;
  $('cost').textContent = c.count
    ? `💲 Licence cost: ${money(c.total)}  ·  ${n}` + (c.unpriced ? ` · ${c.unpriced} without a price` : '')
    : '💲 Licence cost: no varieties in this scope';
  const note = $('scopeNote');                      // no crop chosen: say what the licence covers and costs
  if (note) note.textContent = `This licence covers all ${n} in the selected category, ${money(c.total)} in total. Choose a crop to license single varieties.`;
}
$('category').addEventListener('change', fillCrops);
$('crop').addEventListener('change', () => { $('varFilter').value = ''; fillVarieties(); });
$('varFilter').addEventListener('input', fillVarieties);
$('varieties').addEventListener('change', updateCost);
$('varAll').addEventListener('click', () => { document.querySelectorAll('.var').forEach((c) => { c.checked = true; }); updateCost(); });
$('varNone').addEventListener('click', () => { document.querySelectorAll('.var').forEach((c) => { c.checked = false; }); updateCost(); });

$('term').addEventListener('change', () => { if ($('term').value) $('expiry').value = addDays($('issue').value || today(), Number($('term').value)); });
$('issue').addEventListener('change', () => { if ($('term').value) $('expiry').value = addDays($('issue').value, Number($('term').value)); });
$('expiry').addEventListener('change', () => { $('term').value = ''; });

// ------------------------------------------------------------------------------------------ generate
function spec() {
  let modules = 0;
  document.querySelectorAll('.mod').forEach((c) => { if (c.checked) modules |= Number(c.value); });
  if ($('partPest').checked) modules |= PART.pest;
  if ($('partDisease').checked) modules |= PART.disease;
  if ($('partWeed').checked) modules |= PART.weed;
  return {
        category: Number($('category').value), crop: $('crop').value,
    varieties: Array.from(document.querySelectorAll('.var:checked')).map((c) => Number(c.value)),
    modules, issue: $('issue').value, expiry: $('expiry').value,
    machineId: $('machine').value,
  };
}

$('licForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  msg('formMsg', ''); msg('saveMsg', '');
  if (!key.ok) { msg('formMsg', 'Signing key: ' + (key.message || 'the private key was not found.'), 'err'); return; }
  const m = await checkMachine();
  if (!m) { msg('formMsg', 'Enter the Machine ID shown by the GPI app on the phone.', 'err'); $('machine').focus(); return; }
  const button = e.submitter || $('licForm').querySelector('button[type=submit]');
  button.disabled = true;                                  // one signature per click
  let r;
  try { r = await window.gpi.signLicense(spec()); } finally { button.disabled = false; }
  if (!r.ok) { msg('formMsg', r.message, 'err'); return; }
  updateCost();
  const s = r.spec;                                        // the values actually signed (trimmed, sorted, de-duplicated)
  const crop = INIT.catalog.crops.find((c) => c.code === s.crop);
  const parts = [s.modules & PART.pest && 'pests', s.modules & PART.disease && 'diseases', s.modules & PART.weed && 'weeds'].filter(Boolean).join(', ');
  const scope = (crop ? crop.name : s.crop !== '*' ? s.crop : s.category === 4 ? 'All crops' : 'All ' + INIT.lists.categories[s.category].toLowerCase()) + ' · ' + (s.varieties.length ? s.varieties.length + ' varieties' : 'all varieties') + ' · ' + parts;
  const price = money(r.cost.total);
  const caption = ['GPI QR License', 'License  ' + s.id, 'Scope  ' + scope,
    `Valid  ${s.issue}  →  ${s.expiry}`, 'Machine  ' + s.machineGrouped];
  current = { token: r.token, text: r.text, img: draw($('canvas'), r.qr, caption), file: null };
  $('empty').hidden = true;
  $('saveActions').hidden = false;
  $('qrInfo').textContent = `QR version ${r.qr.version} · ${r.text.length} characters · error correction ${r.qr.ecc} · signature verified`;
  if (r.warning) msg('formMsg', `⚠ License signed (cost ${price}). ` + r.warning, 'err');
  else msg('formMsg', `✓ License signed: ${r.cost.count} ${r.cost.count === 1 ? 'variety' : 'varieties'}, cost ${price}. Save the .bmp and send it to the phone.`, 'ok');
});

/** Draws the QR modules and a caption; returns {width, height, rgba} for the BMP writer. */
function draw(canvas, qr, caption) {
  const quiet = qr.quiet, n = qr.size + quiet * 2, scale = qr.scale;   // exactly the picture main checked for the scanner
  const side = n * scale, lineH = 26, capH = caption.length ? caption.length * lineH + 26 : 0;
  canvas.width = side; canvas.height = side + capH;
  const g = canvas.getContext('2d');
  g.fillStyle = '#fff'; g.fillRect(0, 0, canvas.width, canvas.height);
  g.fillStyle = '#000';
  for (let y = 0; y < qr.size; y++)
    for (let x = 0; x < qr.size; x++)
      if (qr.data[y * qr.size + x]) g.fillRect((x + quiet) * scale, (y + quiet) * scale, scale, scale);
  if (caption.length) {
    g.fillStyle = '#0B3D2E'; g.fillRect(quiet * scale, side, side - 2 * quiet * scale, 3);
    caption.forEach((t, i) => {
      g.font = (i === 0 ? 'bold 17px' : '14px') + ' "Segoe UI", "Microsoft YaHei", sans-serif';
      g.fillStyle = i === 0 ? '#0B3D2E' : '#17241F';
      g.fillText(t, quiet * scale, side + 26 + i * lineH, side - 2 * quiet * scale);
    });
  }
  const d = g.getImageData(0, 0, canvas.width, canvas.height);
  return { width: d.width, height: d.height, rgba: d.data };
}

async function save(ask) {
  if (!current) return;
  const r = await window.gpi.saveBmp(current.token, current.img, ask);
  if (r.canceled) return;
  if (!r.ok) { msg('saveMsg', r.message, 'err'); return; }
  current.file = r.file;
  msg('saveMsg', '✓ Saved ' + r.file + ' (and .txt)', 'ok');
}
$('saveBmp').addEventListener('click', () => save(false));
$('saveAs').addEventListener('click', () => save(true));
$('copyText').addEventListener('click', async () => { if (current) { await window.gpi.copy(current.text); msg('saveMsg', 'License text copied.', 'ok'); } });
$('showFile').addEventListener('click', () => window.gpi.show(current && current.file));

// ------------------------------------------------------------------------------------------ history
let HIST = [];
async function loadHistory() { HIST = await window.gpi.readLog(); renderHistory(); }
function renderHistory() {
  const f = $('histFilter').value.trim().toLowerCase();
  const body = $('histTable').querySelector('tbody');
  body.innerHTML = '';
  const rows = HIST.filter((r) => !f || r.join(' ').toLowerCase().includes(f));
  if (!rows.length) { body.append(el('tr', {}, el('td', { colSpan: 9, className: 'muted', textContent: 'No licenses issued yet.' }))); return; }
  rows.forEach((r) => body.append(el('tr', {},
    el('td', { textContent: (r[0] || '').replace('T', ' ').slice(0, 16) }), el('td', { textContent: r[1] }), el('td', { textContent: r[2] }),
    el('td', { className: 'mono', textContent: r[3] }), el('td', { textContent: r[7] }),
    el('td', { textContent: r[8] }), el('td', { textContent: r[11] }), el('td', { textContent: r[13] }), el('td', { textContent: r[14] || '' }))));
}
$('histFilter').addEventListener('input', renderHistory);
$('chooseOut').addEventListener('click', async () => { $('outDir').textContent = await window.gpi.chooseOutput(); loadHistory(); });
$('openOut').addEventListener('click', () => window.gpi.show(null));
$('exportRecords').addEventListener('click', async () => {
  const r = await window.gpi.exportLog();
  if (r.canceled) return;
  if (!r.ok) { alert(r.message); return; }
  alert('Exported ' + r.files + ' file(s) to ' + r.folder);
  window.gpi.show(r.folder);
});

// ------------------------------------------------------------------------------------------ update packages
async function pkgSelfCheck() {
  const r = await window.gpi.packageSelfCheck();
  msg('pkgCheck', (r.ok ? '✓ ' : '') + r.message, r.ok ? 'ok' : 'err');
  $('pkgBuild').disabled = !r.ok;
}
function pkgType() { return $('pkgType').value; }
$('pkgType').addEventListener('change', () => {
  $('pkgCountryRow').style.display = pkgType() === 'registrations' || pkgType() === 'resistance' ? '' : 'none';
  $('pkgFile').textContent = '';
  msg('pkgMsg', '');
});
$('pkgCountryRow').style.display = 'none';
$('pkgChoose').addEventListener('click', async () => {
  const r = await window.gpi.packageChoose(pkgType());
  if (!r.ok) { if (r.message) msg('pkgMsg', r.message, 'err'); return; }
  $('pkgFile').textContent = `${r.name}: ${r.count} items`;
  msg('pkgMsg', '');
});
$('pkgBuild').addEventListener('click', async () => {
  const r = await window.gpi.packageBuild({ type: pkgType(), seq: $('pkgSeq').value, country: $('pkgCountry').value, validUntil: $('pkgValid').value.trim() });
  if (!r.ok) { msg('pkgMsg', r.message, 'err'); return; }
  msg('pkgMsg', `✓ ${r.id}: ${r.count} items, signed with key ${r.keyId} and verified as the app will. Saved: ${r.file}`, 'ok');
  $('pkgSeq').value = Number($('pkgSeq').value) + 1;
});

'use strict';
/** Minimal 24-bit Windows BMP writer (bottom-up rows, 4-byte row padding). Android BitmapFactory reads it. */

const fs = require('fs');
const path = require('path');

const MAX_SIDE = 4096;      // a version-40 QR at scale 4 is < 800 px; anything this large is a caller error

/** rgba: Uint8Array/Buffer of width*height*4 (canvas ImageData order). */
function encodeBmp(width, height, rgba) {
  if (!Number.isInteger(width) || !Number.isInteger(height) || width < 1 || height < 1 || width > MAX_SIDE || height > MAX_SIDE)
    throw new Error(`Image size ${width}×${height} is not valid (1–${MAX_SIDE} px).`);
  if (!rgba || rgba.length !== width * height * 4) throw new Error('Image data does not match the image size.');
  const rowSize = Math.ceil((width * 3) / 4) * 4;
  const dataSize = rowSize * height;
  const b = Buffer.alloc(54 + dataSize);
  b.write('BM', 0, 'ascii');
  b.writeUInt32LE(54 + dataSize, 2);
  b.writeUInt32LE(54, 10);            // pixel data offset
  b.writeUInt32LE(40, 14);            // BITMAPINFOHEADER
  b.writeInt32LE(width, 18);
  b.writeInt32LE(height, 22);         // positive = bottom-up
  b.writeUInt16LE(1, 26);
  b.writeUInt16LE(24, 28);
  b.writeUInt32LE(0, 30);             // BI_RGB
  b.writeUInt32LE(dataSize, 34);
  b.writeInt32LE(3780, 38);           // 96 dpi
  b.writeInt32LE(3780, 42);
  for (let y = 0; y < height; y++) {
    const row = 54 + (height - 1 - y) * rowSize;
    for (let x = 0; x < width; x++) {
      const s = (y * width + x) * 4, d = row + x * 3, al = rgba[s + 3];
      if (al === 255) { b[d] = rgba[s + 2]; b[d + 1] = rgba[s + 1]; b[d + 2] = rgba[s]; continue; }   // opaque: copy (BGR)
      const a = al / 255, w = 255 * (1 - a);                                                          // flatten alpha onto white
      b[d] = Math.round(rgba[s + 2] * a + w);
      b[d + 1] = Math.round(rgba[s + 1] * a + w);
      b[d + 2] = Math.round(rgba[s] * a + w);
    }
  }
  return b;                       // padding bytes stay 0 (Buffer.alloc)
}

/** File name safe on Windows and without folders; always ends in .bmp. */
function safeBmpName(name) {
  let n = path.basename(String(name || '')).replace(/[\\/:*?"<>|\x00-\x1f]/g, '_').replace(/[. ]+$/, '').trim();
  n = n.replace(/\.bmp$/i, '');
  if (!n || /^(con|prn|aux|nul|com\d|lpt\d)$/i.test(n)) n = 'license';
  return n.slice(0, 120) + '.bmp';
}

/** Writes the .bmp and a .txt with the signed text next to it (the same pair from the window and the command line). */
function writeQrFiles(file, img, text) {
  if (!/\.bmp$/i.test(file)) file += '.bmp';
  fs.mkdirSync(path.dirname(path.resolve(file)), { recursive: true });
  fs.writeFileSync(file, encodeBmp(img.width, img.height, img.rgba));
  fs.writeFileSync(file.replace(/\.bmp$/i, '') + '.txt', text + '\r\n');
  return file;
}

/** Plain QR bitmap from a module matrix (used by the command line and the self-test; the app UI adds a caption). */
function qrToRgba(size, isDark, scale, quiet) {
  const px = (size + quiet * 2) * scale;
  const rgba = Buffer.alloc(px * px * 4, 255);
  for (let y = 0; y < size; y++)
    for (let x = 0; x < size; x++) {
      if (!isDark(x, y)) continue;
      for (let dy = 0; dy < scale; dy++)
        for (let dx = 0; dx < scale; dx++) {
          const i = (((y + quiet) * scale + dy) * px + (x + quiet) * scale + dx) * 4;
          rgba[i] = rgba[i + 1] = rgba[i + 2] = 0;
        }
    }
  return { width: px, height: px, rgba };
}

module.exports = { encodeBmp, qrToRgba, safeBmpName, writeQrFiles };

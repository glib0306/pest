'use strict';
/**
 * Scanner-safety check for generated QR codes.
 *
 * The GPI app reads a licence .bmp with ZXing (QrUtil.decode: HybridBinarizer + TRY_HARDER, no PURE_BARCODE).
 * On a pixel-perfect image, some data/mask combinations contain spots that pass every ZXing finder-pattern test
 * (1:1:3:1:1 horizontally, vertically and diagonally). ZXing may then pick a false corner and fail, although the
 * code itself is valid. Which of the 8 masks is affected depends on the data, so the generator tests each mask
 * with this port of ZXing 3.3.x FinderPatternFinder (row scan + crossCheckVertical/Horizontal/Diagonal) on the
 * exact pixels it is about to write, and uses a mask without false finder patterns.
 */

/** ZXing foundPatternCross / foundPatternDiagonal (variance divisor 2 or 1.333). */
function ratioOk(s, div) {
  let t = 0;
  for (let i = 0; i < 5; i++) { if (s[i] === 0) return false; t += s[i]; }
  if (t < 7) return false;
  const m = t / 7, v = m / div;
  return Math.abs(m - s[0]) < v && Math.abs(m - s[1]) < v && Math.abs(3 * m - s[2]) < 3 * v && Math.abs(m - s[3]) < v && Math.abs(m - s[4]) < v;
}
const centerFromEnd = (s, end) => end - s[4] - s[3] - s[2] / 2;

/**
 * Finder-pattern centres ZXing would confirm on a square bit image (get(x, y) -> dark), in pixels.
 * Every row is scanned (stricter than ZXing, which skips rows), so nothing ZXing could find is missed.
 */
function finderCandidates(n, get) {
  const out = [];
  function crossCheck(startI, centerJ, maxCount, origTotal, vertical) {
    const px = vertical ? (i) => get(centerJ, i) : (i) => get(i, centerJ);
    const s = [0, 0, 0, 0, 0];
    let i = startI;
    while (i >= 0 && px(i)) { s[2]++; i--; }
    if (i < 0) return NaN;
    while (i >= 0 && !px(i) && s[1] <= maxCount) { s[1]++; i--; }
    if (i < 0 || s[1] > maxCount) return NaN;
    while (i >= 0 && px(i) && s[0] <= maxCount) { s[0]++; i--; }
    if (s[0] > maxCount) return NaN;
    i = startI + 1;
    while (i < n && px(i)) { s[2]++; i++; }
    if (i === n) return NaN;
    while (i < n && !px(i) && s[3] < maxCount) { s[3]++; i++; }
    if (i === n || s[3] >= maxCount) return NaN;
    while (i < n && px(i) && s[4] < maxCount) { s[4]++; i++; }
    if (s[4] >= maxCount) return NaN;
    const t = s[0] + s[1] + s[2] + s[3] + s[4];
    if (5 * Math.abs(t - origTotal) >= (vertical ? 2 : 1) * origTotal) return NaN;
    return ratioOk(s, 2) ? centerFromEnd(s, i) : NaN;
  }
  function crossCheckDiagonal(ci, cj) {
    const s = [0, 0, 0, 0, 0];
    let i = 0;
    while (ci >= i && cj >= i && get(cj - i, ci - i)) { s[2]++; i++; }
    if (!s[2]) return false;
    while (ci >= i && cj >= i && !get(cj - i, ci - i)) { s[1]++; i++; }
    if (!s[1]) return false;
    while (ci >= i && cj >= i && get(cj - i, ci - i)) { s[0]++; i++; }
    if (!s[0]) return false;
    i = 1;
    while (ci + i < n && cj + i < n && get(cj + i, ci + i)) { s[2]++; i++; }
    while (ci + i < n && cj + i < n && !get(cj + i, ci + i)) { s[3]++; i++; }
    if (!s[3]) return false;
    while (ci + i < n && cj + i < n && get(cj + i, ci + i)) { s[4]++; i++; }
    if (!s[4]) return false;
    return ratioOk(s, 1.333);
  }
  function handle(s, i, j) {
    const total = s[0] + s[1] + s[2] + s[3] + s[4];
    let cj = centerFromEnd(s, j);
    const ci = crossCheck(i, Math.floor(cj), s[2], total, true);
    if (isNaN(ci)) return false;
    cj = crossCheck(Math.floor(cj), Math.floor(ci), s[2], total, false);
    if (isNaN(cj) || !crossCheckDiagonal(Math.floor(ci), Math.floor(cj))) return false;
    const size = total / 7;
    if (!out.some((p) => Math.abs(p.y - ci) <= size && Math.abs(p.x - cj) <= size)) out.push({ x: cj, y: ci, size });
    return true;
  }
  for (let i = 0; i < n; i++) {
    const s = [0, 0, 0, 0, 0];
    let st = 0;
    for (let j = 0; j < n; j++) {
      if (get(j, i)) { if (st & 1) st++; s[st]++; continue; }
      if (st & 1) { s[st]++; continue; }
      if (st !== 4) { s[++st]++; continue; }
      if (ratioOk(s, 2) && handle(s, i, j)) { s.fill(0); st = 0; continue; }
      s[0] = s[2]; s[1] = s[3]; s[2] = s[4]; s[3] = 1; s[4] = 0; st = 3;
    }
    if (ratioOk(s, 2)) handle(s, i, n);
  }
  return out;
}

/** Number of finder-like spots outside the three real finder patterns, for a module matrix drawn at scale/quiet. */
function falseFinderCount(size, data, scale, quiet) {
  const n = (size + 2 * quiet) * scale;
  const get = (x, y) => {
    const mx = Math.floor(x / scale) - quiet, my = Math.floor(y / scale) - quiet;
    return mx >= 0 && my >= 0 && mx < size && my < size && data[my * size + mx] === 1;
  };
  const real = [[3.5, 3.5], [size - 3.5, 3.5], [3.5, size - 3.5]].map(([x, y]) => [(x + quiet) * scale, (y + quiet) * scale]);
  return finderCandidates(n, get).filter((p) => !real.some(([x, y]) => Math.abs(p.x - x) <= 2 * scale && Math.abs(p.y - y) <= 2 * scale)).length;
}

/** Module scale used for every licence picture (window and command line): about 720 px wide, at least 4 px a module. */
const scaleFor = (size, quiet) => Math.max(4, Math.floor(720 / (size + 2 * quiet)));

module.exports = { finderCandidates, falseFinderCount, scaleFor };

'use strict';
/**
 * Licence cost = the sum of the licence prices of the varieties in the licence scope.
 * Prices come from catalog.json (QR/tools/make_catalog.py), which takes them from the app's reference data
 * (apk/data/seed/prices.json), so the generator charges exactly the price the phone shows for each variety.
 *
 * Scope, as the app applies it: ticked varieties of one crop; else every variety of the crop; else (crop "*")
 * every variety of the category; category "*" = all crops.
 */
function scopeVarieties(catalog, categoryCode, crop, varietyIds) {
  const crops = (catalog && catalog.crops) || [];
  if (crop && crop !== '*') {
    const c = crops.find((x) => x.code === crop);
    if (!c) return [];
    if (varietyIds && varietyIds.length) {
      const want = new Set(varietyIds.map(Number));
      return c.varieties.filter((v) => want.has(Number(v.id)));
    }
    return c.varieties.slice();
  }
  return crops.filter((c) => categoryCode === '*' || c.cat === categoryCode).reduce((all, c) => all.concat(c.varieties), []);
}

/** {count, total, currency, unpriced}: total rounded to cents; unpriced = varieties without a price in the catalogue. */
function licenceCost(catalog, categoryCode, crop, varietyIds) {
  const vs = scopeVarieties(catalog, categoryCode, crop, varietyIds);
  let cents = 0, unpriced = 0;
  for (const v of vs) {
    if (typeof v.price === 'number' && isFinite(v.price) && v.price >= 0) cents += Math.round(v.price * 100);
    else unpriced++;
  }
  return { count: vs.length, total: cents / 100, currency: (catalog && catalog.currency) || '', unpriced };
}

/** "USD 20" / "USD 12.50" */
function formatPrice(amount, currency) {
  const a = Number(amount);
  const s = a === Math.round(a) ? String(a) : a.toFixed(2);
  return (currency ? currency + ' ' : '') + s;
}

module.exports = { scopeVarieties, licenceCost, formatPrice };

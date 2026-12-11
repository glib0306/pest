package com.gpi.app.license;

import android.content.ContentValues;
import android.content.Context;
import android.provider.Settings;

import com.gpi.app.BuildConfig;
import com.gpi.app.core.Db;
import com.gpi.app.core.IO;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Locale;

/** License storage and checks (DEC-26..30). */
public final class LicenseManager {
    private LicenseManager() {}

    // DEC-30 licensed modules (bitmask in the license payload)
    public static final int M_VARIETY = 1, M_SCREENING = 2, M_PREDICTION = 4, M_SENSORS = 8, M_REPORTS = 16, M_MAPS = 32;
    public static final int[] MODULE_BITS = {M_VARIETY, M_SCREENING, M_PREDICTION, M_SENSORS, M_REPORTS, M_MAPS};
    public static final String[] MODULE_NAMES = {"Variety intelligence", "Pest screening", "Pest prediction", "Sensor monitoring", "Reports & analytics", "Geographic maps"};

    /** Part bits inside the modules int. None set = all parts (older licenses). */
    public static final int P_PEST = 1 << 8, P_DISEASE = 1 << 9, P_WEED = 1 << 10, P_ALL = P_PEST | P_DISEASE | P_WEED;

    public static int partBit(String part) {
        if (Pickers.PEST.equals(part)) return P_PEST;
        if (Pickers.DISEASE.equals(part)) return P_DISEASE;
        if (Pickers.WEED.equals(part)) return P_WEED;
        return P_ALL;
    }

    public static int parts(int modules) { int p = modules & P_ALL; return p == 0 ? P_ALL : p; }

    public static String partList(int modules) {
        int p = parts(modules);
        if (p == P_ALL) return "Pests, diseases and weeds";
        StringBuilder sb = new StringBuilder();
        String[] n = {"Pests", "Diseases", "Weeds"};
        int[] b = {P_PEST, P_DISEASE, P_WEED};
        for (int i = 0; i < 3; i++) if ((p & b[i]) != 0) { if (sb.length() > 0) sb.append(", "); sb.append(n[i]); }
        return sb.toString();
    }

    public static String moduleName(int bit) {
        for (int i = 0; i < MODULE_BITS.length; i++) if (MODULE_BITS[i] == bit) return MODULE_NAMES[i];
        return "Module";
    }

    public static String moduleList(int mask) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < MODULE_BITS.length; i++) if ((mask & MODULE_BITS[i]) != 0) { if (sb.length() > 0) sb.append(", "); sb.append(MODULE_NAMES[i]); }
        return sb.length() == 0 ? "None" : sb.toString();
    }

    /** Short, stable device identifier: SHA-256(ANDROID_ID + package), first 32 hex chars, upper case. */
    public static String deviceHash(Context c) {
        String aid = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ANDROID_ID);
        if (aid == null) aid = "unknown";
        return IO.sha256((aid + ":" + c.getPackageName()).getBytes(Charset.forName("UTF-8"))).substring(0, 32).toUpperCase(Locale.US);
    }

    /** Status word for a stored license row. */
    public static String status(Context c, Row lic) {
        Db db = Db.get(c);
        if (db.num("SELECT COUNT(*) FROM license_revocations WHERE license_id=?", lic.s("license_id")) > 0) return "Revoked";
        if (Prefs.clockTampered(c)) return "Clock error";
        long today = Prefs.todayEpochDay(c);
        if (today < lic.l("issue_day") - 1) return "Not yet valid";
        if (today > lic.l("expiry_day")) return "Expired";
        if (lic.l("device_limit") > 0 && lic.l("activated") == 0) return "Not activated";
        return "Valid";
    }

    public static boolean isValid(Context c, Row lic) { return "Valid".equals(status(c, lic)); }

    public static List<Row> all(Context c) {
        return Db.get(c).rows("SELECT * FROM licenses ORDER BY imported_at DESC");
    }

    public static int licensedModules(Context c) {
        int mask = 0;
        for (Row r : all(c)) if (isValid(c, r)) mask |= r.i("modules");
        return mask;
    }

    /** True when the module may be used. In debug builds the caller shows a bypass banner instead. */
    public static boolean moduleLicensed(Context c, int bit) {
        return (licensedModules(c) & bit) != 0;
    }

    public static boolean effectiveAllowed(Context c, int bit) {
        return BuildConfig.DEV_UNLOCK || moduleLicensed(c, bit);
    }

    /**
     * True if a valid license covers this variety. A license with no variety list covers all varieties
     * of its crop (or of its whole category when crop is "*").
     */
    public static boolean varietyLicensed(Context c, long varietyRowId) { return varietyLicensed(c, varietyRowId, null); }

    /** True if a valid license covers this variety for the given part (null = any part). */
    public static boolean varietyLicensed(Context c, long varietyRowId, String part) {
        Db db = Db.get(c);
        Row v = db.row("SELECT v.catalog_id, cr.code, cr.category FROM varieties v JOIN crops cr ON cr.id=v.crop_id WHERE v.id=?", varietyRowId);
        if (v == null) return false;
        int want = part == null ? P_ALL : partBit(part);
        for (Row lic : all(c)) {
            if (!isValid(c, lic)) continue;
            if ((parts(lic.i("modules")) & want) == 0) continue;
            if (covers(db, lic, v)) return true;
        }
        return false;
    }

    private static boolean covers(Db db, Row lic, Row v) {
        long n = db.num("SELECT COUNT(*) FROM license_varieties WHERE license_row_id=?", lic.l("id"));
        if (n > 0)
            return v.has("catalog_id") && db.num("SELECT COUNT(*) FROM license_varieties WHERE license_row_id=? AND catalog_id=?", lic.l("id"), v.l("catalog_id")) > 0;
        int cat = lic.i("category");
        boolean catOk = cat == LicenseCodec.CATEGORY_ALL || (cat >= 0 && cat < LicenseCodec.CATEGORY_CODES.length && LicenseCodec.CATEGORY_CODES[cat].equals(v.s("category")));
        boolean cropOk = "*".equals(lic.s("crop")) || lic.s("crop").equalsIgnoreCase(v.s("code"));
        return catOk && cropOk;
    }

    /** True when the variety may be used, or this is a development build. */
    public static boolean varietyOpen(Context c, long varietyRowId, String part) {
        return BuildConfig.DEV_UNLOCK || varietyLicensed(c, varietyRowId, part);
    }

    /** Crops that have at least one licensed variety for the part (null = any part). */
    public static Set<Long> licensedCropIds(Context c, String part) {
        Set<Long> out = new HashSet<>();
        Db db = Db.get(c);
        int want = part == null ? P_ALL : partBit(part);
        List<Row> lics = new ArrayList<>();
        for (Row lic : all(c)) if (isValid(c, lic) && (parts(lic.i("modules")) & want) != 0) lics.add(lic);
        if (lics.isEmpty()) return out;
        for (Row v : db.rows("SELECT v.id, v.crop_id, v.catalog_id, cr.code, cr.category FROM varieties v JOIN crops cr ON cr.id=v.crop_id")) {
            if (out.contains(v.l("crop_id"))) continue;
            for (Row lic : lics) if (covers(db, lic, v)) { out.add(v.l("crop_id")); break; }
        }
        return out;
    }

    /**
     * Details of a pest, disease or weed are open when a licensed variety (for the entry's part) belongs
     * to one of its host crops. Names stay visible everywhere so users can see what a license covers.
     */
    public static boolean entryOpen(Context c, long pestId) {
        if (BuildConfig.DEV_UNLOCK) return true;
        Db db = Db.get(c);
        String cat = db.str("SELECT category FROM pests WHERE id=?", pestId);
        if (cat == null) return false;
        Set<Long> crops = licensedCropIds(c, Pickers.partOf(cat));
        if (crops.isEmpty()) return false;
        for (Row h : db.rows("SELECT crop_id FROM pest_hosts WHERE pest_id=? AND crop_id IS NOT NULL", pestId))
            if (crops.contains(h.l("crop_id"))) return true;
        return false;
    }

    /** All entries whose details are open, or null when everything is open (development build). */
    public static Set<Long> openEntryIds(Context c) {
        if (BuildConfig.DEV_UNLOCK) return null;
        Set<Long> out = new HashSet<>();
        Db db = Db.get(c);
        for (String part : Pickers.PARTS) {
            Set<Long> crops = licensedCropIds(c, part);
            if (crops.isEmpty()) continue;
            for (Row r : db.rows("SELECT DISTINCT h.pest_id, h.crop_id FROM pest_hosts h JOIN pests p ON p.id=h.pest_id WHERE p.category IN " + Pickers.catSql(part)))
                if (crops.contains(r.l("crop_id"))) out.add(r.l("pest_id"));
        }
        return out;
    }

    public static long save(Context c, LicenseCodec.License l) {
        Db db = Db.get(c);
        db.w().beginTransaction();
        try {
            db.w().delete("licenses", "license_id=?", new String[]{l.id});
            ContentValues v = new ContentValues();
            v.put("license_id", l.id);
            v.put("type", l.type);
            v.put("owner", l.owner);
            v.put("category", l.category);
            v.put("crop", l.crop);
            v.put("modules", l.modules);
            v.put("jurisdiction", l.jurisdiction);
            v.put("issue_day", l.issueDay);
            v.put("expiry_day", l.expiryDay);
            v.put("device_limit", l.deviceLimit);
            v.put("key_id", l.keyId);
            v.put("raw", l.raw);
            v.put("imported_at", System.currentTimeMillis());
            long id = db.insert("licenses", v);
            for (int cat : l.varieties) {
                ContentValues x = new ContentValues();
                x.put("license_row_id", id);
                x.put("catalog_id", cat);
                db.insert("license_varieties", x);
            }
            db.w().setTransactionSuccessful();
            db.audit("license.import", l.id + " (" + LicenseCodec.typeName(l.type) + ")");
            return id;
        } finally { db.w().endTransaction(); }
    }

    /** Applies a verified activation code. Returns an error message, or null on success. */
    public static String activate(Context c, LicenseCodec.Activation a) {
        Db db = Db.get(c);
        Row lic = db.row("SELECT * FROM licenses WHERE license_id=?", a.licenseId);
        if (lic == null) return "License " + a.licenseId + " is not on this device. Import the license first.";
        if (!a.deviceHash.equalsIgnoreCase(deviceHash(c))) return "This activation code was issued for a different device.";
        db.exec("UPDATE licenses SET activated=1, activation_raw=? WHERE id=?", a.raw, lic.l("id"));
        ContentValues v = new ContentValues();
        v.put("license_row_id", lic.l("id"));
        v.put("device_hash", a.deviceHash);
        v.put("activated_at", System.currentTimeMillis());
        db.insert("license_devices", v);
        db.audit("license.activate", a.licenseId);
        return null;
    }

    public static String activationRequest(Context c, String licenseId) {
        return LicenseCodec.ACT_REQ + licenseId + ":" + deviceHash(c);
    }

    public static String day(long epochDay) {
        return com.gpi.app.core.Ui.date(epochDay * 86400000L);
    }
}

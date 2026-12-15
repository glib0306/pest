package com.gpi.app.license;

import android.content.ContentValues;
import android.database.sqlite.SQLiteDatabase;

import com.gpi.app.core.Db;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

/**
 * Signed offline update package (.gpipkg), made by the GPI License Generator (SRS-14-05, DEC-44).
 *
 * <p>File text: {@code GPIPKG1:} + Base64(payload ‖ signature). The payload is format version 1, the key id (one byte
 * each, as in a license) and the UTF-8 JSON manifest; the signature is SHA256withRSA by a license key the app trusts
 * (LicenseCodec, DEC-31). Manifest: {@code type} (revocations, registrations, knowledge or resistance), {@code id}, {@code seq}
 * (increases per type, and per country for registrations), {@code created}, optional {@code country} and
 * {@code valid_until}, and {@code items}.</p>
 *
 * <p>A package is applied only if its signature is valid, its type is known and its seq is higher than that of every
 * package of the same type (and country) already installed, so an old package cannot be replayed. It is applied in
 * one transaction and recorded in offline_packages.</p>
 */
public final class UpdatePackage {
    public static final String PREFIX = "GPIPKG1:";
    public static final String REVOCATIONS = "revocations", REGISTRATIONS = "registrations", KNOWLEDGE = "knowledge", RESISTANCE = "resistance";
    static final int MAX_ITEMS = 100000;

    public final String type, id, created, country, validUntil;
    public final int seq, keyId;
    public final JSONArray items;
    final JSONObject manifest;

    private UpdatePackage(JSONObject m, int keyId) throws LicenseCodec.LicenseException {
        this.manifest = m;
        this.keyId = keyId;
        type = m.optString("type", "");
        id = m.optString("id", "");
        created = m.optString("created", "");
        country = m.optString("country", "").trim().toUpperCase(Locale.US);
        validUntil = m.optString("valid_until", "");
        seq = m.optInt("seq", -1);
        items = m.optJSONArray("items");
        if (!REVOCATIONS.equals(type) && !REGISTRATIONS.equals(type) && !KNOWLEDGE.equals(type) && !RESISTANCE.equals(type))
            throw new LicenseCodec.LicenseException("Unknown package type \"" + type + "\". Update the app.");
        if (id.isEmpty() || seq < 1 || items == null) throw new LicenseCodec.LicenseException("The package manifest is incomplete (id, seq or items missing).");
        if (items.length() > MAX_ITEMS) throw new LicenseCodec.LicenseException("The package has too many items.");
        if (REGISTRATIONS.equals(type) && country.isEmpty()) throw new LicenseCodec.LicenseException("A registration package must name its country.");
    }

    /** Verifies the signature and reads the manifest. Throws with a user-readable reason. */
    public static UpdatePackage parse(String text) throws LicenseCodec.LicenseException {
        if (text == null) throw new LicenseCodec.LicenseException("Empty file.");
        text = text.trim();
        if (!text.startsWith(PREFIX)) throw new LicenseCodec.LicenseException("Not a GPI update package (.gpipkg).");
        byte[] payload = LicenseCodec.verifiedPayload(text.substring(PREFIX.length()), 1);
        String json = new String(Arrays.copyOfRange(payload, 2, payload.length), StandardCharsets.UTF_8);
        try {
            return new UpdatePackage(new JSONObject(json), payload[1] & 0xFF);
        } catch (JSONException e) {
            throw new LicenseCodec.LicenseException("The package manifest is not valid JSON.");
        }
    }

    /**
     * Scope key for the replay check: the type, plus the country for registration packages and for resistance
     * packages that name one (each replaces only the rows of its own country).
     */
    String scope() {
        return REGISTRATIONS.equals(type) || RESISTANCE.equals(type) && !country.isEmpty() ? type + ":" + country : type;
    }

    /** Null if the package may be installed; otherwise why not. */
    public String refusal(Db db) {
        if (db.num("SELECT COUNT(*) FROM offline_packages WHERE package_id=? AND status='installed'", id) > 0)
            return "This package (" + id + ") is already installed.";
        long newest = db.num("SELECT COALESCE(MAX(CAST(version AS INTEGER)), 0) FROM offline_packages WHERE type=? AND status='installed'", scope());
        if (seq <= newest)
            return "A newer or equal package of this kind is already installed (sequence " + newest + "; this one is " + seq + "). Old packages cannot be re-applied.";
        return null;
    }

    /** One-line description for the confirmation dialog. */
    public String summary() {
        String what = REVOCATIONS.equals(type) ? "license revocations" : REGISTRATIONS.equals(type) ? "registered products for " + country
                : RESISTANCE.equals(type) ? "documented resistance cases" : "library documents";
        return items.length() + " " + what + " · package " + id + " · sequence " + seq + (created.isEmpty() ? "" : " · created " + created)
                + (validUntil.isEmpty() ? "" : " · valid until " + validUntil);
    }

    /** Applies the package in one transaction; returns the number of items applied. */
    public int apply(Db db) throws JSONException {
        SQLiteDatabase w = db.w();
        int n = 0;
        w.beginTransaction();
        try {
            if (REVOCATIONS.equals(type)) n = applyRevocations(w);
            else if (REGISTRATIONS.equals(type)) n = applyRegistrations(w);
            else if (RESISTANCE.equals(type)) n = applyResistance(w);
            else n = applyKnowledge(w);
            JSONObject head = new JSONObject(manifest.toString());
            head.remove("items");
            head.put("items_count", items.length());
            head.put("key_id", keyId);
            ContentValues v = new ContentValues();
            v.put("package_id", id);
            v.put("type", scope());
            v.put("version", String.valueOf(seq));
            v.put("created", created);
            v.put("installed_at", System.currentTimeMillis());
            v.put("status", "installed");
            v.put("manifest_json", head.toString());
            w.insertOrThrow("offline_packages", null, v);
            w.setTransactionSuccessful();
        } finally {
            w.endTransaction();
        }
        db.audit("package.install", id + " " + scope() + " seq=" + seq + " items=" + n);
        return n;
    }

    private int applyRevocations(SQLiteDatabase w) throws JSONException {
        int n = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.getJSONObject(i);
            String lid = o.optString("license_id", "").trim();
            if (lid.isEmpty()) continue;
            ContentValues v = new ContentValues();
            v.put("license_id", lid);
            String day = o.optString("day", "");
            if (!day.isEmpty()) v.put("revoked_day", epochDay(day));
            v.put("source", "package " + id);
            if (w.insertWithOnConflict("license_revocations", null, v, SQLiteDatabase.CONFLICT_IGNORE) != -1) n++;
        }
        return n;
    }

    /** A registration package is the complete current list for its country: it replaces the earlier list. */
    private int applyRegistrations(SQLiteDatabase w) throws JSONException {
        w.delete("pesticide_products", "country=?", new String[]{country});
        int n = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.getJSONObject(i);
            String name = o.optString("product_name", "").trim();
            if (name.isEmpty()) continue;
            ContentValues v = new ContentValues();
            v.put("country", country);
            v.put("product_name", name);
            for (String k : new String[]{"active_ingredient", "moa_group", "registration_no", "target_pests", "crops", "pollinator_risk", "pollinator_source"})
                if (!o.optString(k, "").isEmpty()) v.put(k, o.optString(k));
            if (o.has("phi_days")) v.put("phi_days", o.optInt("phi_days"));
            if (o.has("rei_hours")) v.put("rei_hours", o.optInt("rei_hours"));
            v.put("valid_until", o.optString("valid_until", validUntil));
            v.put("source", "package " + id);
            w.insertOrThrow("pesticide_products", null, v);
            n++;
        }
        return n;
    }

    /**
     * Documented resistance cases (DEC-66). The package is the complete current list of the cases it carries for
     * its country, so it replaces the earlier package rows; cases the user entered are kept.
     */
    private int applyResistance(SQLiteDatabase w) throws JSONException {
        w.delete("resistance_cases", "origin='package'" + (country.isEmpty() ? "" : " AND country=?"),
                country.isEmpty() ? null : new String[]{country});
        int n = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.getJSONObject(i);
            String group = o.optString("moa_group", "").trim(), src = o.optString("source", "").trim();
            // a case without its group or its source is not imported: GPI shows no resistance claim it cannot attribute
            if (group.isEmpty() || src.isEmpty()) continue;
            ContentValues v = new ContentValues();
            v.put("moa_group", group);
            v.put("moa_system", o.optString("moa_system", "HRAC"));
            v.put("source", src);
            v.put("origin", "package");
            v.put("created_at", System.currentTimeMillis());
            for (String k : new String[]{"pest_code", "active_ingredient", "note"})
                if (!o.optString(k, "").isEmpty()) v.put(k, o.optString(k));
            v.put("country", o.optString("country", country));
            if (o.has("first_year")) v.put("first_year", o.optInt("first_year"));
            String code = o.optString("pest_code", "");
            if (!code.isEmpty()) {
                android.database.Cursor c = w.rawQuery("SELECT id FROM pests WHERE code=? LIMIT 1", new String[]{code});
                try { if (c.moveToFirst()) v.put("pest_id", c.getLong(0)); } finally { c.close(); }
            }
            w.insertOrThrow("resistance_cases", null, v);
            n++;
        }
        return n;
    }

    /** Adds library documents, or replaces the text of a document with the same title; keeps the search index in step. */
    private int applyKnowledge(SQLiteDatabase w) throws JSONException {
        int n = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.getJSONObject(i);
            String title = o.optString("title", "").trim(), body = o.optString("body", "");
            if (title.isEmpty() || body.isEmpty()) continue;
            ContentValues v = new ContentValues();
            v.put("title", title);
            v.put("category", o.optString("category", ""));
            v.put("body", body);
            v.put("source", o.optString("source", "package " + id));
            long docId;
            android.database.Cursor c = w.rawQuery("SELECT id FROM knowledge_docs WHERE title=? LIMIT 1", new String[]{title});
            try { if (c.moveToFirst()) docId = c.getLong(0); else docId = -1; } finally { c.close(); }
            if (docId > 0) {
                w.update("knowledge_docs", v, "id=?", new String[]{String.valueOf(docId)});
                w.delete("knowledge_fts", "docid=?", new String[]{String.valueOf(docId)});
            } else {
                docId = w.insertOrThrow("knowledge_docs", null, v);
            }
            ContentValues f = new ContentValues();
            f.put("docid", docId);
            f.put("title", title);
            f.put("body", body);
            w.insertOrThrow("knowledge_fts", null, f);
            n++;
        }
        return n;
    }

    static long epochDay(String ymd) {
        try {
            String[] p = ymd.split("-");
            java.util.Calendar c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
            c.clear();
            c.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
            return c.getTimeInMillis() / 86400000L;
        } catch (Exception e) {
            return 0;
        }
    }
}

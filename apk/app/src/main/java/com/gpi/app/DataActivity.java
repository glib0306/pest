package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.LinearLayout;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Backup;
import com.gpi.app.core.Csv;
import com.gpi.app.core.Db;
import com.gpi.app.core.IO;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseCodec;
import com.gpi.app.license.UpdatePackage;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/** Offline data management (SRS 14; OFF-007, OFF-010): backup, restore, export, integrity, packages. */
public class DataActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Data & backup", NAV_NONE);   // same name as its tile
        render(null);
    }

    private void render(String integrity) {
        LinearLayout body = scrollBody();
        Db db = Db.get(this);
        File dbFile = getDatabasePath(Db.NAME);

        LinearLayout st = Ui.card(this, body);
        st.addView(Ui.text(this, "💽 Local database", 16, Ui.TEXT, true));
        st.addView(Ui.kv(this, "Schema version", String.valueOf(Db.VERSION)));
        st.addView(Ui.kv(this, "Size", IO.humanSize(dbFile.length())));
        st.addView(Ui.kv(this, "Reference data", db.str("SELECT value FROM app_settings WHERE key='seed_version'")));
        // record counts under plain names (the table names meant nothing to a user)
        String[][] tables = {{"pests", "Pests, diseases and weeds"}, {"crops", "Crops"}, {"varieties", "Varieties"}, {"screening_records", "Screenings"},
                {"pest_counts", "Pest counts"}, {"sensor_readings", "Sensor readings"}, {"prediction_records", "Risk forecasts"},
                {"ai_inference_history", "Identifications"}, {"licenses", "Licenses"}, {"alert_records", "Alerts"}, {"audit_log", "Audit entries"}};
        for (String[] t : tables) st.addView(Ui.kv(this, t[1], String.valueOf(db.num("SELECT COUNT(*) FROM " + t[0]))));
        // the parts of GPI's data, each with its entries and its date (BioGuard DIC-004, DIC-005)
        String[][] data = {{"pest_synonyms", "Other scientific names"}, {"knowledge_docs", "Library documents"},
                {"pesticide_products", "Registered products"}, {"resistance_cases", "Documented resistance cases"}};
        for (String[] t : data) st.addView(Ui.kv(this, t[1], String.valueOf(db.num("SELECT COUNT(*) FROM " + t[0]))));
        for (Row r : db.rows("SELECT o.* FROM offline_packages o WHERE o.status='installed' AND o.installed_at=(SELECT MAX(x.installed_at) "
                + "FROM offline_packages x WHERE x.type=o.type AND x.status='installed') ORDER BY o.type")) {
            int n = -1;
            try { n = new JSONObject(r.s("manifest_json")).optInt("items_count", -1); } catch (Exception ignored) { /* older record */ }
            st.addView(Ui.kv(this, "📦 " + r.s("type"), (r.has("created") ? r.s("created") : "—") + (n >= 0 ? " · " + n + " " + com.gpi.app.core.I18n.tr(this, "items") : "")
                    + " · " + com.gpi.app.core.I18n.tr(this, "installed") + " " + Ui.date(r.l("installed_at"))));
        }
        if (integrity != null) st.addView(Ui.kv(this, "Integrity check", integrity));
        st.addView(Ui.button(this, "🩺 Check database integrity", false, v -> {
            String r = db.str("PRAGMA integrity_check");
            long fk = db.rows("PRAGMA foreign_key_check").size();
            db.audit("data.integrity", r + ", fk issues " + fk);
            render(("ok".equalsIgnoreCase(r) ? "OK" : r) + " · foreign key issues: " + fk);
        }));

        LinearLayout bk = Ui.card(this, body);
        bk.addView(Ui.text(this, "🔒 Backup & restore", 16, Ui.TEXT, true));
        bk.addView(Ui.muted(this, "Backups are encrypted with your password (AES-256-GCM) and kept in GPI's Backups folder. Use Share to keep a copy on a computer, USB stick or another phone; a backup left only on this phone is lost with the phone."));
        bk.addView(Ui.button(this, "Create encrypted backup", true, v -> password("Backup password (min. 6 characters)", pw -> {
            try {
                File out = new File(Paths.backups(this), "gpi_backup_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(new java.util.Date()) + ".gpibk");
                Backup.create(this, out, pw.toCharArray());
                db.audit("data.backup", out.getName());
                render(null);
                done("Backup saved", out.getName() + " (" + IO.humanSize(out.length()) + "). Share it now to keep a copy off this phone.", java.util.Collections.singletonList(out));
            } catch (Exception e) { Ui.toast(this, "Backup failed: " + e.getMessage()); }
        })));
        File[] backups = Paths.backups(this).listFiles((d, n) -> n.endsWith(".gpibk"));
        if (backups != null && backups.length > 0) {
            Arrays.sort(backups, (a, c) -> Long.compare(c.lastModified(), a.lastModified()));
            for (File f : backups) bk.addView(Ui.row(this, "🗄️", f.getName(), IO.humanSize(f.length()) + " · " + Ui.time(f.lastModified()), "›",
                    v -> Ui.pick(this, f.getName(), new String[]{"Restore", "Share", "Delete"}, i -> {
                        if (i == 0) restore(f);
                        else if (i == 1) share(java.util.Collections.singletonList(f));
                        else Ui.confirm(this, "Delete " + f.getName() + "?", "Only this backup file is deleted.", () -> { f.delete(); db.audit("data.backup.delete", f.getName()); render(null); });
                    })));
        }
        // a backup made on another phone (copied over USB, received by message): pick it, it is copied here and restored
        bk.addView(Ui.button(this, "Restore from a file…", false, v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            try { startActivityForResult(i, REQ_RESTORE); } catch (android.content.ActivityNotFoundException e) { Ui.toast(this, "No file picker on this phone."); }
        }));

        LinearLayout ex = Ui.card(this, body);
        ex.addView(Ui.text(this, "📤 Export (CSV)", 16, Ui.TEXT, true));
        ex.addView(Ui.muted(this, "Your records are always exportable, licensed or not."));
        ex.addView(Ui.button(this, "Export screening, counts, predictions, sensors and detections", false, v -> exportAll()));

        long pending = db.num("SELECT COUNT(*) FROM sync_queue WHERE exported_at IS NULL");
        LinearLayout xq = Ui.card(this, body);
        xq.addView(Ui.text(this, "🔁 Offline data exchange", 16, Ui.TEXT, true));
        xq.addView(Ui.muted(this, "Records waiting to be exported to another GPI device by file: " + pending));
        xq.addView(Ui.button(this, "Export pending records to exchange file", false, v -> exchange()));

        // Signed update packages (.gpipkg, DEC-44): license revocations, national product registrations, library updates.
        LinearLayout pk = Ui.card(this, body);
        pk.addView(Ui.text(this, "📦 Signed update packages", 16, Ui.TEXT, true));
        pk.addView(Ui.muted(this, "Files (.gpipkg) from your license provider with license revocations, the national list of registered pesticide products, or library updates. Each package is checked against the app's signing keys before anything changes, and an older package cannot replace a newer one."));
        pk.addView(Ui.button(this, "Import update package", false, v -> pickPackage()));
        for (Row r : db.rows("SELECT * FROM offline_packages WHERE status='installed' ORDER BY installed_at DESC LIMIT 5"))
            pk.addView(Ui.kv(this, r.s("type") + " #" + r.s("version"), r.s("package_id") + " · " + Ui.date(r.l("installed_at"))));

        // Security log (ISO/IEC 27001 A.8.15): who imported licenses, restored backups, changed settings.
        LinearLayout au = Ui.card(this, body);
        au.addView(Ui.text(this, "🧾 Audit history", 16, Ui.TEXT, true));
        au.addView(Ui.muted(this, "A record of important actions such as license imports, backups, restores and model changes, kept for checking and troubleshooting."));
        au.addView(Ui.button(this, showAudit ? "Hide audit history" : "Show the latest 30 actions", false, v -> { showAudit = !showAudit; render(integrity); }));
        if (showAudit)
            for (Row a : db.rows("SELECT * FROM audit_log ORDER BY ts DESC LIMIT 30"))
                au.addView(Ui.muted(this, Ui.time(a.l("ts")) + "  " + a.s("action") + "  " + a.s("detail") + "  · " + a.s("user")));
    }

    private boolean showAudit;

    interface OnPw { void pw(String p); }

    private void password(String title, OnPw cb) {
        Ui.input(this, title, "Password", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, p -> {
            if (p.length() < 6) { Ui.toast(this, "Use at least 6 characters."); return; }
            // typed twice: a mistyped password would make the backup impossible to restore
            Ui.input(this, "Repeat the password", "Password", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, p2 -> {
                if (!p.equals(p2)) { Ui.info(this, "Passwords differ", "The two passwords are not the same. No backup was made."); return; }
                cb.pw(p);
            });
        });
    }

    private void restore(File f) {
        Ui.confirm(this, "Restore " + f.getName() + "?", "The current database will be replaced. A safety copy of the current database is kept in the Backups folder.", () ->
                Ui.input(this, "Backup password", "Password", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, pw -> {
                    try {
                        Backup.restore(this, f, pw.toCharArray(), Paths.backups(this));
                        com.gpi.app.data.MediaRepo.invalidate();
                        com.gpi.app.media.ImageLoader.get(this).clearMemory();
                        Db.get(this).audit("data.restore", f.getName());
                        Ui.toast(this, "Database restored.");
                        Intent in = new Intent(this, MainActivity.class);
                        in.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(in);
                    } catch (Exception e) {
                        Ui.info(this, "Restore failed", e.getMessage());
                    }
                }));
    }

    private void exportAll() {
        try {
            Db db = Db.get(this);
            long ts = System.currentTimeMillis();
            int a = Csv.write(db, new File(Paths.exports(this), "screening_" + ts + ".csv"),
                    "SELECT s.id, datetime(s.started_at/1000,'unixepoch') utc_time, f.name field, c.name crop, v.name variety, s.stage, s.temp_c, s.rh, s.soil_pct, s.damage_percent, s.infestation_level, s.risk_level, s.assessment, s.lat, s.lon, s.recorded_by FROM screening_records s LEFT JOIN field_locations f ON f.id=s.field_id LEFT JOIN crops c ON c.id=s.crop_id LEFT JOIN varieties v ON v.id=s.variety_id ORDER BY s.started_at");
            int b2 = Csv.write(db, new File(Paths.exports(this), "pest_counts_" + ts + ".csv"),
                    "SELECT pc.screening_id, p.scientific_name, pc.count, pc.unit, pc.sample_size, pc.threshold, pc.above_threshold FROM pest_counts pc LEFT JOIN pests p ON p.id=pc.pest_id");
            int c = Csv.write(db, new File(Paths.exports(this), "predictions_" + ts + ".csv"),
                    "SELECT datetime(pr.created_at/1000,'unixepoch') utc_time, p.scientific_name, pr.risk_level, pr.score, pr.confidence, pr.trend, pr.inputs_json FROM prediction_records pr LEFT JOIN pests p ON p.id=pr.pest_id");
            int d = Csv.write(db, new File(Paths.exports(this), "sensor_readings_" + ts + ".csv"),
                    "SELECT g.bt_name, r.node_address, datetime(r.ts,'unixepoch') utc_time, r.temp_c, r.rh, r.soil_raw, r.soil_pct, r.light_raw, r.light_idx, r.status_bits FROM sensor_readings r JOIN sensor_gateways g ON g.id=r.gateway_id ORDER BY r.ts");
            // self-study: detections with their photo file and the organism the user chose (review_status 'confirmed')
            int e = Csv.write(db, new File(Paths.exports(this), "detections_" + ts + ".csv"),
                    "SELECT h.id, datetime(h.created_at/1000,'unixepoch') utc_time, h.image_path, h.method, h.model_version, h.confidence, h.confidence_level, " +
                    "p.code pest_code, p.scientific_name, CASE WHEN h.result_pest_id IS NOT NULL THEN 'confirmed' END review_status, " +
                    "NULL verified_code, NULL verified_name, NULL plant_part, NULL description " +
                    "FROM ai_inference_history h LEFT JOIN pests p ON p.id=h.result_pest_id " +
                    "WHERE h.image_path IS NOT NULL ORDER BY h.created_at");
            db.audit("data.export", a + "/" + b2 + "/" + c + "/" + d + "/" + e);
            final String tsName = "_" + ts + ".csv";
            File[] made = Paths.exports(this).listFiles((dir, n) -> n.endsWith(tsName));
            done("Export complete", "Screening " + a + " rows, counts " + b2 + ", predictions " + c + ", sensor readings " + d + ", detections " + e + " (for AI self-study).", made == null ? new java.util.ArrayList<>() : Arrays.asList(made));
        } catch (Exception e) {
            Ui.toast(this, "Export failed: " + e.getMessage());
        }
    }

    private void exchange() {
        try {
            Db db = Db.get(this);
            List<Row> q = db.rows("SELECT * FROM sync_queue WHERE exported_at IS NULL ORDER BY id");
            if (q.isEmpty()) { Ui.toast(this, "Nothing to export."); return; }
            JSONObject root = new JSONObject();
            root.put("format", "gpi-exchange-1");
            root.put("created", System.currentTimeMillis());
            root.put("device", com.gpi.app.license.LicenseManager.deviceHash(this));
            JSONArray items = new JSONArray();
            for (Row r : q) {
                Row rec = db.row("SELECT * FROM " + r.s("entity") + " WHERE id=?", r.l("entity_id"));
                JSONObject it = new JSONObject();
                it.put("entity", r.s("entity"));
                it.put("action", r.s("action"));
                if (rec != null) it.put("record", new JSONObject(rec));
                items.put(it);
            }
            root.put("items", items);
            File f = new File(Paths.exports(this), "gpi_exchange_" + System.currentTimeMillis() + ".json");
            IO.write(f, root.toString(1).getBytes("UTF-8"));
            db.exec("UPDATE sync_queue SET exported_at=? WHERE exported_at IS NULL", System.currentTimeMillis());
            db.audit("data.exchange.export", f.getName() + " " + q.size());
            done("Exchange file created", q.size() + " records in " + f.getName() + ". Share it to the other GPI device. SHA-256 for checking the transfer: " + IO.sha256(f), java.util.Collections.singletonList(f));
            render(null);
        } catch (Exception e) {
            Ui.toast(this, "Exchange export failed: " + e.getMessage());
        }
    }

    private static final int REQ_PACKAGE = 5201, REQ_RESTORE = 5202;

    /** A finished file task: what was made, with Share, because GPI's own folders are hard to reach from other apps. */
    private void done(String title, String msg, List<File> files) {
        androidx.appcompat.app.AlertDialog.Builder b = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(com.gpi.app.core.I18n.tr(this, title)).setMessage(com.gpi.app.core.I18n.tr(this, msg))
                .setNegativeButton(com.gpi.app.core.I18n.tr(this, "Close"), null);
        if (!files.isEmpty()) b.setPositiveButton(com.gpi.app.core.I18n.tr(this, "Share"), (d, w) -> share(files));
        b.show();
    }

    private void share(List<File> files) {
        try {
            java.util.ArrayList<android.net.Uri> us = new java.util.ArrayList<>();
            for (File f : files) us.add(androidx.core.content.FileProvider.getUriForFile(this, com.gpi.app.core.Photo.AUTHORITY, f));
            Intent s = new Intent(us.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
            s.setType(files.get(0).getName().endsWith(".csv") ? "text/csv" : "application/octet-stream");
            if (us.size() == 1) s.putExtra(Intent.EXTRA_STREAM, us.get(0)); else s.putParcelableArrayListExtra(Intent.EXTRA_STREAM, us);
            s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(s, com.gpi.app.core.I18n.tr(this, "Share")));
        } catch (Exception e) { Ui.toast(this, "Nothing on this phone can receive the file."); }
    }

    private void pickPackage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, REQ_PACKAGE);
        } catch (android.content.ActivityNotFoundException e) {
            Ui.info(this, "No file picker", "Copy the .gpipkg file to " + Paths.packages(this).getAbsolutePath() + " and use a file manager to open it with GPI.");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PACKAGE && res == RESULT_OK && data != null && data.getData() != null) importPackage(data.getData());
        if (req == REQ_RESTORE && res == RESULT_OK && data != null && data.getData() != null) {
            String name = null;
            try (android.database.Cursor cur = getContentResolver().query(data.getData(), new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cur != null && cur.moveToFirst()) name = cur.getString(0);
            } catch (Exception ignored) {}
            if (name == null || !name.endsWith(".gpibk")) { Ui.info(this, "Not a GPI backup", "Choose a .gpibk file made with Create encrypted backup."); return; }
            File dst = new File(Paths.backups(this), new File(name).getName());
            try (java.io.InputStream in = getContentResolver().openInputStream(data.getData()); java.io.OutputStream out = new java.io.FileOutputStream(dst)) {
                byte[] buf = new byte[65536]; int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } catch (Exception e) { dst.delete(); Ui.toast(this, "Could not copy the file."); return; }
            render(null);
            restore(dst);
        }
    }

    /** Reads, verifies and (after confirmation) applies a signed update package. */
    private void importPackage(android.net.Uri u) {
        String text;
        try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
            if (in == null) throw new java.io.IOException("cannot open");
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) {
                buf.write(b, 0, n);
                if (buf.size() > 64 * 1024 * 1024) throw new java.io.IOException("file too large");
            }
            text = new String(buf.toByteArray(), "UTF-8");
        } catch (Exception e) {
            Ui.info(this, "Cannot open file", "The file could not be read: " + e.getMessage());
            return;
        }
        Db db = Db.get(this);
        UpdatePackage pkg;
        try {
            pkg = UpdatePackage.parse(text);
        } catch (LicenseCodec.LicenseException e) {
            db.audit("package.reject", e.getMessage());
            Ui.info(this, "Package not accepted", e.getMessage());
            return;
        }
        String no = pkg.refusal(db);
        if (no != null) { db.audit("package.reject", pkg.id + ": " + no); Ui.info(this, "Package not accepted", no); return; }
        Ui.confirm(this, "Install update package", "Signature valid (key " + pkg.keyId + ").\n\n" + pkg.summary()
                + (UpdatePackage.REGISTRATIONS.equals(pkg.type) ? "\n\nThis replaces the registered-product list for " + pkg.country + "."
                   : UpdatePackage.RESISTANCE.equals(pkg.type) ? "\n\nThis replaces the resistance cases of earlier packages. Cases you entered yourself are kept." : ""), () -> {
            try {
                int n = pkg.apply(db);
                Ui.info(this, "Package installed", n + " items applied from " + pkg.id + ".");
            } catch (Exception e) {
                Ui.info(this, "Package not installed", "Nothing was changed: " + e.getMessage());
            }
            render(null);
        });
    }
}

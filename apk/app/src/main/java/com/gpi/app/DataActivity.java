package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.LinearLayout;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Crypto;
import com.gpi.app.core.Csv;
import com.gpi.app.core.Db;
import com.gpi.app.core.IO;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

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
        setupShell("Data Management", NAV_NONE);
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
        String[] tables = {"pests", "crops", "varieties", "screening_records", "pest_counts", "sensor_readings", "prediction_records", "ai_inference_history", "licenses", "alert_records", "audit_log"};
        StringBuilder sb = new StringBuilder();
        for (String t : tables) sb.append(t).append(": ").append(db.num("SELECT COUNT(*) FROM " + t)).append("\n");
        st.addView(Ui.muted(this, sb.toString().trim()));
        if (integrity != null) st.addView(Ui.kv(this, "Integrity check", integrity));
        st.addView(Ui.button(this, "🩺 Check database integrity", false, v -> {
            String r = db.str("PRAGMA integrity_check");
            long fk = db.rows("PRAGMA foreign_key_check").size();
            db.audit("data.integrity", r + ", fk issues " + fk);
            render(("ok".equalsIgnoreCase(r) ? "OK" : r) + " · foreign key issues: " + fk);
        }));

        LinearLayout bk = Ui.card(this, body);
        bk.addView(Ui.text(this, "🔒 Backup & restore", 16, Ui.TEXT, true));
        bk.addView(Ui.muted(this, "Backups are encrypted with your password (AES-256-GCM) and saved to " + Paths.backups(this).getAbsolutePath() + ". Copy them to USB or SD card."));
        bk.addView(Ui.button(this, "Create encrypted backup", true, v -> password("Backup password (min. 6 characters)", pw -> {
            try {
                db.num("PRAGMA wal_checkpoint(FULL)");
                File out = new File(Paths.backups(this), "gpi_backup_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(new java.util.Date()) + ".gpibk");
                Crypto.encrypt(dbFile, out, pw.toCharArray());
                db.audit("data.backup", out.getName());
                Ui.toast(this, "Backup saved: " + out.getName());
                render(null);
            } catch (Exception e) { Ui.toast(this, "Backup failed: " + e.getMessage()); }
        })));
        File[] backups = Paths.backups(this).listFiles((d, n) -> n.endsWith(".gpibk"));
        if (backups != null && backups.length > 0) {
            Arrays.sort(backups, (a, c) -> Long.compare(c.lastModified(), a.lastModified()));
            for (File f : backups) bk.addView(Ui.row(this, "🗄️", f.getName(), IO.humanSize(f.length()) + " · " + Ui.time(f.lastModified()), "Restore", v -> restore(f)));
        }

        LinearLayout ex = Ui.card(this, body);
        ex.addView(Ui.text(this, "📤 Export (CSV)", 16, Ui.TEXT, true));
        ex.addView(Ui.muted(this, "Your records are always exportable, licensed or not."));
        ex.addView(Ui.button(this, "Export screening, counts, predictions and sensors", false, v -> exportAll()));

        long pending = db.num("SELECT COUNT(*) FROM sync_queue WHERE exported_at IS NULL");
        LinearLayout xq = Ui.card(this, body);
        xq.addView(Ui.text(this, "🔁 Offline data exchange", 16, Ui.TEXT, true));
        xq.addView(Ui.muted(this, "Records waiting to be exported to another GPI device by file (DEC-17): " + pending));
        xq.addView(Ui.button(this, "Export pending records to exchange file", false, v -> exchange()));

        LinearLayout pk = Ui.card(this, body);
        pk.addView(Ui.text(this, "📦 Offline packages", 16, Ui.TEXT, true));
        List<Row> pkgs = db.rows("SELECT * FROM offline_packages ORDER BY installed_at DESC");
        if (pkgs.isEmpty()) pk.addView(Ui.muted(this, "No packages installed. Signed packages (.gpipkg: knowledge, AI models, varieties, licenses, revocations) are installed from " + Paths.packages(this).getAbsolutePath() + ". Package installation is scheduled for Phase 22."));
        for (Row p : pkgs) pk.addView(Ui.kv(this, p.s("package_id"), p.s("type") + " v" + p.s("version") + " · " + p.s("status")));

        LinearLayout au = Ui.card(this, body);
        au.addView(Ui.text(this, "🧾 Audit history (latest 30)", 16, Ui.TEXT, true));
        for (Row a : db.rows("SELECT * FROM audit_log ORDER BY ts DESC LIMIT 30"))
            au.addView(Ui.muted(this, Ui.time(a.l("ts")) + "  " + a.s("action") + "  " + a.s("detail") + "  · " + a.s("user")));
    }

    interface OnPw { void pw(String p); }

    private void password(String title, OnPw cb) {
        Ui.input(this, title, "Password", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, p -> {
            if (p.length() < 6) { Ui.toast(this, "Use at least 6 characters."); return; }
            cb.pw(p);
        });
    }

    private void restore(File f) {
        Ui.confirm(this, "Restore " + f.getName() + "?", "The current database will be replaced. A safety copy of the current database is kept in the Backups folder.", () ->
                Ui.input(this, "Backup password", "Password", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, pw -> {
                    try {
                        byte[] data = Crypto.decrypt(f, pw.toCharArray());
                        if (data.length < 100 || !new String(data, 0, 15, "US-ASCII").equals("SQLite format 3")) throw new Exception("Decrypted file is not a SQLite database");
                        File dbFile = getDatabasePath(Db.NAME);
                        Db.get(this).num("PRAGMA wal_checkpoint(FULL)");
                        IO.copy(dbFile, new File(Paths.backups(this), "before_restore_" + System.currentTimeMillis() + ".db"));
                        Db.reset();
                        com.gpi.app.data.MediaRepo.invalidate();
                        com.gpi.app.media.ImageLoader.get(this).clearMemory();
                        new File(dbFile.getPath() + "-wal").delete();
                        new File(dbFile.getPath() + "-shm").delete();
                        new File(dbFile.getPath() + "-journal").delete();
                        IO.write(dbFile, data);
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
                    "SELECT s.id, datetime(s.started_at/1000,'unixepoch') utc_time, f.name field, c.name crop, v.name variety, s.stage, s.temp_c, s.rh, s.soil_pct, s.damage_percent, s.infestation_level, s.risk_level, s.assessment, s.recorded_by FROM screening_records s LEFT JOIN field_locations f ON f.id=s.field_id LEFT JOIN crops c ON c.id=s.crop_id LEFT JOIN varieties v ON v.id=s.variety_id ORDER BY s.started_at");
            int b2 = Csv.write(db, new File(Paths.exports(this), "pest_counts_" + ts + ".csv"),
                    "SELECT pc.screening_id, p.scientific_name, pc.count, pc.unit, pc.sample_size, pc.threshold, pc.above_threshold FROM pest_counts pc LEFT JOIN pests p ON p.id=pc.pest_id");
            int c = Csv.write(db, new File(Paths.exports(this), "predictions_" + ts + ".csv"),
                    "SELECT datetime(pr.created_at/1000,'unixepoch') utc_time, p.scientific_name, pr.risk_level, pr.score, pr.confidence, pr.trend, pr.inputs_json FROM prediction_records pr LEFT JOIN pests p ON p.id=pr.pest_id");
            int d = Csv.write(db, new File(Paths.exports(this), "sensor_readings_" + ts + ".csv"),
                    "SELECT g.bt_name, r.node_address, datetime(r.ts,'unixepoch') utc_time, r.temp_c, r.rh, r.soil_raw, r.soil_pct, r.light_raw, r.light_idx, r.status_bits FROM sensor_readings r JOIN sensor_gateways g ON g.id=r.gateway_id ORDER BY r.ts");
            db.audit("data.export", a + "/" + b2 + "/" + c + "/" + d);
            Ui.info(this, "Export complete", "Screening " + a + " rows, counts " + b2 + ", predictions " + c + ", sensor readings " + d + ".\n\nFolder: " + Paths.exports(this).getAbsolutePath());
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
            Ui.info(this, "Exchange file created", q.size() + " records → " + f.getAbsolutePath() + "\n\nThe file contains a SHA-256 below for transfer checks:\n" + IO.sha256(f));
            render(null);
        } catch (Exception e) {
            Ui.toast(this, "Exchange export failed: " + e.getMessage());
        }
    }
}

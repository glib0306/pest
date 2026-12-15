package com.gpi.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.LinearLayout;

import androidx.core.content.FileProvider;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.IO;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Photo;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;
import com.gpi.app.logic.Assessment;
import com.gpi.app.logic.ReportBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Reports & analytics (SRS 10). All PDFs are generated on the device. */
public class ReportsActivity extends BaseActivity {
    private int days = 30;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Reports & Analytics", NAV_NONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        LinearLayout body = scrollBody();
        if (!requireModule(LicenseManager.M_REPORTS, body)) return;
        body.addView(Ui.tabs(this, new String[]{"30 days", "90 days", "1 year", "All"}, days == 30 ? 0 : days == 90 ? 1 : days == 365 ? 2 : 3, i -> {
            int[] d = {30, 90, 365, 36500};
            days = d[i];
            render();
        }));
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "Generate report", 16, Ui.TEXT, true));
        String[][] types = {
            {"🌿", "Pest screening report", "screening"},
            {"📈", "Population trend report", "trend"},
            {"🌡️", "Environmental / sensor history", "env"},
            {"🔮", "Prediction report", "prediction"},
            {"🧪", "Control effectiveness report", "control"},
            {"🧬", "Variety-specific report", "variety"},
            {"📅", "Seasonal report", "season"},
        };
        for (String[] t : types) c.addView(Ui.row(this, t[0], t[1], null, "›", v -> generate(t[2], t[1])));

        LinearLayout f = Ui.card(this, body);
        f.addView(Ui.text(this, "Saved reports", 16, Ui.TEXT, true));
        File[] files = Paths.reports(this).listFiles();
        if (files == null || files.length == 0) f.addView(Ui.muted(this, "None yet."));
        else {
            Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (int i = 0; i < files.length && i < 50; i++) {
                final File file = files[i];
                f.addView(Ui.row(this, "📄", file.getName(), Ui.time(file.lastModified()) + " · " + IO.humanSize(file.length()), "Open", v -> openFile(this, file)));
            }
        }
        f.addView(Ui.muted(this, "Folder: " + Paths.reports(this).getAbsolutePath()));
    }

    private void generate(String type, String title) {
        try {
            Db db = Db.get(this);
            long since = System.currentTimeMillis() - days * 86400000L;
            String period = days >= 36500 ? "all records" : "last " + days + " days";
            ReportBuilder r = new ReportBuilder(title, "Period: " + period);
            List<String[]> rows = new ArrayList<>();
            switch (type) {
                case "screening":
                    for (Row s : db.rows("SELECT s.*, f.name fname, c.name cname FROM screening_records s LEFT JOIN field_locations f ON f.id=s.field_id LEFT JOIN crops c ON c.id=s.crop_id WHERE s.started_at>=? ORDER BY s.started_at", since))
                        rows.add(new String[]{Ui.date(s.l("started_at")), s.s("fname"), s.s("cname"), s.s("stage"), pct(s.d("damage_percent"), 0), s.s("risk_level")});
                    r.heading("Screenings (" + rows.size() + ")");
                    r.table(new String[]{"Date", "Field", "Crop", "Stage", "Damage", "Risk"}, new float[]{0.16f, 0.2f, 0.16f, 0.22f, 0.12f, 0.14f}, rows);
                    rows = new ArrayList<>();
                    for (Row s : db.rows("SELECT o.pest_name, COUNT(*) n FROM screening_observations o JOIN screening_records s ON s.id=o.screening_id WHERE s.started_at>=? GROUP BY o.pest_name ORDER BY n DESC", since))
                        rows.add(new String[]{s.has("pest_name") ? s.s("pest_name") : "Unidentified", s.s("n")});
                    r.heading("Pests observed");
                    r.table(new String[]{"Pest", "Observations"}, new float[]{0.75f, 0.25f}, rows);
                    break;
                case "trend":
                    for (Row s : db.rows("SELECT p.scientific_name, date(s.started_at/1000,'unixepoch') d, AVG(pc.count) c, pc.unit, MAX(pc.threshold) thr FROM pest_counts pc JOIN screening_records s ON s.id=pc.screening_id JOIN pests p ON p.id=pc.pest_id WHERE s.started_at>=? GROUP BY p.id, d ORDER BY p.scientific_name, d", since))
                        rows.add(new String[]{s.s("scientific_name"), s.s("d"), Ui.fmt(s.d("c"), 1), s.s("unit"), s.has("thr") ? Ui.fmt(s.d("thr"), 1) : "—"});
                    r.heading("Average counts per day");
                    r.table(new String[]{"Pest", "Date", "Avg count", "Unit", "Threshold"}, new float[]{0.32f, 0.17f, 0.15f, 0.21f, 0.15f}, rows);
                    break;
                case "env":
                    for (Row s : db.rows("SELECT g.bt_name, r.node_address, date(r.ts,'unixepoch') d, MIN(r.temp_c) tmin, MAX(r.temp_c) tmax, AVG(r.rh) rh, AVG(r.soil_pct) soil, COUNT(*) n FROM sensor_readings r JOIN sensor_gateways g ON g.id=r.gateway_id WHERE r.ts>=? GROUP BY r.gateway_id, r.node_address, d ORDER BY d", since / 1000))
                        rows.add(new String[]{s.s("d"), s.s("bt_name") + "/" + s.s("node_address"), Ui.fmt(s.d("tmin"), 1) + "–" + Ui.fmt(s.d("tmax"), 1), Ui.fmt(s.d("rh"), 0), Ui.fmt(s.d("soil"), 0), s.s("n")});
                    r.heading("Daily sensor summary (UTC days)");
                    r.table(new String[]{"Date", "Gateway/node", "Temp °C", "RH %", "Soil %", "Readings"}, new float[]{0.16f, 0.26f, 0.18f, 0.12f, 0.12f, 0.16f}, rows);
                    r.para("Soil % is relative after two-point calibration. Light is a relative index (not lux).");
                    break;
                case "prediction":
                    for (Row s : db.rows("SELECT pr.*, p.scientific_name FROM prediction_records pr LEFT JOIN pests p ON p.id=pr.pest_id WHERE pr.created_at>=? ORDER BY pr.created_at", since))
                        rows.add(new String[]{Ui.date(s.l("created_at")), s.s("scientific_name"), s.s("risk_level"), Ui.fmt(s.d("score") * 100, 0), s.s("trend"), s.s("confidence")});
                    r.heading("Predictions (" + rows.size() + ")");
                    r.table(new String[]{"Date", "Pest", "Risk", "Score", "Trend", "Data quality"}, new float[]{0.15f, 0.33f, 0.14f, 0.1f, 0.14f, 0.14f}, rows);
                    r.para("Draft rule-based estimates. Validate locally before use in treatment decisions.");
                    break;
                case "control": {
                    r.heading("Count before and after recorded control actions");
                    r.para("For each field and pest, consecutive screenings are compared. A control action recorded in Field Monitoring between them is listed. Change = later count vs earlier count.");
                    for (Row s : db.rows("SELECT s.field_id, f.name fname, p.scientific_name, pc.pest_id, s.started_at, pc.count FROM pest_counts pc JOIN screening_records s ON s.id=pc.screening_id JOIN pests p ON p.id=pc.pest_id LEFT JOIN field_locations f ON f.id=s.field_id WHERE s.started_at>=? ORDER BY s.field_id, pc.pest_id, s.started_at", since)) {
                        rows.add(new String[]{s.s("fname"), s.s("scientific_name"), Ui.date(s.l("started_at")), Ui.fmt(s.d("count"), 1), s.s("field_id"), s.s("pest_id"), s.s("started_at")});
                    }
                    List<String[]> out = new ArrayList<>();
                    for (int i = 1; i < rows.size(); i++) {
                        String[] a = rows.get(i - 1), b2 = rows.get(i);
                        if (!a[4].equals(b2[4]) || !a[5].equals(b2[5])) continue;
                        Row act = db.row("SELECT value FROM monitoring_records WHERE field_id=? AND type='Control action' AND recorded_at BETWEEN ? AND ? ORDER BY recorded_at LIMIT 1", a[4], a[6], b2[6]);
                        double before = Double.parseDouble(a[3]), after = Double.parseDouble(b2[3]);
                        String change = before > 0 ? String.format(Locale.US, "%+.0f%%", (after - before) * 100 / before) : "—";
                        out.add(new String[]{a[0], a[1], a[2] + " → " + b2[2], a[3] + " → " + b2[3], change, act == null ? "—" : act.s("value")});
                    }
                    r.table(new String[]{"Field", "Pest", "Dates", "Counts", "Change", "Action"}, new float[]{0.14f, 0.22f, 0.22f, 0.13f, 0.1f, 0.19f}, out);
                    break;
                }
                case "variety":
                    for (Row s : db.rows("SELECT c.name cname, COALESCE(v.name,'(not specified)') vname, COUNT(*) n, AVG(s.damage_percent) dmg, SUM(CASE WHEN s.risk_level IN ('High','Critical') THEN 1 ELSE 0 END) hi FROM screening_records s JOIN crops c ON c.id=s.crop_id LEFT JOIN varieties v ON v.id=s.variety_id WHERE s.started_at>=? GROUP BY c.id, v.id ORDER BY c.name", since))
                        rows.add(new String[]{s.s("cname"), s.s("vname"), s.s("n"), pct(s.d("dmg"), 1), s.s("hi")});
                    r.heading("Screenings by variety");
                    r.table(new String[]{"Crop", "Variety", "Screenings", "Mean damage", "High/critical"}, new float[]{0.18f, 0.32f, 0.15f, 0.17f, 0.18f}, rows);
                    r.para("Differences reflect your own records only and are not validated susceptibility ratings.");
                    break;
                default:
                    for (Row s : db.rows("SELECT strftime('%Y-%m', s.started_at/1000, 'unixepoch') m, COUNT(DISTINCT s.id) n, COUNT(o.id) obs, AVG(s.damage_percent) dmg FROM screening_records s LEFT JOIN screening_observations o ON o.screening_id=s.id WHERE s.started_at>=? GROUP BY m ORDER BY m", since))
                        rows.add(new String[]{s.s("m"), s.s("n"), s.s("obs"), pct(s.d("dmg"), 1)});
                    r.heading("Monthly activity");
                    r.table(new String[]{"Month", "Screenings", "Pest observations", "Mean damage"}, new float[]{0.25f, 0.25f, 0.25f, 0.25f}, rows);
                    r.heading("Infestation levels");
                    for (int lvl = 0; lvl <= 5; lvl++) r.kv(Assessment.levelWord(lvl), String.valueOf(db.num("SELECT COUNT(*) FROM screening_records WHERE infestation_level=? AND started_at>=?", lvl, since)));
            }
            String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", java.util.Locale.US).format(new java.util.Date());
            File out = new File(Paths.reports(this), "GPI_" + type + "_" + stamp + ".pdf");   // readable, sorts by date
            for (int k = 2; out.exists(); k++) out = new File(Paths.reports(this), "GPI_" + type + "_" + stamp + "_" + k + ".pdf");
            File f = r.save(out);
            db.audit("report." + type, f.getName());
            openFile(this, f);
            render();
        } catch (Exception e) {
            Ui.toast(this, "Report failed: " + e.getMessage());
        }
    }

    /** "48%", or "—" when nothing was recorded (not "—%"). */
    private static String pct(double v, int decimals) { return Double.isNaN(v) ? "—" : Ui.fmt(v, decimals) + "%"; }

    /** Opens a local file with an installed viewer (offline). */
    public static void openFile(Activity a, File f) {
        try {
            Uri u = FileProvider.getUriForFile(a, Photo.AUTHORITY, f);
            Intent in = new Intent(Intent.ACTION_VIEW);
            in.setDataAndType(u, f.getName().endsWith(".pdf") ? "application/pdf" : f.getName().endsWith(".csv") ? "text/csv" : "*/*");
            in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(in);
        } catch (Exception e) {
            // no viewer for this file type (common for PDF on farm phones): say where it is and offer to share it
            new androidx.appcompat.app.AlertDialog.Builder(a)
                    .setTitle(com.gpi.app.core.I18n.tr(a, "Report saved"))
                    .setMessage(f.getName() + '\n' + '\n' + com.gpi.app.core.I18n.tr(a, "No app on this phone can open this file. Share it to another app or device, or copy it over USB from:") + '\n' + f.getParent())
                    .setPositiveButton(com.gpi.app.core.I18n.tr(a, "Share"), (d, w) -> {
                        try {
                            Uri u = FileProvider.getUriForFile(a, Photo.AUTHORITY, f);
                            Intent s = new Intent(Intent.ACTION_SEND);
                            s.setType(f.getName().endsWith(".pdf") ? "application/pdf" : "*/*");
                            s.putExtra(Intent.EXTRA_STREAM, u);
                            s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            a.startActivity(Intent.createChooser(s, com.gpi.app.core.I18n.tr(a, "Share")));
                        } catch (Exception ex) { Ui.toast(a, "No app can share this file."); }
                    })
                    .setNegativeButton(com.gpi.app.core.I18n.tr(a, "Close"), null)
                    .show();
        }
    }
}

package com.gpi.app;

import android.os.Bundle;
import android.text.TextUtils;
import android.widget.LinearLayout;

import com.gpi.app.ai.ModelRegistry;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

import org.json.JSONObject;

import java.util.List;

/** AI model management (SRS 4.9, 4.10). */
public class ModelsActivity extends BaseActivity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("AI Model Management", NAV_NONE);
        addAction("🕘", "Inference history", v -> open(InferenceHistoryActivity.class));
        render(null);
    }

    private void render(List<String> log) {
        LinearLayout body = scrollBody();
        LinearLayout inst = Ui.card(this, body);
        inst.addView(Ui.text(this, "Install a model (offline)", 16, Ui.TEXT, true));
        inst.addView(Ui.muted(this, "Copy the model folder by USB or SD card to:\n" + Paths.models(this).getAbsolutePath() + "/<Type>/<ModelId>/\n\nRequired files: model.gpim (GPI Lite) and metadata.json (id, name, version, type, labels, dataset, metrics, thresholds, references, checksum = SHA-256 of model.gpim). Train them with the self-study project. Types: " + TextUtils.join(", ", ModelRegistry.TYPES) + "."));
        inst.addView(Ui.button(this, "🔍 Scan & verify models", true, v -> render(ModelRegistry.scan(this))));
        if (log != null) {
            LinearLayout l = Ui.card(this, body);
            l.addView(Ui.text(this, "Scan result", 15, Ui.TEXT, true));
            l.addView(Ui.body(this, TextUtils.join("\n", log)));
        }

        List<Row> models = ModelRegistry.models(this);
        body.addView(Ui.section(this, "Installed models (" + models.size() + ")"));
        for (Row m : models) {
            LinearLayout c = Ui.card(this, body);
            LinearLayout h = Ui.h(this);
            h.addView(Ui.text(this, "🧠 " + m.s("name"), 16, Ui.TEXT, true), Ui.weight(1));
            boolean active = "active".equals(m.s("status"));
            h.addView(Ui.chip(this, active ? "Active" : "Disabled", active ? Ui.GREEN_LIGHT : Ui.GREY_LIGHT, active ? Ui.GREEN : Ui.MUTED));
            c.addView(h);
            c.addView(Ui.kv(this, "Type", m.s("type")));
            if (m.s("metadata_json").contains("\"bundled\":true")) c.addView(Ui.kv(this, "Source", "Preinstalled with GPI (results are preliminary)"));
            c.addView(Ui.kv(this, "Active version", m.has("version") ? m.s("version") : "—"));
            c.addView(Ui.kv(this, "Field validation", validation(m.s("metadata_json"))));
            final long mid = m.l("id");
            for (Row v : ModelRegistry.versions(this, mid)) {
                c.addView(Ui.divider(this));
                c.addView(Ui.kv(this, "Version " + v.s("version"), (v.l("verified") == 1 ? "✓ " : "✗ ") + v.s("verify_message")));
                c.addView(Ui.muted(this, "SHA-256 " + (v.s("checksum").length() > 16 ? v.s("checksum").substring(0, 16) + "…" : v.s("checksum")) + " · installed " + Ui.time(v.l("installed_at"))));
                final long vid = v.l("id");
                final String meta = v.s("metadata_json");
                c.addView(Ui.buttonRow(this,
                        Ui.button(this, "Info", false, x -> Ui.info(this, "Model metadata", pretty(meta))),
                        Ui.button(this, active && vid == m.l("active_version_id") ? "Active ✓" : "Activate", true, x -> {
                            String err = ModelRegistry.activate(this, mid, vid);
                            if (err != null) Ui.toast(this, err); else render(null);
                        })));
            }
            if (active) c.addView(Ui.button(this, "Disable", false, v -> { ModelRegistry.disable(this, mid); render(null); }));
        }
        if (models.isEmpty()) Ui.card(this, body).addView(Ui.muted(this, "No models installed. Until a validated model is installed, use manual identification. GPI does not claim species recognition without a validated model."));
        speedCard(body);
    }

    /** Speed check on this phone (DEC-69): times the identification steps and a search, and keeps the last result. */
    private void speedCard(LinearLayout body) {
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "⏱ Speed check on this phone", 16, Ui.TEXT, true));
        c.addView(Ui.muted(this, "Times the steps of an identification with the models active on this phone, on a bundled test photo enlarged to 1600 × 1200, and one encyclopedia search. Each step runs " + com.gpi.app.logic.SpeedCheck.RUNS + " times after a warm-up; the middle value is shown. The result is for this phone only."));
        final android.widget.TextView out = Ui.body(this, com.gpi.app.core.Prefs.get(this, "speed_check_last", ""));
        out.setTextIsSelectable(true);
        c.addView(out);
        final android.widget.Button run = Ui.button(this, "Run speed check", true, null);
        run.setOnClickListener(v -> {
            run.setEnabled(false);
            out.setText(com.gpi.app.core.I18n.tr(this, "Running… keep the screen on."));
            final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
            new Thread(() -> {
                String text;
                try { text = report(com.gpi.app.logic.SpeedCheck.run(this)); }
                catch (Exception e) { text = com.gpi.app.core.I18n.tr(this, "The speed check stopped:") + " " + e.getMessage(); }
                final String t = text;
                h.post(() -> {
                    if (isFinishing()) return;
                    out.setText(t);
                    run.setEnabled(true);
                    com.gpi.app.core.Prefs.put(this, "speed_check_last", t);
                    com.gpi.app.core.Db.get(this).audit("perf.check", t.split("\n")[0]);
                });
            }).start();
        });
        c.addView(run);
        c.addView(Ui.button(this, "Copy result", false, v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && out.getText().length() > 0) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("GPI speed check", out.getText()));
                Ui.toast(this, "Copied.");
            }
        }));
    }

    private String report(com.gpi.app.logic.SpeedCheck.Result r) {
        java.util.Locale us = java.util.Locale.US;
        StringBuilder b = new StringBuilder();
        b.append(r.device).append(" · ").append(r.android).append(" · ").append(r.memory).append(" RAM · ").append(r.cores)
                .append(' ').append(com.gpi.app.core.I18n.tr(this, "cores")).append('\n');
        if (r.emulator) b.append(com.gpi.app.core.I18n.tr(this, "Emulator: these times describe the computer running it, not a phone.")).append('\n');
        b.append(new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", us).format(new java.util.Date())).append(" · GPI ")
                .append(BuildConfig.VERSION_NAME).append("\n\n");
        for (com.gpi.app.logic.SpeedCheck.Step s : r.steps)
            b.append(com.gpi.app.core.I18n.tr(this, s.name)).append(": ").append(String.format(us, "%d ms (%d–%d)", s.medianMs, s.minMs, s.maxMs)).append('\n');
        b.append('\n').append(com.gpi.app.core.I18n.tr(this, "One-photo identification, computing only:")).append(' ')
                .append(String.format(us, "%.1f s", r.identifyMs / 1000.0));
        if (!r.notes.isEmpty()) b.append('\n').append(com.gpi.app.core.I18n.tr(this, r.notes));
        return b.toString();
    }

    private static String pretty(String json) {
        try { return new JSONObject(json).toString(2); } catch (Exception e) { return json; }
    }

    /** "Validated on N field photos (x %)", or why results are capped at "Possible". */
    private static String validation(String metaJson) {
        try {
            JSONObject v = new JSONObject(metaJson == null ? "{}" : metaJson).optJSONObject("validation");
            if (v != null && v.optBoolean("field", false))
                return "Validated on " + v.optInt("images") + " real field photos, accuracy " + String.format(java.util.Locale.US, "%.1f%%", v.optDouble("accuracy") * 100);
        } catch (Exception ignored) {
            // unreadable metadata counts as not validated
        }
        return "Not validated on real field photos: results capped at \"Possible\", no symptom areas";
    }
}

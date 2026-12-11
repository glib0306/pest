package com.gpi.app;

import android.os.Bundle;
import android.text.TextUtils;
import android.widget.LinearLayout;

import com.gpi.app.ai.ModelRegistry;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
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
        LinearLayout rt = Ui.card(this, body);
        rt.addView(Ui.text(this, "Runtime", 16, Ui.TEXT, true));
        rt.addView(Ui.chip(this, ModelRegistry.RUNTIME_AVAILABLE ? "Local runtime ready" : "Runtime not bundled", ModelRegistry.RUNTIME_AVAILABLE ? Ui.GREEN_LIGHT : Ui.AMBER_LIGHT, ModelRegistry.RUNTIME_AVAILABLE ? Ui.GREEN : Ui.AMBER));
        rt.addView(Ui.muted(this, ModelRegistry.RUNTIME_NOTE));
        rt.addView(Ui.kv(this, "Inference", "On this device only. Never sent to any server."));
        rt.addView(Ui.kv(this, "Inference history", Db.get(this).num("SELECT COUNT(*) FROM ai_inference_history") + " records"));

        LinearLayout inst = Ui.card(this, body);
        inst.addView(Ui.text(this, "Install a model (offline)", 16, Ui.TEXT, true));
        inst.addView(Ui.muted(this, "Copy the model folder by USB or SD card to:\n" + Paths.models(this).getAbsolutePath() + "/<Type>/<ModelId>/\n\nRequired files: model.tflite and metadata.json (id, name, version, architecture, input, labels, dataset, metrics, runtime, references, checksum = SHA-256 of the model file). Types: " + TextUtils.join(", ", ModelRegistry.TYPES) + "."));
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
            c.addView(Ui.kv(this, "Active version", m.has("version") ? m.s("version") : "—"));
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
        if (models.isEmpty()) Ui.card(this, body).addView(Ui.muted(this, "No models installed. Until a validated model is installed, use manual identification. GPI does not claim species recognition without a validated model (SRS 4.11)."));
    }

    private static String pretty(String json) {
        try { return new JSONObject(json).toString(2); } catch (Exception e) { return json; }
    }
}

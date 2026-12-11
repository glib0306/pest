package com.gpi.app;

import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.gpi.app.ai.ImageAnalysis;
import com.gpi.app.ai.ImageTools;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Geo;
import com.gpi.app.core.Photo;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

import java.util.Locale;

/**
 * Field analysis (PDW-IMS modules 4–6): damaged leaf area %, insect counting on sticky traps, and weed cover /
 * density. Measured offline from a photo; the overlay shows what was counted and a sensitivity slider corrects it.
 * Results are saved with GPS for the farm map, reports and treatment evaluation.
 */
public class FieldAnalysisActivity extends BaseActivity {
    static final String[] MODES = {"damage", "trap", "weed"};
    static final String[] MODE_LABELS = {"🍂 Leaf damage", "🪤 Trap count", "🌿 Weed cover"};
    private int mode = 0;
    private String path;
    private float sensitivity = 0.5f;
    private ImageAnalysis.Result result;
    private Row crop, pest;
    private LinearLayout resultBox;
    private EditText extra;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Field analysis", NAV_NONE);
        String m = getIntent().getStringExtra("mode");
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(m)) mode = i;
        path = getIntent().getStringExtra("path");
        if (b != null) { mode = b.getInt("mode", mode); path = b.getString("path", path); }
        if (getIntent().hasExtra("crop_id")) crop = Db.get(this).row("SELECT * FROM crops WHERE id=?", getIntent().getLongExtra("crop_id", 0));
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("mode", mode);
        out.putString("path", path);
    }

    private void render() {
        LinearLayout body = scrollBody();
        body.addView(Ui.tabs(this, MODE_LABELS, mode, i -> { mode = i; result = null; render(); }));
        LinearLayout c = Ui.card(this, body);
        String[] what = {
            "Damaged leaf area. Photograph one leaf (or leaflet) filling the frame, on a plain background, in diffuse light. Yellowing, brown and necrotic tissue is measured against healthy green tissue. Holes are not counted.",
            "Insect counting. Photograph a yellow or blue sticky trap straight from above, filling the frame. Dark insects on the board are counted; each counted insect is boxed in red so you can check.",
            "Weed cover. Photograph bare soil between crop rows (or before crop emergence) from about 1.5 m. Green vegetation cover is measured; add the number of weeds counted in a quadrat for density."
        };
        c.addView(Ui.text(this, MODE_LABELS[mode], 17, Ui.TEXT, true));
        c.addView(Ui.muted(this, what[mode]));
        c.addView(Ui.buttonRow(this,
                Ui.button(this, "📷  Camera", true, v -> Photo.camera(this)),
                Ui.button(this, "🖼  Gallery", false, v -> Photo.gallery(this))));

        LinearLayout ctx = Ui.card(this, body);
        ctx.addView(Ui.selector(this, "🌱", "Crop", crop == null ? null : crop.s("name"), v -> Pickers.crop(this, r -> { crop = r; render(); })));
        String part = mode == 2 ? "weed" : null;
        ctx.addView(Ui.selector(this, mode == 2 ? "🌿" : "🐛", mode == 2 ? "Weed species (optional)" : "Organism (optional)", pest == null ? null : pest.s("scientific_name"),
                v -> Pickers.pest(this, crop == null ? null : crop.l("id"), part, r -> { pest = Db.get(this).row("SELECT * FROM pests WHERE id=?", r.l("id")); render(); })));
        extra = Ui.numberEdit(this, mode == 1 ? "Days the trap was exposed (for insects/day)" : mode == 2 ? "Weeds counted in quadrat (optional)" : "Leaves sampled on this plant (optional)");
        ctx.addView(extra);

        resultBox = Ui.v(this);
        body.addView(resultBox);
        if (path != null) analyse();

        recent(body);
    }

    private void analyse() {
        resultBox.removeAllViews();
        LinearLayout c = Ui.card(this, resultBox);
        c.addView(Ui.muted(this, "Analysing on the device…"));
        final String p = path;
        final int m = mode;
        final float s = sensitivity;
        new Thread(() -> {
            Bitmap bmp = ImageTools.load(p, 1200);
            ImageAnalysis.Result r = bmp == null ? null : m == 0 ? ImageAnalysis.damage(bmp, s) : m == 1 ? ImageAnalysis.trap(bmp, s) : ImageAnalysis.greenCover(bmp, s);
            ui.post(() -> { if (!isFinishing()) show(r); });
        }).start();
    }

    private void show(ImageAnalysis.Result r) {
        result = r;
        resultBox.removeAllViews();
        LinearLayout c = Ui.card(this, resultBox);
        if (r == null) { c.addView(Ui.banner(this, "danger", "The image could not be read.")); return; }
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(r.overlay);
        iv.setAdjustViewBounds(true);
        iv.setClipToOutline(true);
        iv.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(16)));
        c.addView(iv, Ui.match());
        LinearLayout h = Ui.h(this);
        h.setPadding(0, dp(10), 0, 0);
        TextView big = Ui.text(this, mode == 1 ? String.valueOf((int) r.value) : Ui.fmt(r.value, 1) + "%", 34, Ui.GREEN_DARK, true);
        big.setTypeface(Ui.BLACK);
        h.addView(big);
        LinearLayout m = Ui.v(this);
        m.setPadding(dp(12), 0, 0, 0);
        m.addView(Ui.text(this, r.unit, 14, Ui.TEXT, true));
        m.addView(Ui.muted(this, interpret(r)));
        h.addView(m, Ui.weight(1));
        c.addView(h);
        if (r.detail.contains("warning")) c.addView(Ui.banner(this, "warn", "Little plant tissue found: fill the frame with the leaf on a plain background."));
        if (pest != null && pest.has("action_threshold")) c.addView(Ui.banner(this, "info", "🎯 Action threshold for " + pest.s("scientific_name") + ": " + pest.s("action_threshold")));

        c.addView(Ui.text(this, "Sensitivity: adjust until the overlay matches what you see", 13, Ui.MUTED, true));
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(Math.round(sensitivity * 100));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean u) {}
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) { sensitivity = s.getProgress() / 100f; analyse(); }
        });
        c.addView(sb);
        c.addView(Ui.muted(this, "Colour-based estimate made offline. Check the overlay; for official assessments use the standard rating method for the crop."));
        c.addView(Ui.button(this, "💾  Save measurement", true, v -> save()));
    }

    private String interpret(ImageAnalysis.Result r) {
        if (mode == 0) return r.value < 5 ? "Slight damage (0–5%)" : r.value < 15 ? "Moderate damage (5–15%)" : r.value < 30 ? "Severe damage (15–30%)" : "Very severe damage (>30%)";
        if (mode == 1) {
            double days = num(extra);
            return days > 0 ? String.format(Locale.US, "%.1f insects per trap per day", r.value / days) : "Enter the exposure days for a daily rate";
        }
        double n = num(extra);
        return (r.value < 5 ? "Low" : r.value < 20 ? "Moderate" : "High") + " weed cover" + (n > 0 ? String.format(Locale.US, " · %.0f weeds in quadrat", n) : "");
    }

    private static double num(EditText e) {
        try { return Double.parseDouble(e.getText().toString().trim()); } catch (Exception x) { return 0; }
    }

    private void save() {
        if (result == null) return;
        final ContentValues v = new ContentValues();
        v.put("created_at", System.currentTimeMillis());
        v.put("kind", MODES[mode]);
        v.put("image_path", path);
        if (crop != null) v.put("crop_id", crop.l("id"));
        if (pest != null) v.put("pest_id", pest.l("id"));
        v.put("value", result.value);
        v.put("unit", result.unit);
        v.put("method", "colour analysis v1 (offline)");
        double x = num(extra);
        v.put("detail", result.detail.replace("}", ",\"extra\":" + x + "}"));
        v.put("notes", interpret(result));
        Runnable store = () -> {
            long id = Db.get(this).insert("field_measurements", v);
            Db.get(this).audit("measure." + MODES[mode], String.valueOf(result.value));
            Ui.toast(this, "Saved" + (v.containsKey("lat") ? " with GPS" : " (no GPS fix)") + ".");
            render();
        };
        if (Geo.hasPermission(this)) Geo.fix(this, (loc, err) -> {
            if (loc != null) { v.put("lat", loc.getLatitude()); v.put("lon", loc.getLongitude()); }
            store.run();
        });
        else { Geo.request(this); store.run(); }
    }

    private void recent(LinearLayout body) {
        java.util.List<Row> rows = Db.get(this).rows("SELECT m.*, c.name crop, p.scientific_name pest FROM field_measurements m LEFT JOIN crops c ON c.id=m.crop_id LEFT JOIN pests p ON p.id=m.pest_id WHERE m.kind=? ORDER BY m.created_at DESC LIMIT 8", MODES[mode]);
        if (rows.isEmpty()) return;
        body.addView(Ui.sectionHeader(this, "Recent measurements", null, null));
        LinearLayout c = Ui.card(this, body);
        for (Row r : rows) {
            String val = "trap".equals(r.s("kind")) ? (int) r.d("value") + " insects" : Ui.fmt(r.d("value"), 1) + "%";
            c.addView(Ui.row(this, mode == 0 ? "🍂" : mode == 1 ? "🪤" : "🌿", val + (r.has("pest") ? " · " + r.s("pest") : ""),
                    Ui.time(r.l("created_at")) + (r.has("crop") ? " · " + r.s("crop") : "") + (r.has("lat") ? " · 📍" : ""), null, null));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        String p = Photo.result(this, req, res, data);
        if (p != null) { path = p; result = null; render(); }
    }
}

package com.gpi.app;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.cardview.widget.CardView;

import com.gpi.app.ai.ImageTools;
import com.gpi.app.ai.ModelRegistry;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Photo;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.widget.CropImageView;

import java.io.File;
import java.util.List;

/** AI Pest Identification and Camera Identification (SRS 3.4, 4.1). */
public class IdentifyActivity extends BaseActivity {
    private CropImageView imageView;
    private String imagePath;
    private Bitmap current;
    private LinearLayout stepsBox;
    private ProgressBar progress;
    private TextView cropBtnLabel;
    private boolean busy;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Detect" + (getIntent().hasExtra("part") ? " " + Pickers.partLabel(getIntent().getStringExtra("part")).toLowerCase() : ""), NAV_NONE);
        if (b != null) imagePath = b.getString("path");
        if (imagePath != null && new File(imagePath).exists()) showEditor();
        else {
            showHome();
            if ("camera".equals(getIntent().getStringExtra("mode")) && b == null) Photo.camera(this);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (imagePath != null) out.putString("path", imagePath);
    }

    private void showHome() {
        LinearLayout body = scrollBody();
        LinearLayout hero = Ui.card(this, body);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView e = Ui.text(this, "🔬", 44, Ui.TEXT, false);
        e.setGravity(Gravity.CENTER);
        hero.addView(e);
        TextView t = Ui.text(this, "Camera · AI · Sensors · Field evidence", 15, Ui.GREEN, true);
        t.setGravity(Gravity.CENTER);
        hero.addView(t);
        TextView s = Ui.muted(this, "GPI combines the photo, your crop and variety, the symptoms and the live sensor conditions to rank pests, diseases and weeds. Everything runs on this phone.");
        s.setGravity(Gravity.CENTER);
        hero.addView(s);

        Object[][] tiles = {
            {"📷", "Camera", "Take photo", (View.OnClickListener) v -> Photo.camera(this)},
            {"🖼️", "Gallery", "Select image", (View.OnClickListener) v -> Photo.gallery(this)},
            {"📝", "No photo", "Symptoms + sensors", (View.OnClickListener) v -> startActivity(context(new Intent(this, IdentifyResultActivity.class)))},
            {"🕘", "History", "Detection records", (View.OnClickListener) v -> open(InferenceHistoryActivity.class)},
        };
        for (int i = 0; i < tiles.length; i += 2) {
            LinearLayout row = Ui.h(this);
            row.addView(tile(tiles[i]));
            row.addView(tile(tiles[i + 1]));
            body.addView(row);
        }

        LinearLayout mc = Ui.card(this, body);
        LinearLayout mh = Ui.h(this);
        mh.addView(Ui.title(this, "🧠  AI models (local)"), Ui.weight(1));
        List<Row> models = ModelRegistry.models(this);
        long active = 0;
        for (Row m : models) if ("active".equals(m.s("status"))) active++;
        mh.addView(Ui.chip(this, active > 0 ? active + " active" : "None active", active > 0 ? Ui.GREEN_LIGHT : Ui.GREY_LIGHT, active > 0 ? Ui.GREEN : Ui.MUTED));
        mc.addView(mh);
        if (models.isEmpty()) mc.addView(Ui.body(this, "No identification model is installed. You can still capture photos, check their quality and identify pests manually with the encyclopedia."));
        for (Row m : models) mc.addView(Ui.kv(this, m.s("type"), m.s("name") + (m.has("version") ? " v" + m.s("version") : "") + " · " + m.s("status")));
        if (!ModelRegistry.RUNTIME_AVAILABLE) mc.addView(Ui.muted(this, ModelRegistry.RUNTIME_NOTE));
        mc.addView(Ui.muted(this, "Tap to manage models ›"));
        ((View) mc.getParent()).setOnClickListener(v -> open(ModelsActivity.class));

        LinearLayout tips = Ui.card(this, body);
        tips.addView(Ui.title(this, "📌  Photo tips"));
        tips.addView(Ui.body(this, "• Fill the frame with the pest or damaged leaf.\n• Use daylight without harsh glare; avoid shade.\n• Hold steady and tap to focus.\n• Photograph both sides of the leaf and several individuals.\n• Add a coin or ruler for scale when possible."));
    }

    private CardView tile(Object[] t) {
        CardView cv = new CardView(this);
        cv.setRadius(dp(16));
        cv.setCardElevation(dp(2));
        LinearLayout box = Ui.v(this);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(6), dp(14), dp(6), dp(14));
        TextView e = Ui.text(this, (String) t[0], 30, Ui.TEXT, false);
        e.setGravity(Gravity.CENTER);
        box.addView(e);
        TextView n = Ui.text(this, (String) t[1], 16, Ui.TEXT, true);
        n.setGravity(Gravity.CENTER);
        box.addView(n);
        TextView s = Ui.muted(this, (String) t[2]);
        s.setGravity(Gravity.CENTER);
        box.addView(s);
        box.setBackgroundResource(Ui.selectable(this));
        box.setOnClickListener((View.OnClickListener) t[3]);
        cv.addView(box);
        LinearLayout.LayoutParams p = Ui.weight(1);
        p.setMargins(dp(5), dp(5), dp(5), dp(5));
        cv.setLayoutParams(p);
        return cv;
    }

    private void showEditor() {
        current = ImageTools.load(imagePath, ImageTools.WORK_SIZE);
        if (current == null) { Ui.toast(this, "Could not open the image."); imagePath = null; showHome(); return; }
        LinearLayout body = scrollBody();
        imageView = new CropImageView(this);
        imageView.setBitmap(current);
        LinearLayout.LayoutParams ip = Ui.lp(-1, dp(340));
        ip.setMargins(dp(4), dp(4), dp(4), dp(6));
        body.addView(imageView, ip);

        LinearLayout tools = Ui.h(this);
        tools.setBackground(Ui.round(Ui.WHITE, dp(14)));
        tools.setPadding(0, dp(6), 0, dp(6));
        cropBtnLabel = tool(tools, "✂️", "Crop", v -> {
            if (busy) return;
            if (!imageView.isCropMode()) { imageView.setCropMode(true); cropBtnLabel.setText(com.gpi.app.core.I18n.tr(IdentifyActivity.this, "Apply")); }
            else {
                Rect r = imageView.cropRect();
                if (r != null) { current = ImageTools.crop(current, r); imageView.setBitmap(current); }
                imageView.setCropMode(false);
                cropBtnLabel.setText(com.gpi.app.core.I18n.tr(IdentifyActivity.this, "Crop"));
            }
        });
        tool(tools, "🔄", "Rotate", v -> { if (busy) return; current = ImageTools.rotate(current, 90); imageView.setBitmap(current); cropBtnLabel.setText(com.gpi.app.core.I18n.tr(IdentifyActivity.this, "Crop")); });
        tool(tools, "✨", "Enhance", v -> { if (busy) return; current = ImageTools.enhance(current); imageView.setBitmap(current); Ui.toast(this, "Contrast enhanced"); });
        tool(tools, "🗑️", "Remove", v -> { if (busy) return; imagePath = null; current = null; showHome(); });
        body.addView(tools);

        body.addView(Ui.button(this, "🧠  Analyze with local AI", true, v -> analyze()));
        LinearLayout pc = Ui.card(this, body);
        pc.addView(Ui.text(this, "Analysis steps", 15, Ui.TEXT, true));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        pc.addView(progress, Ui.match());
        stepsBox = Ui.v(this);
        pc.addView(stepsBox);
        stepsBox.addView(Ui.muted(this, "Crop to the pest or damaged area for the best result, then analyze."));
    }

    private TextView tool(LinearLayout parent, String emoji, String label, View.OnClickListener l) {
        LinearLayout t = Ui.v(this);
        t.setGravity(Gravity.CENTER);
        TextView e = Ui.text(this, emoji, 22, Ui.TEXT, false);
        e.setGravity(Gravity.CENTER);
        t.addView(e);
        TextView n = Ui.text(this, label, 13, Ui.TEXT, true);
        n.setGravity(Gravity.CENTER);
        t.addView(n);
        t.setBackgroundResource(Ui.selectable(this));
        t.setOnClickListener(l);
        t.setPadding(0, dp(4), 0, dp(4));
        parent.addView(t, Ui.weight(1));
        return n;
    }

    private void step(String icon, String text) {
        LinearLayout r = Ui.h(this);
        r.setPadding(0, dp(3), 0, dp(3));
        TextView i = Ui.text(this, icon, 16, Ui.TEXT, false);
        i.setPadding(0, 0, dp(10), 0);
        r.addView(i);
        r.addView(Ui.body(this, text), Ui.weight(1));
        stepsBox.addView(r);
    }

    private void analyze() {
        if (busy || current == null) return;
        if (imageView.isCropMode()) { Ui.toast(this, "Apply or cancel the crop first."); return; }
        busy = true;
        stepsBox.removeAllViews();
        final Bitmap img = current;
        final Handler h = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                File out = new File(Paths.images(this), "id_" + System.currentTimeMillis() + ".jpg");
                ImageTools.saveJpeg(ImageTools.scaleToMax(img, ImageTools.WORK_SIZE), out, 90);
                h.post(() -> { progress.setProgress(25); step("✅", "Image preprocessing (" + img.getWidth() + "×" + img.getHeight() + ", JPEG saved locally)"); });
                final ImageTools.Quality q = ImageTools.assess(img);
                Thread.sleep(250);
                h.post(() -> { progress.setProgress(50); step(q.score >= 50 ? "✅" : "⚠️", "Image quality: " + q.label + " (" + q.score + "/100)"); });
                Thread.sleep(250);
                final boolean runtime = ModelRegistry.RUNTIME_AVAILABLE;
                final long detectors = Db.get(this).num("SELECT COUNT(*) FROM ai_models WHERE type='PestDetector' AND status='active'");
                h.post(() -> { progress.setProgress(70); step("➖", runtime && detectors > 0 ? "Pest detection" : "Pest detection skipped: no active detector model"); });
                final ModelRegistry.Classifier cls = ModelRegistry.activeClassifier(this);
                String preds = null;
                if (cls != null) {
                    List<ModelRegistry.Prediction> p = cls.classify(img);
                    org.json.JSONArray a = new org.json.JSONArray();
                    for (ModelRegistry.Prediction x : p) a.put(new org.json.JSONObject().put("label", x.label).put("conf", x.confidence));
                    preds = a.toString();
                }
                final String predsF = preds;
                Thread.sleep(250);
                h.post(() -> {
                    progress.setProgress(90);
                    step(cls != null ? "✅" : "➖", cls != null ? "Species classification (" + cls.versionLabel() + ")" : "Species classification skipped: no verified classifier can run on this build");
                });
                Thread.sleep(250);
                h.post(() -> {
                    progress.setProgress(100);
                    step("✅", "Result generation");
                    busy = false;
                    Intent in = context(new Intent(this, IdentifyResultActivity.class));
                    in.putExtra("path", out.getAbsolutePath());
                    in.putExtra("quality", q.toJson());
                    if (predsF != null) in.putExtra("preds", predsF);
                    if (cls != null) in.putExtra("model", cls.versionLabel());
                    startActivity(in);
                });
            } catch (Exception e) {
                h.post(() -> { busy = false; step("❌", "Error: " + e.getMessage()); });
            }
        }).start();
    }

    /** Passes part, crop and variety from the caller on to the result screen. */
    private Intent context(Intent in) {
        Intent src = getIntent();
        if (src.hasExtra("part")) in.putExtra("part", src.getStringExtra("part"));
        if (src.hasExtra("crop_id")) in.putExtra("crop_id", src.getLongExtra("crop_id", 0));
        if (src.hasExtra("variety_id")) in.putExtra("variety_id", src.getLongExtra("variety_id", 0));
        return in;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        String p = Photo.result(this, req, res, data);
        if (p != null) { imagePath = p; showEditor(); }
    }
}

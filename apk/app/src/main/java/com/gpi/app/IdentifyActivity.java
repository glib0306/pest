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
import com.gpi.app.ai.GpiLiteLocator;
import com.gpi.app.ai.AiModel;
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
import java.util.ArrayList;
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
    /** Up to two more photos of the same plant (multi-image confirmation, DEC-64); used as taken, without crop. */
    private final ArrayList<String> extras = new ArrayList<>();
    private boolean addingExtra;
    private LinearLayout extrasBox;
    static final int MAX_PHOTOS = 3;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Detect" + (getIntent().hasExtra("part") ? " " + Pickers.partNoun(this, getIntent().getStringExtra("part")) : ""), NAV_NONE);
        if (b != null) {
            imagePath = b.getString("path");
            if (b.getStringArrayList("extras") != null) extras.addAll(b.getStringArrayList("extras"));
            addingExtra = b.getBoolean("adding");
        }
        else if (getIntent().hasExtra("path")) imagePath = getIntent().getStringExtra("path");   // "Analyse again" from the history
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
        out.putStringArrayList("extras", extras);
        out.putBoolean("adding", addingExtra);
    }

    private void showHome() {
        LinearLayout body = scrollBody();
        Ui.hero(this, body, com.gpi.app.R.drawable.mi_memory, "AI Pest Identification", "Local AI · Offline · Camera analysis",
                "Recognises the crop, the leaf symptom and the organism from the photo, then adds your variety and the live sensor conditions. Everything runs on this phone.");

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
        mc.addView(Ui.muted(this, "Runs on this phone with the built-in GPI Lite engine."));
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
        int ic = com.gpi.app.core.Icons.of((String) t[0]);
        if (ic != 0) box.addView(com.gpi.app.core.Icons.view(this, ic, Ui.GREEN, 36));
        else {
            TextView e = Ui.text(this, (String) t[0], 30, Ui.TEXT, false);
            e.setGravity(Gravity.CENTER);
            box.addView(e);
        }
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
        tools.setBackground(Ui.round(Ui.SURFACE, dp(14)));
        tools.setPadding(0, dp(6), 0, dp(6));
        cropBtnLabel = tool(tools, "✂️", "Crop", v -> {
            if (busy) return;
            if (!imageView.isCropMode()) { imageView.setCropMode(true); cropBtnLabel.setText(com.gpi.app.core.I18n.tr(IdentifyActivity.this, "Apply")); }
            else {
                Rect r = imageView.cropRect();
                if (r != null) { current = ImageTools.crop(current, r); imageView.setBitmap(current); renderExtras(); }
                imageView.setCropMode(false);
                cropBtnLabel.setText(com.gpi.app.core.I18n.tr(IdentifyActivity.this, "Crop"));
            }
        });
        tool(tools, "🔄", "Rotate", v -> { if (busy) return; current = ImageTools.rotate(current, 90); imageView.setBitmap(current); renderExtras(); cropBtnLabel.setText(com.gpi.app.core.I18n.tr(IdentifyActivity.this, "Crop")); });
        tool(tools, "✨", "Enhance", v -> { if (busy) return; current = ImageTools.enhance(current); imageView.setBitmap(current); Ui.toast(this, "Contrast enhanced"); });
        tool(tools, "☀", "Light", v -> { if (busy) return; current = ImageTools.autoLight(current); imageView.setBitmap(current); Ui.toast(this, "Lighting corrected: white balance, brightness and contrast"); });
        tool(tools, "🗑️", "Remove", v -> { if (busy) return; imagePath = null; current = null; extras.clear(); showHome(); });
        body.addView(tools);

        LinearLayout more = Ui.card(this, body);
        more.addView(Ui.text(this, "More photos of the same plant", 15, Ui.TEXT, true));
        more.addView(Ui.muted(this, "Optional: add one or two more photos of the same plant, for example another leaf, the other side or a closer view. "
                + "GPI analyses each photo and combines them into one result. Crop and rotate apply to the first photo only."));
        extrasBox = Ui.v(this);
        more.addView(extrasBox);
        renderExtras();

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

    /** Thumbnails of the photos of this plant; the first is the one being edited. */
    private void renderExtras() {
        if (extrasBox == null) return;
        extrasBox.removeAllViews();
        LinearLayout strip = Ui.h(this);
        strip.setPadding(0, dp(6), 0, dp(6));
        List<String> all = new ArrayList<>();
        all.add(imagePath);
        all.addAll(extras);
        for (int i = 0; i < all.size(); i++) {
            final int k = i;
            android.widget.FrameLayout f = new android.widget.FrameLayout(this);
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(i == 0 && current != null ? current : ImageTools.load(all.get(i), 300));
            iv.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(10)));
            iv.setClipToOutline(true);
            f.addView(iv, new android.widget.FrameLayout.LayoutParams(-1, -1));
            TextView n = Ui.text(this, String.valueOf(i + 1), 12, 0xFFFFFFFF, true);
            n.setBackground(Ui.round(Ui.FILL, dp(9)));
            n.setPadding(dp(6), 0, dp(6), 0);
            f.addView(n, new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
            if (i > 0) {
                TextView x = Ui.text(this, "✕", 14, 0xFFFFFFFF, true);
                x.setBackground(Ui.round(0xAA000000, dp(12)));
                x.setGravity(Gravity.CENTER);
                x.setContentDescription(com.gpi.app.core.I18n.tr(this, "Remove photo"));
                x.setOnClickListener(v -> { if (busy) return; extras.remove(k - 1); renderExtras(); });
                f.addView(x, new android.widget.FrameLayout.LayoutParams(dp(26), dp(26), Gravity.TOP | Gravity.END));
            }
            LinearLayout.LayoutParams lp = Ui.lp(dp(84), dp(84));
            lp.setMargins(0, 0, dp(8), 0);
            strip.addView(f, lp);
        }
        extrasBox.addView(strip);
        if (all.size() < MAX_PHOTOS)
            extrasBox.addView(Ui.button(this, "＋  Add another photo", false, v -> {
                if (busy) return;
                Ui.pick(this, "Add a photo of the same plant", new String[]{"📷  Camera", "🖼️  Gallery"}, i -> {
                    addingExtra = true;
                    if (i == 0) Photo.camera(this); else Photo.gallery(this);
                });
            }));
        else extrasBox.addView(Ui.muted(this, MAX_PHOTOS + " photos is the most GPI combines."));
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

    private void analyze() { analyze(false); }

    /** Checks the photo first: a poor photo (two or more of light, contrast, focus, resolution failing) asks for a new one. */
    private void analyze(boolean anyway) {
        if (busy || current == null) return;
        if (imageView.isCropMode()) { Ui.toast(this, "Apply or cancel the crop first."); return; }
        if (!anyway) {
            ImageTools.Quality q = ImageTools.assess(current);
            if (q.score < 50) {
                StringBuilder m = new StringBuilder(com.gpi.app.core.I18n.tr(this, "The photo may be too poor for a reliable result:"));
                for (String w : q.warnings) m.append('\n').append("• ").append(com.gpi.app.core.I18n.tr(this, w));
                String ask = "Take another photo, or analyze this one anyway.";
                m.append('\n').append('\n').append(com.gpi.app.core.I18n.tr(this, ask));
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle(com.gpi.app.core.I18n.tr(this, "Photo quality: Poor"))
                        .setMessage(m.toString())
                        .setPositiveButton(com.gpi.app.core.I18n.tr(this, "New photo"), (d, i) -> { imagePath = null; current = null; showHome(); })
                        .setNegativeButton(com.gpi.app.core.I18n.tr(this, "Analyze anyway"), (d, i) -> analyze(true))
                        .show();
                return;
            }
        }
        busy = true;
        stepsBox.removeAllViews();
        final Bitmap img = current;
        final List<String> extraPaths = new ArrayList<>(extras);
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
                // more photos of the same plant: each must pass the same quality bar, a poor one is left out
                final List<Bitmap> imgs = new ArrayList<>();
                final ArrayList<String> usedExtras = new ArrayList<>();
                imgs.add(img);
                for (int i = 0; i < extraPaths.size(); i++) {
                    Bitmap e = ImageTools.load(extraPaths.get(i), ImageTools.WORK_SIZE);
                    final int no = i + 2;
                    if (e == null) { h.post(() -> step("⚠️", "Photo " + no + " left out: it could not be opened")); continue; }
                    final ImageTools.Quality eq = ImageTools.assess(e);
                    if (eq.score < 50) { h.post(() -> step("⚠️", "Photo " + no + " left out: quality " + eq.label + " (" + eq.score + "/100)")); continue; }
                    imgs.add(e);
                    usedExtras.add(extraPaths.get(i));
                }
                final int nPhotos = imgs.size();
                if (nPhotos > 1) h.post(() -> step("✅", "Photos combined: " + nPhotos));
                final List<AiModel> active = ModelRegistry.activeClassifiers(this);
                AiModel species = null, symptom = null, cropM = null;
                List<AiModel> speciesModels = new ArrayList<>();
                for (AiModel m : active) {
                    if ("PestClassifier".equals(m.type()) || "MyOrganisms".equals(m.type())) { speciesModels.add(m); species = m; }
                    else if ("LeafSymptom".equals(m.type())) symptom = m;
                    else if ("CropClassifier".equals(m.type())) cropM = m;
                }
                // which crop is in the photo (the variety is never read from a photo: it comes from the field record)
                String crops = null;
                if (cropM != null) {
                    org.json.JSONArray a = new org.json.JSONArray();
                    List<List<ModelRegistry.Prediction>> per = new ArrayList<>();
                    for (Bitmap im : imgs) per.add(cropM.classify(im));
                    for (ModelRegistry.Prediction x : ModelRegistry.mean(per)) a.put(new org.json.JSONObject().put("label", x.label).put("title", cropM.title(x.label)).put("conf", x.confidence));
                    crops = a.toString();
                }
                final String cropsF = crops;
                final AiModel cropMF = cropM;
                h.post(() -> step(cropsF != null ? "✅" : "➖", cropsF != null ? "Crop recognition (" + cropMF.versionLabel() + ")" : "Crop recognition skipped: no active CropClassifier model"));
                String sym = null;
                int symAgree = 0;
                if (symptom != null) {
                    org.json.JSONArray a = new org.json.JSONArray();
                    List<List<ModelRegistry.Prediction>> per = new ArrayList<>();
                    for (Bitmap im : imgs) per.add(symptom.classify(im));
                    List<ModelRegistry.Prediction> comb = ModelRegistry.mean(per);
                    symAgree = ModelRegistry.agreeing(per, comb);
                    for (ModelRegistry.Prediction x : comb) {
                        org.json.JSONObject o = new org.json.JSONObject().put("label", x.label).put("title", symptom.title(x.label)).put("conf", x.confidence);
                        if (symptom.keywords(x.label) != null) o.put("keywords", symptom.keywords(x.label));
                        a.put(o);
                    }
                    sym = a.toString();
                }
                final String symF = sym;
                final int symAgreeF = symAgree;
                final String symLabel = symptom == null ? null : symptom.versionLabel();
                h.post(() -> { progress.setProgress(60); step(symF != null ? "✅" : "➖", symF != null ? "Leaf symptom analysis (" + symLabel + ")" : "Leaf symptom analysis skipped: no active LeafSymptom model"); });
                // where on the photo: the same model on overlapping windows (GpiLiteLocator)
                // only for models validated on real field photos: an unvalidated model draws confident boxes in wrong places
                String reg = null;
                int nReg = 0, nWin = 0;
                final boolean symValid = symptom != null && symptom.fieldValidated();
                GpiLiteLocator.Result lr = symValid ? symptom.locate(img) : null;
                if (lr != null) {
                    org.json.JSONArray a = new org.json.JSONArray();
                    for (GpiLiteLocator.Region g : lr.regions)
                        a.put(new org.json.JSONObject().put("label", g.label).put("title", symptom.title(g.label)).put("conf", g.score)
                                .put("x", g.x / (double) lr.width).put("y", g.y / (double) lr.height)
                                .put("w", g.w / (double) lr.width).put("h", g.h / (double) lr.height));
                    reg = a.toString();
                    nReg = lr.regions.size();
                    nWin = lr.windows;
                }
                final String regF = reg;
                final int nRegF = nReg, nWinF = nWin;
                if (regF != null) h.post(() -> { progress.setProgress(70); step("✅", "Symptom areas: " + nRegF + " found in " + nWinF + " windows"); });
                else if (symptom != null) h.post(() -> { progress.setProgress(70); step("➖", "Symptom areas not shown: the model is not yet validated on real field photos"); });
                String preds = null;
                String speciesLabel = null;
                int spAgree = 0;
                boolean speciesValidated = !speciesModels.isEmpty();
                if (!speciesModels.isEmpty()) {
                    // the preinstalled species model and the user's own organisms (Teach GPI) run side by side
                    StringBuilder lab = new StringBuilder();
                    for (AiModel m : speciesModels) {
                        if (lab.length() > 0) lab.append(" + ");
                        lab.append(m.versionLabel());
                        speciesValidated &= m.fieldValidated();
                    }
                    List<List<ModelRegistry.Prediction>> per = new ArrayList<>();
                    for (Bitmap im : imgs) {
                        List<List<ModelRegistry.Prediction>> answers = new ArrayList<>();
                        for (AiModel m : speciesModels) answers.add(m.classify(im));
                        per.add(ModelRegistry.mergeSpecies(answers));
                    }
                    List<ModelRegistry.Prediction> comb = ModelRegistry.mean(per);
                    spAgree = ModelRegistry.agreeing(per, comb);
                    org.json.JSONArray a = new org.json.JSONArray();
                    for (ModelRegistry.Prediction x : comb) a.put(new org.json.JSONObject().put("label", x.label).put("conf", x.confidence));
                    preds = a.toString();
                    speciesLabel = lab.toString();
                }
                final String predsF = preds;
                final AiModel cls = species;
                final String clsLabel = speciesLabel;
                final boolean clsValidated = speciesValidated;
                final int spAgreeF = spAgree;
                Thread.sleep(250);
                h.post(() -> {
                    progress.setProgress(90);
                    step(cls != null ? "✅" : "➖", cls != null ? "Species classification (" + clsLabel + ")" : "Species classification skipped: no active PestClassifier model (train one with self-study)");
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
                    if (cls != null) in.putExtra("model", clsLabel);
                    if (symF != null) { in.putExtra("symptoms", symF); in.putExtra("symptom_model", symLabel); }
                    if (regF != null) in.putExtra("regions", regF);
                    in.putExtra("symptom_validated", symValid);
                    if (nPhotos > 1) {
                        in.putStringArrayListExtra("extra_paths", usedExtras);
                        in.putExtra("species_agree", spAgreeF);
                        in.putExtra("symptom_agree", symAgreeF);
                    }
                    in.putExtra("model_validated", cls != null && clsValidated);
                    if (cropsF != null) { in.putExtra("crops", cropsF); in.putExtra("crop_model", cropMF.versionLabel()); in.putExtra("crop_validated", cropMF.fieldValidated()); }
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
        boolean extra = addingExtra;
        addingExtra = false;
        if (p == null) return;
        if (extra && imagePath != null) { extras.add(p); renderExtras(); }
        else { imagePath = p; extras.clear(); showEditor(); }
    }
}

package com.gpi.app;

import android.app.ProgressDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.LinearLayout;

import com.gpi.app.ai.ImageTools;
import com.gpi.app.ai.SelfStudy;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.IO;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Photo;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Teach GPI (on-phone self-study, DEC-52): the user adds their own photos of pests, diseases and weeds, and the
 * phone trains a species model on them with the built-in feature extractor. No computer and no network are needed.
 */
public class SelfStudyActivity extends BaseActivity {
    private static final int REQ_PICK = 61;
    private String pendingCode, pendingName;
    private SelfStudy.Result last;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Teach GPI", NAV_NONE);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("code", pendingCode);
        out.putString("name", pendingName);
    }

    @Override
    protected void onRestoreInstanceState(Bundle in) {
        super.onRestoreInstanceState(in);
        pendingCode = in.getString("code");
        pendingName = in.getString("name");
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        LinearLayout body = scrollBody();
        LinearLayout intro = Ui.card(this, body);
        intro.addView(Ui.title(this, "✨  Teach GPI with your own photos"));
        intro.addView(Ui.muted(this, "Add photos of the pests, diseases and weeds you meet, or use the identifications where you chose an organism. "
                + "The phone learns them with its built-in image features and then suggests them in Identify. Everything stays on this phone. "
                + "Use at least " + SelfStudy.MIN_PER_LABEL + " photos per organism; with " + SelfStudy.HOLDOUT_FROM
                + " or more, about one in five is kept aside to measure the model."));
        intro.addView(Ui.button(this, "➕  Add photos of an organism", true, v -> chooseOrganism()));
        intro.addView(Ui.button(this, "📷  Take a photo of an organism", false, v -> chooseOrganismThen(() -> Photo.camera(this))));
        intro.addView(Ui.button(this, "📥  Use my confirmed identifications", false, v -> importConfirmed()));

        List<Row> counts = SelfStudy.counts(this);
        LinearLayout list = Ui.card(this, body);
        list.addView(Ui.title(this, "🧬  Taught organisms (" + counts.size() + ")"));
        if (counts.isEmpty()) list.addView(Ui.muted(this, "No photos yet."));
        for (Row r : counts) {
            final String code = r.s("label");
            int n = r.i("n");
            String name = r.has("sci") ? r.s("sci") : code + " (no longer in the data)";
            String sub = n + " photos" + (n < SelfStudy.MIN_PER_LABEL ? " · needs " + (SelfStudy.MIN_PER_LABEL - n) + " more to be learnt" : "");
            list.addView(Ui.row(this, com.gpi.app.core.Pickers.catEmoji(r.s("category")), name, sub, "⋮", v ->
                    Ui.pick(this, name, new String[]{"Add photos", "Remove all photos of this organism"}, i -> {
                        if (i == 0) { pendingCode = code; pendingName = name; pickPhotos(); }
                        else Ui.confirm(this, "Remove " + n + " photos?", "The photos of " + name + " are deleted from GPI/AI/SelfStudy. Models already trained keep what they learnt.", () -> {
                            SelfStudy.removeLabel(this, code);
                            render();
                        });
                    })));
        }
        list.addView(Ui.muted(this, "Photos are kept in " + Paths.selfStudy(this).getAbsolutePath() + ", one folder per organism code, so the self-study project on a PC can use them too."));

        LinearLayout train = Ui.card(this, body);
        train.addView(Ui.title(this, "🧠  Train my model"));
        train.addView(Ui.button(this, "🧠  Train now", true, v -> train()));
        if (last != null) showResult(train, last);
        else {
            Row m = Db.get(this).row("SELECT v.version, v.metadata_json FROM ai_models m JOIN ai_model_versions v ON v.id=m.active_version_id WHERE m.model_key=?",
                    SelfStudy.TYPE + "/" + SelfStudy.MODEL_ID);
            train.addView(Ui.muted(this, m == null ? "No model trained yet." : "Active: My organisms v" + m.s("version") + ". Train again after adding photos."));
        }
        train.addView(Ui.muted(this, "Your model is measured against your own labels, not against expert identifications, so its answers stay at \"Possible, please verify\". Check them with the identification keys before acting."));
    }

    private void showResult(LinearLayout c, SelfStudy.Result r) {
        if (r.error != null) { c.addView(Ui.text(this, r.error, 15, Ui.RED, true)); return; }
        c.addView(Ui.text(this, "✅ My organisms v" + r.version + " trained and active", 16, Ui.TEXT, true));
        c.addView(Ui.muted(this, r.labels + " organisms + \"other\" · " + r.trainPhotos + " training examples (photos, mirror images and background)"));
        if (r.testPhotos == 0) c.addView(Ui.muted(this, "No photos kept aside yet: add " + SelfStudy.HOLDOUT_FROM + " or more photos of an organism to measure the model."));
        else {
            c.addView(Ui.text(this, String.format(Locale.US, "Right on %d photos kept aside: %.0f %%", r.testPhotos, 100 * r.accuracy()), 15, Ui.TEXT, false));
            if (r.likely > 0) c.addView(Ui.muted(this, String.format(Locale.US, "Sure answers (≥ 80 %%): %d of %d right", r.likelyRight, r.likely)));
            for (Map.Entry<String, int[]> e : r.perLabel.entrySet()) {
                if (e.getValue()[1] == 0) continue;
                String name = SelfStudy.OTHER.equals(e.getKey()) ? "Other (background photos)" : Db.get(this).str("SELECT scientific_name FROM pests WHERE code=?", e.getKey());
                c.addView(Ui.muted(this, "· " + (name == null ? e.getKey() : name) + ": " + e.getValue()[0] + " of " + e.getValue()[1]));
            }
        }
    }

    // ---------- choosing the organism
    private void chooseOrganism() { chooseOrganismThen(this::pickPhotos); }

    private void chooseOrganismThen(Runnable next) {
        Ui.input(this, "Which organism?", "Name or scientific name, e.g. aphid, Spodoptera", "", InputType.TYPE_CLASS_TEXT, q -> {
            String like = "%" + q.trim() + "%";
            List<Row> hits = Db.get(this).rows("SELECT DISTINCT p.code, p.scientific_name, p.category FROM pests p LEFT JOIN pest_names n ON n.pest_id=p.id " +
                    "WHERE p.scientific_name LIKE ? OR n.name LIKE ? OR p.id IN (SELECT pest_id FROM pest_synonyms WHERE name LIKE ?) ORDER BY p.scientific_name LIMIT 40", like, like, like);
            if (hits.isEmpty()) { Ui.toast(this, "No organism matches \"" + q + "\"."); return; }
            String[] items = new String[hits.size()];
            for (int i = 0; i < items.length; i++) {
                Row r = hits.get(i);
                String en = Db.get(this).str("SELECT name FROM pest_names WHERE pest_id=(SELECT id FROM pests WHERE code=?) AND language='en' ORDER BY is_primary DESC LIMIT 1", r.s("code"));
                items[i] = r.s("scientific_name") + (en == null || en.isEmpty() ? "" : " · " + en);
            }
            Ui.pick(this, "Which organism?", items, i -> {
                pendingCode = hits.get(i).s("code");
                pendingName = hits.get(i).s("scientific_name");
                next.run();
            });
        });
    }

    private void pickPhotos() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(Intent.createChooser(i, "Photos of " + pendingName), REQ_PICK);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (pendingCode == null) return;
        if (req == Photo.REQ_CAMERA) {
            String p = Photo.result(this, req, res, data);
            if (p != null) addPaths(new ArrayList<>(java.util.Collections.singletonList(p)), new ArrayList<>());
            return;
        }
        if (req != REQ_PICK || res != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) for (int k = 0; k < clip.getItemCount(); k++) uris.add(clip.getItemAt(k).getUri());
        else if (data.getData() != null) uris.add(data.getData());
        addPaths(new ArrayList<>(), uris);
    }

    private void addPaths(List<String> files, List<Uri> uris) {
        final String code = pendingCode, name = pendingName;
        ProgressDialog pd = ProgressDialog.show(this, null, "Adding photos of " + name + "…", true, false);
        new Thread(() -> {
            int ok = 0, bad = 0;
            for (String f : files) { if (addOne(f, code)) ok++; else bad++; }
            for (Uri u : uris) {
                File tmp = new File(Paths.images(this), "ss_" + System.currentTimeMillis() + ".tmp");
                try (InputStream in = getContentResolver().openInputStream(u)) {
                    if (in == null) { bad++; continue; }
                    IO.copy(in, tmp);
                    if (addOne(tmp.getAbsolutePath(), code)) ok++; else bad++;
                } catch (Exception e) {
                    bad++;
                } finally {
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                }
            }
            final int okF = ok, badF = bad;
            h.post(() -> {
                pd.dismiss();
                Ui.toast(this, okF + " photos added to " + name + (badF > 0 ? " · " + badF + " could not be read" : ""));
                render();
            });
        }).start();
    }

    private boolean addOne(String path, String code) {
        try {
            Bitmap b = ImageTools.load(path, 1024);
            return b != null && SelfStudy.add(this, b, code, "user");
        } catch (Exception e) {
            return false;
        }
    }

    private void importConfirmed() {
        ProgressDialog pd = ProgressDialog.show(this, null, "Looking for confirmed identifications…", true, false);
        new Thread(() -> {
            String msg;
            try {
                int n = SelfStudy.importConfirmed(this);
                msg = n == 0 ? "No new identifications with a chosen organism and a photo." : n + " photos added from your identifications.";
            } catch (Exception e) {
                msg = "Import failed: " + e.getMessage();
            }
            final String m = msg;
            h.post(() -> { pd.dismiss(); Ui.toast(this, m); render(); });
        }).start();
    }

    private void train() {
        ProgressDialog pd = new ProgressDialog(this);
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setMax(100);
        pd.setCancelable(false);
        pd.setMessage("Preparing…");
        pd.show();
        new Thread(() -> {
            SelfStudy.Result r;
            try {
                r = SelfStudy.train(this, (p, what) -> h.post(() -> { pd.setProgress(p); pd.setMessage(what); }));
            } catch (Throwable e) {
                r = new SelfStudy.Result();
                r.error = "Training failed: " + e.getMessage();
            }
            final SelfStudy.Result res = r;
            h.post(() -> { pd.dismiss(); last = res; render(); });
        }).start();
    }
}

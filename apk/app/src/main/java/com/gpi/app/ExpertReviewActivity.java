package com.gpi.app;

import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import com.gpi.app.ai.ImageTools;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Photo;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.logic.ReportBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Expert verification. Every AI or field-evidence diagnosis is preliminary; uncertain cases are referred here.
 * Without an id: the review queue. With an id: one case, the expert's verdict and the offline case export
 * (PDF + photo shared by Bluetooth, USB or any installed app; no internet needed).
 */
public class ExpertReviewActivity extends BaseActivity {
    private static final String[] TABS = {"Pending", "Verified", "All"};
    private int tab = 0;
    private long id;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = getIntent().getLongExtra("id", 0);
        setupShell(id > 0 ? "Expert case #" + id : "Expert review", NAV_NONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (id > 0) renderCase(); else renderQueue();
    }

    // ------------------------------------------------------------------ queue

    private void renderQueue() {
        LinearLayout body = scrollBody();
        Db db = Db.get(this);
        long pending = db.num("SELECT COUNT(*) FROM expert_reviews WHERE status='pending'");
        long done = db.num("SELECT COUNT(*) FROM expert_reviews WHERE status<>'pending'");
        long corrected = db.num("SELECT COUNT(*) FROM expert_reviews WHERE status='corrected'");

        LinearLayout hero = Ui.v(this);
        hero.setBackground(Ui.gradient(Ui.TEAL, Ui.GREEN_DARK, android.graphics.drawable.GradientDrawable.Orientation.TL_BR, dp(22)));
        hero.setPadding(dp(18), dp(16), dp(18), dp(16));
        hero.setElevation(dp(2));
        hero.addView(Ui.text(this, "🧑‍🔬  Expert verification", 19, Ui.WHITE, true));
        hero.addView(Ui.text(this, "AI and field-evidence results are preliminary assessments. Uncertain cases are referred to a plant-protection expert, who confirms or corrects them on this device or from an exported case file.", 13.5f, 0xFFD9F2E6, false));
        LinearLayout stats = Ui.h(this);
        stats.setPadding(0, dp(10), 0, 0);
        stat(stats, pending, "Pending");
        stat(stats, done, "Verified");
        stat(stats, corrected, "Corrected");
        hero.addView(stats);
        LinearLayout.LayoutParams hp = Ui.match();
        hp.setMargins(dp(4), dp(6), dp(4), dp(6));
        body.addView(hero, hp);

        body.addView(Ui.tabs(this, TABS, tab, i -> { tab = i; renderQueue(); }));
        String where = tab == 0 ? "WHERE r.status='pending' " : tab == 1 ? "WHERE r.status<>'pending' " : "";
        List<Row> rows = db.rows("SELECT r.*, c.name crop, c.emoji FROM expert_reviews r LEFT JOIN crops c ON c.id=r.crop_id " + where + "ORDER BY r.created_at DESC LIMIT 200");
        if (rows.isEmpty()) {
            LinearLayout c = Ui.card(this, body);
            c.addView(Ui.text(this, tab == 0 ? "No cases waiting" : "Nothing here yet", 16, Ui.TEXT, true));
            c.addView(Ui.muted(this, "In Detect, use \"Request expert verification\" for any result you are not sure about. Low-confidence results are flagged automatically."));
            c.addView(Ui.button(this, "📷  Detect now", true, v -> open(IdentifyActivity.class)));
            return;
        }
        LinearLayout list = Ui.card(this, body);
        boolean first = true;
        for (Row r : rows) {
            if (!first) list.addView(Ui.divider(this));
            first = false;
            String title = r.has("verified_name") ? r.s("verified_name") : r.has("suggested_name") ? r.s("suggested_name") : "Unidentified";
            String sub = (r.has("crop") ? r.s("crop") + " · " : "") + Ui.time(r.l("created_at")) + (r.has("reason") ? "\n" + r.s("reason") : "");
            LinearLayout row = Ui.row(this, r.has("emoji") ? r.s("emoji") : "🌱", title, sub, null, v -> {
                Intent in = new Intent(this, ExpertReviewActivity.class);
                in.putExtra("id", r.l("id"));
                startActivity(in);
            });
            row.addView(statusChip(r.s("status")));
            list.addView(row);
        }
    }

    static TextView statusChip(android.content.Context c, String status) {
        switch (status == null ? "" : status) {
            case "confirmed": return Ui.chip(c, "✔ Confirmed", Ui.GREEN_LIGHT, Ui.GREEN_DARK);
            case "corrected": return Ui.chip(c, "✎ Corrected", Ui.BLUE_LIGHT, Ui.BLUE);
            case "inconclusive": return Ui.chip(c, "? Inconclusive", Ui.GREY_LIGHT, Ui.MUTED);
            default: return Ui.chip(c, "⏳ Pending", Ui.AMBER_LIGHT, Ui.AMBER);
        }
    }

    private TextView statusChip(String s) { return statusChip(this, s); }

    private void stat(LinearLayout row, long n, String label) {
        LinearLayout c = Ui.v(this);
        c.addView(Ui.text(this, String.valueOf(n), 22, Ui.WHITE, true));
        c.addView(Ui.text(this, label, 12, 0xFFBFE6D3, false));
        row.addView(c, Ui.weight(1));
    }

    // ------------------------------------------------------------------ one case

    private void renderCase() {
        LinearLayout body = scrollBody();
        Db db = Db.get(this);
        Row r = db.row("SELECT r.*, c.name crop, v.name variety FROM expert_reviews r LEFT JOIN crops c ON c.id=r.crop_id LEFT JOIN varieties v ON v.id=r.variety_id WHERE r.id=?", id);
        if (r == null) { body.addView(Ui.banner(this, "danger", "Case not found.")); return; }

        if (r.has("image_path") && new File(r.s("image_path")).exists()) {
            Bitmap bmp = ImageTools.load(r.s("image_path"), 900);
            if (bmp != null) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(bmp);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setClipToOutline(true);
                iv.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(20)));
                LinearLayout.LayoutParams p = Ui.lp(-1, dp(220));
                p.setMargins(dp(4), dp(6), dp(4), dp(6));
                body.addView(iv, p);
            }
        }

        LinearLayout c = Ui.card(this, body);
        LinearLayout h = Ui.h(this);
        h.addView(Ui.text(this, "Preliminary diagnosis", 13, Ui.MUTED, true), Ui.weight(1));
        h.addView(statusChip(r.s("status")));
        c.addView(h);
        c.addView(Ui.italic(this, r.has("suggested_name") ? r.s("suggested_name") : "Unidentified", 21, Ui.TEXT, true));
        if (r.has("score")) c.addView(Ui.chip(this, String.format(java.util.Locale.US, "Evidence score %.0f%%", r.d("score") * 100), Ui.AMBER_LIGHT, Ui.AMBER));
        if (r.has("reason")) c.addView(Ui.banner(this, "warn", "Why referred: " + r.s("reason")));
        c.addView(Ui.kv(this, "Host", (r.has("crop") ? r.s("crop") : "—") + (r.has("variety") ? " · " + r.s("variety") : "")));
        c.addView(Ui.kv(this, "Looking for", r.has("part") ? Pickers.partLabel(r.s("part")) : "Any"));
        c.addView(Ui.kv(this, "Plant part", r.s("plant_part")));
        c.addView(Ui.kv(this, "Description", r.s("description")));
        c.addView(Ui.kv(this, "Conditions", r.s("conditions")));
        c.addView(Ui.kv(this, "Other candidates", r.s("candidates")));
        c.addView(Ui.kv(this, "Recorded", Ui.time(r.l("created_at"))));

        LinearLayout e = Ui.card(this, body);
        e.addView(Ui.text(this, "🧑‍🔬  Expert verdict", 17, Ui.TEXT, true));
        if (!"pending".equals(r.s("status"))) {
            e.addView(Ui.kv(this, "Verdict", Ui.cap(r.s("status"))));
            e.addView(Ui.kv(this, "Verified as", r.s("verified_name")));
            e.addView(Ui.kv(this, "Expert", r.s("expert_name") + (r.has("expert_org") ? " · " + r.s("expert_org") : "")));
            e.addView(Ui.kv(this, "Note", r.s("expert_note")));
            e.addView(Ui.kv(this, "Reviewed", Ui.time(r.l("reviewed_at"))));
            if (r.l("verified_pest_id") > 0) {
                final long vp = r.l("verified_pest_id");
                e.addView(Ui.buttonRow(this,
                        Ui.button(this, "📖 Details", false, v -> { Intent in = new Intent(this, PestDetailActivity.class); in.putExtra("id", vp); startActivity(in); }),
                        Ui.button(this, "🧪 Control", true, v -> { Intent in = new Intent(this, ControlActivity.class); in.putExtra("pest_id", vp); if (r.l("crop_id") > 0) in.putExtra("crop_id", r.l("crop_id")); startActivity(in); })));
            }
            e.addView(Ui.button(this, "Reopen case", false, v -> Ui.confirm(this, "Reopen", "Set this case back to pending?", () -> {
                Db.get(this).exec("UPDATE expert_reviews SET status='pending', reviewed_at=NULL WHERE id=?", id);
                renderCase();
            })));
        } else {
            e.addView(Ui.muted(this, "For the reviewing expert: compare the photo and evidence with the identification keys, then record the verdict. It is saved with your name and time."));
            final Long sp = r.l("suggested_pest_id") > 0 ? r.l("suggested_pest_id") : null;
            if (sp != null) e.addView(Ui.button(this, "✔  Confirm " + r.s("suggested_name"), true, v -> verdict("confirmed", sp, r.s("suggested_name"))));
            e.addView(Ui.button(this, "✎  Correct: choose the right organism", sp == null, v ->
                    Pickers.pest(this, r.l("crop_id") > 0 ? r.l("crop_id") : null, r.has("part") ? r.s("part") : null, p -> verdict("corrected", p.l("id"), p.s("scientific_name")))));
            e.addView(Ui.button(this, "?  Inconclusive: needs a sample or lab test", false, v -> verdict("inconclusive", null, null)));
        }

        body.addView(Ui.button(this, "📤  Export case (PDF + photo)", false, v -> export(r)));
        body.addView(Ui.muted(this, "  The export works offline: send it by Bluetooth, USB or Nearby Share, or keep it for when a connection is available."));
    }

    private void verdict(String status, Long pestId, String name) {
        String saved = Prefs.sp(this).getString("expert_name", "");
        Ui.input(this, "Expert name and organisation", "e.g. Dr. Li Wei, Plant Protection Station", saved, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, who -> {
            if (who.isEmpty()) { Ui.toast(this, "The expert's name is required."); return; }
            Prefs.sp(this).edit().putString("expert_name", who).apply();
            Ui.input(this, "Note (optional)", "Key features, recommended action, sample sent to lab…", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, note -> {
                Db db = Db.get(this);
                ContentValues v = new ContentValues();
                v.put("status", status);
                String[] parts = who.split(",", 2);
                v.put("expert_name", parts[0].trim());
                v.put("expert_org", parts.length > 1 ? parts[1].trim() : "");
                if (pestId != null) v.put("verified_pest_id", pestId); else v.putNull("verified_pest_id");
                v.put("verified_name", name);
                v.put("expert_note", note);
                v.put("reviewed_at", System.currentTimeMillis());
                db.w().update("expert_reviews", v, "id=?", new String[]{String.valueOf(id)});
                // the detection history keeps the verified identification
                Row r = db.row("SELECT inference_id FROM expert_reviews WHERE id=?", id);
                if (r != null && r.l("inference_id") > 0 && pestId != null) {
                    ContentValues h = new ContentValues();
                    h.put("result_pest_id", pestId);
                    h.put("result_name", name);
                    h.put("confidence_level", "Expert " + status);
                    db.w().update("ai_inference_history", h, "id=?", new String[]{String.valueOf(r.l("inference_id"))});
                }
                db.audit("expert." + status, "case " + id + (name == null ? "" : ": " + name));
                Ui.toast(this, "Verdict saved.");
                renderCase();
            });
        });
    }

    private void export(Row r) {
        try {
            ReportBuilder rb = new ReportBuilder("GPI expert verification case #" + id, Ui.time(r.l("created_at")) + " · status: " + r.s("status"));
            rb.heading("Preliminary diagnosis (not final)");
            rb.kv("Suggested", r.has("suggested_name") ? r.s("suggested_name") : "Unidentified");
            if (r.has("score")) rb.kv("Evidence score", Ui.fmt(r.d("score") * 100, 0) + "%");
            rb.kv("Reason for referral", r.s("reason"));
            rb.kv("Other candidates", r.s("candidates"));
            rb.heading("Field context");
            rb.kv("Host", r.s("crop") + (r.has("variety") ? " · " + r.s("variety") : ""));
            rb.kv("Looking for", r.has("part") ? Pickers.partLabel(r.s("part")) : "Any");
            rb.kv("Plant part", r.s("plant_part"));
            rb.kv("Description", r.s("description"));
            rb.kv("Conditions", r.s("conditions"));
            rb.kv("Photo", r.has("image_path") ? new File(r.s("image_path")).getName() + " (attached)" : "none");
            rb.heading("Expert verdict");
            if ("pending".equals(r.s("status"))) rb.para("Awaiting review. Expert: please reply with the confirmed or corrected identification, your name and organisation, and any notes.");
            else {
                rb.kv("Verdict", Ui.cap(r.s("status")));
                rb.kv("Verified as", r.s("verified_name"));
                rb.kv("Expert", r.s("expert_name") + " " + r.s("expert_org"));
                rb.kv("Note", r.s("expert_note"));
                rb.kv("Reviewed", Ui.time(r.l("reviewed_at")));
            }
            rb.para("Generated offline by GPI. AI diagnoses are preliminary assessments and must be verified by an expert before control decisions where the result is uncertain.");
            File pdf = rb.save(new File(Paths.reports(this), "expert_case_" + id + ".pdf"));
            ArrayList<Uri> uris = new ArrayList<>();
            uris.add(FileProvider.getUriForFile(this, Photo.AUTHORITY, pdf));
            if (r.has("image_path") && new File(r.s("image_path")).exists())
                uris.add(FileProvider.getUriForFile(this, Photo.AUTHORITY, new File(r.s("image_path"))));
            Intent in = new Intent(Intent.ACTION_SEND_MULTIPLE);
            in.setType("*/*");
            in.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            in.putExtra(Intent.EXTRA_SUBJECT, "GPI expert verification case #" + id);
            in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Db.get(this).audit("expert.export", "case " + id);
            startActivity(Intent.createChooser(in, "Send case to expert"));
        } catch (Exception e) {
            Ui.toast(this, "Export failed: " + e.getMessage());
        }
    }
}

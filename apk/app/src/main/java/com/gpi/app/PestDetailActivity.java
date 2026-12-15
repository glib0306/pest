package com.gpi.app;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.ai.ImageTools;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.core.UserData;
import com.gpi.app.license.LicenseManager;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pest encyclopedia record (SRS 6). */
public class PestDetailActivity extends BaseActivity {
    private long id;
    private Row p;
    private LinearLayout tabBody;
    private String part;
    private long cropId, varietyId;
    private LinearLayout noteHolder;
    private final com.gpi.app.core.Speech speech = new com.gpi.app.core.Speech(this);
    private boolean readFull;

    /** Name and common names; with the details open, also the overview, identification, damage, monitoring and prevention. */
    private String readText() {
        StringBuilder s = new StringBuilder(p.s("scientific_name")).append(". ");
        String en = Db.get(this).str("SELECT group_concat(name, ', ') FROM pest_names WHERE pest_id=? AND language='en'", id);
        if (en != null && !en.isEmpty()) s.append("Also called ").append(en).append(". ");
        if (readFull) {
            for (String k : new String[]{"overview", "identification", "damage", "monitoring", "prevention"})
                if (p.has(k)) s.append(p.s(k).replace('•', ' ')).append(" ");
        } else s.append("The details open with a license for a variety of a host crop.");
        return s.toString();
    }

    @Override
    protected void onDestroy() {
        speech.shutdown();
        super.onDestroy();
    }

    /** The user's own note on this entry, shown under the head card (DIC-009/010). */
    private void showNote() {
        noteHolder.removeAllViews();
        String note = UserData.note(this, p.s("code"));
        if (note == null) return;
        LinearLayout c = Ui.card(this, noteHolder);
        c.setBackground(Ui.round(Ui.AMBER_LIGHT, dp(20)));
        c.addView(Ui.text(this, "📝  My note", 14, Ui.TEXT, true));
        c.addView(Ui.body(this, note));
        c.setOnClickListener(v -> editNote());
    }

    private void editNote() {
        String old = UserData.note(this, p.s("code"));
        Ui.input(this, "My note", "Your observations, where you saw it, what worked. Leave empty to delete.", old == null ? "" : old,
                android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, t -> {
                    UserData.saveNote(this, p.s("code"), t);
                    Db.get(this).audit(t == null || t.trim().isEmpty() ? "note_delete" : "note_save", p.s("code"));
                    showNote();
                    Ui.toast(this, t == null || t.trim().isEmpty() ? "Note deleted" : "Note saved");
                });
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = getIntent().getLongExtra("id", 0);
        cropId = getIntent().getLongExtra("crop_id", 0);
        varietyId = getIntent().getLongExtra("variety_id", 0);
        p = Db.get(this).row("SELECT * FROM pests WHERE id=?", id);
        if (p == null) { finish(); return; }
        part = Pickers.partOf(p.s("category"));
        setupShell(Ui.cap(part) + " details", navOf(part));
        Set<String> favs = new HashSet<>(Prefs.sp(this).getStringSet("fav_pests", new HashSet<>()));
        addAction(favs.contains(String.valueOf(id)) ? "★" : "☆", "Favourite", v -> {
            Set<String> f = new HashSet<>(Prefs.sp(this).getStringSet("fav_pests", new HashSet<>()));
            String k = String.valueOf(id);
            if (f.contains(k)) f.remove(k); else f.add(k);
            Prefs.sp(this).edit().putStringSet("fav_pests", f).apply();
            ((TextView) v).setText(com.gpi.app.core.Icons.apply(this, f.contains(k) ? "★" : "☆", Ui.WHITE, 19));
        });
        addAction("📝", "My note", v -> editNote());
        addAction("🔊", "Read aloud", v -> speech.toggle("pest_" + p.s("code"), readText()));

        LinearLayout body = scrollBody();
        Db db = Db.get(this);
        String cn = db.str("SELECT group_concat(name,' · ') FROM (SELECT name FROM pest_names WHERE pest_id=? AND is_primary=1 ORDER BY language)", id);

        // image or category art
        Row img = db.row("SELECT * FROM pest_images WHERE pest_id=? LIMIT 1", id);
        Bitmap bmp = img == null ? null : ImageTools.load(img.s("path"), 900);
        com.gpi.app.data.ReferencePhoto ref = com.gpi.app.data.MediaRepo.pest(this, p.s("code"));
        if (bmp != null && new File(img.s("path")).exists()) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            body.addView(iv, Ui.lp(-1, dp(200)));
        } else if (ref != null) {
            body.addView(com.gpi.app.media.PhotoViews.banner(this, ref, 220));
        } else {
            TextView art = Ui.text(this, Pickers.catEmoji(p.s("category")), 72, Ui.TEXT, false);
            art.setGravity(Gravity.CENTER);
            art.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(18)));
            art.setPadding(0, dp(18), 0, dp(18));
            body.addView(art, Ui.match());
        }

        LinearLayout head = Ui.card(this, body);
        head.addView(Ui.italic(this, p.s("scientific_name"), 23, Ui.TEXT, true));
        if (p.has("authority")) head.addView(Ui.muted(this, p.s("authority")));
        head.addView(Ui.text(this, cn == null ? "" : cn, 16, Ui.TEXT, false));
        android.view.ViewGroup chips = new com.gpi.app.widget.FlowRow(this);   // chips wrap onto a new line
        chips.addView(Ui.chip(this, Pickers.catLabel(p.s("category")), Ui.FILL, Ui.WHITE));
        if (p.has("countries")) chips.addView(Ui.chip(this, "📍 Recorded present", Ui.GREY_LIGHT, Ui.TEXT));
        else if (p.has("quarantine")) chips.addView(Ui.chip(this, "⚠ Quarantine threat", Ui.RED_LIGHT, Ui.RED));
        for (String t : p.s("tags").split(",")) if (!t.trim().isEmpty()) chips.addView(Ui.chip(this, t.trim(), Ui.BLUE_LIGHT, Ui.BLUE));
        head.addView(chips);
        if ("draft".equals(p.s("verification_status")))
            head.addView(Ui.chip(this, "Draft record: not yet reviewed", Ui.AMBER_LIGHT, Ui.AMBER));
        noteHolder = Ui.v(this);
        body.addView(noteHolder, Ui.match());
        showNote();

        // license gate: details open for a licensed variety of a host crop
        boolean licensed = (varietyId > 0 && LicenseManager.varietyLicensed(this, varietyId, part)) || entryLicensed();
        readFull = licensed || BuildConfig.DEV_UNLOCK;
        if (!licensed && !BuildConfig.DEV_UNLOCK) {
            StringBuilder hosts = new StringBuilder();
            for (Row r : db.rows("SELECT DISTINCT c.name FROM pest_hosts h JOIN crops c ON c.id=h.crop_id WHERE h.pest_id=? ORDER BY h.host_status, c.name LIMIT 12", id)) {
                if (hosts.length() > 0) hosts.append(", ");
                hosts.append(r.s("name"));
            }
            lockCard(body, "Details are locked", "Scan the QR license of a variety of " + (hosts.length() == 0 ? "a host crop" : hosts) + " to open identification, " +
                    ("disease".equals(part) ? "disease cycle" : "weed".equals(part) ? "biology" : "life cycle") + ", monitoring, prediction and control for this " + part + ".");
            return;
        }
        if (!licensed) devBanner(body, "this " + part);

        // variety reaction (resistance / susceptibility)
        if (varietyId > 0) {
            Row vr = db.row("SELECT r.*, v.name vname FROM variety_reactions r JOIN varieties v ON v.id=r.variety_id WHERE r.variety_id=? AND r.pest_id=?", varietyId, id);
            String vname = db.str("SELECT name FROM varieties WHERE id=?", varietyId);
            LinearLayout rc = Ui.card(this, body);
            rc.addView(Ui.text(this, "🛡  " + vname, 15, Ui.TEXT, true));
            if (vr != null) {
                int[] col = PestListActivity.reactionColors(vr.s("reaction"));
                rc.addView(Ui.chip(this, Ui.cap(vr.s("reaction")), col[0], col[1]));
                if (vr.has("note")) rc.addView(Ui.muted(this, vr.s("note") + (vr.has("source") ? "\nSource: " + Ui.source(vr.s("source")) : "")));
            } else {
                rc.addView(Ui.muted(this, "No resistance record for this variety. Treat it as susceptible until local trials show otherwise."));
            }
        }

        String[][] tabs = {{"ℹ", "Info"}, {"🔎", "disease".equals(part) ? "Symptoms" : "ID keys"},
                {"🔁", "disease".equals(part) ? "Disease cycle" : "weed".equals(part) ? "Biology" : "Life cycle"},
                {"🌱", "Hosts"}, {"🍂", "weed".equals(part) ? "Impact" : "Damage"}, {"👁", "Monitoring"}, {"🧪", "Control"}, {"📄", "Sources"}};
        final View[] tabRow = new View[1];
        tabRow[0] = Ui.iconTabs(this, tabs, 0, t -> { showTab(t); reveal(tabRow[0]); });
        body.addView(tabRow[0]);
        tabBody = Ui.v(this);
        body.addView(tabBody);
        LinearLayout actions = Ui.buttonRow(this,
                Ui.button(this, "📈 Predict", false, v -> startActivity(context(new Intent(this, PredictionActivity.class)))),
                Ui.button(this, "🧪 Control", true, v -> startActivity(context(new Intent(this, ControlActivity.class)))));
        body.addView(actions);
        showTab(0);
    }

    private boolean entryLicensed() {
        // entryOpen() also returns true in development builds; here we need the real license state
        if (BuildConfig.DEV_UNLOCK) {
            java.util.Set<Long> crops = LicenseManager.licensedCropIds(this, part);
            for (Row h : Db.get(this).rows("SELECT crop_id FROM pest_hosts WHERE pest_id=? AND crop_id IS NOT NULL", id))
                if (crops.contains(h.l("crop_id"))) return true;
            return false;
        }
        return LicenseManager.entryOpen(this, id);
    }

    static String regionNames(String codes) {
        StringBuilder sb = new StringBuilder();
        for (String r : codes.split(",")) {
            String n;
            switch (r.trim()) {
                case "AF": n = "Africa"; break;
                case "AS": n = "Asia"; break;
                case "EU": n = "Europe"; break;
                case "NA": n = "North America"; break;
                case "SA": n = "South America"; break;
                case "OC": n = "Oceania"; break;
                default: n = null;
            }
            if (n == null) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append(n);
        }
        return sb.toString();
    }

    private Intent context(Intent in) {
        in.putExtra("pest_id", id);
        if (cropId > 0) in.putExtra("crop_id", cropId);
        if (varietyId > 0) in.putExtra("variety_id", varietyId);
        return in;
    }

    private void showTab(int t) {
        tabBody.removeAllViews();
        Db db = Db.get(this);
        LinearLayout c = Ui.card(this, tabBody);
        switch (t) {
            case 0: {
                c.addView(Ui.kv(this, "Scientific name", p.s("scientific_name") + " " + p.s("authority")));
                String other = db.str("SELECT group_concat(name, ', ') FROM (SELECT name FROM pest_synonyms WHERE pest_id=? ORDER BY id)", id);
                if (other != null && !other.isEmpty()) c.addView(Ui.kv(this, "Other scientific names", other));
                if (p.has("eppo_code")) c.addView(Ui.kv(this, "EPPO code", p.s("eppo_code")));
                c.addView(Ui.kv(this, "Presence", p.has("countries") ? "Recorded in " + countries(p.s("countries")) : "Not recorded: quarantine threat"));
                if (p.has("quarantine")) c.addView(Ui.kv(this, "Quarantine status", p.s("quarantine")));
                c.addView(Ui.kv(this, "Order", p.s("order_name")));
                c.addView(Ui.kv(this, "Family", p.s("family")));
                StringBuilder names = new StringBuilder(), zh = new StringBuilder();
                for (Row r : db.rows("SELECT name, language FROM pest_names WHERE pest_id=? ORDER BY is_primary DESC", id)) {
                    StringBuilder sb = "zh".equals(r.s("language")) ? zh : names;
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(r.s("name"));
                }
                c.addView(Ui.kv(this, "Common names", names));
                if (zh.length() > 0) c.addView(Ui.kv(this, "Chinese names (中文名)", zh));
                StringBuilder tax = new StringBuilder();
                for (Row r : db.rows("SELECT * FROM pest_taxonomy WHERE pest_id=? ORDER BY rank_order", id)) { if (tax.length() > 0) tax.append(" › "); tax.append(r.s("name")); }
                c.addView(Ui.kv(this, "Taxonomy", tax));
                c.addView(Ui.kv(this, "Distribution", p.s("distribution")));
                c.addView(Ui.kv(this, "Seasonal", p.s("seasonal")));
                c.addView(Ui.kv(this, "Environment", p.s("environment")));
                LinearLayout o = Ui.card(this, tabBody);
                o.addView(Ui.text(this, "Overview", 16, Ui.GREEN, true));
                o.addView(Ui.body(this, p.s("overview")));
                synonymsCard(tabBody);
                break;
            }
            case 1: {
                c.addView(Ui.text(this, "Identification characteristics", 16, Ui.GREEN, true));
                c.addView(Ui.body(this, p.s("identification")));
                List<Row> similar = db.rows("SELECT id, scientific_name FROM pests WHERE id<>? AND (family=? OR (category=? AND order_name=?)) LIMIT 6", id, p.s("family"), p.s("category"), p.s("order_name"));
                if (!similar.isEmpty()) {
                    LinearLayout s = Ui.card(this, tabBody);
                    s.addView(Ui.text(this, "Compare with related species", 16, Ui.GREEN, true));
                    s.addView(Ui.muted(this, "Same family or order. Check the identification keys of each before deciding."));
                    for (Row r : similar) {
                        final long sid = r.l("id");
                        s.addView(Ui.row(this, null, r.s("scientific_name"), null, "›", v -> { Intent in = new Intent(this, PestDetailActivity.class); in.putExtra("id", sid); startActivity(in); }));
                    }
                }
                break;
            }
            case 2: {
                if (p.has("lifecycle_summary")) c.addView(Ui.body(this, p.s("lifecycle_summary")));
                int n = 1;
                for (Row r : db.rows("SELECT * FROM pest_lifecycle WHERE pest_id=? ORDER BY stage_order", id)) {
                    c.addView(Ui.divider(this));
                    c.addView(Ui.text(this, (n++) + ". " + r.s("stage"), 15, Ui.GREEN, true));
                    c.addView(Ui.body(this, r.s("description")));
                }
                break;
            }
            case 3: {
                List<Row> reactions = db.rows("SELECT r.reaction, r.note, v.name vname, c.name cname FROM variety_reactions r JOIN varieties v ON v.id=r.variety_id JOIN crops c ON c.id=v.crop_id WHERE r.pest_id=? ORDER BY c.name, v.name", id);
                if (!reactions.isEmpty()) {
                    LinearLayout rc = Ui.card(this, tabBody);
                    rc.addView(Ui.text(this, "🛡  Variety reactions", 16, Ui.GREEN, true));
                    for (Row r : reactions) {
                        int[] col = PestListActivity.reactionColors(r.s("reaction"));
                        LinearLayout rr = Ui.h(this);
                        rr.setPadding(0, dp(4), 0, dp(4));
                        rr.addView(Ui.body(this, r.s("cname") + " · " + r.s("vname")), Ui.weight(1));
                        rr.addView(Ui.chip(this, Ui.cap(r.s("reaction")), col[0], col[1]));
                        rc.addView(rr);
                        if (r.has("note")) rc.addView(Ui.muted(this, r.s("note")));
                    }
                }
                c.addView(Ui.muted(this, "★ = major host. Tap a host for its varieties."));
                for (Row r : db.rows("SELECT h.*, c.name cname, c.emoji FROM pest_hosts h LEFT JOIN crops c ON c.id=h.crop_id WHERE h.pest_id=? ORDER BY h.host_status, h.host_name", id)) {
                    String name = r.has("cname") ? r.s("cname") : Ui.cap(r.s("host_name"));
                    final long cid = r.l("crop_id");
                    c.addView(Ui.row(this, r.has("emoji") ? r.s("emoji") : "🌱", name + ("major".equals(r.s("host_status")) ? "  ★" : ""), Ui.cap(r.s("host_status")) + " host",
                            cid > 0 ? "›" : null, cid > 0 ? v -> { Intent in = new Intent(this, VarietyActivity.class); in.putExtra("crop_id", cid); in.putExtra("part", part); startActivity(in); } : null));
                }
                break;
            }
            case 4: {
                c.addView(Ui.text(this, "Damage", 16, Ui.GREEN, true));
                c.addView(Ui.body(this, p.s("damage")));
                for (Row r : db.rows("SELECT * FROM pest_symptoms WHERE pest_id=?", id)) {
                    c.addView(Ui.divider(this));
                    c.addView(Ui.kv(this, Ui.cap(r.s("plant_part")), r.s("symptom")));
                }
                break;
            }
            case 5: {
                c.addView(Ui.text(this, "Monitoring methods", 16, Ui.GREEN, true));
                c.addView(Ui.body(this, p.s("monitoring")));
                LinearLayout th = Ui.card(this, tabBody);
                th.addView(Ui.text(this, "🎯 Action threshold", 16, Ui.GREEN, true));
                th.addView(Ui.body(this, p.has("action_threshold") ? p.s("action_threshold") : "No established threshold is recorded. Use local extension recommendations."));
                LinearLayout pr = Ui.card(this, tabBody);
                pr.addView(Ui.text(this, "Prevention", 16, Ui.GREEN, true));
                pr.addView(Ui.body(this, p.s("prevention")));
                List<Row> rules = db.rows("SELECT * FROM prediction_models WHERE pest_id=?", id);
                if (!rules.isEmpty()) {
                    LinearLayout rc = Ui.card(this, tabBody);
                    rc.addView(Ui.text(this, "Risk rules (draft)", 16, Ui.GREEN, true));
                    for (Row r : rules) rc.addView(Ui.kv(this, r.s("param"), Ui.fmt(r.d("min_v"), 0) + " – " + Ui.fmt(r.d("max_v"), 0)));
                    rc.addView(Ui.muted(this, rules.get(0).s("description") + "\n" + rules.get(0).s("source")));
                }
                break;
            }
            case 6: {
                resistanceCard(tabBody, p);
                c.addView(Ui.muted(this, "Non-chemical methods first (IPM). Chemical control is shown as a reference only: use products registered in your country."));
                for (Row r : db.rows("SELECT * FROM control_methods WHERE pest_id=? ORDER BY CASE method_type WHEN 'IPM' THEN 0 WHEN 'Biological' THEN 1 WHEN 'Cultural' THEN 2 WHEN 'Physical' THEN 3 WHEN 'Mechanical' THEN 4 ELSE 5 END", id)) {
                    c.addView(Ui.divider(this));
                    c.addView(Ui.chip(this, r.s("method_type"), "Chemical".equals(r.s("method_type")) ? Ui.ORANGE_LIGHT : Ui.GREEN_LIGHT, "Chemical".equals(r.s("method_type")) ? Ui.ORANGE : Ui.GREEN));
                    c.addView(Ui.body(this, r.s("description")));
                    if (r.has("restrictions")) c.addView(Ui.muted(this, "⚠ " + Ui.plain(r.s("restrictions"))));
                }
                break;
            }
            default: {
                c.addView(Ui.text(this, "References", 16, Ui.GREEN, true));
                for (String src : p.s("sources").split("\\|")) if (!src.trim().isEmpty()) c.addView(Ui.body(this, "• " + src.trim()));
                c.addView(Ui.divider(this));
                c.addView(Ui.kv(this, "Verification", p.s("verification_status")));
                c.addView(Ui.kv(this, "Last updated", p.s("last_updated")));
                c.addView(Ui.kv(this, "Pest ID", p.s("code") + " (#" + id + ")"));
                c.addView(Ui.muted(this, "Bundled records are concise summaries written for this app, with citations. They are drafts until reviewed by a qualified entomologist or plant protection officer."));
            }
        }
    }

    /** Country codes of the reference data (pests.countries) as names, e.g. "CN,JP" -> "China, Japan". */
    static String countries(String codes) {
        StringBuilder sb = new StringBuilder();
        for (String code : codes.split(",")) {
            String c = code.trim();
            if (c.isEmpty()) continue;
            if (sb.length() > 0) sb.append(", ");
            sb.append("CN".equals(c) ? "China" : "JP".equals(c) ? "Japan" : "KR".equals(c) ? "Republic of Korea"
                    : "MN".equals(c) ? "Mongolia" : "TW".equals(c) ? "Taiwan" : "RUFE".equals(c) ? "Russian Far East" : c);
        }
        return sb.toString();
    }

    /**
     * Documented resistance to mode-of-action groups (DEC-66). GPI ships no case: every row shown here came from a
     * signed package or from the user, and carries its source. An empty list is stated as "none recorded", never as
     * "no resistance".
     */
    private void resistanceCard(LinearLayout parent, com.gpi.app.core.Row p) {
        LinearLayout c = Ui.card(this, parent);
        String system = com.gpi.app.logic.Resistance.systemFor(p.s("category"));
        LinearLayout h = Ui.h(this);
        h.setGravity(android.view.Gravity.CENTER_VERTICAL);
        h.addView(Ui.text(this, "🧬  Documented resistance (" + system + ")", 16, Ui.GREEN, true), Ui.weight(1));
        c.addView(h);
        java.util.List<com.gpi.app.core.Row> cases = com.gpi.app.logic.Resistance.cases(this, id);
        if (cases.isEmpty())
            c.addView(Ui.muted(this, "No resistance case is recorded here for this organism. That is not evidence that none exists: this list holds only cases from an installed package or added by you. The control methods above may still describe resistance in their text."));
        for (com.gpi.app.core.Row r : cases) {
            c.addView(Ui.divider(this));
            c.addView(Ui.text(this, com.gpi.app.logic.Resistance.line(r), 14, Ui.TEXT, true));
            if (r.has("note")) c.addView(Ui.body(this, r.s("note")));
            c.addView(Ui.muted(this, "Source: " + Ui.source(r.s("source")) + ("package".equals(r.s("origin")) ? "" : " · " + com.gpi.app.core.I18n.tr(this, "your own record"))));
            if (!"package".equals(r.s("origin"))) {
                final long rid = r.l("id");
                c.addView(Ui.button(this, "Delete this record", false, v -> Ui.confirm(this, "Delete this record?", "Only the resistance record is deleted.", () -> {
                    Db.get(this).w().delete("resistance_cases", "id=?", new String[]{String.valueOf(rid)});
                    showTab(6);
                })));
            }
        }
        c.addView(Ui.button(this, "＋  Add a documented case", false, v -> addCase(system)));
        c.addView(Ui.muted(this, "Rotating mode-of-action groups is the published way to slow resistance; repeating one group selects for it."));
    }

    /** Adds a case from the user's own source; the group and the source are both required, so nothing is unattributed. */
    private void addCase(String system) {
        LinearLayout box = Ui.v(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final android.widget.EditText group = Ui.edit(this, system + " group (as published, e.g. 2)", android.text.InputType.TYPE_CLASS_TEXT);
        final android.widget.EditText country = Ui.edit(this, "Country or region", android.text.InputType.TYPE_CLASS_TEXT);
        final android.widget.EditText year = Ui.numberEdit(this, "First recorded (year)");
        year.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        final android.widget.EditText ai = Ui.edit(this, "Active ingredient (optional)", android.text.InputType.TYPE_CLASS_TEXT);
        final android.widget.EditText src = Ui.edit(this, "Source: who documented it (required)", android.text.InputType.TYPE_CLASS_TEXT);
        final android.widget.EditText note = Ui.edit(this, "Note (optional)", android.text.InputType.TYPE_CLASS_TEXT);
        for (android.view.View v : new android.view.View[]{group, country, year, ai, src, note}) box.addView(v);
        final androidx.appcompat.app.AlertDialog dlg = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(com.gpi.app.core.I18n.tr(this, "Add a documented case"))
                .setView(box)
                .setPositiveButton(com.gpi.app.core.I18n.tr(this, "Save"), null)
                .setNegativeButton(com.gpi.app.core.I18n.tr(this, "Cancel"), null).create();
        dlg.show();
        // the dialog is dismissed by hand, so an incomplete entry stays on screen instead of being thrown away
        dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(bv -> {
                    String g = group.getText().toString().trim(), so = src.getText().toString().trim();
                    if (g.isEmpty() || so.isEmpty()) { Ui.toast(this, "The group and the source are both needed."); return; }
                    android.content.ContentValues v = new android.content.ContentValues();
                    v.put("pest_id", id);
                    v.put("moa_system", system);
                    v.put("moa_group", g);
                    v.put("source", so);
                    v.put("origin", "user");
                    v.put("created_at", System.currentTimeMillis());
                    String co = country.getText().toString().trim(), a = ai.getText().toString().trim(), n = note.getText().toString().trim();
                    if (!co.isEmpty()) v.put("country", co);
                    if (!a.isEmpty()) v.put("active_ingredient", a);
                    if (!n.isEmpty()) v.put("note", n);
                    try { v.put("first_year", Integer.parseInt(year.getText().toString().trim())); } catch (Exception ignored) { }
                    Db.get(this).insert("resistance_cases", v);
                    Db.get(this).audit("resistance.add", s(id) + " " + system + " " + g);
                    dlg.dismiss();
                    showTab(6);
        });
    }

    /** Kinds of other scientific names (DEC-68), in the order offered when adding one. */
    private static final String[] SYN_KINDS = {"former", "synonym", "anamorph", "teleomorph", "literature"};
    private static final String[] SYN_LABELS = {"Former name", "Synonym", "Anamorph name", "Teleomorph name", "Name used in the literature"};

    private String synKind(String k) {
        for (int i = 0; i < SYN_KINDS.length; i++) if (SYN_KINDS[i].equals(k)) return com.gpi.app.core.I18n.tr(this, SYN_LABELS[i]);
        return k;
    }

    /** Other scientific names with their kind and source; the user's own can be added and deleted (DEC-68). */
    private void synonymsCard(LinearLayout parent) {
        LinearLayout c = Ui.card(this, parent);
        c.addView(Ui.text(this, "Other scientific names", 16, Ui.GREEN, true));
        List<Row> rows = Db.get(this).rows("SELECT * FROM pest_synonyms WHERE pest_id=? ORDER BY origin='user', id", id);
        if (rows.isEmpty())
            c.addView(Ui.muted(this, "No other scientific name is recorded here. Search also finds an organism by the names listed in this card."));
        for (Row r : rows) {
            c.addView(Ui.divider(this));
            c.addView(Ui.italic(this, r.s("name"), 14, Ui.TEXT, true));
            c.addView(Ui.muted(this, synKind(r.s("kind"))));
            if (r.has("note")) c.addView(Ui.body(this, r.s("note")));
            boolean own = "user".equals(r.s("origin"));
            c.addView(Ui.muted(this, com.gpi.app.core.I18n.tr(this, "Source:") + " " + Ui.source(r.s("source"))
                    + (own ? " · " + com.gpi.app.core.I18n.tr(this, "your own record") : "")));
            if (own) {
                final long rid = r.l("id");
                c.addView(Ui.button(this, "Delete this name", false, v -> Ui.confirm(this, "Delete this name?", "Only this name is deleted, not the organism.", () -> {
                    Db.get(this).w().delete("pest_synonyms", "id=?", new String[]{String.valueOf(rid)});
                    Db.get(this).audit("synonym.delete", s(id));
                    showTab(0);
                })));
            }
        }
        c.addView(Ui.button(this, "＋  Add another scientific name", false, v -> addSynonym()));
    }

    /** Adds a name from the user's own source; the name and the source are both required. */
    private void addSynonym() {
        LinearLayout box = Ui.v(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final android.widget.EditText name = Ui.edit(this, "Scientific name", android.text.InputType.TYPE_CLASS_TEXT);
        final android.widget.RadioGroup kind = new android.widget.RadioGroup(this);
        final android.widget.RadioButton[] kinds = new android.widget.RadioButton[SYN_KINDS.length];
        for (int i = 0; i < SYN_KINDS.length; i++) {
            kinds[i] = new android.widget.RadioButton(this);
            kinds[i].setText(com.gpi.app.core.I18n.tr(this, SYN_LABELS[i]));
            kind.addView(kinds[i]);
        }
        kinds[1].setChecked(true);   // "Synonym"
        final android.widget.EditText src = Ui.edit(this, "Source: where the name is given (required)", android.text.InputType.TYPE_CLASS_TEXT);
        final android.widget.EditText note = Ui.edit(this, "Note (optional)", android.text.InputType.TYPE_CLASS_TEXT);
        box.addView(name);
        box.addView(kind);
        box.addView(src);
        box.addView(note);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        final androidx.appcompat.app.AlertDialog dlg = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(com.gpi.app.core.I18n.tr(this, "Add another scientific name"))
                .setView(sv)
                .setPositiveButton(com.gpi.app.core.I18n.tr(this, "Save"), null)
                .setNegativeButton(com.gpi.app.core.I18n.tr(this, "Cancel"), null).create();
        dlg.show();
        dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(bv -> {
            String n = name.getText().toString().trim(), so = src.getText().toString().trim();
            if (n.isEmpty() || so.isEmpty()) { Ui.toast(this, "The name and the source are both needed."); return; }
            Db db = Db.get(this);
            if (n.equalsIgnoreCase(db.str("SELECT scientific_name FROM pests WHERE id=?", id))
                    || !"0".equals(db.str("SELECT COUNT(*) FROM pest_synonyms WHERE pest_id=? AND name=? COLLATE NOCASE", id, n))) {
                Ui.toast(this, "This name is already recorded for this organism.");
                return;
            }
            android.content.ContentValues v = new android.content.ContentValues();
            v.put("pest_id", id);
            v.put("name", n);
            int k = 1;
            for (int i = 0; i < kinds.length; i++) if (kinds[i].isChecked()) k = i;
            v.put("kind", SYN_KINDS[k]);
            v.put("source", so);
            v.put("origin", "user");
            v.put("created_at", System.currentTimeMillis());
            String nt = note.getText().toString().trim();
            if (!nt.isEmpty()) v.put("note", nt);
            db.insert("pest_synonyms", v);
            db.audit("synonym.add", s(id) + " " + n);
            dlg.dismiss();
            showTab(0);
        });
    }

    private static String s(long id) { return "pest " + id; }
}

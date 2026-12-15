package com.gpi.app;

import android.content.ContentValues;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.data.CropRepo;
import com.gpi.app.data.ReferencePhoto;
import com.gpi.app.data.VarietyRepo;
import com.gpi.app.media.PhotoViews;
import com.gpi.app.license.LicenseManager;

import java.util.List;

/** Crop record with varieties, pests, stages and (sericulture) production records. */
public class CropDetailActivity extends BaseActivity {
    private long id;
    private Row crop;
    private LinearLayout tabBody;
    private int currentTab = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = getIntent().getLongExtra("id", 0);
        setupShell("Crop details", NAV_CROPS);
        crop = CropRepo.get(this, id);
        if (crop == null) { finish(); return; }
        LinearLayout body = scrollBody();

        ReferencePhoto photo = CropRepo.photo(this, crop);
        if (photo != null) body.addView(PhotoViews.banner(this, photo, 200));
        else {
            TextView art = Ui.text(this, crop.s("emoji"), 70, Ui.TEXT, false);
            art.setGravity(Gravity.CENTER);
            art.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(18)));
            art.setPadding(0, dp(16), 0, dp(16));
            body.addView(art, Ui.match());
        }

        LinearLayout head = Ui.card(this, body);
        head.addView(Ui.text(this, crop.s("name") + (crop.has("name_zh") ? " · " + crop.s("name_zh") : ""), 24, Ui.TEXT, true));
        head.addView(Ui.italic(this, "(" + crop.s("scientific_name") + ")", 15, Ui.MUTED, false));
        android.view.ViewGroup chips = new com.gpi.app.widget.FlowRow(this);   // chips wrap onto a new line
        chips.addView(Ui.chip(this, Pickers.cropCatLabel(crop.s("category")), Ui.FILL, Ui.WHITE));
        chips.addView(Ui.chip(this, "Varieties: " + VarietyRepo.count(this, id), Ui.GREEN_LIGHT, Ui.GREEN));
        head.addView(chips);

        boolean seri = "sericulture".equals(crop.s("category"));
        String[][] tabs = seri ? new String[][]{{"ℹ", "Info"}, {"🧬", "Varieties"}, {"🐛", "Pests"}, {"🌸", "Stages"}, {"📋", "Records"}}
                : new String[][]{{"ℹ", "Info"}, {"🧬", "Varieties"}, {"🐛", "Pests"}, {"🌸", "Stages"}};
        final View[] tabRow = new View[1];
        tabRow[0] = Ui.iconTabs(this, tabs, 0, t -> { showTab(t); reveal(tabRow[0]); });
        body.addView(tabRow[0]);
        tabBody = Ui.v(this);
        body.addView(tabBody);
        showTab(0);
    }

    private void showTab(int t) {
        currentTab = t;
        tabBody.removeAllViews();
        Db db = Db.get(this);
        LinearLayout c = Ui.card(this, tabBody);
        switch (t) {
            case 0:
                c.addView(Ui.kv(this, "Scientific name", crop.s("scientific_name")));
                c.addView(Ui.kv(this, "Family", crop.s("family")));
                c.addView(Ui.kv(this, "Category", com.gpi.app.core.I18n.tr(this, Pickers.cropCatLabel(crop.s("category"))) + (crop.has("subcategory") ? " (" + crop.s("subcategory") + ")" : "")));
                c.addView(Ui.kv(this, "Origin", crop.s("origin")));
                c.addView(Ui.kv(this, "Growing season", crop.s("season")));
                LinearLayout o = Ui.card(this, tabBody);
                o.addView(Ui.text(this, "Overview", 16, Ui.GREEN, true));
                o.addView(Ui.body(this, crop.s("overview")));
                break;
            case 1: {
                c.addView(Ui.muted(this, "Cultivars, hybrids, inbred lines, landraces, strains and races are listed separately. A license opens variety-specific advice."));
                boolean gateOk = LicenseManager.effectiveAllowed(this, LicenseManager.M_VARIETY);
                java.util.Set<Long> licensedIds = LicenseManager.licensedVarietyIds(this, null);
                for (Row v : VarietyRepo.ofCrop(this, id, null)) {
                    c.addView(Ui.divider(this));
                    LinearLayout r = Ui.h(this);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    r.setPadding(0, dp(6), 0, dp(6));
                    r.addView(PhotoViews.thumb(this, VarietyRepo.photo(this, v, crop), crop.s("emoji"), 52));
                    LinearLayout mid = Ui.v(this);
                    mid.setPadding(dp(12), 0, dp(6), 0);
                    mid.addView(Ui.text(this, v.s("name"), 16, Ui.TEXT, true));
                    mid.addView(Ui.muted(this, v.s("origin") + (v.has("notes") ? " · " + v.s("notes") : "")));
                    // status, type and catalog ID share one wrapping chip row so the text keeps the full width
                    boolean lic = licensedIds.contains(v.l("id"));
                    android.view.ViewGroup ch = new com.gpi.app.widget.FlowRow(this);
                    ch.addView(Ui.chip(this, lic ? "✓ Licensed" : "Not licensed", lic ? Ui.GREEN_LIGHT : Ui.GREY_LIGHT, lic ? Ui.GREEN : Ui.MUTED));
                    ch.addView(Ui.chip(this, v.s("variety_type") + " · " + (v.has("catalog_id") ? "ID " + v.s("catalog_id") : "user record"), Ui.BLUE_LIGHT, Ui.BLUE));
                    mid.addView(ch);
                    String price = VarietyRepo.price(v);
                    if (price != null && !lic) mid.addView(Ui.text(this, "💲 License: " + price, 13, Ui.ORANGE, true));
                    r.addView(mid, Ui.weight(1));
                    c.addView(r);
                }
                if (!gateOk) c.addView(Ui.muted(this, "🔒 Variety-specific intelligence requires a license."));
                c.addView(Ui.button(this, "＋ Add local variety record", false, v -> Ui.input(this, "Variety name", "e.g. local landrace name", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, name -> {
                    if (name.isEmpty()) return;
                    Ui.pick(this, "Type", new String[]{"cultivar", "hybrid", "inbred line", "landrace", "strain", "race"}, ti -> {
                        String[] types = {"cultivar", "hybrid", "inbred line", "landrace", "strain", "race"};
                        VarietyRepo.addLocal(this, id, name, types[ti], com.gpi.app.core.Prefs.user(this));
                        showTab(1);
                    });
                })));
                break;
            }
            case 2: {
                java.util.Set<Long> open = LicenseManager.openEntryIds(this);
                for (int pi = 0; pi < Pickers.PARTS.length; pi++) {
                    final String part = Pickers.PARTS[pi];
                    List<Row> pests = db.rows("SELECT p.id, p.scientific_name, p.category, h.host_status, (SELECT group_concat(name,' · ') FROM (SELECT name FROM pest_names n WHERE n.pest_id=p.id AND n.is_primary=1 ORDER BY n.language)) cn " +
                            "FROM pest_hosts h JOIN pests p ON p.id=h.pest_id WHERE h.crop_id=? AND p.category IN " + Pickers.catSql(part) + " ORDER BY h.host_status, p.scientific_name", id);
                    LinearLayout pc = pi == 0 ? c : Ui.card(this, tabBody);
                    pc.addView(Ui.text(this, Pickers.PART_EMOJI[pi] + " " + pests.size() + " " + Pickers.PART_LABELS[pi].toLowerCase(java.util.Locale.ROOT), 16, Ui.TEXT, true));
                    for (Row r : pests) {
                        final long pid = r.l("id");
                        final boolean isOpen = open == null || open.contains(pid);
                        final String nm = r.s("scientific_name");
                        // the common name is what a grower knows; the scientific name goes underneath
                        String title = r.has("cn") ? r.s("cn") : nm;
                        String sub = (r.has("cn") ? nm + " · " : "") + r.s("host_status") + " host";
                        pc.addView(Ui.row(this, isOpen ? Pickers.catEmoji(r.s("category")) : "🔒", title, sub, "›", v -> {
                            if (!isOpen) { lockedDialog(nm); return; }
                            Intent in = new Intent(this, PestDetailActivity.class);
                            in.putExtra("id", pid);
                            in.putExtra("crop_id", id);
                            startActivity(in);
                        }));
                    }
                }
                break;
            }
            case 3: {
                int n = 1;
                for (Row s : Pickers.stages(this, id)) c.addView(Ui.row(this, null, (n++) + ".  " + s.s("name"), null, null, null));
                break;
            }
            default: {
                c.addView(Ui.text(this, "Sericulture records", 16, Ui.TEXT, true));
                c.addView(Ui.muted(this, "Egg batches, rearing and cocoon production records, stored locally."));
                List<Row> recs = db.rows("SELECT * FROM monitoring_records WHERE crop_id=? ORDER BY recorded_at DESC LIMIT 50", id);
                for (Row r : recs) c.addView(Ui.row(this, "egg_batch".equals(r.s("type")) ? "🥚" : "cocoon_yield".equals(r.s("type")) ? "⚪" : "📝",
                        r.s("type").replace('_', ' ') + ": " + r.s("value"), Ui.time(r.l("recorded_at")) + (r.has("notes") ? " · " + r.s("notes") : ""), null, null));
                if (recs.isEmpty()) c.addView(Ui.muted(this, "No records yet."));
                c.addView(Ui.button(this, "＋ Add record", true, v -> {
                    String[] types = {"egg_batch", "rearing_note", "cocoon_yield"};
                    String[] labels = {"Egg batch (batch code / quantity)", "Rearing note", "Cocoon yield (kg or count)"};
                    Ui.pick(this, "Record type", labels, ti -> Ui.input(this, labels[ti], "Value", "", InputType.TYPE_CLASS_TEXT, val -> {
                        if (val.isEmpty()) return;
                        ContentValues cv = new ContentValues();
                        cv.put("crop_id", id);
                        cv.put("recorded_at", System.currentTimeMillis());
                        cv.put("type", types[ti]);
                        cv.put("value", val);
                        cv.put("recorded_by", com.gpi.app.core.Prefs.user(this));
                        long rid = db.insert("monitoring_records", cv);
                        db.queue("monitoring_records", rid, "insert");
                        showTab(currentTab);
                    }));
                }));
            }
        }
    }
}

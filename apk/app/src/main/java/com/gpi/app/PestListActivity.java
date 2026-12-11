package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Search and list of pests, diseases and weeds (SRS 3.3, 6).
 * Extras: part (pest/disease/weed, optional), crop_id and variety_id (variety view), mode=search.
 * Names are always listed; details open for licensed varieties (or in development builds).
 */
public class PestListActivity extends BaseActivity {
    /** Northeast Asia edition: organisms present in the region, and absent ones regulated as quarantine pests. */
    static final String[] REGIONS = {null, "P", "Q"};
    static final String[] REGION_LABELS = {"All", "📍 Present in Northeast Asia", "⚠ Quarantine threats"};

    private EditText search;
    private TextView countView, cropFilterView, regionView;
    private final List<String> tabCodes = new ArrayList<>();
    private String part, tab = null;
    private Long cropId = null, varietyId = null;
    private int region = 0;
    private boolean favOnly = false, varietyOpen = true;
    private final List<Row> items = new ArrayList<>();
    private Adapter adapter;
    private Set<String> favs;
    private Set<Long> openIds;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        part = getIntent().getStringExtra("part");
        if (getIntent().hasExtra("crop_id")) cropId = getIntent().getLongExtra("crop_id", 0);
        if (getIntent().hasExtra("variety_id")) varietyId = getIntent().getLongExtra("variety_id", 0);
        Db db = Db.get(this);
        Row variety = varietyId == null ? null : db.row("SELECT * FROM varieties WHERE id=?", varietyId);
        if (variety == null) varietyId = null;
        String title = variety != null ? variety.s("name") + " · " + Pickers.partLabel(part)
                : "search".equals(getIntent().getStringExtra("mode")) ? "Search " + (part == null ? "all" : Pickers.partLabel(part).toLowerCase())
                : Pickers.partLabel(part);
        setupShell(title, navOf(part));
        favs = new HashSet<>(Prefs.sp(this).getStringSet("fav_pests", new HashSet<>()));
        addAction("★", "Favourites", v -> { favOnly = !favOnly; Ui.toast(this, favOnly ? "Showing favourites" : "Showing all"); reload(); });

        LinearLayout top = Ui.v(this);
        top.setPadding(dp(10), dp(8), dp(10), 0);

        if (variety != null) {
            varietyOpen = LicenseManager.varietyOpen(this, varietyId, part);
            boolean lic = LicenseManager.varietyLicensed(this, varietyId, part);
            LinearLayout vc = Ui.card(this, top);
            LinearLayout vr = Ui.h(this);
            vr.setGravity(Gravity.CENTER_VERTICAL);
            Row vcrop = com.gpi.app.data.CropRepo.get(this, variety.l("crop_id"));
            String cropName = vcrop == null ? "" : vcrop.s("name");
            if (vcrop != null) {
                com.gpi.app.data.ReferencePhoto ph = com.gpi.app.data.VarietyRepo.photo(this, variety, vcrop);
                android.view.View th = com.gpi.app.media.PhotoViews.thumb(this, ph, vcrop.s("emoji"), 60);
                if (ph != null) th.setOnClickListener(v -> com.gpi.app.media.PhotoViews.credit(this, ph));
                vr.addView(th);
            }
            LinearLayout vt = Ui.v(this);
            vt.setPadding(dp(12), 0, dp(6), 0);
            vt.addView(Ui.text(this, cropName + " · " + variety.s("name"), 16, Ui.TEXT, true));
            vt.addView(Ui.muted(this, variety.s("variety_type") + " · " + variety.s("origin")));
            vr.addView(vt, Ui.weight(1));
            vr.addView(Ui.chip(this, lic ? "✓ Licensed" : varietyOpen ? "🔓 Dev" : "🔒 Locked", lic ? Ui.GREEN_LIGHT : varietyOpen ? Ui.AMBER_LIGHT : Ui.GREY_LIGHT, lic ? Ui.GREEN : varietyOpen ? Ui.AMBER : Ui.MUTED));
            vc.addView(vr);
            if (!varietyOpen) {
                vc.addView(Ui.muted(this, "Names are shown below. Scan this variety's QR licence to open details, detection, prediction and control."));
                vc.addView(Ui.button(this, "📷  Scan QR licence", true, v -> open(LicenseActivity.class)));
            }
        }

        search = Ui.search(this, "Search name (English / 中文), host, symptom…");
        top.addView(search);

        // tabs: within a part = its categories; without a part = the three parts
        List<String> labels = new ArrayList<>();
        labels.add("All");
        tabCodes.add(null);
        if (part == null) {
            for (int i = 0; i < Pickers.PARTS.length; i++) {
                labels.add(Pickers.PART_EMOJI[i] + " " + Pickers.PART_LABELS[i]);
                tabCodes.add("part:" + Pickers.PARTS[i]);
            }
        } else {
            for (String cat : Pickers.catsOf(part)) {
                long n = db.num("SELECT COUNT(*) FROM pests WHERE category=?", cat);
                if (n == 0) continue;
                labels.add(Pickers.catEmoji(cat) + " " + Pickers.catLabel(cat));
                tabCodes.add(cat);
            }
        }
        top.addView(Ui.tabs(this, labels.toArray(new String[0]), 0, i -> { tab = tabCodes.get(i); reload(); }));

        LinearLayout filters = Ui.h(this);
        filters.setGravity(Gravity.CENTER_VERTICAL);
        if (varietyId == null) {
            cropFilterView = Ui.chip(this, "All hosts ▾", Ui.WHITE, Ui.TEXT);
            cropFilterView.setBackground(Ui.outline(Ui.WHITE, Ui.BORDER, dp(1), dp(14)));
            if (cropId != null) cropFilterView.setText(com.gpi.app.core.I18n.tr(PestListActivity.this, db.str("SELECT name FROM crops WHERE id=?", cropId) + " ▾"));
            cropFilterView.setOnClickListener(v -> Ui.pick(this, "Host", new String[]{"All hosts", "Choose crop, tree or flower…"}, i -> {
                if (i == 0) { cropId = null; cropFilterView.setText(com.gpi.app.core.I18n.tr(PestListActivity.this, "All hosts ▾")); reload(); }
                else Pickers.crop(this, r -> { cropId = r.l("id"); cropFilterView.setText(com.gpi.app.core.I18n.tr(PestListActivity.this, r.s("name") + " ▾")); reload(); });
            }));
            filters.addView(cropFilterView);
        }
        regionView = Ui.chip(this, "Status: all ▾", Ui.WHITE, Ui.TEXT);
        regionView.setBackground(Ui.outline(Ui.WHITE, Ui.BORDER, dp(1), dp(14)));
        regionView.setOnClickListener(v -> Ui.pick(this, "Northeast Asia", REGION_LABELS, i -> { region = i; regionView.setText(com.gpi.app.core.I18n.tr(PestListActivity.this, (i == 0 ? "Status: all" : REGION_LABELS[i]) + " ▾")); reload(); }));
        filters.addView(regionView);
        countView = Ui.text(this, "", 14, Ui.TEXT, true);
        countView.setGravity(Gravity.END);
        filters.addView(countView, Ui.weight(1));
        top.addView(filters);

        RecyclerView rv = new RecyclerView(this);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new Adapter();
        rv.setAdapter(adapter);
        rv.setPadding(dp(8), dp(4), dp(8), dp(8));
        rv.setClipToPadding(false);

        LinearLayout root = Ui.v(this);
        root.addView(top);
        root.addView(rv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        content.addView(root);

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable s) { reload(); }
        });
        if ("search".equals(getIntent().getStringExtra("mode"))) search.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        openIds = LicenseManager.openEntryIds(this);
        if (varietyId != null) varietyOpen = LicenseManager.varietyOpen(this, varietyId, part);
        reload();
    }

    private boolean isOpen(long id) {
        if (varietyId != null) return varietyOpen;
        return openIds == null || openIds.contains(id);
    }

    private void reload() {
        if (adapter == null) return;
        String q = search.getText().toString().trim();
        String fts = Db.ftsQuery(q);
        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT DISTINCT p.id, p.scientific_name, p.category, p.tags, p.order_name, p.countries, p.quarantine, " +
                "(SELECT name FROM pest_names n WHERE n.pest_id=p.id AND n.is_primary=1 AND n.language='en') cn, " +
                "(SELECT name FROM pest_names n WHERE n.pest_id=p.id AND n.is_primary=1 AND n.language='zh') zh");
        if (cropId != null) { sql.append(", (SELECT host_status FROM pest_hosts x WHERE x.pest_id=p.id AND x.crop_id=? LIMIT 1) hs"); args.add(cropId); }
        if (varietyId != null) { sql.append(", (SELECT reaction FROM variety_reactions r WHERE r.pest_id=p.id AND r.variety_id=? LIMIT 1) reaction"); args.add(varietyId); }
        sql.append(" FROM pests p ");
        if (cropId != null) { sql.append("JOIN pest_hosts h ON h.pest_id=p.id AND h.crop_id=? "); args.add(cropId); }
        sql.append("WHERE 1=1 ");
        if (fts != null) {
            // FTS4 tokenises Chinese text as whole words, so names are also matched as substrings
            sql.append("AND (p.id IN (SELECT docid FROM pest_fts WHERE pest_fts MATCH ?) OR p.id IN (SELECT pest_id FROM pest_names WHERE name LIKE ?)) ");
            args.add(fts);
            args.add("%" + q + "%");
        }
        if (part != null) sql.append("AND p.category IN ").append(Pickers.catSql(part)).append(' ');
        if (tab != null) {
            if (tab.startsWith("part:")) sql.append("AND p.category IN ").append(Pickers.catSql(tab.substring(5))).append(' ');
            else { sql.append("AND p.category=? "); args.add(tab); }
        }
        if ("Q".equals(REGIONS[region])) sql.append("AND IFNULL(p.countries,'')='' AND IFNULL(p.quarantine,'')<>'' ");
        else if ("P".equals(REGIONS[region])) sql.append("AND IFNULL(p.countries,'')<>'' ");
        sql.append("ORDER BY ").append(cropId != null ? "hs='major' DESC, " : "").append("p.scientific_name");
        items.clear();
        for (Row r : Db.get(this).rows(sql.toString(), args.toArray())) {
            if (favOnly && !favs.contains(r.s("id"))) continue;
            items.add(r);
        }
        countView.setText(com.gpi.app.core.I18n.tr(PestListActivity.this, items.size() + " " + (part == null ? "entries" : Pickers.partLabel(part).toLowerCase())));
        adapter.notifyDataSetChanged();
    }

    private void toggleFav(String id) {
        if (favs.contains(id)) favs.remove(id); else favs.add(id);
        Prefs.sp(this).edit().putStringSet("fav_pests", new HashSet<>(favs)).apply();
        adapter.notifyDataSetChanged();
    }

    static int[] reactionColors(String reaction) {
        String r = reaction == null ? "" : reaction.toLowerCase();
        if (r.contains("highly susceptible") || r.equals("susceptible")) return new int[]{Ui.RED_LIGHT, Ui.RED};
        if (r.contains("resistant") || r.contains("immune")) return new int[]{Ui.GREEN_LIGHT, Ui.GREEN};
        return new int[]{Ui.AMBER_LIGHT, Ui.AMBER};
    }

    class Holder extends RecyclerView.ViewHolder {
        TextView badge, sci, cn, star;
        LinearLayout chips;
        Holder(LinearLayout v) { super(v); }
    }

    class Adapter extends RecyclerView.Adapter<Holder> {
        @Override public int getItemCount() { return items.size(); }

        @Override
        public Holder onCreateViewHolder(ViewGroup parent, int type) {
            LinearLayout card = Ui.h(PestListActivity.this);
            card.setBackground(Ui.round(Ui.WHITE, dp(14)));
            card.setPadding(dp(10), dp(10), dp(10), dp(10));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(4), 0, dp(4));
            card.setLayoutParams(lp);
            Holder h = new Holder(card);
            h.badge = Ui.badge(PestListActivity.this, "🐛", Ui.GREEN_LIGHT, 58);
            card.addView(h.badge);
            LinearLayout mid = Ui.v(PestListActivity.this);
            mid.setPadding(dp(12), 0, dp(6), 0);
            h.sci = Ui.italic(PestListActivity.this, "", 16, Ui.TEXT, true);
            h.cn = Ui.muted(PestListActivity.this, "");
            h.chips = Ui.h(PestListActivity.this);
            mid.addView(h.sci);
            mid.addView(h.cn);
            mid.addView(h.chips);
            card.addView(mid, Ui.weight(1));
            h.star = Ui.text(PestListActivity.this, "☆", 22, Ui.GREEN, false);
            h.star.setPadding(dp(8), dp(8), dp(8), dp(8));
            card.addView(h.star);
            return h;
        }

        @Override
        public void onBindViewHolder(Holder h, int pos) {
            Row r = items.get(pos);
            final long id = r.l("id");
            final boolean open = isOpen(id);
            h.badge.setText(open ? Pickers.catEmoji(r.s("category")) : "🔒");
            h.sci.setText(r.s("scientific_name"));
            h.cn.setText(r.s("cn") + (r.has("zh") ? "  ·  " + r.s("zh") : "") + (r.has("order_name") ? "  ·  " + r.s("order_name") : ""));
            h.chips.removeAllViews();
            h.chips.addView(Ui.chip(PestListActivity.this, Pickers.catLabel(r.s("category")).replaceAll("s$", ""), Ui.GREEN, Ui.WHITE));
            if (!r.has("countries") && r.has("quarantine")) h.chips.addView(Ui.chip(PestListActivity.this, "⚠ Quarantine", Ui.RED_LIGHT, Ui.RED));
            if ("major".equals(r.s("hs"))) h.chips.addView(Ui.chip(PestListActivity.this, "Major", Ui.ORANGE_LIGHT, Ui.ORANGE));
            if (r.has("reaction")) {
                int[] col = reactionColors(r.s("reaction"));
                h.chips.addView(Ui.chip(PestListActivity.this, "🛡 " + Ui.cap(r.s("reaction")), col[0], col[1]));
            } else {
                int tags = 0;
                for (String tag : r.s("tags").split(",")) if (!tag.trim().isEmpty() && tags++ < 2) h.chips.addView(Ui.chip(PestListActivity.this, tag.trim(), Ui.BLUE_LIGHT, Ui.BLUE));
            }
            final String sid = r.s("id");
            h.star.setText(favs.contains(sid) ? "★" : "☆");
            h.star.setOnClickListener(v -> toggleFav(sid));
            h.itemView.setOnClickListener(v -> {
                if (!open) { lockedDialog(r.s("scientific_name")); return; }
                Intent in = new Intent(PestListActivity.this, PestDetailActivity.class);
                in.putExtra("id", id);
                if (cropId != null) in.putExtra("crop_id", cropId.longValue());
                if (varietyId != null) in.putExtra("variety_id", varietyId.longValue());
                startActivity(in);
            });
        }
    }
}

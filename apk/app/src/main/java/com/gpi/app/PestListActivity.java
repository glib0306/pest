package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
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
import com.gpi.app.core.UserData;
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
    /** Presence filter: organisms recorded in the covered countries, and absent ones regulated as quarantine pests. */
    static final String[] REGIONS = {null, "P", "Q"};
    static final String[] REGION_LABELS = {"All", "📍 Recorded present", "⚠ Quarantine threats"};

    private EditText search;
    private android.widget.HorizontalScrollView recent;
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
                : "search".equals(getIntent().getStringExtra("mode")) ? "Search " + (part == null ? "all" : Pickers.partNoun(this, part))
                : part == null ? "Encyclopedia" : Pickers.partLabel(part);      // "Pests, diseases & weeds" did not fit the bar
        setupShell(title, navOf(part));
        favs = new HashSet<>(Prefs.sp(this).getStringSet("fav_pests", new HashSet<>()));
        addAction("★", "Favourites", v -> { favOnly = !favOnly; Ui.toast(this, favOnly ? "Showing favourites" : "Showing all"); reload(); });
        addAction("🎤", "Voice search", v -> voiceSearch());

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
                vc.addView(Ui.muted(this, "Names are shown below. Scan this variety's QR license to open details, detection, prediction and control."));
                vc.addView(Ui.button(this, "📷  Scan QR license", true, v -> open(LicenseActivity.class)));
            }
        }

        search = Ui.search(this, "Search name, host or symptom…");
        top.addView(search);
        recent = new android.widget.HorizontalScrollView(this);
        recent.setHorizontalScrollBarEnabled(false);
        top.addView(recent, Ui.match());

        // tabs: within a part = its categories; without a part = the three parts
        List<String> labels = new ArrayList<>();
        labels.add("All (" + db.num(part == null ? "SELECT COUNT(*) FROM pests" : "SELECT COUNT(*) FROM pests WHERE category IN " + Pickers.catSql(part)) + ")");
        tabCodes.add(null);
        if (part == null) {
            for (int i = 0; i < Pickers.PARTS.length; i++) {
                labels.add(Pickers.PART_EMOJI[i] + " " + Pickers.PART_LABELS[i] + " (" + db.num("SELECT COUNT(*) FROM pests WHERE category IN " + Pickers.catSql(Pickers.PARTS[i])) + ")");
                tabCodes.add("part:" + Pickers.PARTS[i]);
            }
        } else {
            for (String cat : Pickers.catsOf(part)) {
                long n = db.num("SELECT COUNT(*) FROM pests WHERE category=?", cat);
                if (n == 0) continue;
                labels.add(Pickers.catEmoji(cat) + " " + Pickers.catLabel(cat) + " (" + n + ")");
                tabCodes.add(cat);
            }
        }
        top.addView(categoryGrid(labels));

        LinearLayout filters = Ui.h(this);
        filters.setGravity(Gravity.CENTER_VERTICAL);
        if (varietyId == null) {
            cropFilterView = Ui.chip(this, "All hosts ▾", Ui.SURFACE, Ui.TEXT);
            cropFilterView.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
            if (cropId != null) cropFilterView.setText(com.gpi.app.core.I18n.tr(PestListActivity.this, db.str("SELECT name FROM crops WHERE id=?", cropId) + " ▾"));
            cropFilterView.setOnClickListener(v -> Ui.pick(this, "Host", new String[]{"All hosts", "Choose crop, tree or flower…"}, i -> {
                if (i == 0) { cropId = null; cropFilterView.setText(com.gpi.app.core.I18n.tr(PestListActivity.this, "All hosts ▾")); reload(); }
                else Pickers.crop(this, r -> { cropId = r.l("id"); cropFilterView.setText(com.gpi.app.core.I18n.tr(PestListActivity.this, r.s("name") + " ▾")); reload(); });
            }));
            filters.addView(cropFilterView);
        }
        regionView = Ui.chip(this, "Presence: all ▾", Ui.SURFACE, Ui.TEXT);
        regionView.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
        regionView.setOnClickListener(v -> Ui.pick(this, "Presence", REGION_LABELS, i -> { region = i; regionView.setText(com.gpi.app.core.I18n.tr(PestListActivity.this, (i == 0 ? "Presence: all" : REGION_LABELS[i]) + " ▾")); reload(); }));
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
            public void afterTextChanged(Editable s) { reload(); showRecent(); }
        });
        String q0 = getIntent().getStringExtra("query");
        if (q0 != null) search.setText(q0);
        else if ("search".equals(getIntent().getStringExtra("mode"))) search.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        openIds = LicenseManager.openEntryIds(this);
        if (varietyId != null) varietyOpen = LicenseManager.varietyOpen(this, varietyId, part);
        reload();
        showRecent();
    }

    /** Recent searches as chips while the search box is empty (DIC-035). */
    /**
     * Names that start with the typed text (BioGuard DIC-028): scientific names, common names in English and Chinese,
     * and other scientific names; shortest first. Used under the search box while typing.
     */
    public static List<String> suggestions(Db db, String typed, int max) {
        List<String> out = new ArrayList<>();
        String t = typed == null ? "" : typed.trim();
        if (t.length() < 2) return out;
        String like = t.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";   // ! escapes LIKE wildcards
        for (Row r : db.rows("SELECT name FROM (SELECT scientific_name AS name FROM pests WHERE scientific_name LIKE ? ESCAPE '!' "
                + "UNION SELECT name FROM pest_names WHERE name LIKE ? ESCAPE '!' UNION SELECT name FROM pest_synonyms WHERE name LIKE ? ESCAPE '!') "
                + "ORDER BY length(name), name COLLATE NOCASE LIMIT " + (max + 1), like, like, like)) {
            String n = r.s("name");
            if (n != null && !n.equalsIgnoreCase(t) && out.size() < max) out.add(n);
        }
        return out;
    }

    private void showRecent() {
        recent.removeAllViews();
        String typed = search.getText().toString().trim();
        boolean suggest = !typed.isEmpty();
        List<String> hist = suggest ? suggestions(Db.get(this), typed, 5) : UserData.recentSearches(this, 8);
        recent.setVisibility(hist.isEmpty() ? View.GONE : View.VISIBLE);
        if (hist.isEmpty()) return;
        LinearLayout row = Ui.h(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(Ui.text(this, suggest ? "💡" : "🕘", 14, Ui.MUTED, false));
        for (String q : hist) {
            TextView c = Ui.chip(this, q, Ui.SURFACE, Ui.TEXT);
            c.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
            c.setOnClickListener(v -> { search.setText(q); search.setSelection(q.length()); });
            row.addView(c);
        }
        recent.addView(row);
    }

    static final int REQ_VOICE = 41;

    /** Voice search with the phone's speech recogniser, asked to stay offline (DIC-031, OFF-008). */
    private void voiceSearch() {
        Intent in = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, com.gpi.app.core.I18n.zh(this) ? "zh-CN" : "en-US");
        in.putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        in.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, com.gpi.app.core.I18n.tr(this, "Say a pest, disease, weed or crop name"));
        try { startActivityForResult(in, REQ_VOICE); }
        catch (android.content.ActivityNotFoundException e) { Ui.toast(this, "No speech recogniser on this phone. Install one, with its offline language pack, to search by voice."); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_VOICE || res != RESULT_OK || data == null) return;
        java.util.ArrayList<String> said = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
        if (said == null || said.isEmpty()) return;
        String q = said.get(0).trim();
        search.setText(q);
        search.setSelection(q.length());
    }

    private boolean isOpen(long id) {
        if (varietyId != null) return varietyOpen;
        return openIds == null || openIds.contains(id);
    }

    /** Rows shown at most; the total is counted separately (BioGuard NFR-006: 100,000 entries, GPI-DOC-05 TS-SCALE). */
    public static final int LIMIT = 500;

    /** The encyclopedia list query: its rows (at most LIMIT) and the count of all matches. */
    public static final class ListQuery {
        public String sql, countSql;
        public Object[] args, countArgs;
    }

    /**
     * Builds the list query. q: search text or empty; cropId, varietyId, part, tab: the filters of the screen;
     * region: "Q" (quarantine only), "P" (present) or anything else for all; onlyIds: favourites only, or null.
     * Also used by the scale test, so it measures the app's own query.
     */
    public static ListQuery listQuery(String q, Long cropId, Long varietyId, String part, String tab, String region, java.util.Set<String> onlyIds) {
        String fts = Db.ftsQuery(q);
        List<Object> sel = new ArrayList<>(), from = new ArrayList<>();
        StringBuilder cols = new StringBuilder("SELECT DISTINCT p.id, p.code, p.scientific_name, p.category, p.tags, p.order_name, p.countries, p.quarantine, " +
                "(SELECT name FROM pest_names n WHERE n.pest_id=p.id AND n.is_primary=1 AND n.language='en') cn, " +
                "(SELECT name FROM pest_names n WHERE n.pest_id=p.id AND n.is_primary=1 AND n.language='zh') zh");
        if (cropId != null) { cols.append(", (SELECT host_status FROM pest_hosts x WHERE x.pest_id=p.id AND x.crop_id=? LIMIT 1) hs"); sel.add(cropId); }
        if (varietyId != null) { cols.append(", (SELECT reaction FROM variety_reactions r WHERE r.pest_id=p.id AND r.variety_id=? LIMIT 1) reaction"); sel.add(varietyId); }
        StringBuilder body = new StringBuilder(" FROM pests p ");
        if (cropId != null) { body.append("JOIN pest_hosts h ON h.pest_id=p.id AND h.crop_id=? "); from.add(cropId); }
        body.append("WHERE 1=1 ");
        if (fts != null) {
            // FTS4 tokenises Chinese text as whole words, so names are also matched as substrings
            body.append("AND (p.id IN (SELECT docid FROM pest_fts WHERE pest_fts MATCH ?) OR p.id IN (SELECT pest_id FROM pest_names WHERE name LIKE ?) OR p.id IN (SELECT pest_id FROM pest_synonyms WHERE name LIKE ?)) ");
            from.add(fts);
            from.add("%" + q + "%");
            from.add("%" + q + "%");
        }
        if (part != null) body.append("AND p.category IN ").append(Pickers.catSql(part)).append(' ');
        if (tab != null) {
            if (tab.startsWith("part:")) body.append("AND p.category IN ").append(Pickers.catSql(tab.substring(5))).append(' ');
            else { body.append("AND p.category=? "); from.add(tab); }
        }
        if ("Q".equals(region)) body.append("AND IFNULL(p.countries,'')='' AND IFNULL(p.quarantine,'')<>'' ");
        else if ("P".equals(region)) body.append("AND IFNULL(p.countries,'')<>'' ");
        if (onlyIds != null) {
            StringBuilder ids = new StringBuilder();
            for (String id : onlyIds) {
                try { long v = Long.parseLong(id); ids.append(ids.length() > 0 ? "," : "").append(v); } catch (NumberFormatException ignored) { /* not an id */ }
            }
            body.append("AND p.id IN (").append(ids.length() > 0 ? ids : "-1").append(") ");
        }
        ListQuery lq = new ListQuery();
        // 'Candidatus ...' names sort under C
        lq.sql = cols + body.toString() + "ORDER BY " + (cropId != null ? "hs='major' DESC, " : "")
                + "LTRIM(p.scientific_name, '''') COLLATE NOCASE LIMIT " + LIMIT;
        List<Object> all = new ArrayList<>(sel);
        all.addAll(from);
        lq.args = all.toArray();
        lq.countSql = "SELECT COUNT(DISTINCT p.id)" + body;
        lq.countArgs = from.toArray();
        return lq;
    }

    private void reload() {
        if (adapter == null) return;
        String q = search.getText().toString().trim();
        ListQuery lq = listQuery(q, cropId, varietyId, part, tab, REGIONS[region], favOnly ? favs : null);
        Db db = Db.get(this);
        items.clear();
        items.addAll(db.rows(lq.sql, lq.args));
        long total = items.size() < LIMIT ? items.size() : db.num(lq.countSql, lq.countArgs);
        // "1 entry", "2 entries", "1 weed", "99 weeds": the word is chosen and translated on its own
        String noun = total == 1 ? Pickers.partWord(part)
                : part == null ? "entries" : Pickers.partLabel(part).toLowerCase(java.util.Locale.ROOT);
        String count = total + " " + com.gpi.app.core.I18n.tr(PestListActivity.this, noun);
        if (total > items.size()) count += com.gpi.app.core.I18n.tr(PestListActivity.this, " · the first 500 are shown; type more to narrow the search");
        countView.setText(count);
        adapter.notifyDataSetChanged();
    }

    private void toggleFav(String id) {
        if (favs.contains(id)) favs.remove(id); else favs.add(id);
        Prefs.sp(this).edit().putStringSet("fav_pests", new HashSet<>(favs)).apply();
        adapter.notifyDataSetChanged();
    }

    static int[] reactionColors(String reaction) {
        String r = reaction == null ? "" : reaction.toLowerCase(java.util.Locale.ROOT);
        if (r.contains("highly susceptible") || r.equals("susceptible")) return new int[]{Ui.RED_LIGHT, Ui.RED};
        if (r.contains("resistant") || r.contains("immune")) return new int[]{Ui.GREEN_LIGHT, Ui.GREEN};
        return new int[]{Ui.AMBER_LIGHT, Ui.AMBER};
    }

    /** Category tiles, four per row: icon or emoji, name and count; the selected one is green. */
    private View categoryGrid(List<String> labels) {
        String[][] items = new String[labels.size()][];
        int[] colors = new int[labels.size()];
        for (int i = 0; i < labels.size(); i++) {
            String code = tabCodes.get(i), label = labels.get(i);
            int sp = label.indexOf(' ');
            boolean hasEmoji = i > 0 && sp > 0;
            String name = hasEmoji ? label.substring(sp + 1) : label, count = "";
            int br = name.lastIndexOf(" (");
            if (br > 0) { count = name.substring(br + 2, name.length() - 1); name = name.substring(0, br); }
            items[i] = new String[]{i == 0 ? "🔍" : hasEmoji ? label.substring(0, sp) : "🐛", i == 0 ? "All" : name, count};
            colors[i] = code == null ? Ui.GREEN : code.startsWith("part:") ? Ui.partColor(code.substring(5)) : Ui.partColor(Pickers.partOf(code));
        }
        return Ui.tileGrid(this, items, colors, 4, 0, i -> { tab = tabCodes.get(i); reload(); });
    }

    class Holder extends RecyclerView.ViewHolder {
        android.widget.FrameLayout thumb;
        TextView sci, cn, star;
        android.view.ViewGroup chips;
        Holder(LinearLayout v) { super(v); }
    }

    class Adapter extends RecyclerView.Adapter<Holder> {
        @Override public int getItemCount() { return items.size(); }

        @Override
        public Holder onCreateViewHolder(ViewGroup parent, int type) {
            LinearLayout card = Ui.h(PestListActivity.this);
            card.setBackground(Ui.round(Ui.SURFACE, dp(16)));
            card.setElevation(dp(0.8f));
            card.setPadding(dp(10), dp(10), dp(6), dp(10));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(4), 0, dp(4));
            card.setLayoutParams(lp);
            Holder h = new Holder(card);
            h.thumb = new android.widget.FrameLayout(PestListActivity.this);
            card.addView(h.thumb, Ui.lp(dp(72), dp(72)));
            LinearLayout mid = Ui.v(PestListActivity.this);
            mid.setPadding(dp(12), 0, dp(6), 0);
            h.sci = Ui.italic(PestListActivity.this, "", 16, Ui.TEXT, true);
            h.cn = Ui.muted(PestListActivity.this, "");
            h.chips = new com.gpi.app.widget.FlowRow(PestListActivity.this);   // tags wrap instead of being cut off
            mid.addView(h.sci);
            mid.addView(h.cn);
            mid.addView(h.chips);
            card.addView(mid, Ui.weight(1));
            h.star = Ui.text(PestListActivity.this, "☆", 20, Ui.GREEN, false);
            h.star.setPadding(dp(8), dp(8), dp(8), dp(8));
            card.addView(h.star);
            return h;
        }

        @Override
        public void onBindViewHolder(Holder h, int pos) {
            Row r = items.get(pos);
            final long id = r.l("id");
            final boolean open = isOpen(id);
            h.thumb.removeAllViews();
            View th = com.gpi.app.media.PhotoViews.thumb(PestListActivity.this, open ? com.gpi.app.data.MediaRepo.pest(PestListActivity.this, r.s("code")) : null,
                    open ? Pickers.catEmoji(r.s("category")) : "🔒", 72);
            h.thumb.addView(th);
            h.sci.setText(r.s("scientific_name"));
            String names = r.s("cn") + (r.has("zh") ? "  ·  " + r.s("zh") : "") + (r.has("order_name") ? "  ·  " + r.s("order_name") : "");
            h.cn.setText(names);   // names from the reference data, shown as they are
            h.chips.removeAllViews();
            h.chips.addView(Ui.chip(PestListActivity.this, Pickers.catSingular(PestListActivity.this, r.s("category")), Ui.FILL, Ui.WHITE));
            if (!r.has("countries") && r.has("quarantine")) h.chips.addView(Ui.chip(PestListActivity.this, "⚠ Quarantine", Ui.RED_LIGHT, Ui.RED));
            if ("major".equals(r.s("hs"))) h.chips.addView(Ui.chip(PestListActivity.this, "Major", Ui.ORANGE_LIGHT, Ui.ORANGE));
            if (r.has("reaction")) {
                int[] col = reactionColors(r.s("reaction"));
                h.chips.addView(Ui.chip(PestListActivity.this, "🛡 " + Ui.cap(r.s("reaction")), col[0], col[1]));
            } else {
                int tags = 0;
                for (String tag : r.s("tags").split(",")) if (!tag.trim().isEmpty() && tags++ < 1) h.chips.addView(Ui.chip(PestListActivity.this, tag.trim(), Ui.BLUE_LIGHT, Ui.BLUE));
            }
            final String sid = r.s("id");
            h.star.setText(com.gpi.app.core.Icons.apply(PestListActivity.this, favs.contains(sid) ? "★" : "☆", Ui.GREEN, 20));
            h.star.setOnClickListener(v -> toggleFav(sid));
            h.itemView.setOnClickListener(v -> {
                if (!open) { lockedDialog(r.s("scientific_name")); return; }
                UserData.recordSearch(PestListActivity.this, search.getText().toString());
                Intent in = new Intent(PestListActivity.this, PestDetailActivity.class);
                in.putExtra("id", id);
                if (cropId != null) in.putExtra("crop_id", cropId.longValue());
                if (varietyId != null) in.putExtra("variety_id", varietyId.longValue());
                startActivity(in);
            });
        }
    }
}

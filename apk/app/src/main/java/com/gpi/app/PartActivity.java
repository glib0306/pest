package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;

import java.util.List;
import java.util.Set;

/**
 * One of the three main parts of GPI (Pests, Diseases, Weeds).
 * Browse: host category (field crops, vegetables, fruits, trees, flowers, sericulture) → crop → variety → entries.
 * The four actions Search, Detect, Predict and Control are available from the top of every part.
 */
public abstract class PartActivity extends BaseActivity {
    protected abstract String part();

    private int catIdx = 0;
    private EditText search;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        final String part = part();
        setupShell(Pickers.partLabel(part), navOf(part));
        Db db = Db.get(this);
        String in = Pickers.catSql(part);

        LinearLayout root = Ui.v(this);
        root.setPadding(dp(10), dp(8), dp(10), 0);

        // header: counts and the four actions
        LinearLayout head = Ui.card(this, root);
        LinearLayout hr = Ui.h(this);
        hr.setGravity(Gravity.CENTER_VERTICAL);
        hr.addView(Ui.badge(this, Pickers.partEmoji(part), Ui.GREEN_LIGHT, 52));
        LinearLayout ht = Ui.v(this);
        ht.setPadding(dp(12), 0, 0, 0);
        long n = db.num("SELECT COUNT(*) FROM pests WHERE category IN " + in);
        ht.addView(Ui.text(this, n + " " + Pickers.partLabel(part).toLowerCase() + " · Northeast Asia", 17, Ui.TEXT, true));
        ht.addView(Ui.muted(this, "Choose a host, then a variety. Each variety is unlocked with its QR licence."));
        hr.addView(ht, Ui.weight(1));
        head.addView(hr);
        LinearLayout acts = Ui.h(this);
        acts.addView(action("🔍", "Search", v -> {
            Intent i = new Intent(this, PestListActivity.class);
            i.putExtra("part", part);
            i.putExtra("mode", "search");
            startActivity(i);
        }), Ui.weight(1));
        acts.addView(action("📷", "Detect", v -> {
            Intent i = new Intent(this, IdentifyActivity.class);
            i.putExtra("part", part);
            startActivity(i);
        }), Ui.weight(1));
        acts.addView(action("📈", "Predict", v -> {
            Intent i = new Intent(this, PredictionActivity.class);
            i.putExtra("part", part);
            startActivity(i);
        }), Ui.weight(1));
        acts.addView(action("🧪", "Control", v -> {
            Intent i = new Intent(this, ControlActivity.class);
            i.putExtra("part", part);
            startActivity(i);
        }), Ui.weight(1));
        head.addView(acts);

        search = Ui.search(this, "Find a crop, tree, flower or variety…");
        root.addView(search);

        String[] labels = new String[Pickers.CROP_CATS.length];
        for (int i = 0; i < labels.length; i++) {
            long c = db.num("SELECT COUNT(DISTINCT h.pest_id) FROM pest_hosts h JOIN pests p ON p.id=h.pest_id JOIN crops c ON c.id=h.crop_id " +
                    "WHERE c.category=? AND p.category IN " + in, Pickers.CROP_CATS[i]);
            labels[i] = Pickers.CROP_CAT_EMOJI[i] + " " + Pickers.CROP_CAT_LABELS[i] + " (" + c + ")";
        }
        root.addView(Ui.tabs(this, labels, 0, i -> { catIdx = i; reload(); }));

        ScrollView sv = new ScrollView(this);
        list = Ui.v(this);
        list.setPadding(0, 0, 0, dp(12));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        content.addView(root);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable s) { reload(); }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();   // licence state may have changed
    }

    private LinearLayout action(String emoji, String label, android.view.View.OnClickListener l) {
        LinearLayout t = Ui.v(this);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(8), 0, dp(4));
        TextView e = Ui.text(this, emoji, 22, Ui.TEXT, false);
        e.setGravity(Gravity.CENTER);
        t.addView(e);
        TextView n = Ui.text(this, label, 12.5f, Ui.GREEN, true);
        n.setGravity(Gravity.CENTER);
        t.addView(n);
        t.setBackgroundResource(Ui.selectable(this));
        t.setOnClickListener(l);
        return t;
    }

    private void reload() {
        if (list == null) return;
        list.removeAllViews();
        final String part = part();
        Db db = Db.get(this);
        String q = search.getText().toString().trim();
        String sql = "SELECT c.*, (SELECT COUNT(*) FROM varieties v WHERE v.crop_id=c.id) nv, " +
                "(SELECT COUNT(DISTINCT h.pest_id) FROM pest_hosts h JOIN pests p ON p.id=h.pest_id WHERE h.crop_id=c.id AND p.category IN " + Pickers.catSql(part) + ") ne " +
                "FROM crops c WHERE ";
        List<Row> rows;
        if (q.isEmpty()) rows = db.rows(sql + "c.category=? ORDER BY ne=0, c.name", Pickers.CROP_CATS[catIdx]);
        else {
            String like = "%" + q + "%";
            rows = db.rows(sql + "(c.name LIKE ? OR c.scientific_name LIKE ? OR c.name_zh LIKE ? OR c.id IN (SELECT crop_id FROM varieties WHERE name LIKE ?)) ORDER BY c.name", like, like, like, like);
        }
        Set<Long> licensed = LicenseManager.licensedCropIds(this, part);
        LinearLayout card = Ui.card(this, list);
        card.addView(Ui.text(this, (q.isEmpty() ? Pickers.CROP_CAT_LABELS[catIdx] : "Search results") + " (" + rows.size() + ")", 16, Ui.TEXT, true));
        String word = Pickers.partLabel(part).toLowerCase();
        for (Row r : rows) {
            final long id = r.l("id");
            long ne = r.l("ne");
            String sub = (ne == 0 ? "No " + word + " recorded yet" : ne + " " + word) + "  ·  " + r.l("nv") + " varieties";
            String right = licensed.contains(id) ? "✓ ›" : "🔒 ›";
            card.addView(Ui.row(this, r.s("emoji"), r.s("name") + (r.has("name_zh") ? " · " + r.s("name_zh") : ""), sub, right, v -> {
                Intent in = new Intent(this, VarietyActivity.class);
                in.putExtra("crop_id", id);
                in.putExtra("part", part);
                startActivity(in);
            }));
        }
        if (rows.isEmpty()) card.addView(Ui.muted(this, "No match."));
        if (BuildConfig.DEV_UNLOCK) card.addView(Ui.muted(this, "Development build: all varieties are open. 🔒 marks varieties that need a licence in the release build."));
    }
}

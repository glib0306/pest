package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

/** Crop & variety management (SRS 7). */
public class CropListActivity extends BaseActivity {
    private int catIdx = 0;
    private EditText search;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Varieties", NAV_CROPS);
        LinearLayout root = Ui.v(this);
        root.setPadding(dp(10), dp(8), dp(10), 0);
        search = Ui.search(this, "Search crop, tree, flower or variety (e.g. rice, IR64, rose)");
        root.addView(search);
        Db db = Db.get(this);
        String[] labels = new String[Pickers.CROP_CATS.length];
        String[] em = Pickers.CROP_CAT_EMOJI;
        for (int i = 0; i < labels.length; i++)
            labels[i] = em[i] + " " + Pickers.CROP_CAT_LABELS[i] + " (" + db.num("SELECT COUNT(*) FROM crops WHERE category=?", Pickers.CROP_CATS[i]) + ")";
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
        reload();
    }

    private void reload() {
        list.removeAllViews();
        String q = search.getText().toString().trim();
        Db db = Db.get(this);
        String sql = "SELECT c.*, (SELECT COUNT(*) FROM varieties v WHERE v.crop_id=c.id) nv, " +
                "(SELECT COUNT(*) FROM pest_hosts h JOIN pests p ON p.id=h.pest_id WHERE h.crop_id=c.id AND p.category IN " + Pickers.catSql(Pickers.PEST) + ") np, " +
                "(SELECT COUNT(*) FROM pest_hosts h JOIN pests p ON p.id=h.pest_id WHERE h.crop_id=c.id AND p.category IN " + Pickers.catSql(Pickers.DISEASE) + ") nd, " +
                "(SELECT COUNT(*) FROM pest_hosts h JOIN pests p ON p.id=h.pest_id WHERE h.crop_id=c.id AND p.category IN " + Pickers.catSql(Pickers.WEED) + ") nw FROM crops c WHERE ";
        java.util.List<Row> rows;
        if (q.isEmpty()) rows = db.rows(sql + "c.category=? ORDER BY c.name", Pickers.CROP_CATS[catIdx]);
        else {
            String like = "%" + q + "%";
            rows = db.rows(sql + "(c.name LIKE ? OR c.scientific_name LIKE ? OR c.name_zh LIKE ? OR c.id IN (SELECT crop_id FROM varieties WHERE name LIKE ?)) ORDER BY c.name", like, like, like, like);
        }
        LinearLayout card = Ui.card(this, list);
        card.addView(Ui.text(this, (q.isEmpty() ? Pickers.CROP_CAT_LABELS[catIdx] : "Search results") + " (" + rows.size() + ")", 16, Ui.TEXT, true));
        for (Row r : rows) {
            final long id = r.l("id");
            LinearLayout row = Ui.row(this, r.s("emoji"), r.s("name") + (r.has("name_zh") ? " · " + r.s("name_zh") : ""), "🐛 " + r.l("np") + "  🍄 " + r.l("nd") + "  🌿 " + r.l("nw"), r.l("nv") + " varieties ›", v -> {
                Intent in = new Intent(this, CropDetailActivity.class);
                in.putExtra("id", id);
                startActivity(in);
            });
            card.addView(row);
        }
        if (rows.isEmpty()) card.addView(Ui.muted(this, "No match."));
    }
}

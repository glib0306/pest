package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.data.CropRepo;
import com.gpi.app.media.PhotoViews;

/** Crop & variety management (SRS 7). */
public class CropListActivity extends BaseActivity {
    private int catIdx = 0;
    private EditText search;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Crops & Varieties", NAV_CROPS);
        LinearLayout root = Ui.v(this);
        root.setPadding(dp(10), dp(8), dp(10), 0);
        search = Ui.search(this, "Search crop or variety (e.g. rice, IR64)");
        root.addView(search);
        String[][] cats = new String[Pickers.CROP_CATS.length][];
        int[] colors = new int[cats.length];
        for (int i = 0; i < cats.length; i++) {
            cats[i] = new String[]{Pickers.CROP_CAT_EMOJI[i], Pickers.CROP_CAT_LABELS[i], String.valueOf(CropRepo.countInCategory(this, Pickers.CROP_CATS[i]))};
            colors[i] = Ui.GREEN;
        }
        root.addView(Ui.tileGrid(this, cats, colors, 3, 0, i -> { catIdx = i; reload(); }));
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

    /** "Coffea arabica (also C. canephora)" -> "Coffea arabica". */
    private static String shortSci(String s) {
        int i = s.indexOf(" (");
        return i > 0 ? s.substring(0, i) : s;
    }

    private void reload() {
        list.removeAllViews();
        String q = search.getText().toString().trim();
        java.util.List<Row> rows = q.isEmpty() ? CropRepo.byCategory(this, Pickers.CROP_CATS[catIdx]) : CropRepo.search(this, q);
        list.addView(Ui.sectionHeader(this, (q.isEmpty() ? Pickers.CROP_CAT_LABELS[catIdx] : "Search results") + " (" + rows.size() + ")", null, null));
        LinearLayout card = Ui.card(this, list);
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            final long id = r.l("id");
            LinearLayout row = Ui.h(this);
            row.setPadding(0, dp(8), 0, dp(8));
            row.addView(PhotoViews.thumb(this, CropRepo.photo(this, r), r.s("emoji"), 64));
            LinearLayout mid = Ui.v(this);
            mid.setPadding(dp(12), 0, dp(6), 0);
            mid.addView(Ui.text(this, r.s("name") + (r.has("name_zh") ? " · " + r.s("name_zh") : ""), 16, Ui.TEXT, true));
            if (r.has("scientific_name")) mid.addView(Ui.italic(this, "(" + shortSci(r.s("scientific_name")) + ")", 13, Ui.MUTED, false));
            // one stats line: varieties first (what the tap opens), then pest / disease / weed counts
            mid.addView(Ui.muted(this, r.l("nv") + (r.l("nv") == 1 ? " variety" : " varieties") + "  ·  🐛 " + r.l("np") + "  🍄 " + r.l("nd") + "  🌿 " + r.l("nw")));
            row.addView(mid, Ui.weight(1));
            row.addView(com.gpi.app.core.Icons.view(this, com.gpi.app.R.drawable.mi_chevron_right, Ui.GREEN, 22));
            row.setBackgroundResource(Ui.selectable(this));
            row.setOnClickListener(v -> {
                Intent in = new Intent(this, CropDetailActivity.class);
                in.putExtra("id", id);
                startActivity(in);
            });
            if (i > 0) card.addView(Ui.divider(this));
            card.addView(row);
        }
        if (rows.isEmpty()) card.addView(Ui.muted(this, "No match."));
    }
}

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
        setupShell("Varieties", NAV_CROPS);
        LinearLayout root = Ui.v(this);
        root.setPadding(dp(10), dp(8), dp(10), 0);
        search = Ui.search(this, "Search crop, tree, flower or variety (e.g. rice, IR64, rose)");
        root.addView(search);
        String[] labels = new String[Pickers.CROP_CATS.length];
        String[] em = Pickers.CROP_CAT_EMOJI;
        for (int i = 0; i < labels.length; i++)
            labels[i] = em[i] + " " + Pickers.CROP_CAT_LABELS[i] + " (" + CropRepo.countInCategory(this, Pickers.CROP_CATS[i]) + ")";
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
        java.util.List<Row> rows = q.isEmpty() ? CropRepo.byCategory(this, Pickers.CROP_CATS[catIdx]) : CropRepo.search(this, q);
        LinearLayout card = Ui.card(this, list);
        card.addView(Ui.text(this, (q.isEmpty() ? Pickers.CROP_CAT_LABELS[catIdx] : "Search results") + " (" + rows.size() + ")", 16, Ui.TEXT, true));
        for (Row r : rows) {
            final long id = r.l("id");
            LinearLayout row = Ui.rowWith(this, PhotoViews.thumb(this, CropRepo.photo(this, r), r.s("emoji"), 52), r.s("name") + (r.has("name_zh") ? " · " + r.s("name_zh") : ""), "🐛 " + r.l("np") + "  🍄 " + r.l("nd") + "  🌿 " + r.l("nw"), r.l("nv") + " varieties ›", v -> {
                Intent in = new Intent(this, CropDetailActivity.class);
                in.putExtra("id", id);
                startActivity(in);
            });
            card.addView(row);
        }
        if (rows.isEmpty()) card.addView(Ui.muted(this, "No match."));
    }
}

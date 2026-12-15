package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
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

/** Varieties of one crop within a part. Each variety is unlocked by its own QR license. */
public class VarietyActivity extends BaseActivity {
    private long cropId;
    private String part;
    private Row crop;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        cropId = getIntent().getLongExtra("crop_id", 0);
        part = getIntent().getStringExtra("part");
        crop = CropRepo.get(this, cropId);
        if (crop == null) { finish(); return; }
        setupShell(crop.s("name") + " · " + com.gpi.app.core.I18n.tr(this, Pickers.partLabel(part)), navOf(part));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (crop != null) render();
    }

    private void render() {
        LinearLayout body = scrollBody();
        Db db = Db.get(this);
        String in = part == null ? null : Pickers.catSql(part);

        ReferencePhoto photo = CropRepo.photo(this, crop);
        if (photo != null) body.addView(PhotoViews.banner(this, photo, 170));
        LinearLayout head = Ui.card(this, body);
        LinearLayout hr = Ui.h(this);
        hr.setGravity(Gravity.CENTER_VERTICAL);
        if (photo == null) hr.addView(Ui.badge(this, crop.s("emoji"), Ui.GREEN_LIGHT, 56));
        LinearLayout ht = Ui.v(this);
        ht.setPadding(photo == null ? dp(12) : 0, 0, 0, 0);
        ht.addView(Ui.text(this, crop.s("name") + (crop.has("name_zh") ? " · " + crop.s("name_zh") : ""), 20, Ui.TEXT, true));
        ht.addView(Ui.italic(this, crop.s("scientific_name"), 13.5f, Ui.MUTED, false));
        android.view.ViewGroup chips = new com.gpi.app.widget.FlowRow(this);   // chips wrap onto a new line
        chips.addView(Ui.chip(this, Pickers.cropCatLabel(crop.s("category")), Ui.FILL, Ui.WHITE));
        long ne = db.num("SELECT COUNT(DISTINCT h.pest_id) FROM pest_hosts h JOIN pests p ON p.id=h.pest_id WHERE h.crop_id=?" + (in == null ? "" : " AND p.category IN " + in), cropId);
        chips.addView(Ui.chip(this, Pickers.partEmoji(part) + " " + ne + " " + Pickers.partNoun(this, part), Ui.GREEN_LIGHT, Ui.GREEN));
        ht.addView(chips);
        hr.addView(ht, Ui.weight(1));
        TextView info = Ui.text(this, "ℹ️", 22, Ui.TEXT, false);
        info.setPadding(dp(8), dp(8), dp(8), dp(8));
        info.setOnClickListener(v -> { Intent i = new Intent(this, CropDetailActivity.class); i.putExtra("id", cropId); startActivity(i); });
        hr.addView(info);
        head.addView(hr);

        body.addView(Ui.section(this, "Choose your variety"));
        LinearLayout list = Ui.card(this, body);
        list.addView(Ui.muted(this, "Information is organised by variety: resistance, risk and control advice depend on it. A variety opens after its GPI QR license is scanned."));
        int count = 0;
        java.util.Set<Long> licensedIds = LicenseManager.licensedVarietyIds(this, part);
        for (Row v : VarietyRepo.ofCrop(this, cropId, part)) {
            count++;
            final long vid = v.l("id");
            boolean lic = licensedIds.contains(vid);
            long nr = v.l("nr");
            list.addView(Ui.divider(this));
            LinearLayout r = Ui.h(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(6), 0, dp(6));
            r.addView(PhotoViews.thumb(this, VarietyRepo.photo(this, v, crop), crop.s("emoji"), 56));
            LinearLayout mid = Ui.v(this);
            mid.setPadding(dp(12), 0, dp(6), 0);
            mid.addView(Ui.text(this, v.s("name"), 16, Ui.TEXT, true));
            mid.addView(Ui.muted(this, v.s("origin") + (v.has("notes") ? " · " + v.s("notes") : "")));
            // status first in the wrapping chip row, so the text keeps the full width
            android.view.ViewGroup ch = new com.gpi.app.widget.FlowRow(this);
            ch.addView(Ui.chip(this, lic ? "✓ Licensed" : BuildConfig.DEV_UNLOCK ? "🔓 Dev" : "🔒 Locked",
                    lic ? Ui.GREEN_LIGHT : BuildConfig.DEV_UNLOCK ? Ui.AMBER_LIGHT : Ui.GREY_LIGHT, lic ? Ui.GREEN : BuildConfig.DEV_UNLOCK ? Ui.AMBER : Ui.MUTED));
            ch.addView(Ui.chip(this, v.s("variety_type"), Ui.BLUE_LIGHT, Ui.BLUE));
            if (nr > 0) ch.addView(Ui.chip(this, "🛡 " + nr + " resistance record" + (nr == 1 || com.gpi.app.core.I18n.zh(this) ? "" : "s"), Ui.GREEN_LIGHT, Ui.GREEN));
            mid.addView(ch);
            String price = VarietyRepo.price(v);
            if (price != null && !lic) mid.addView(Ui.text(this, "💲 License: " + price, 13, Ui.ORANGE, true));
            r.addView(mid, Ui.weight(1));
            r.addView(com.gpi.app.core.Icons.view(this, com.gpi.app.R.drawable.mi_chevron_right, Ui.GREEN, 22));
            r.setBackgroundResource(Ui.selectable(this));
            r.setOnClickListener(x -> {
                Intent i = new Intent(this, PestListActivity.class);
                i.putExtra("part", part);
                i.putExtra("crop_id", cropId);
                i.putExtra("variety_id", vid);
                startActivity(i);
            });
            list.addView(r);
        }
        if (count == 0) list.addView(Ui.body(this, "No varieties are recorded for this crop yet. Add a local variety from the crop page (ℹ️)."));

        LinearLayout help = Ui.card(this, body);
        help.addView(Ui.text(this, "How licenses work", 15, Ui.TEXT, true));
        help.addView(Ui.muted(this, "• Names of " + Pickers.partNoun(this, part) + " are always visible.\n• Details, detection results, predictions and control plans open for licensed varieties.\n• A license can cover one variety, several varieties, a whole crop or category, and Pests, Diseases and/or Weeds."));
        help.addView(Ui.button(this, "📷  Scan QR license", false, v -> open(LicenseActivity.class)));
    }
}

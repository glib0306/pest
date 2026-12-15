package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.gpi.app.ai.ImageTools;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

import java.util.List;

/** Local inference / identification history (SRS 4.10 item 9). */
public class InferenceHistoryActivity extends BaseActivity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Identification history", NAV_NONE);
        render();
    }

    private void render() {
        LinearLayout body = scrollBody();
        List<Row> rows = Db.get(this).rows("SELECT * FROM ai_inference_history ORDER BY created_at DESC LIMIT 200");
        if (rows.isEmpty()) Ui.card(this, body).addView(Ui.muted(this, "No identifications yet. Every photo you analyse in Detect is kept here."));
        else body.addView(Ui.muted(this, "Every analysed photo is kept here. Tap an entry to open it again or delete it."));
        for (Row r : rows) {
            LinearLayout c = Ui.card(this, body);
            LinearLayout h = Ui.h(this);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(ImageTools.load(r.s("image_path"), 200));
            h.addView(iv, Ui.lp(dp(72), dp(72)));
            LinearLayout m = Ui.v(this);
            m.setPadding(dp(12), 0, 0, 0);
            m.addView(r.has("result_name") ? Ui.italic(this, r.s("result_name"), 16, Ui.TEXT, true) : Ui.text(this, "Nothing identified", 16, Ui.TEXT, true));
            if ("not confirmed".equals(r.s("method"))) m.addView(Ui.chip(this, "Top candidate · not confirmed", Ui.AMBER_LIGHT, Ui.AMBER));
            m.addView(Ui.muted(this, Ui.time(r.l("created_at")) + (r.has("result_pest_id") ? " · " + com.gpi.app.core.I18n.tr(this, "chosen by you") : "")
                    + (r.has("confidence") ? String.format(java.util.Locale.US, " · AI %.0f%%", r.d("confidence") * 100) : "")));
            if (r.has("model_version")) m.addView(Ui.muted(this, "Model " + r.s("model_version")));
            if (r.has("screening_id")) m.addView(Ui.chip(this, "Linked to screening #" + r.s("screening_id"), Ui.GREEN_LIGHT, Ui.GREEN));
            h.addView(m, Ui.weight(1));
            c.addView(h);
            final long id = r.l("id");
            final Runnable delete = () -> Ui.confirm(this, "Delete this identification?", "The photo stays on the phone; only this history entry is removed.", () -> {
                Db.get(this).exec("DELETE FROM ai_inference_history WHERE id=?", id);
                Db.get(this).audit("detect.delete", String.valueOf(id));
                render();
            });
            c.setOnLongClickListener(v -> { delete.run(); return true; });
            // a tap offers what can be done with the entry: the organism it led to, the same photo again, or delete
            final Long pestId = r.has("result_pest_id") ? r.l("result_pest_id") : null;
            final String img = r.s("image_path");
            final boolean hasImg = img != null && !img.isEmpty() && new java.io.File(img).exists();
            c.setForeground(getDrawable(Ui.selectable(this)));
            c.setOnClickListener(v -> {
                java.util.List<String> acts = new java.util.ArrayList<>();
                if (pestId != null) acts.add("Open the identified organism");
                if (hasImg) acts.add("Analyse this photo again");
                acts.add("Delete");
                String[] items = acts.toArray(new String[0]);
                Ui.pick(this, r.has("result_name") ? r.s("result_name") : "Nothing identified", items, i -> {
                    if (items[i].startsWith("Open")) { Intent in = new Intent(this, PestDetailActivity.class); in.putExtra("id", pestId.longValue()); startActivity(in); }
                    else if (items[i].startsWith("Analyse")) { Intent in = new Intent(this, IdentifyActivity.class); in.putExtra("path", img); startActivity(in); }
                    else delete.run();
                });
            });
        }
    }
}

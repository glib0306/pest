package com.gpi.app;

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
        LinearLayout body = scrollBody();
        List<Row> rows = Db.get(this).rows("SELECT * FROM ai_inference_history ORDER BY created_at DESC LIMIT 200");
        if (rows.isEmpty()) Ui.card(this, body).addView(Ui.muted(this, "No identifications saved yet."));
        for (Row r : rows) {
            LinearLayout c = Ui.card(this, body);
            LinearLayout h = Ui.h(this);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(ImageTools.load(r.s("image_path"), 200));
            h.addView(iv, Ui.lp(dp(72), dp(72)));
            LinearLayout m = Ui.v(this);
            m.setPadding(dp(12), 0, 0, 0);
            m.addView(Ui.italic(this, r.has("result_name") ? r.s("result_name") : "Not identified", 16, Ui.TEXT, true));
            m.addView(Ui.muted(this, Ui.time(r.l("created_at")) + " · " + r.s("method") + (r.has("confidence") ? String.format(" · %.1f%%", r.d("confidence") * 100) : "")));
            if (r.has("model_version")) m.addView(Ui.muted(this, "Model " + r.s("model_version")));
            if (r.has("screening_id")) m.addView(Ui.chip(this, "Linked to screening #" + r.s("screening_id"), Ui.GREEN_LIGHT, Ui.GREEN));
            h.addView(m, Ui.weight(1));
            c.addView(h);
        }
    }
}

package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

import java.util.List;

/** Saved screening records, newest first; due follow-ups are highlighted. */
public class ScreeningHistoryActivity extends BaseActivity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Screening history", NAV_NONE);
        addAction("＋", "New screening", v -> open(ScreeningActivity.class));
    }

    @Override
    protected void onResume() {
        super.onResume();
        LinearLayout body = scrollBody();
        List<Row> rows = Db.get(this).rows(
            "SELECT s.*, f.name fname, " + (com.gpi.app.core.I18n.zh(this) ? "COALESCE(c.name_zh, c.name)" : "c.name") + " cname, c.emoji, v.name vname, (SELECT COUNT(*) FROM screening_observations o WHERE o.screening_id=s.id) nobs " +
            "FROM screening_records s LEFT JOIN field_locations f ON f.id=s.field_id LEFT JOIN crops c ON c.id=s.crop_id LEFT JOIN varieties v ON v.id=s.variety_id " +
            "ORDER BY s.started_at DESC LIMIT 300");
        long now = System.currentTimeMillis();
        long due = 0;
        for (Row r : rows) if (r.l("followup_date") > 0 && r.l("followup_date") < now) due++;
        if (due > 0) {
            LinearLayout d = Ui.card(this, body);
            d.addView(Ui.text(this, "⏰ " + due + " follow-up(s) due", 15, Ui.ORANGE, true));
            d.addView(Ui.muted(this, "Repeat screening in these fields to track the population trend."));
        }
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, rows.size() + " screening records", 16, Ui.TEXT, true));
        if (rows.isEmpty()) c.addView(Ui.muted(this, "No screenings yet. Tap ＋ to start one."));
        for (Row r : rows) {
            final long id = r.l("id");
            LinearLayout row = Ui.row(this, r.has("emoji") ? r.s("emoji") : "🌿",
                    dots(r.has("fname") ? r.s("fname") : "No field", r.has("cname") ? r.s("cname") + (r.has("vname") ? " (" + r.s("vname") + ")" : "") : null),
                    dots(Ui.time(r.l("started_at")), r.has("stage") ? com.gpi.app.core.I18n.tr(this, r.s("stage")) : null,
                            r.l("nobs") == 0 ? com.gpi.app.core.I18n.tr(this, "no pests") : r.l("nobs") + " " + com.gpi.app.core.I18n.tr(this, r.l("nobs") == 1 ? "observation" : "observations"),
                            r.l("followup_date") > 0 && r.l("followup_date") < now ? com.gpi.app.core.I18n.tr(this, "follow-up due") : null),
                    null, v -> { Intent in = new Intent(this, ScreeningDetailActivity.class); in.putExtra("id", id); startActivity(in); });
            row.addView(Ui.levelChip(this, r.s("risk_level")));
            c.addView(row);
        }
    }

    /** Joins the non-empty parts with " · ". */
    private static String dots(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) if (p != null && !p.trim().isEmpty()) { if (b.length() > 0) b.append(" · "); b.append(p); }
        return b.toString();
    }
}

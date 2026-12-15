package com.gpi.app;

import android.os.Bundle;
import android.widget.LinearLayout;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

import java.util.List;

/** Alerts & notifications (local only). */
public class AlertsActivity extends BaseActivity {
    private boolean showAck = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Alerts", NAV_NONE);
        addAction("✔", "Acknowledge all", v -> Ui.confirm(this, "Acknowledge all alerts?", "They stay in the history.", () -> {
            Db.get(this).exec("UPDATE alert_records SET acknowledged=1");
            render();
        }));
        render();
    }

    private void render() {
        LinearLayout body = scrollBody();
        body.addView(Ui.tabs(this, new String[]{"Open", "All"}, showAck ? 1 : 0, i -> { showAck = i == 1; render(); }));
        List<Row> rows = Db.get(this).rows("SELECT * FROM alert_records " + (showAck ? "" : "WHERE acknowledged=0 ") + "ORDER BY created_at DESC LIMIT 300");
        if (rows.isEmpty()) Ui.card(this, body).addView(Ui.muted(this, "No alerts."));
        Db db = Db.get(this);
        for (Row a : rows) {
            final long id = a.l("id");
            // prediction alerts end in a scientific name: show the common name too, and open the organism on tap
            String title = a.s("title");
            int colon = title.indexOf(": ");
            long found = colon > 0 ? db.num("SELECT id FROM pests WHERE scientific_name=?", title.substring(colon + 2)) : 0;
            Long pestId = found > 0 ? found : null;
            if (pestId != null)   // "High risk: " repeats the level chip beside it
                title = (title.startsWith(a.s("level") + " risk: ") ? "" : title.substring(0, colon + 2)) + Pickers.pestLabel(this, pestId);
            LinearLayout c = Ui.card(this, body);
            LinearLayout h = Ui.h(this);
            h.addView(Ui.levelChip(this, a.s("level")));
            h.addView(Ui.text(this, title, 15, Ui.TEXT, true), Ui.weight(1));
            if (pestId != null) h.addView(com.gpi.app.core.Icons.view(this, R.drawable.mi_chevron_right, Ui.GREEN, 22));
            c.addView(h);
            c.addView(Ui.body(this, a.s("message")));
            LinearLayout foot = Ui.h(this);
            foot.setGravity(android.view.Gravity.CENTER_VERTICAL);
            foot.addView(Ui.muted(this, Ui.time(a.l("created_at")) + " · " + a.s("source") + (a.l("acknowledged") == 1 ? " · acknowledged" : "")), Ui.weight(1));
            if (a.l("acknowledged") == 0) {
                // a small link, not a full-width button on every card
                android.widget.TextView ack = Ui.text(this, "✓ Acknowledge", 14, Ui.GREEN, true);
                ack.setPadding(dp(10), dp(8), dp(4), dp(8));
                ack.setBackgroundResource(Ui.selectable(this));
                ack.setOnClickListener(v -> { db.exec("UPDATE alert_records SET acknowledged=1 WHERE id=?", id); render(); });
                foot.addView(ack);
            }
            c.addView(foot);
            if (pestId != null) {
                final long pid = pestId;
                c.setForeground(getDrawable(Ui.selectable(this)));
                c.setOnClickListener(v -> { android.content.Intent in = new android.content.Intent(this, PestDetailActivity.class); in.putExtra("id", pid); startActivity(in); });
            }
        }
    }
}

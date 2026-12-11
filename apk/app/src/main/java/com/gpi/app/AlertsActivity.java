package com.gpi.app;

import android.os.Bundle;
import android.widget.LinearLayout;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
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
        for (Row a : rows) {
            LinearLayout c = Ui.card(this, body);
            LinearLayout h = Ui.h(this);
            h.addView(Ui.levelChip(this, a.s("level")));
            h.addView(Ui.text(this, a.s("title"), 15, Ui.TEXT, true), Ui.weight(1));
            c.addView(h);
            c.addView(Ui.body(this, a.s("message")));
            c.addView(Ui.muted(this, Ui.time(a.l("created_at")) + " · " + a.s("source") + (a.l("acknowledged") == 1 ? " · acknowledged" : "")));
            if (a.l("acknowledged") == 0) {
                final long id = a.l("id");
                c.addView(Ui.button(this, "Acknowledge", false, v -> { Db.get(this).exec("UPDATE alert_records SET acknowledged=1 WHERE id=?", id); render(); }));
            }
        }
    }
}

package com.gpi.app;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Ui;
import com.gpi.app.logic.TodayPlanner;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Everything GPI suggests for today, most urgent first (the home screen shows the top three). */
public class TodayActivity extends BaseActivity {
    static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Today", NAV_HOME);
    }

    @Override
    protected void onResume() {
        super.onResume();
        LinearLayout body = scrollBody();
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.muted(this, "Planning today…"));
        plan(this, p -> {
            body.removeAllViews();
            LinearLayout k = Ui.card(this, body);
            k.addView(riskLine(this, p));
            LinearLayout list = Ui.card(this, body);
            list.addView(Ui.text(this, "To do (" + p.actions.size() + ")", 16, Ui.TEXT, true));
            if (p.actions.isEmpty()) list.addView(Ui.muted(this, "Nothing is due. Keep scouting on your usual schedule."));
            for (int i = 0; i < p.actions.size(); i++) {
                if (i > 0) list.addView(Ui.divider(this));
                list.addView(actionRow(this, p.actions.get(i)));
            }
            body.addView(Ui.banner(this, "info", "Suggestions come from your records, the sensor data and draft risk rules on this phone. They are preliminary: confirm in the field before acting."));
        });
    }

    /** Builds the plan on a worker thread and delivers it on the main thread, unless the screen has closed. */
    static void plan(BaseActivity a, Callback cb) {
        Handler main = new Handler(Looper.getMainLooper());
        WORKER.execute(() -> {
            TodayPlanner.Plan p;
            try { p = TodayPlanner.build(a.getApplicationContext()); } catch (RuntimeException e) { p = new TodayPlanner.Plan(); }
            final TodayPlanner.Plan out = p;
            main.post(() -> { if (!a.isFinishing() && !a.isDestroyed()) cb.done(out); });
        });
    }

    interface Callback { void done(TodayPlanner.Plan p); }

    /** "Current risk" summary: level chip, organism and what the estimate is based on. */
    static View riskLine(Context c, TodayPlanner.Plan p) {
        LinearLayout r = Ui.h(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout m = Ui.v(c);
        m.addView(Ui.text(c, "Current risk", 12, Ui.MUTED, true));
        if (p.risk == null) {
            m.addView(Ui.text(c, "Not enough data", 16, Ui.TEXT, true));
            m.addView(Ui.muted(c, p.sensorsFresh ? "No organism of your crops matches the current conditions." : "Connect the sensors or record a pest count to estimate today's risk."));
        } else {
            m.addView(Ui.italic(c, p.risk.pestName, 16, Ui.TEXT, true));
            m.addView(Ui.muted(c, (p.risk.commonName.isEmpty() ? "" : p.risk.commonName + " · ") + p.riskBasis));
        }
        r.addView(m, Ui.weight(1));
        if (p.risk != null) r.addView(Ui.levelChip(c, p.risk.level));
        r.setOnClickListener(v -> c.startActivity(new Intent(c, PredictionActivity.class)));
        r.setBackgroundResource(Ui.selectable(c));
        return r;
    }

    static View actionRow(Context c, TodayPlanner.Action a) {
        int[] col = Ui.levelColors(a.level);
        TextView icon = Ui.badge(c, a.icon, col[0], 42);
        LinearLayout row = Ui.rowWith(c, icon, a.title, a.detail, "›", v -> {
            Intent in = new Intent(c, a.target);
            if (a.id > 0) in.putExtra("id", a.id);
            c.startActivity(in);
        });
        return row;
    }
}

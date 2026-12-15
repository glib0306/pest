package com.gpi.app;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.ai.ModelRegistry;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

/** About GPI. */
public class AboutActivity extends BaseActivity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("About", NAV_NONE);
        LinearLayout body = scrollBody();
        LinearLayout h = Ui.v(this);
        h.setBackgroundResource(R.drawable.hero_bg);
        h.setGravity(Gravity.CENTER_HORIZONTAL);
        h.setPadding(dp(16), dp(20), dp(16), dp(20));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_logo);
        h.addView(logo, Ui.lp(dp(72), dp(72)));
        TextView t = Ui.text(this, "GPI — Global Pest Intelligence", 22, Ui.WHITE, true);
        t.setGravity(Gravity.CENTER);
        h.addView(t);
        TextView v = Ui.text(this, "Version " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ") · " + (BuildConfig.DEBUG ? "development build" : "release"), 13, 0xFFE8F5E9, false);
        v.setGravity(Gravity.CENTER);
        h.addView(v);
        body.addView(h, Ui.match());

        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "100% local operation", 16, Ui.TEXT, true));
        c.addView(Ui.body(this, "Capture → Identify → Screen → Monitor → Analyze → Predict → Prevent → Control → Evaluate."));
        c.addView(Ui.kv(this, "Network", "No internet permission. No cloud, no external accounts, no analytics."));
        c.addView(Ui.kv(this, "Database", "SQLite on this device · schema v" + Db.VERSION));
        c.addView(Ui.kv(this, "AI", "Built-in GPI Lite engine, on this device only · " + ModelRegistry.activeClassifiers(this).size() + " active model(s); retrain with the self-study project"));
        c.addView(Ui.kv(this, "Licensing", "Offline RSA-2048 / SHA-256 QR verification"));
        c.addView(Ui.kv(this, "Sensors", "Bluetooth Classic SPP to Arduino Nano + HC-05; RS485 nodes"));
        c.addView(Ui.kv(this, "Build toolchain", "Gradle 5.4.1 · AGP 3.4.0 · SDK 28 · Java 8"));

        LinearLayout s = Ui.card(this, body);
        s.addView(Ui.text(this, "Reference sources", 16, Ui.TEXT, true));
        for (Row r : Db.get(this).rows("SELECT * FROM data_sources ORDER BY name"))
            s.addView(Ui.kv(this, r.s("name"), r.s("license") + (r.has("notes") ? " · " + r.s("notes") : "")));

        LinearLayout d = Ui.card(this, body);
        d.addView(Ui.text(this, "Scientific responsibility", 16, Ui.TEXT, true));
        d.addView(Ui.body(this, "Bundled pest, crop and variety records are draft summaries with citations and must be reviewed by qualified experts before operational use. Risk rules are draft heuristics. GPI does not invent pesticide recommendations: use only products registered in your country and follow the label. Always confirm critical identifications with your national plant protection or extension service."));
    }
}

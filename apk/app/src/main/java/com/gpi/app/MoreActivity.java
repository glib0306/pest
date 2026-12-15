package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.cardview.widget.CardView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Ui;

/** All 23 modules of SRS 3.1. */
public class MoreActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("All modules", NAV_MORE);
        LinearLayout body = scrollBody();
        Object[][][] groups = {
            {{"Recognition"},
                {"🤖", "Detect (AI + sensors)", IdentifyActivity.class, null},
                {"📷", "Camera diagnosis", IdentifyActivity.class, "camera"},
                {"🍂", "Damage analysis", FieldAnalysisActivity.class, "damage"},
                {"🪤", "Trap insect count", FieldAnalysisActivity.class, "trap"},
                {"🌿", "Weed cover", FieldAnalysisActivity.class, "weed"}},
            {{"Knowledge"},
                {"🐛", "Pests", PestsActivity.class, null},
                {"🍄", "Diseases", DiseasesActivity.class, null},
                {"🌾", "Weeds", WeedsActivity.class, null},
                {"🔍", "Search all", PestListActivity.class, "search"},
                {"🧬", "Varieties", CropListActivity.class, null},
                {"📖", "Library", KnowledgeActivity.class, null},
                {"📝", "Notes & history", NotesActivity.class, null}},
            {{"Monitoring & forecast"},
                {"📋", "Pest screening", ScreeningActivity.class, null},
                {"🕘", "Screening history", ScreeningHistoryActivity.class, null},
                {"📈", "Risk forecast", PredictionActivity.class, null},
                {"📡", "Sensors", SensorActivity.class, null},
                {"🔔", "Alerts & events", AlertsActivity.class, null},
                {"🗺️", "Farm map · bird's-eye GIS", MapActivity.class, null}},
            {{"Control"},
                {"🧪", "Control advice", ControlActivity.class, null},
                {"🧴", "Treatments", TreatmentsActivity.class, null},
                {"🏡", "Farms & fields", FarmsActivity.class, null},
                {"📊", "Reports", ReportsActivity.class, null},
                {"🔎", "Identification history", InferenceHistoryActivity.class, null},
                {"🏠", "Dashboard", MainActivity.class, null}},
            {{"System"},
                {"🔗", "Devices", SensorActivity.class, "devices"},
                {"🧠", "AI models", ModelsActivity.class, null},
                {"✨", "Teach GPI", SelfStudyActivity.class, null},
                {"💾", "Data & backup", DataActivity.class, null},
                {"🔐", "QR license", LicenseActivity.class, null},
                {"⚙️", "Settings", SettingsActivity.class, null},
                {"❓", "Help · user guide", LearnActivity.class, "help"},
                {"ℹ️", "About", AboutActivity.class, null}},
        };
        for (Object[][] g : groups) {
            body.addView(Ui.sectionHeader(this, (String) g[0][0], null, null));
            for (int i = 1; i < g.length; i += 3) {
                LinearLayout row = Ui.h(this);
                for (int j = i; j < i + 3; j++) {
                    if (j < g.length) row.addView(tile(g[j]));
                    else { TextView sp = new TextView(this); LinearLayout.LayoutParams sl = Ui.weight(1); sl.setMargins(dp(4), dp(4), dp(4), dp(4)); row.addView(sp, sl); }
                }
                body.addView(row);
            }
        }
    }

    private CardView tile(Object[] t) {
        CardView cv = new CardView(this);
        cv.setRadius(dp(20));
        cv.setCardElevation(dp(1.2f));
        LinearLayout box = Ui.v(this);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(4), dp(12), dp(4), dp(12));
        box.setMinimumHeight(dp(120));                       // room for a two-line name: every tile the same height
        TextView e = Ui.text(this, (String) t[0], 22, Ui.TEXT, false);
        e.setGravity(Gravity.CENTER);
        e.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(16)));
        box.addView(e, Ui.lp(dp(46), dp(46)));
        TextView n = Ui.text(this, (String) t[1], 12.5f, Ui.TEXT, true);
        n.setGravity(Gravity.CENTER);
        n.setPadding(0, dp(6), 0, 0);
        box.addView(n);
        box.setBackgroundResource(Ui.selectable(this));
        box.setOnClickListener(v -> {
            Intent in = new Intent(this, (Class<?>) t[2]);
            if (t[3] != null) in.putExtra("mode", (String) t[3]);
            startActivity(in);
        });
        cv.addView(box, new android.widget.FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams p = Ui.weight(1);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        cv.setLayoutParams(p);
        return cv;
    }
}

package com.gpi.app.core;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.gpi.app.BuildConfig;
import com.gpi.app.DiseasesActivity;
import com.gpi.app.LicenseActivity;
import com.gpi.app.MainActivity;
import com.gpi.app.MoreActivity;
import com.gpi.app.PestsActivity;
import com.gpi.app.R;
import com.gpi.app.WeedsActivity;
import com.gpi.app.license.LicenseManager;

/** Common screen shell: gradient app bar, content area and floating bottom navigation. */
public abstract class BaseActivity extends AppCompatActivity {
    public static final int NAV_NONE = -1, NAV_HOME = 0, NAV_PESTS = 1, NAV_DISEASES = 2, NAV_WEEDS = 3, NAV_MORE = 4;
    /** Screens that are not on the bottom bar. */
    public static final int NAV_CROPS = NAV_NONE, NAV_SENSORS = NAV_NONE;

    /** Bottom-bar index of a part (pest, disease, weed), or NAV_NONE. */
    public static int navOf(String part) {
        int i = Pickers.partIndex(part);
        return i < 0 ? NAV_NONE : NAV_PESTS + i;
    }

    protected LinearLayout header, actions;
    protected FrameLayout content;
    protected TextView titleView;
    private int navIndex = NAV_NONE;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(I18n.wrap(base));   // English or Chinese system texts (dialogs, pickers)
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Prefs.touchClock(this);
    }

    /** Switches the interface language and reopens the app on the home screen. */
    protected void switchLanguage(String lang) {
        if (lang.equals(I18n.lang(this))) return;
        I18n.setLang(this, lang);
        android.content.Intent i = new android.content.Intent(this, com.gpi.app.MainActivity.class);
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    protected void setupShell(String title, int nav) {
        setContentView(R.layout.activity_shell);
        header = findViewById(R.id.header);
        actions = findViewById(R.id.actions);
        content = findViewById(R.id.content);
        titleView = findViewById(R.id.title);
        titleView.setText(I18n.tr(this, title));
        navIndex = nav;
        View back = findViewById(R.id.back);
        back.setOnClickListener(v -> finish());
        if (nav == NAV_HOME) back.setVisibility(View.GONE);
        buildNav();
    }

    protected int dp(float v) { return Ui.dp(this, v); }

    /** Replaces the content with a scrolling vertical body and returns it. */
    protected LinearLayout scrollBody() {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout b = Ui.v(this);
        b.setPadding(dp(10), dp(8), dp(10), dp(16));
        sv.addView(b, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.removeAllViews();
        content.addView(sv);
        return b;
    }

    protected void addAction(String emoji, String description, View.OnClickListener l) {
        TextView t = Ui.text(this, emoji, 20, Ui.WHITE, false);
        t.setContentDescription(description);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        t.setBackgroundResource(Ui.selectable(this));
        t.setOnClickListener(l);
        actions.addView(t);
    }

    private void buildNav() {
        LinearLayout nav = findViewById(R.id.nav);
        String[][] items = {{"🏠", "Home"}, {"🐛", "Pests"}, {"🍄", "Diseases"}, {"🌿", "Weeds"}, {"☰", "More"}};
        final Class<?>[] targets = {MainActivity.class, PestsActivity.class, DiseasesActivity.class, WeedsActivity.class, MoreActivity.class};
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            LinearLayout it = Ui.v(this);
            it.setGravity(Gravity.CENTER);
            boolean on = i == navIndex;
            TextView icon = Ui.text(this, items[i][0], on ? 20 : 19, Ui.TEXT, false);
            icon.setGravity(Gravity.CENTER);
            icon.setPadding(dp(18), dp(4), dp(18), dp(4));
            if (on) icon.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(40)));
            else icon.setAlpha(0.72f);
            it.addView(icon);
            TextView label = Ui.text(this, items[i][1], 11.5f, on ? Ui.GREEN_DARK : Ui.MUTED, on);
            label.setPadding(0, dp(2), 0, 0);
            label.setGravity(Gravity.CENTER);
            it.addView(label);
            it.setBackgroundResource(Ui.selectableBorderless(this));
            it.setOnClickListener(v -> {
                if (idx == navIndex) return;
                Intent in = new Intent(this, targets[idx]);
                in.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(in);
                if (navIndex != NAV_HOME) finish();
            });
            nav.addView(it, Ui.weight(1));
        }
    }

    /**
     * License gate (DEC-30). Returns true if the module may be used. Debug builds bypass the gate
     * but show a banner; release builds show a lock card instead of the module.
     */
    protected boolean requireModule(int moduleBit, LinearLayout body) {
        if (LicenseManager.moduleLicensed(this, moduleBit)) return true;
        if (BuildConfig.DEV_UNLOCK) {
            TextView t = Ui.text(this, "🔓 Development build: license check bypassed for " + LicenseManager.moduleName(moduleBit) + ".", 12.5f, Ui.AMBER, true);
            t.setBackground(Ui.round(Ui.AMBER_LIGHT, dp(10)));
            t.setPadding(dp(10), dp(6), dp(10), dp(6));
            LinearLayout.LayoutParams p = Ui.match();
            p.setMargins(dp(4), dp(2), dp(4), dp(6));
            body.addView(t, p);
            return true;
        }
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "🔒 " + LicenseManager.moduleName(moduleBit) + " requires a license", 17, Ui.TEXT, true));
        c.addView(Ui.muted(this, "Scan or import a GPI QR license that includes this module. Everything is verified offline."));
        c.addView(Ui.button(this, "Open QR License", true, v -> startActivity(new Intent(this, LicenseActivity.class))));
        return false;
    }

    protected void open(Class<?> cls) { startActivity(new Intent(this, cls)); }

    /** Card telling the user that a variety licence (QR) is needed. */
    protected void lockCard(LinearLayout body, String title, String msg) {
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "🔒 " + title, 17, Ui.TEXT, true));
        c.addView(Ui.muted(this, msg));
        c.addView(Ui.button(this, "📷  Scan QR licence", true, v -> open(LicenseActivity.class)));
    }

    /** Amber banner shown in development builds where licence checks are bypassed. */
    protected void devBanner(LinearLayout body, String what) {
        TextView t = Ui.text(this, "🔓 Development build: licence check bypassed for " + what + ".", 12.5f, Ui.AMBER, true);
        t.setBackground(Ui.round(Ui.AMBER_LIGHT, dp(10)));
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(dp(4), dp(2), dp(4), dp(6));
        body.addView(t, p);
    }

    protected void lockedDialog(String what) {
        Ui.confirm(this, "🔒 Licence needed", what + " is locked. Each variety is unlocked with its own GPI QR licence. Open QR Licence now?",
                () -> open(LicenseActivity.class));
    }
}

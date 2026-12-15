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
import com.gpi.app.CropListActivity;
import com.gpi.app.LicenseActivity;
import com.gpi.app.MainActivity;
import com.gpi.app.MoreActivity;
import com.gpi.app.PestListActivity;
import com.gpi.app.R;
import com.gpi.app.SensorActivity;
import com.gpi.app.license.LicenseManager;

/** Common screen shell: gradient app bar, content area and floating bottom navigation. */
public abstract class BaseActivity extends AppCompatActivity {
    public static final int NAV_NONE = -1, NAV_HOME = 0, NAV_PESTS = 1, NAV_CROPS = 2, NAV_SENSORS = 3, NAV_MORE = 4;

    /** Bottom-bar index for organism screens: pests, diseases and weeds all live under "Pests". */
    public static int navOf(String part) {
        return NAV_PESTS;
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

    @Override
    protected void onStart() {
        super.onStart();
        Lock.onStart(this);        // app lock (DEC-67): asks for the PIN when GPI has been away long enough
    }

    @Override
    protected void onStop() {
        super.onStop();
        Lock.onStop(this);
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

    /** Saves the app text size and reopens the app so every screen uses it. */
    protected void switchTextSize(float scale) {
        if (Math.abs(scale - I18n.textScale(this)) < 0.01f) return;
        Prefs.put(this, "text_scale", String.valueOf(scale));
        android.content.Intent i = new android.content.Intent(this, com.gpi.app.MainActivity.class);
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    /** Saves the theme ("light", "dark" or "contrast") and reopens the app so every screen uses it. */
    protected void switchTheme(String theme) {
        if (theme.equals(I18n.theme(this))) return;
        Prefs.put(this, "theme", theme);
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
        back.setContentDescription(I18n.tr(this, "Back"));
        back.setOnClickListener(v -> onBackPressed());   // same path as the system Back, so a screen can ask before leaving
        if (nav == NAV_HOME) back.setVisibility(View.GONE);
        buildNav();
    }

    protected int dp(float v) { return Ui.dp(this, v); }

    private boolean scrollTop;

    /** The next scrollBody() starts at the top (a new step or page) instead of keeping the scroll position. */
    protected void scrollToTopNext() { scrollTop = true; }

    /**
     * Replaces the content with a scrolling vertical body and returns it. A redraw of the same screen (after choosing
     * a value in a picker, say) keeps the scroll position, so the user stays where they were.
     */
    protected LinearLayout scrollBody() {
        int keepY = 0;
        if (!scrollTop && content.getChildCount() == 1 && content.getChildAt(0) instanceof ScrollView) keepY = content.getChildAt(0).getScrollY();
        scrollTop = false;
        ScrollView sv = new ScrollView(this);
        final int y = keepY;
        if (y > 0) sv.post(() -> sv.scrollTo(0, y));
        sv.setFillViewport(true);
        LinearLayout b = Ui.v(this);
        b.setPadding(dp(10), dp(8), dp(10), dp(16));
        sv.addView(b, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.removeAllViews();
        content.addView(sv);
        return b;
    }

    /**
     * Scrolls a direct child of the scrollBody() up to the top of the screen, if it is further down: a tab row after a
     * tab tap, or a result card after Calculate. Without it the change happens off screen and the tap looks like it
     * did nothing.
     */
    protected void reveal(View v) {
        if (content.getChildCount() != 1 || !(content.getChildAt(0) instanceof ScrollView)) return;
        ScrollView sv = (ScrollView) content.getChildAt(0);
        sv.post(() -> { if (sv.getScrollY() < v.getTop()) sv.smoothScrollTo(0, Math.max(0, v.getTop() - dp(4))); });
    }

    protected void addAction(String emoji, String description, View.OnClickListener l) {
        TextView t = Ui.text(this, emoji, 19, Ui.WHITE, false);
        t.setContentDescription(I18n.tr(this, description));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        t.setBackgroundResource(Ui.selectable(this));
        t.setOnClickListener(l);
        actions.addView(t);
    }

    private void buildNav() {
        LinearLayout nav = findViewById(R.id.nav);
        String[] labels = {"Home", "Pests", "Crops", "Sensors", "More"};
        int[] icons = {R.drawable.mi_home, R.drawable.mi_pest_control, R.drawable.mi_potted_plant, R.drawable.mi_sensors, R.drawable.mi_more_horiz};
        int[] filled = {R.drawable.mi_home_fill, R.drawable.mi_pest_control_fill, R.drawable.mi_potted_plant_fill, R.drawable.mi_sensors_fill, R.drawable.mi_more_horiz};
        final Class<?>[] targets = {MainActivity.class, PestListActivity.class, CropListActivity.class, SensorActivity.class, MoreActivity.class};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            LinearLayout it = Ui.v(this);
            it.setGravity(Gravity.CENTER);
            boolean on = i == navIndex;
            android.widget.ImageView icon = Icons.view(this, on ? filled[i] : icons[i], on ? Ui.WHITE : Ui.MUTED, 24);
            icon.setScaleType(android.widget.ImageView.ScaleType.CENTER);
            LinearLayout.LayoutParams ip = Ui.lp(dp(on ? 60 : 44), dp(32));
            if (on) icon.setBackground(Ui.round(Ui.FILL, dp(16)));
            it.addView(icon, ip);
            TextView label = Ui.text(this, labels[i], 11.5f, on ? Ui.GREEN : Ui.MUTED, on);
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
            TextView t = Ui.text(this, "🔓 Development build: license check bypassed for " + I18n.tr(this, LicenseManager.moduleName(moduleBit)) + ".", 12.5f, Ui.AMBER, true);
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

    /** Card telling the user that a variety license (QR) is needed. */
    protected void lockCard(LinearLayout body, String title, String msg) {
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "🔒 " + title, 17, Ui.TEXT, true));
        c.addView(Ui.muted(this, msg));
        c.addView(Ui.button(this, "📷  Scan QR license", true, v -> open(LicenseActivity.class)));
    }

    /** Amber banner shown in development builds where license checks are bypassed. */
    protected void devBanner(LinearLayout body, String what) {
        TextView t = Ui.text(this, "🔓 Development build: license check bypassed for " + I18n.tr(this, what) + ".", 12.5f, Ui.AMBER, true);
        t.setBackground(Ui.round(Ui.AMBER_LIGHT, dp(10)));
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(dp(4), dp(2), dp(4), dp(6));
        body.addView(t, p);
    }

    protected void lockedDialog(String what) {
        Ui.confirm(this, "🔒 License needed", what + " is locked. Each variety is unlocked with its own GPI QR license. Open QR License now?",
                () -> open(LicenseActivity.class));
    }
}

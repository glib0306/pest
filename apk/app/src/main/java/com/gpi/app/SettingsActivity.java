package com.gpi.app;

import android.os.Bundle;
import android.text.InputType;
import android.widget.LinearLayout;

import com.gpi.app.bt.GatewayLink;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Crypto;
import com.gpi.app.core.Db;
import com.gpi.app.core.I18n;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Ui;

import org.json.JSONObject;

/** Settings: local user and role (DEC-15), jurisdiction, alert thresholds, calibration defaults, gateway interval. */
public class SettingsActivity extends BaseActivity {
    static final String[] ROLES = {"Admin", "Agronomist", "Field User", "Viewer"};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Settings", NAV_NONE);
        render();
    }

    private void render() {
        LinearLayout body = scrollBody();

        LinearLayout u = Ui.card(this, body);
        u.addView(Ui.text(this, "👤 Local user", 16, Ui.TEXT, true));
        u.addView(Ui.row(this, null, "Name", Prefs.user(this), "›", v -> guarded(() -> text("user_name", "Your name", Prefs.user(this)))));
        u.addView(Ui.row(this, null, "Role", Prefs.role(this), "›", v -> guarded(() -> Ui.pick(this, "Role", ROLES, i -> { Prefs.put(this, "user_role", ROLES[i]); Db.get(this).audit("settings.role", ROLES[i]); render(); }))));
        boolean hasPin = !Prefs.get(this, "admin_pin", "").isEmpty();
        u.addView(Ui.row(this, null, "Admin PIN", hasPin ? "Set: required to change user, role and thresholds" : "Not set", "›", v -> guarded(() ->
                Ui.input(this, "New admin PIN (4–8 digits, empty = remove)", "PIN", "", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD, p -> {
                    if (p.isEmpty()) { Prefs.put(this, "admin_pin", ""); Ui.toast(this, "PIN removed"); }
                    else if (p.length() < 4 || p.length() > 8) { Ui.toast(this, "Use 4–8 digits"); return; }
                    else { Prefs.put(this, "admin_pin", Crypto.hashPin(p)); Ui.toast(this, "PIN set"); }
                    Db.get(this).audit("settings.pin", p.isEmpty() ? "removed" : "set");
                    render();
                }))));

        LinearLayout r = Ui.card(this, body);
        r.addView(Ui.text(this, "🌍 Region", 16, Ui.TEXT, true));
        r.addView(Ui.row(this, null, "Country / jurisdiction", Prefs.country(this).isEmpty() ? "Not set" : Prefs.country(this), "›", v -> text("country", "Country (as in national registration package)", Prefs.country(this))));
        r.addView(Ui.kv(this, "Units", "Metric (°C, %, ha). Values are stored in metric."));
        r.addView(Ui.row(this, null, "Language / 语言", I18n.zh(this) ? "简体中文" : "English", "›", v ->
                Ui.pick(this, "Language / 语言", new String[]{"English", "简体中文"}, i -> switchLanguage(i == 0 ? I18n.EN : I18n.ZH))));
        if (I18n.zh(this))
            r.addView(Ui.muted(this, "Pest, disease and weed reference texts stay in English; Chinese names are shown with each record."));

        LinearLayout a = Ui.card(this, body);
        a.addView(Ui.text(this, "🔔 Sensor alert thresholds", 16, Ui.TEXT, true));
        num(a, "alert_temp_max", "High temperature (°C)", 35);
        num(a, "alert_temp_min", "Low temperature (°C)", 5);
        num(a, "alert_rh_max", "High humidity (%)", 90);
        num(a, "alert_soil_min", "Dry soil (relative %)", 20);

        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "📏 Default soil calibration", 16, Ui.TEXT, true));
        c.addView(Ui.muted(this, "Used until a node has its own two-point calibration (Sensors → Calibration)."));
        num(c, "soil_dry_default", "Raw value in dry air", 520);
        num(c, "soil_wet_default", "Raw value in water", 260);

        LinearLayout g = Ui.card(this, body);
        g.addView(Ui.text(this, "📡 Gateway", 16, Ui.TEXT, true));
        num(g, "gw_interval", "Polling interval (seconds, 10–3600)", 60);
        g.addView(Ui.button(this, "Send interval to connected gateway", false, v -> {
            GatewayLink l = GatewayLink.get(this);
            if (l.state() != GatewayLink.CONNECTED) { Ui.toast(this, "No gateway connected."); return; }
            try {
                int s = Math.max(10, Math.min(3600, (int) Prefs.getF(this, "gw_interval", 60)));
                JSONObject o = new JSONObject();
                o.put("s", s);
                l.send("set_interval", o);
                Ui.toast(this, "Interval " + s + " s sent.");
            } catch (Exception e) { Ui.toast(this, e.getMessage()); }
        }));

        LinearLayout ai = Ui.card(this, body);
        ai.addView(Ui.text(this, "🧠 AI confidence rules (DEC-20)", 16, Ui.TEXT, true));
        ai.addView(Ui.muted(this, "Likely: top ≥ 80% and ≥ 20 points ahead of the 2nd.\nPossible: top 50–80%, verify.\nUnknown: below 50% or 'other' class: manual identification.\nModels may override these in metadata.json."));
    }

    private void guarded(Runnable r) {
        String pin = Prefs.get(this, "admin_pin", "");
        if (pin.isEmpty()) { r.run(); return; }
        Ui.input(this, "Admin PIN", "PIN", "", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD, p -> {
            if (Crypto.checkPin(p, pin)) r.run(); else Ui.toast(this, "Wrong PIN");
        });
    }

    private void text(String key, String title, String cur) {
        Ui.input(this, title, title, cur, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, s -> {
            Prefs.put(this, key, s);
            Db.get(this).audit("settings." + key, s);
            render();
        });
    }

    private void num(LinearLayout parent, String key, String label, float def) {
        float v = Prefs.getF(this, key, def);
        parent.addView(Ui.row(this, null, label, Ui.fmt(v, v == Math.round(v) ? 0 : 1), "›", x -> guarded(() ->
                Ui.input(this, label, label, Ui.fmt(v, 1), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED, s -> {
                    try { Float.parseFloat(s); Prefs.put(this, key, s); Db.get(this).audit("settings." + key, s); render(); }
                    catch (Exception e) { Ui.toast(this, "Enter a number"); }
                }))));
    }
}

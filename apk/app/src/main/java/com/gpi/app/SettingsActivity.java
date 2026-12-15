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

        boolean lockOn = com.gpi.app.core.Lock.enabled(this);
        u.addView(Ui.row(this, null, "App lock", !hasPin ? "Set an admin PIN first"
                : lockOn ? lockWord(com.gpi.app.core.Lock.graceSeconds(this)) : "Off", "›", v -> {
            if (!hasPin) { Ui.toast(this, "Set an admin PIN first."); return; }
            guarded(() -> {
                String[] opts = new String[com.gpi.app.core.Lock.GRACE_CHOICES.length + 1];
                opts[0] = com.gpi.app.core.I18n.tr(this, "Off");
                for (int i = 0; i < com.gpi.app.core.Lock.GRACE_CHOICES.length; i++)
                    opts[i + 1] = com.gpi.app.core.Lock.GRACE_CHOICES[i] <= 0 ? com.gpi.app.core.I18n.tr(this, "On, as soon as GPI is left")
                            : com.gpi.app.core.I18n.tr(this, "On, after") + " " + grace(com.gpi.app.core.Lock.GRACE_CHOICES[i]);
                Ui.pick(this, "App lock", opts, i -> {
                    if (i == 0) { Prefs.put(this, com.gpi.app.core.Lock.ON, ""); com.gpi.app.core.Lock.release(); }
                    else {
                        Prefs.put(this, com.gpi.app.core.Lock.ON, "1");
                        Prefs.put(this, com.gpi.app.core.Lock.GRACE, String.valueOf(com.gpi.app.core.Lock.GRACE_CHOICES[i - 1]));
                        com.gpi.app.core.Lock.release();   // the PIN was just entered to reach this setting
                    }
                    Db.get(this).audit("settings.lock", i == 0 ? "off" : "on " + com.gpi.app.core.Lock.GRACE_CHOICES[i - 1] + "s");
                    render();
                });
            });
        }));
        u.addView(Ui.muted(this, "The app lock closes GPI's screens until the PIN is entered. It does not encrypt the database on the phone: use the phone's own screen lock for that. A forgotten PIN cannot be recovered."));

        LinearLayout r = Ui.card(this, body);
        r.addView(Ui.text(this, "🌍 Region", 16, Ui.TEXT, true));
        r.addView(Ui.row(this, null, "Country / jurisdiction", Prefs.country(this).isEmpty() ? "Not set" : Prefs.country(this), "›", v -> text("country", "Country (as in national registration package)", Prefs.country(this))));
        r.addView(Ui.kv(this, "Units", "Metric (°C, %, ha). Values are stored in metric."));
        r.addView(Ui.row(this, null, "Language / 语言", I18n.zh(this) ? "简体中文" : "English", "›", v ->
                Ui.pick(this, "Language / 语言", new String[]{"English", "简体中文"}, i -> switchLanguage(i == 0 ? I18n.EN : I18n.ZH))));
        int ts = 1;
        for (int k = 0; k < I18n.TEXT_SCALES.length; k++) if (Math.abs(I18n.TEXT_SCALES[k] - I18n.textScale(this)) < 0.01f) ts = k;
        r.addView(Ui.row(this, null, "Text size", I18n.TEXT_SIZES[ts] + " · on top of the phone's font size", "›", v ->
                Ui.pick(this, "Text size", I18n.TEXT_SIZES, i -> switchTextSize(I18n.TEXT_SCALES[i]))));
        String th = I18n.theme(this);
        r.addView(Ui.row(this, null, "Theme", "dark".equals(th) ? "Dark theme" : "contrast".equals(th) ? "High contrast · for bright daylight" : "Light theme", "›", v ->
                Ui.pick(this, "Theme", new String[]{"Light theme", "Dark theme", "High contrast · for bright daylight"},
                        i -> switchTheme(i == 1 ? "dark" : i == 2 ? "contrast" : "light"))));
        r.addView(Ui.row(this, null, "Reading speed", com.gpi.app.core.Speech.SPEEDS[com.gpi.app.core.Speech.speedIndex(this)] + " · for Read aloud", "›", v ->
                Ui.pick(this, "Reading speed", com.gpi.app.core.Speech.SPEEDS, i -> { com.gpi.app.core.Speech.setRate(this, com.gpi.app.core.Speech.RATES[i]); recreate(); })));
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
        ai.addView(Ui.text(this, "🧠 AI confidence rules", 16, Ui.TEXT, true));
        ai.addView(Ui.muted(this, "Likely: top ≥ 80% and ≥ 20 points ahead of the 2nd.\nPossible: top 50–80%, verify.\nUnknown: below 50% or 'other' class: manual identification.\nAn installed model can bring its own limits."));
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
                Ui.input(this, label, label, Ui.fmt(v, v == Math.round(v) ? 0 : 1), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED, s -> {
                    float f;
                    try { f = Float.parseFloat(s); } catch (Exception e) { Ui.toast(this, "Enter a number"); return; }
                    String err = check(key, f);
                    if (err != null) { Ui.info(this, label, err); return; }
                    Prefs.put(this, key, s); Db.get(this).audit("settings." + key, s); render();
                }))));
    }

    /** Values that would make alerts or calibration meaningless are refused with the reason. */
    private String check(String key, float f) {
        switch (key) {
            case "alert_temp_max": return f <= Prefs.getF(this, "alert_temp_min", 5) ? "The high temperature must be above the low temperature (" + Ui.fmt(Prefs.getF(this, "alert_temp_min", 5), 1) + " °C)." : f > 70 ? "Enter a temperature up to 70 °C." : null;
            case "alert_temp_min": return f >= Prefs.getF(this, "alert_temp_max", 35) ? "The low temperature must be below the high temperature (" + Ui.fmt(Prefs.getF(this, "alert_temp_max", 35), 1) + " °C)." : f < -40 ? "Enter a temperature from −40 °C." : null;
            case "alert_rh_max":
            case "alert_soil_min": return f < 0 || f > 100 ? "Enter a percentage from 0 to 100." : null;
            case "soil_dry_default": return f <= Prefs.getF(this, "soil_wet_default", 260) ? "The dry-air value must be higher than the value in water (" + Ui.fmt(Prefs.getF(this, "soil_wet_default", 260), 0) + ")." : null;
            case "soil_wet_default": return f >= Prefs.getF(this, "soil_dry_default", 520) ? "The value in water must be lower than the dry-air value (" + Ui.fmt(Prefs.getF(this, "soil_dry_default", 520), 0) + ")." : f < 0 ? "Enter a value from 0." : null;
            case "gw_interval": return f < 10 || f > 3600 ? "Enter 10 to 3600 seconds." : null;
            default: return null;
        }
    }

    /** How the app lock reads under its name in the settings list. */
    private String lockWord(int sec) {
        return sec <= 0 ? com.gpi.app.core.I18n.tr(this, "On · the PIN is asked for as soon as GPI is left")
                : com.gpi.app.core.I18n.tr(this, "On · the PIN is asked for after") + " " + grace(sec) + " " + com.gpi.app.core.I18n.tr(this, "away");
    }

    /** "at once", "30 seconds", "1 minute", "5 minutes" for a grace time in seconds. */
    private String grace(int sec) {
        if (sec <= 0) return com.gpi.app.core.I18n.tr(this, "at once");
        if (sec < 60) return sec + " " + com.gpi.app.core.I18n.tr(this, "seconds");
        int m = sec / 60;
        return m + " " + com.gpi.app.core.I18n.tr(this, m == 1 ? "minute" : "minutes");
    }
}

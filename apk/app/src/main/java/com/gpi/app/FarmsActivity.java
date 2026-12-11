package com.gpi.app;

import android.content.ContentValues;
import android.os.Bundle;
import android.text.InputType;
import android.widget.LinearLayout;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Geo;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

import java.util.List;
import java.util.Locale;

/** Field monitoring (SRS 3.1 #13, 11): farms, fields/greenhouses, GPS registration, monitoring records. */
public class FarmsActivity extends BaseActivity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Field Monitoring", NAV_NONE);
        addAction("＋", "Add farm", v -> Pickers.addLocation(this, null, "farm", this::render));
        render();
    }

    private void render() {
        LinearLayout body = scrollBody();
        Db db = Db.get(this);
        List<Row> farms = db.rows("SELECT * FROM field_locations WHERE parent_id IS NULL ORDER BY name");
        if (farms.isEmpty()) {
            LinearLayout c = Ui.card(this, body);
            c.addView(Ui.body(this, "No farms yet."));
            c.addView(Ui.button(this, "＋ Add farm", true, v -> Pickers.addLocation(this, null, "farm", this::render)));
        }
        for (Row f : farms) {
            LinearLayout c = Ui.card(this, body);
            final long fid = f.l("id");
            c.addView(Ui.row(this, "🏡", f.s("name"), f.has("lat") ? String.format(Locale.US, "%.5f, %.5f", f.d("lat"), f.d("lon")) : "No GPS position", "⋮", v -> menu(f)));
            for (Row fl : db.rows("SELECT l.*, c.name cname, (SELECT MAX(started_at) FROM screening_records s WHERE s.field_id=l.id) lastscr, " +
                    "(SELECT COUNT(*) FROM monitoring_records m WHERE m.field_id=l.id) nmon FROM field_locations l LEFT JOIN crops c ON c.id=l.crop_id WHERE parent_id=? ORDER BY name", fid)) {
                String sub = (fl.has("cname") ? fl.s("cname") + " · " : "") + (fl.has("area_ha") ? Ui.fmt(fl.d("area_ha"), 2) + " ha · " : "")
                        + "last screening " + (fl.l("lastscr") > 0 ? Ui.date(fl.l("lastscr")) : "never") + " · " + fl.s("nmon") + " records";
                LinearLayout r = Ui.row(this, "greenhouse".equals(fl.s("type")) ? "🏠" : "🌱", fl.s("name"), sub, "⋮", v -> menu(fl));
                r.setPadding(dp(24), dp(6), 0, dp(6));
                c.addView(r);
            }
            c.addView(Ui.button(this, "＋ Add field / greenhouse", false, v -> Ui.pick(this, "Type", new String[]{"Field", "Greenhouse"}, t -> Pickers.addLocation(this, fid, t == 0 ? "field" : "greenhouse", this::render))));
        }
    }

    private void menu(Row loc) {
        final long id = loc.l("id");
        boolean isField = loc.has("parent_id");
        String[] items = isField
                ? new String[]{"Add monitoring record", "View monitoring records", "Set crop", "Set area (ha)", "Capture GPS position", "Rename", "Delete"}
                : new String[]{"Capture GPS position", "Rename", "Delete"};
        Ui.pick(this, loc.s("name"), items, i -> {
            String a = items[i];
            Db db = Db.get(this);
            switch (a) {
                case "Add monitoring record": {
                    String[] types = {"Trap count", "Visual observation", "Irrigation", "Fertilizer applied", "Control action", "Weather note"};
                    Ui.pick(this, "Record type", types, t -> Ui.input(this, types[t], "Value / description", "", InputType.TYPE_CLASS_TEXT, val -> {
                        if (val.isEmpty()) return;
                        ContentValues v = new ContentValues();
                        v.put("field_id", id);
                        if (loc.has("crop_id")) v.put("crop_id", loc.l("crop_id"));
                        v.put("recorded_at", System.currentTimeMillis());
                        v.put("type", types[t]);
                        v.put("value", val);
                        v.put("recorded_by", Prefs.user(this));
                        long rid = db.insert("monitoring_records", v);
                        db.queue("monitoring_records", rid, "insert");
                        render();
                    }));
                    break;
                }
                case "View monitoring records": {
                    StringBuilder sb = new StringBuilder();
                    for (Row r : db.rows("SELECT * FROM monitoring_records WHERE field_id=? ORDER BY recorded_at DESC LIMIT 100", id))
                        sb.append(Ui.time(r.l("recorded_at"))).append("  ").append(r.s("type")).append(": ").append(r.s("value")).append("\n");
                    Ui.info(this, loc.s("name"), sb.length() == 0 ? "No records." : sb.toString());
                    break;
                }
                case "Set crop":
                    Pickers.crop(this, c -> { db.exec("UPDATE field_locations SET crop_id=? WHERE id=?", c.l("id"), id); render(); });
                    break;
                case "Set area (ha)":
                    Ui.input(this, "Area (hectares)", "e.g. 1.5", loc.s("area_ha"), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, s -> {
                        try { db.exec("UPDATE field_locations SET area_ha=? WHERE id=?", Double.parseDouble(s), id); render(); } catch (Exception e) { Ui.toast(this, "Enter a number"); }
                    });
                    break;
                case "Capture GPS position":
                    Ui.toast(this, "Waiting for GPS fix…");
                    Geo.fix(this, (l, err) -> {
                        if (l == null) { Ui.toast(this, err); return; }
                        db.exec("UPDATE field_locations SET lat=?, lon=? WHERE id=?", l.getLatitude(), l.getLongitude(), id);
                        Ui.toast(this, String.format(Locale.US, "Saved %.6f, %.6f (±%.0f m)", l.getLatitude(), l.getLongitude(), l.getAccuracy()));
                        render();
                    });
                    break;
                case "Rename":
                    Ui.input(this, "Rename", "Name", loc.s("name"), InputType.TYPE_CLASS_TEXT, s -> { if (!s.isEmpty()) { db.exec("UPDATE field_locations SET name=? WHERE id=?", s, id); render(); } });
                    break;
                default:
                    Ui.confirm(this, "Delete " + loc.s("name") + "?", "Fields inside a farm and their monitoring records are deleted too. Screening records are kept without a location.", () -> {
                        db.exec("DELETE FROM field_locations WHERE id=?", id);
                        db.audit("location.delete", loc.s("name"));
                        render();
                    });
            }
        });
    }
}

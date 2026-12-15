package com.gpi.app;

import android.content.ContentValues;
import android.os.Bundle;
import android.text.InputType;
import android.widget.LinearLayout;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

import java.util.List;

/** Field monitoring (SRS 3.1 #13, 11): farms, fields/greenhouses and monitoring records. No location data is collected. */
public class FarmsActivity extends BaseActivity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Farms & fields", NAV_NONE);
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
            long nf = db.num("SELECT COUNT(*) FROM field_locations WHERE parent_id=?", fid);
            c.addView(Ui.row(this, "🏡", f.s("name"), nf + (nf == 1 ? " field" : " fields") + (MapActivity.farmPhoto(this, fid) != null ? " · 🗺 farm map" : ""), "⋮", v -> menu(f)));
            for (Row fl : locations(db, fid)) {
                // line 1: what grows there and how big; line 2: when it was last screened and the field's own records
                String what = (fl.has("cname") ? (com.gpi.app.core.I18n.zh(this) && fl.has("cname_zh") ? fl.s("cname_zh") : fl.s("cname")) : "No crop set") + (fl.has("area_ha") ? " · " + Ui.fmt(fl.d("area_ha"), 2) + " ha" : "")
                        + (MapActivity.boundary(fl.s("boundary_json")) != null ? " · 🗺 mapped" : "");
                String when = (fl.l("lastscr") > 0 ? "Screened " + Ui.date(fl.l("lastscr")) : "Not screened yet")
                        + (fl.l("nmon") > 0 ? " · " + fl.l("nmon") + (fl.l("nmon") == 1 ? " record" : " records") : "");
                String sub = com.gpi.app.core.I18n.tr(this, what) + '\n' + com.gpi.app.core.I18n.tr(this, when);
                LinearLayout r = Ui.row(this, "greenhouse".equals(fl.s("type")) ? "🏠" : "🌱", fl.s("name"), sub, "⋮", v -> menu(fl));
                r.setPadding(dp(24), dp(6), 0, dp(6));
                c.addView(r);
                for (Row pl : locations(db, fl.l("id"))) {           // plots inside the field
                    String pw = (pl.has("cname") ? (com.gpi.app.core.I18n.zh(this) && pl.has("cname_zh") ? pl.s("cname_zh") : pl.s("cname")) : "No crop set")
                            + (pl.has("area_ha") ? " · " + Ui.fmt(pl.d("area_ha"), 2) + " ha" : "");
                    String pwhen = pl.l("lastscr") > 0 ? "Screened " + Ui.date(pl.l("lastscr")) : "Not screened yet";
                    LinearLayout pr = Ui.row(this, "▫️", pl.s("name"), com.gpi.app.core.I18n.tr(this, pw) + '\n' + com.gpi.app.core.I18n.tr(this, pwhen), "⋮", v -> menu(pl));
                    pr.setPadding(dp(48), dp(4), 0, dp(4));
                    c.addView(pr);
                }
            }
            c.addView(Ui.button(this, "＋ Add field / greenhouse", false, v -> Ui.pick(this, "Type", new String[]{"Field", "Greenhouse"}, t -> Pickers.addLocation(this, fid, t == 0 ? "field" : "greenhouse", this::render))));
        }
    }

    /**
     * The locations directly under one location (fields of a farm, plots of a field), with crop, the last screening
     * and the number of monitoring records; a field's figures include its plots.
     */
    private static List<Row> locations(Db db, long parentId) {
        return db.rows("SELECT l.*, c.name cname, c.name_zh cname_zh, (SELECT MAX(started_at) FROM screening_records s WHERE s.field_id=l.id "
                + "OR s.field_id IN (SELECT id FROM field_locations x WHERE x.parent_id=l.id)) lastscr, "
                + "(SELECT COUNT(*) FROM monitoring_records m WHERE m.field_id=l.id OR m.field_id IN (SELECT id FROM field_locations x WHERE x.parent_id=l.id)) nmon "
                + "FROM field_locations l LEFT JOIN crops c ON c.id=l.crop_id WHERE l.parent_id=? ORDER BY l.name", parentId);
    }

    private void menu(Row loc) {
        final long id = loc.l("id");
        boolean isField = loc.has("parent_id");
        boolean isPlot = "plot".equals(loc.s("type"));
        String[] items = isPlot
                ? new String[]{"Screen this plot", "Add monitoring record", "View monitoring records", "Set crop", "Set area (ha)", "Show on farm map", "Rename", "Delete"}
                : isField
                ? new String[]{"Screen this field", "Add plot", "Add monitoring record", "View monitoring records", "Set crop", "Set area (ha)", "Show on farm map", "Rename", "Delete"}
                : new String[]{"Open farm map", "Rename", "Delete"};
        Ui.pick(this, loc.s("name"), items, i -> {
            String a = items[i];
            Db db = Db.get(this);
            switch (a) {
                case "Add plot":
                    // a plot is a part of the field with its own records (AgriGuard: plots inside fields)
                    Pickers.addLocation(this, id, "plot", this::render);
                    break;
                case "Screen this plot":
                case "Screen this field": {
                    // the screening form fills farm, field and crop from the field
                    android.content.Intent in = new android.content.Intent(this, ScreeningActivity.class);
                    in.putExtra("field_id", id);
                    startActivity(in);
                    break;
                }
                case "Add monitoring record": {
                    String[] types = {"Trap count", "Visual observation", "Irrigation", "Fertilizer applied", "Control action", "Weather note"};
                    String[] hints = {"e.g. 12 moths in trap 3", "e.g. aphids on 5 of 20 plants", "e.g. 20 mm drip", "e.g. 50 kg/ha urea", "e.g. sprayed neem oil", "e.g. heavy rain overnight"};
                    Ui.pick(this, "Record type", types, t -> Ui.input(this, types[t], hints[t], "", InputType.TYPE_CLASS_TEXT, val -> {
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
                case "Show on farm map":
                case "Open farm map": {
                    // fields are placed on the farm's own bird's-eye photo (local GIS, DEC-58), not by GPS
                    android.content.Intent in = new android.content.Intent(this, MapActivity.class);
                    Row farmRow = com.gpi.app.core.Locations.farmOf(db, loc);
                    in.putExtra("farm_id", farmRow == null ? id : farmRow.l("id"));
                    if (isField) in.putExtra("field_id", isPlot ? loc.l("parent_id") : id);   // the map draws fields; a plot shows its field
                    startActivity(in);
                    break;
                }
                case "Rename":
                    Ui.input(this, "Rename", "Name", loc.s("name"), InputType.TYPE_CLASS_TEXT, s -> { if (!s.isEmpty()) { db.exec("UPDATE field_locations SET name=? WHERE id=?", s, id); render(); } });
                    break;
                default:
                    Ui.confirm(this, "Delete " + loc.s("name") + "?", isPlot
                            ? "Its monitoring records are deleted too. Screening records are kept without a location."
                            : isField
                            ? "Its plots and their monitoring records are deleted too. Screening records are kept without a location."
                            : "All fields of this farm and their monitoring records are deleted too. Screening records are kept without a location.", () -> {
                        db.exec("DELETE FROM field_locations WHERE id=?", id);
                        db.audit("location.delete", loc.s("name"));
                        render();
                    });
            }
        });
    }
}

package com.gpi.app;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;
import com.gpi.app.widget.FieldMapView;

import java.util.ArrayList;
import java.util.List;

/** Geographic pest intelligence (SRS 11): local coordinates only; offline tile packages come later. */
public class MapActivity extends BaseActivity {
    private Long pestId = null;
    private int days = 90;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Geographic Pest Map", NAV_NONE);
        render();
    }

    private void render() {
        LinearLayout body = scrollBody();
        if (!requireModule(LicenseManager.M_MAPS, body)) return;
        Db db = Db.get(this);
        LinearLayout f = Ui.h(this);
        TextView pc = Ui.chip(this, pestId == null ? "All pests ▾" : db.str("SELECT scientific_name FROM pests WHERE id=?", pestId) + " ▾", Ui.WHITE, Ui.TEXT);
        pc.setBackground(Ui.outline(Ui.WHITE, Ui.BORDER, dp(1), dp(14)));
        pc.setOnClickListener(v -> Ui.pick(this, "Pest", new String[]{"All pests", "Choose pest…"}, i -> {
            if (i == 0) { pestId = null; render(); } else Pickers.pest(this, null, r -> { pestId = r.l("id"); render(); });
        }));
        f.addView(pc);
        TextView dc = Ui.chip(this, "Last " + days + " days ▾", Ui.WHITE, Ui.TEXT);
        dc.setBackground(Ui.outline(Ui.WHITE, Ui.BORDER, dp(1), dp(14)));
        dc.setOnClickListener(v -> {
            int[] d = {30, 90, 365, 3650};
            Ui.pick(this, "Period", new String[]{"30 days", "90 days", "1 year", "All"}, i -> { days = d[i]; render(); });
        });
        f.addView(dc);
        body.addView(f);

        List<FieldMapView.Pt> pts = new ArrayList<>();
        for (Row l : db.rows("SELECT * FROM field_locations WHERE lat IS NOT NULL")) {
            boolean farm = !l.has("parent_id");
            pts.add(new FieldMapView.Pt(l.d("lat"), l.d("lon"), farm ? 0xFF1B5E20 : 0xFF66BB6A, farm ? 8 : 6, (farm ? "Farm: " : "Field: ") + l.s("name")));
        }
        long since = System.currentTimeMillis() - days * 86400000L;
        String sql = "SELECT s.id, s.lat, s.lon, s.risk_level, s.started_at, f.name fname FROM screening_records s LEFT JOIN field_locations f ON f.id=s.field_id WHERE s.lat IS NOT NULL AND s.started_at>=? " +
                (pestId != null ? "AND EXISTS (SELECT 1 FROM screening_observations o WHERE o.screening_id=s.id AND o.pest_id=" + pestId + ")" : "");
        int obs = 0;
        for (Row s : db.rows(sql, since)) {
            int[] col = Ui.levelColors(s.s("risk_level"));
            float radius = "Critical".equals(s.s("risk_level")) ? 26 : "High".equals(s.s("risk_level")) ? 20 : "Moderate".equals(s.s("risk_level")) ? 15 : 10;
            pts.add(new FieldMapView.Pt(s.d("lat"), s.d("lon"), col[1], radius, "Screening #" + s.s("id") + " · " + s.s("fname") + " · " + s.s("risk_level") + " · " + Ui.date(s.l("started_at"))));
            obs++;
        }
        int meas = 0;
        for (Row m : db.rows("SELECT m.*, p.scientific_name pest FROM field_measurements m LEFT JOIN pests p ON p.id=m.pest_id WHERE m.lat IS NOT NULL AND m.created_at>=?" +
                (pestId != null ? " AND m.pest_id=" + pestId : ""), since)) {
            String k = m.s("kind");
            int col = "weed".equals(k) ? Ui.WEED : "trap".equals(k) ? Ui.PEST : Ui.DISEASE;
            float rad = "trap".equals(k) ? (float) Math.min(24, 6 + m.d("value") / 5) : (float) Math.min(24, 6 + m.d("value") / 3);
            pts.add(new FieldMapView.Pt(m.d("lat"), m.d("lon"), col, rad, label(m)));
            meas++;
        }
        for (Row t : db.rows("SELECT t.*, p.scientific_name pest FROM treatments t LEFT JOIN pests p ON p.id=t.pest_id WHERE t.lat IS NOT NULL" + (pestId != null ? " AND t.pest_id=" + pestId : ""))) {
            pts.add(new FieldMapView.Pt(t.d("lat"), t.d("lon"), Ui.BLUE, 7, "Treatment #" + t.s("id") + " · " + t.s("method_type") + " " + t.s("product") + " → " + t.s("pest") + " · " + Ui.date(t.l("applied_date"))));
        }
        LinearLayout c = Ui.card(this, body);
        FieldMapView map = new FieldMapView(this);
        map.setPoints(pts);
        map.setOnTap(p -> Ui.toast(this, p.label));
        c.addView(map, Ui.lp(-1, dp(380)));
        c.addView(Ui.muted(this, obs + " screenings and " + meas + " measurements located. Larger circles = higher risk, damage, trap catch or weed cover. Tap a point for details."));
        LinearLayout lg = Ui.h(this);
        lg.addView(Ui.chip(this, "● Farm", Ui.GREEN_LIGHT, 0xFF1B5E20));
        lg.addView(Ui.levelChip(this, "Low"));
        lg.addView(Ui.levelChip(this, "Moderate"));
        lg.addView(Ui.levelChip(this, "High"));
        lg.addView(Ui.levelChip(this, "Critical"));
        c.addView(lg);
        LinearLayout lg2 = Ui.h(this);
        lg2.addView(Ui.chip(this, "● Damage", Ui.DISEASE_LIGHT, Ui.DISEASE));
        lg2.addView(Ui.chip(this, "● Trap", Ui.PEST_LIGHT, Ui.PEST));
        lg2.addView(Ui.chip(this, "● Weeds", Ui.WEED_LIGHT, Ui.WEED));
        lg2.addView(Ui.chip(this, "● Treatment", Ui.BLUE_LIGHT, Ui.BLUE));
        c.addView(lg2);
        body.addView(Ui.button(this, "🗺  Export GeoJSON (fields, screenings, measurements, treatments)", false, v -> exportGeoJson()));
        LinearLayout n = Ui.card(this, body);
        n.addView(Ui.text(this, "Offline map packages", 15, Ui.TEXT, true));
        n.addView(Ui.muted(this, "This view plots GPS coordinates without a background map. Base maps will be installed manually as offline packages (MBTiles) in a later phase; no online tile service is used."));
    }

    private static String label(Row m) {
        String k = m.s("kind");
        String v = "trap".equals(k) ? (int) m.d("value") + " insects/trap" : Ui.fmt(m.d("value"), 1) + ("weed".equals(k) ? "% weed cover" : "% leaf damage");
        return v + (m.has("pest") ? " · " + m.s("pest") : "") + " · " + Ui.date(m.l("created_at"));
    }

    /** RFC 7946 FeatureCollection of every located record; opens in QGIS, Leaflet or the GPI desktop app. */
    private void exportGeoJson() {
        try {
            Db db = Db.get(this);
            org.json.JSONArray feats = new org.json.JSONArray();
            for (Row l : db.rows("SELECT * FROM field_locations WHERE lat IS NOT NULL"))
                feats.put(feature(l.d("lon"), l.d("lat"), new org.json.JSONObject().put("layer", l.has("parent_id") ? "field" : "farm").put("id", l.l("id")).put("name", l.s("name")).put("area_ha", l.has("area_ha") ? l.d("area_ha") : null)));
            for (Row s : db.rows("SELECT s.*, (SELECT group_concat(o.pest_name, '; ') FROM screening_observations o WHERE o.screening_id=s.id) pests FROM screening_records s WHERE s.lat IS NOT NULL"))
                feats.put(feature(s.d("lon"), s.d("lat"), new org.json.JSONObject().put("layer", "screening").put("id", s.l("id")).put("date", Ui.time(s.l("started_at"))).put("risk", s.s("risk_level"))
                        .put("damage_percent", s.has("damage_percent") ? s.d("damage_percent") : null).put("infestation_level", s.l("infestation_level")).put("pests", s.s("pests"))));
            for (Row m : db.rows("SELECT m.*, p.scientific_name pest, c.name crop FROM field_measurements m LEFT JOIN pests p ON p.id=m.pest_id LEFT JOIN crops c ON c.id=m.crop_id WHERE m.lat IS NOT NULL"))
                feats.put(feature(m.d("lon"), m.d("lat"), new org.json.JSONObject().put("layer", "measurement_" + m.s("kind")).put("id", m.l("id")).put("date", Ui.time(m.l("created_at")))
                        .put("value", m.d("value")).put("unit", m.s("unit")).put("organism", m.s("pest")).put("crop", m.s("crop"))));
            for (Row t : db.rows("SELECT t.*, p.scientific_name pest, c.name crop FROM treatments t LEFT JOIN pests p ON p.id=t.pest_id LEFT JOIN crops c ON c.id=t.crop_id WHERE t.lat IS NOT NULL"))
                feats.put(feature(t.d("lon"), t.d("lat"), new org.json.JSONObject().put("layer", "treatment").put("id", t.l("id")).put("date", Ui.time(t.l("applied_date"))).put("method", t.s("method_type"))
                        .put("product", t.s("product")).put("target", t.s("pest")).put("crop", t.s("crop")).put("efficacy", t.has("efficacy") ? t.d("efficacy") : null)));
            org.json.JSONObject fc = new org.json.JSONObject().put("type", "FeatureCollection").put("name", "GPI field data").put("features", feats);
            java.io.File f = new java.io.File(com.gpi.app.core.Paths.exports(this), "gpi_map_" + System.currentTimeMillis() + ".geojson");
            java.io.FileOutputStream out = new java.io.FileOutputStream(f);
            out.write(fc.toString(1).getBytes("UTF-8"));
            out.close();
            db.audit("export.geojson", f.getName() + " · " + feats.length() + " features");
            Ui.info(this, "GeoJSON exported", feats.length() + " features saved to:\n" + f.getAbsolutePath() + "\n\nCopy it by USB or share it to open in QGIS, Leaflet or the GPI desktop application.");
        } catch (Exception e) {
            Ui.toast(this, "Export failed: " + e.getMessage());
        }
    }

    private static org.json.JSONObject feature(double lon, double lat, org.json.JSONObject props) throws org.json.JSONException {
        return new org.json.JSONObject().put("type", "Feature")
                .put("geometry", new org.json.JSONObject().put("type", "Point").put("coordinates", new org.json.JSONArray().put(lon).put(lat)))
                .put("properties", props);
    }
}

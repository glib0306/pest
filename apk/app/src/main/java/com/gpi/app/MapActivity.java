package com.gpi.app;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.ai.ImageTools;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.IO;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Photo;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.widget.Farm3DView;
import com.gpi.app.widget.FarmMapView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Farm map (SRS 11) as a small GIS: the base layer is a bird's-eye photo of the farm (drone, aerial or any overhead
 * picture), the vector layer is each field's boundary drawn on that photo, and a thematic layer colours every field
 * by pest pressure, risk forecast, crop or treatments. Positions are photo coordinates, so no GPS fix, map service
 * or internet is needed. Boundaries are stored in field_locations.boundary_json as
 * {"space": "image", "pts": [[x, y], ...]} with x and y from 0 to 1 of the photo's width and height.
 * The 3D view ({@link Farm3DView}) shows the same photo as a ground slab with each field raised as a block whose
 * height and colour show the layer; fields are drawn in the 2D view.
 */
public class MapActivity extends BaseActivity {
    private static final String[] LAYERS = {"Pest pressure", "Risk forecast", "Crops", "Treatments"};
    private static final int[] CROP_COLORS = {0xFF2E7D32, 0xFFF9A825, 0xFF6A1B9A, 0xFF00838F, 0xFFD84315, 0xFF5D4037, 0xFF1565C0, 0xFFAD1457, 0xFF9E9D24, 0xFF4527A0};
    private static final int NO_DATA = 0xFF90A4AE;
    private static final String[] HEIGHT_NOTE = {"Block height shows the pest pressure of the latest screening.", "Block height shows the forecast risk.",
            "Blocks show the crop of each field.", "Block height shows the number of treatments."};

    private Row farm;
    private int layer = 0;
    private int days = 90;
    private Long pestId = null;
    private long selected = -1;
    private Long drawFor = null;          // field whose boundary is being drawn
    private FarmMapView map;
    private Farm3DView map3d;
    private boolean view3d;
    private LinearLayout infoBox, drawBar;
    private TextView selChip;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Farm Map", NAV_NONE);
        long fid = Prefs.sp(this).getLong("map_farm", -1);
        Db db = Db.get(this);
        farm = db.row("SELECT * FROM field_locations WHERE id=? AND parent_id IS NULL", fid);
        if (getIntent().hasExtra("farm_id")) {   // opened from Screening or Farms & fields
            Row f = db.row("SELECT * FROM field_locations WHERE id=? AND parent_id IS NULL", getIntent().getLongExtra("farm_id", 0));
            if (f != null) farm = f;
        }
        if (farm == null) farm = db.row("SELECT * FROM field_locations WHERE parent_id IS NULL ORDER BY name LIMIT 1");
        if (getIntent().hasExtra("field_id")) {
            long fl = getIntent().getLongExtra("field_id", 0);
            Row r = db.row("SELECT boundary_json FROM field_locations WHERE id=?", fl);
            if (r != null && boundary(r.s("boundary_json")) == null && farmPhoto(this, farm.l("id")) != null) drawFor = fl; else selected = fl;
        }
        layer = Math.max(0, Math.min(LAYERS.length - 1, Prefs.sp(this).getInt("map_layer", 0)));
        view3d = Prefs.sp(this).getBoolean("map_3d", true);
        render();
    }

    private File photoFile() { return farm == null ? null : new File(Paths.maps(this), "farm_" + farm.l("id") + ".jpg"); }

    private void render() {
        LinearLayout body = scrollBody();
        Db db = Db.get(this);
        if (farm == null) {
            Ui.hero(this, body, R.drawable.mi_map, "Farm Map", "Bird's-eye view · Field boundaries · Pest layers",
                    "Add a farm and its fields first. Then add a bird's-eye photo of the farm and draw each field on it.");
            body.addView(Ui.button(this, "🏡  Farms & fields", true, v -> open(FarmsActivity.class)));
            return;
        }

        // ---------- controls: farm, layer, period, organism ----------
        LinearLayout f = Ui.h(this);
        boolean show3d = view3d && drawFor == null;   // fields are drawn in 2D
        f.addView(segment("2D", !show3d, v -> setView3d(false)));
        f.addView(segment("3D", show3d, v -> setView3d(true)));
        f.addView(chip("🏡 " + farm.s("name") + " ▾", v -> Pickers.farm(this, r -> {
            farm = r; selected = -1; drawFor = null;
            Prefs.sp(this).edit().putLong("map_farm", r.l("id")).apply();
            render();
        }, this::render)));
        f.addView(chip(com.gpi.app.core.I18n.tr(this, LAYERS[layer]) + " ▾", v -> Ui.pick(this, "Layer", LAYERS, i -> {
            layer = i;
            Prefs.sp(this).edit().putInt("map_layer", i).apply();
            render();
        })));
        if (layer != 2) {
            f.addView(chip(days >= 3650 ? "All time ▾" : "Last " + days + " days ▾", v -> {
                int[] d = {30, 90, 365, 3650};
                Ui.pick(this, "Period", new String[]{"30 days", "90 days", "1 year", "All"}, i -> { days = d[i]; render(); });
            }));
        }
        if (layer == 0 || layer == 1) {
            f.addView(chip(pestId == null ? "All organisms ▾" : db.str("SELECT scientific_name FROM pests WHERE id=?", pestId) + " ▾",
                    v -> Ui.pick(this, "Organism", new String[]{"All organisms", "Choose…"}, i -> {
                        if (i == 0) { pestId = null; render(); } else Pickers.pest(this, null, r -> { pestId = r.l("id"); render(); });
                    })));
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(f);
        body.addView(hs);

        // ---------- the map ----------
        LinearLayout c = Ui.card(this, body);
        c.setPadding(dp(6), dp(6), dp(6), dp(10));
        map = new FarmMapView(this);
        File pf = photoFile();
        Bitmap photo = pf != null && pf.isFile() ? ImageTools.load(pf.getAbsolutePath(), 2048) : null;
        if (photo != null) map.setPhoto(photo);
        List<Row> fields = db.rows("SELECT l.*, " + (com.gpi.app.core.I18n.zh(this) ? "COALESCE(c.name_zh, c.name)" : "c.name") + " cname " +   // crop name in the interface language
                "FROM field_locations l LEFT JOIN crops c ON c.id=l.crop_id WHERE l.parent_id=? ORDER BY l.name", farm.l("id"));
        Map<Long, int[]> legendCrops = new LinkedHashMap<>();
        Map<String, Integer> legendNames = new LinkedHashMap<>();
        List<FarmMapView.Area> areas = new ArrayList<>();
        android.util.LongSparseArray<Float> heights = new android.util.LongSparseArray<>();
        for (Row fl : fields) {
            float[] pts = boundary(fl.s("boundary_json"));
            Theme t = theme(db, fl, legendCrops, legendNames);
            areas.add(new FarmMapView.Area(fl.l("id"), fl.s("name"), t.badge, pts == null ? new float[0] : pts, t.color));
            heights.put(fl.l("id"), t.height);
        }
        map.setAreas(areas);
        map.setSelected(selected);
        List<FarmMapView.Mark> marks = marks(db, fields);
        map.setMarks(marks);
        map.setOnArea(a -> { selected = a == null ? -1 : a.id; showInfo(a == null ? null : fieldRow(fields, a.id)); });
        map3d = null;
        if (show3d) {
            map3d = new Farm3DView(this);
            if (photo != null) map3d.setPhoto(photo);
            map3d.setAreas(areas, heights);
            map3d.setMarks(marks);
            map3d.setSelected(selected);
            map3d.setOnArea(a -> { selected = a == null ? -1 : a.id; showInfo(a == null ? null : fieldRow(fields, a.id)); });
        }
        FrameLike frame = new FrameLike(show3d ? map3d : map);
        int mapH = Math.min(dp(show3d ? 400 : 420), Math.round(getResources().getDisplayMetrics().heightPixels * 0.5f));
        c.addView(frame.root, Ui.lp(-1, mapH));
        if (show3d) {
            TextView how = Ui.text(this, com.gpi.app.core.I18n.tr(this, HEIGHT_NOTE[layer]) + " " + com.gpi.app.core.I18n.tr(this, "Drag to move · pinch to zoom · twist two fingers to rotate · slide two fingers up or down to tilt · double-tap for the whole farm."), 12.5f, Ui.MUTED, false);
            how.setPadding(dp(6), dp(8), dp(6), 0);
            c.addView(how);
            c.addView(Ui.buttonRow(this,
                    Ui.button(this, "🗺  Top view", false, v -> map3d.topView()),
                    Ui.button(this, "⟲  Whole farm", false, v -> map3d.home())));
        }
        if (!map.hasPhoto()) {
            TextView hint = Ui.text(this, "No bird's-eye photo yet: add one below. Until then fields are drawn on a plain sheet.", 12.5f, Ui.MUTED, false);
            hint.setPadding(dp(6), dp(8), dp(6), 0);
            c.addView(hint);
        }

        drawBar = Ui.v(this);
        c.addView(drawBar);
        if (drawFor != null) startDrawing(fieldRow(fields, drawFor));

        // legend
        c.addView(legend(legendNames));

        infoBox = Ui.v(this);
        body.addView(infoBox);
        if (selected >= 0) showInfo(fieldRow(fields, selected));

        // ---------- base layer and fields ----------
        body.addView(Ui.buttonRow(this,
                Ui.button(this, "🖼  " + (map.hasPhoto() ? "Change photo" : "Add bird's-eye photo"), !map.hasPhoto(), v -> choosePhoto()),
                Ui.button(this, "✂  Draw a field", map.hasPhoto(), v -> chooseFieldToDraw(fields))));

        LinearLayout list = Ui.card(this, body);
        list.addView(Ui.title(this, "📋  Fields of " + farm.s("name")));
        if (fields.isEmpty()) list.addView(Ui.muted(this, "No fields yet. Add them under Farms & fields, or tap \"Draw a field\" and create one."));
        int drawn = 0;
        for (Row fl : fields) {
            boolean has = boundary(fl.s("boundary_json")) != null;
            if (has) drawn++;
            final long id = fl.l("id");
            String sub = (fl.has("cname") ? fl.s("cname") : "No crop set") + (fl.has("area_ha") ? " · " + Ui.fmt(fl.d("area_ha"), 2) + " ha" : "")
                    + " · " + (has ? "boundary drawn" : "not drawn yet");
            list.addView(Ui.row(this, "greenhouse".equals(fl.s("type")) ? "🏠" : "🌱", fl.s("name"), sub, has ? "›" : "✂", v -> {
                if (!has) { drawFor = id; render(); return; }
                selected = id;
                map.setSelected(id);
                if (map3d != null) map3d.setSelected(id);
                showInfo(fl);
            }));
        }
        if (!fields.isEmpty()) list.addView(Ui.muted(this, drawn + " of " + fields.size() + " fields drawn on the map."));

        body.addView(Ui.button(this, "🗺  Export GIS layer (GeoJSON)", false, v -> exportGeoJson(fields)));
        LinearLayout n = Ui.card(this, body);
        n.addView(Ui.text(this, "How it works", 15, Ui.TEXT, true));
        n.addView(Ui.muted(this, "1. Add a bird's-eye photo of the farm: a drone or aerial photo, a satellite screenshot, or a photo from a hill or roof. "
                + "It is kept on this phone only.\n2. Draw each field: tap its corners on the photo, then Save. Pinch to zoom for precise corners; double-tap to see the whole farm.\n"
                + "3. Choose a layer: fields are coloured by the latest screening, the risk forecast, the crop or the treatments.\n\n"
                + "No GPS, map service or internet is used. Photos can also be copied by USB into " + Paths.maps(this).getAbsolutePath()));
    }

    /** Answer of {@link #pickPoint}: the spot on the farm photo (0..1), or null and null when the mark was removed. */
    public interface OnPoint { void point(Float x, Float y); }

    /** Farm photo of a farm (GPI/Maps/farm_<id>.jpg), or null when none was added. */
    public static File farmPhoto(android.content.Context c, long farmId) {
        File f = new File(Paths.maps(c), "farm_" + farmId + ".jpg");
        return f.isFile() ? f : null;
    }

    /**
     * Local GIS instead of GPS (DEC-58): shows the farm photo framed on the field, with all field outlines, and lets
     * the user tap the spot where the record was made. The position is stored in photo coordinates, so it needs no
     * satellite fix, no location permission and no internet, and appears on the Farm Map.
     */
    public static void pickPoint(android.app.Activity a, Row farm, Row field, Float x, Float y, OnPoint cb) {
        File pf = farm == null ? null : farmPhoto(a, farm.l("id"));
        if (pf == null) {
            Ui.confirm(a, "No farm photo yet", "Add a bird's-eye photo of the farm in Farm Map first; then you can mark spots on it. Open Farm Map now?", () -> {
                Intent in = new Intent(a, MapActivity.class);
                if (farm != null) in.putExtra("farm_id", farm.l("id"));
                a.startActivity(in);
            });
            return;
        }
        FarmMapView v = new FarmMapView(a);
        v.setPhoto(ImageTools.load(pf.getAbsolutePath(), 2048));
        List<FarmMapView.Area> areas = new ArrayList<>();
        float[] own = null;
        for (Row fl : Db.get(a).rows("SELECT * FROM field_locations WHERE parent_id=?", farm.l("id"))) {
            float[] pts = boundary(fl.s("boundary_json"));
            if (pts == null) continue;
            boolean mine = field != null && fl.l("id") == field.l("id");
            if (mine) own = pts;
            areas.add(new FarmMapView.Area(fl.l("id"), fl.s("name"), null, pts, mine ? Ui.GREEN : NO_DATA));
        }
        v.setAreas(areas);
        if (field != null) v.setSelected(field.l("id"));
        v.fitTo(own);
        v.setPin(x, y);
        final Float[] at = {x, y};
        TextView hint = Ui.text(a, field != null && own == null
                ? "This field is not drawn on the farm map yet. Tap the spot anyway, and draw the field in Farm Map later."
                : "Tap the spot where you found it. Pinch to zoom; double-tap to see the whole farm.", 13, Ui.MUTED, false);
        hint.setPadding(Ui.dp(a, 4), 0, Ui.dp(a, 4), Ui.dp(a, 8));
        LinearLayout box = Ui.v(a);
        box.setPadding(Ui.dp(a, 14), Ui.dp(a, 4), Ui.dp(a, 14), 0);
        box.addView(hint);
        android.widget.FrameLayout fr = new android.widget.FrameLayout(a);
        fr.setBackground(Ui.round(0xFF1F2A22, Ui.dp(a, 12)));
        fr.setClipToOutline(true);
        fr.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -1));
        box.addView(fr, Ui.lp(-1, Ui.dp(a, 360)));
        androidx.appcompat.app.AlertDialog.Builder b = new androidx.appcompat.app.AlertDialog.Builder(a)
                .setTitle(com.gpi.app.core.I18n.tr(a, "Mark on the farm map") + (field != null ? " · " + field.s("name") : ""))
                .setView(box)
                .setPositiveButton(com.gpi.app.core.I18n.tr(a, "OK"), (d, w) -> cb.point(at[0], at[1]))
                .setNegativeButton(com.gpi.app.core.I18n.tr(a, "Cancel"), null);
        if (x != null) b.setNeutralButton(com.gpi.app.core.I18n.tr(a, "Remove mark"), (d, w) -> cb.point(null, null));
        final androidx.appcompat.app.AlertDialog dlg = b.create();
        v.startPointing((px, py) -> { at[0] = px; at[1] = py; dlg.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setEnabled(true); });
        dlg.show();
        dlg.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setEnabled(at[0] != null);
    }

    private TextView chip(String text, View.OnClickListener l) {
        TextView t = Ui.chip(this, text, Ui.SURFACE, Ui.TEXT);
        t.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
        t.setOnClickListener(l);
        return t;
    }

    /** The map in a frame with a small layer name in the corner. */
    private final class FrameLike {
        final android.widget.FrameLayout root;
        FrameLike(View v) {
            root = new android.widget.FrameLayout(MapActivity.this);
            root.setBackground(Ui.round(0xFF1F2A22, dp(14)));
            root.setClipToOutline(true);
            root.addView(v, new android.widget.FrameLayout.LayoutParams(-1, -1));
            TextView tag = Ui.text(MapActivity.this, com.gpi.app.core.I18n.tr(MapActivity.this, LAYERS[layer]) + (v instanceof Farm3DView ? " · 3D" : ""), 12, Ui.WHITE, true);
            tag.setBackground(Ui.round(0x99000000, dp(10)));
            tag.setPadding(dp(8), dp(3), dp(8), dp(3));
            android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
            lp.setMargins(dp(8), dp(8), 0, 0);
            root.addView(tag, lp);
            // the selected field, shown on the map itself: its card is below the map, out of sight
            selChip = Ui.text(MapActivity.this, "", 13, 0xFF15201A, true);
            selChip.setBackground(Ui.round(0xF2FFFFFF, dp(14)));
            selChip.setPadding(dp(12), dp(8), dp(12), dp(8));
            selChip.setElevation(dp(2));
            selChip.setVisibility(View.GONE);
            selChip.setOnClickListener(x -> scrollToInfo());
            android.widget.FrameLayout.LayoutParams sp = new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            sp.setMargins(dp(10), 0, dp(10), dp(10));
            root.addView(selChip, sp);
        }
    }

    /**
     * Spots marked on the farm photo in the chosen period: screenings in the colour of their risk level, field
     * measurements in blue.
     */
    private List<FarmMapView.Mark> marks(Db db, List<Row> fields) {
        List<FarmMapView.Mark> out = new ArrayList<>();
        if (fields.isEmpty()) return out;
        long since = days >= 3650 ? 0 : System.currentTimeMillis() - days * 86400000L;
        String under = com.gpi.app.core.Locations.under(farm.l("id"));
        String in = under.substring(1, under.length() - 1);   // the farm, its fields and plots (without the outer brackets)
        String pf = pestId == null ? "" : " AND EXISTS (SELECT 1 FROM screening_observations o WHERE o.screening_id=s.id AND o.pest_id=" + pestId + ")";
        for (Row r : db.rows("SELECT s.map_x, s.map_y, s.risk_level FROM screening_records s WHERE s.map_x IS NOT NULL AND s.field_id IN (" + in + ") AND s.started_at>=?" + pf, since))
            out.add(new FarmMapView.Mark((float) r.d("map_x"), (float) r.d("map_y"), Ui.levelColors(r.s("risk_level"))[1]));
        if (pestId == null)
            for (Row r : db.rows("SELECT map_x, map_y FROM field_measurements WHERE map_x IS NOT NULL AND field_id IN (" + in + ") AND created_at>=?", since))
                out.add(new FarmMapView.Mark((float) r.d("map_x"), (float) r.d("map_y"), 0xFF1565C0));
        return out;
    }

    private static Row fieldRow(List<Row> fields, long id) {
        for (Row r : fields) if (r.l("id") == id) return r;
        return null;
    }

    /** Polygon from boundary_json in photo space, or null. */
    static float[] boundary(String json) {
        if (json == null || json.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(json);
            if (!"image".equals(o.optString("space"))) return null;
            JSONArray a = o.getJSONArray("pts");
            if (a.length() < 3) return null;
            float[] p = new float[a.length() * 2];
            for (int i = 0; i < a.length(); i++) { p[2 * i] = (float) a.getJSONArray(i).getDouble(0); p[2 * i + 1] = (float) a.getJSONArray(i).getDouble(1); }
            return p;
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ thematic layers

    private static final class Theme { int color = NO_DATA; String badge; float height; }

    /** Block height in the 3D view (0..1) for a risk level: Low, Moderate, High, Critical. */
    static float levelHeight(String lvl) {
        String l = lvl == null ? "" : lvl.toLowerCase(Locale.US);
        return l.startsWith("crit") ? 1f : l.startsWith("high") ? 0.72f : l.startsWith("mod") || l.startsWith("med") ? 0.45f : l.startsWith("low") ? 0.2f : 0f;
    }

    private Theme theme(Db db, Row fl, Map<Long, int[]> crops, Map<String, Integer> legend) {
        Theme t = new Theme();
        long id = fl.l("id");
        long since = days >= 3650 ? 0 : System.currentTimeMillis() - days * 86400000L;
        String pf = pestId == null ? "" : " AND EXISTS (SELECT 1 FROM screening_observations o WHERE o.screening_id=s.id AND o.pest_id=" + pestId + ")";
        switch (layer) {
            case 0: {
                String lvl = db.str("SELECT risk_level FROM screening_records s WHERE s.field_id IN " + com.gpi.app.core.Locations.UNDER + " AND s.started_at>=?" + pf + " ORDER BY s.started_at DESC LIMIT 1", id, since);
                if (lvl != null && !lvl.isEmpty()) { t.color = Ui.levelColors(lvl)[1]; t.badge = I18nLevel(lvl); t.height = levelHeight(lvl); legend.put(lvl, t.color); }
                else legend.put("No screening", NO_DATA);
                break;
            }
            case 1: {
                String lvl = db.str("SELECT risk_level FROM prediction_records WHERE field_id IN " + com.gpi.app.core.Locations.UNDER + " AND created_at>=?" + (pestId == null ? "" : " AND pest_id=" + pestId)
                        + " ORDER BY created_at DESC LIMIT 1", id, since);
                if (lvl != null && !lvl.isEmpty()) { t.color = Ui.levelColors(lvl)[1]; t.badge = I18nLevel(lvl); t.height = levelHeight(lvl); legend.put(lvl, t.color); }
                else legend.put("No forecast", NO_DATA);
                break;
            }
            case 2: {
                if (fl.has("crop_id")) {
                    long cid = fl.l("crop_id");
                    if (!crops.containsKey(cid)) crops.put(cid, new int[]{CROP_COLORS[crops.size() % CROP_COLORS.length]});
                    t.color = crops.get(cid)[0];
                    t.height = 0.12f;
                    legend.put(fl.s("cname"), t.color);
                } else legend.put("No crop set", NO_DATA);
                break;
            }
            default: {
                long n = db.num("SELECT COUNT(*) FROM treatments WHERE field_id IN " + com.gpi.app.core.Locations.UNDER + " AND applied_date>=?", id, since);
                if (n > 0) { t.color = n >= 3 ? 0xFF0D47A1 : n == 2 ? 0xFF1976D2 : 0xFF64B5F6; t.badge = String.valueOf(n); t.height = Math.min(n, 4) / 4f; legend.put(n >= 3 ? "3 or more" : n + (n == 1 ? " treatment" : " treatments"), t.color); }
                else legend.put("No treatment", NO_DATA);
            }
        }
        return t;
    }

    private String I18nLevel(String lvl) { return com.gpi.app.core.I18n.tr(this, lvl); }

    private View legend(Map<String, Integer> items) {
        LinearLayout lg = Ui.h(this);
        lg.setPadding(0, dp(8), 0, 0);
        String[] order = {"Low", "Moderate", "High", "Critical"};
        List<String> keys = new ArrayList<>();
        if (layer <= 1) for (String o : order) for (String k : items.keySet()) if (k.equalsIgnoreCase(o) && !keys.contains(k)) keys.add(k);
        for (String k : items.keySet()) if (!keys.contains(k)) keys.add(k);
        for (String k : keys) {
            int col = items.get(k);
            TextView dot = Ui.chip(this, "● " + com.gpi.app.core.I18n.tr(this, k), Ui.SURFACE, col);
            dot.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(12)));
            lg.addView(dot);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(lg);
        return hs;
    }

    // ------------------------------------------------------------------ selected field

    private void scrollToInfo() {
        View v = infoBox;
        int y = 0;
        while (v != null && !(v instanceof android.widget.ScrollView)) {
            y += v.getTop();
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        if (v != null) ((android.widget.ScrollView) v).smoothScrollTo(0, y - dp(8));
    }

    private void showInfo(Row fl) {
        if (infoBox == null) return;
        infoBox.removeAllViews();
        if (selChip != null) {
            selChip.setVisibility(fl == null ? View.GONE : View.VISIBLE);
            if (fl != null) {
                Row last = Db.get(this).row("SELECT risk_level FROM screening_records WHERE field_id IN " + com.gpi.app.core.Locations.UNDER + " ORDER BY started_at DESC LIMIT 1", fl.l("id"));
                String lvl = last == null || !last.has("risk_level") ? null : I18nLevel(last.s("risk_level"));
                String line = fl.s("name") + (fl.has("cname") ? " · " + com.gpi.app.core.I18n.tr(this, fl.s("cname")) : "")
                        + (lvl == null ? "" : " · " + lvl) + "   " + com.gpi.app.core.I18n.tr(this, "Details ›");
                selChip.setText(line);
            }
        }
        if (fl == null) return;
        Db db = Db.get(this);
        long id = fl.l("id");
        LinearLayout c = Ui.card(this, infoBox);
        c.addView(Ui.title(this, ("greenhouse".equals(fl.s("type")) ? "🏠  " : "🌱  ") + fl.s("name")));
        c.addView(Ui.kv(this, "Crop", fl.has("cname") ? fl.s("cname") : "Not set"));
        String vname = db.str("SELECT v.name FROM screening_records s JOIN varieties v ON v.id=s.variety_id WHERE s.field_id IN " + com.gpi.app.core.Locations.UNDER + " ORDER BY s.started_at DESC LIMIT 1", id);
        if (vname != null) c.addView(Ui.kv(this, "Variety", vname));
        if (fl.has("area_ha")) c.addView(Ui.kv(this, "Area", Ui.fmt(fl.d("area_ha"), 2) + " ha"));
        Row s = db.row("SELECT s.*, (SELECT group_concat(o.pest_name, ', ') FROM screening_observations o WHERE o.screening_id=s.id) pests FROM screening_records s WHERE s.field_id IN " + com.gpi.app.core.Locations.UNDER + " ORDER BY s.started_at DESC LIMIT 1", id);
        if (s == null) c.addView(Ui.kv(this, "Last screening", "Never"));
        else {
            c.addView(Ui.kv(this, "Last screening", Ui.date(s.l("started_at")) + (s.has("risk_level") ? " · " + s.s("risk_level") : "")));
            if (s.has("pests")) c.addView(Ui.kv(this, "Found", s.s("pests")));
            if (s.has("damage_percent")) c.addView(Ui.kv(this, "Damage", Ui.fmt(s.d("damage_percent"), 1) + " %"));
        }
        Row p = db.row("SELECT pr.risk_level, pr.created_at, p.scientific_name FROM prediction_records pr LEFT JOIN pests p ON p.id=pr.pest_id WHERE pr.field_id IN " + com.gpi.app.core.Locations.UNDER + " ORDER BY pr.created_at DESC LIMIT 1", id);
        if (p != null) c.addView(Ui.kv(this, "Risk forecast", p.s("risk_level") + (p.has("scientific_name") ? " · " + p.s("scientific_name") : "") + " · " + Ui.date(p.l("created_at"))));
        long nt = db.num("SELECT COUNT(*) FROM treatments WHERE field_id IN " + com.gpi.app.core.Locations.UNDER + "", id);
        c.addView(Ui.kv(this, "Treatments", String.valueOf(nt)));
        float[] b = boundary(fl.s("boundary_json"));
        if (b != null) c.addView(Ui.muted(this, String.format(Locale.US, "Boundary: %d corners, %.1f %% of the photo.", b.length / 2, FarmMapView.share(b) * 100)));
        c.addView(Ui.buttonRow(this,
                Ui.button(this, "✂  " + (b == null ? "Draw boundary" : "Redraw"), false, v -> { drawFor = id; render(); }),
                Ui.button(this, "📋  Screen this field", true, v -> {
                    Intent in = new Intent(this, ScreeningActivity.class);
                    in.putExtra("field_id", id);
                    startActivity(in);
                })));
    }

    // ------------------------------------------------------------------ drawing

    private void chooseFieldToDraw(List<Row> fields) {
        String[] names = new String[fields.size() + 1];
        for (int i = 0; i < fields.size(); i++) names[i] = fields.get(i).s("name") + (boundary(fields.get(i).s("boundary_json")) != null ? "  (redraw)" : "");
        names[fields.size()] = "＋ New field…";
        Ui.pick(this, "Draw which field?", names, i -> {
            if (i < fields.size()) { drawFor = fields.get(i).l("id"); render(); return; }
            Ui.pick(this, "Type", new String[]{"Field", "Greenhouse"}, t -> Pickers.addLocation(this, farm.l("id"), t == 0 ? "field" : "greenhouse", () -> {
                Row last = Db.get(this).row("SELECT id FROM field_locations WHERE parent_id=? ORDER BY id DESC LIMIT 1", farm.l("id"));
                drawFor = last == null ? null : last.l("id");
                render();
            }));
        });
    }

    private void startDrawing(Row fl) {
        if (fl == null) { drawFor = null; return; }
        drawBar.removeAllViews();
        drawBar.setPadding(0, dp(8), 0, 0);
        final TextView status = Ui.text(this, "Drawing " + fl.s("name") + ": tap the corners of the field on the photo.", 13.5f, Ui.GREEN_DARK, true);
        status.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(12)));
        status.setPadding(dp(12), dp(8), dp(12), dp(8));
        drawBar.addView(status);
        final long id = fl.l("id");
        map.startDrawing(n -> {
            String msg = com.gpi.app.core.I18n.tr(this, "Drawing") + " " + fl.s("name") + ": " + n + " "
                    + com.gpi.app.core.I18n.tr(this, n >= 3 ? "corners. Tap Save when the outline is complete." : "corners (at least 3).");
            status.setText(msg);
        });
        LinearLayout r = Ui.h(this);
        r.addView(Ui.button(this, "↺  Undo", false, v -> map.undoCorner()), Ui.weight(1));
        r.addView(Ui.button(this, "✕  Cancel", false, v -> { drawFor = null; render(); }), Ui.weight(1));
        r.addView(Ui.button(this, "✔  Save", true, v -> {
            float[] p = map.draft();
            if (p.length < 6) { Ui.toast(this, "Tap at least 3 corners."); return; }
            try {
                JSONArray a = new JSONArray();
                for (int i = 0; i < p.length / 2; i++)
                    a.put(new JSONArray().put(Math.round(p[2 * i] * 10000) / 10000.0).put(Math.round(p[2 * i + 1] * 10000) / 10000.0));
                String json = new JSONObject().put("space", "image").put("pts", a).toString();
                Db db = Db.get(this);
                db.exec("UPDATE field_locations SET boundary_json=? WHERE id=?", json, id);
                db.audit("map.boundary", fl.s("name") + " · " + p.length / 2 + " corners");
                drawFor = null;
                selected = id;
                Ui.toast(this, "Boundary saved.");
                render();
            } catch (Exception e) {
                Ui.toast(this, "Not saved: " + e.getMessage());
            }
        }), Ui.weight(1));
        drawBar.addView(r);
    }

    // ------------------------------------------------------------------ bird's-eye photo

    private void choosePhoto() {
        File[] usb = Paths.maps(this).listFiles((d, n) -> n.toLowerCase(Locale.ROOT).matches(".*\\.(jpe?g|png)$") && !n.startsWith("farm_"));
        List<String> items = new ArrayList<>();
        items.add("From the gallery (drone, aerial or satellite picture)");
        items.add("Take a photo (from a hill, roof or tower)");
        items.add("Sample farm picture (illustration)");
        if (usb != null && usb.length > 0) items.add("From the GPI/Maps folder (copied by USB)");
        if (map.hasPhoto()) items.add("Remove the photo");
        Ui.pick(this, "Bird's-eye photo of " + farm.s("name"), items.toArray(new String[0]), i -> {
            String it = items.get(i);
            if (it.startsWith("From the gallery")) Photo.gallery(this);
            else if (it.startsWith("Take a photo")) Photo.camera(this);
            else if (it.startsWith("Sample farm")) useSample();
            else if (it.startsWith("From the GPI/Maps")) {
                String[] names = new String[usb.length];
                for (int k = 0; k < usb.length; k++) names[k] = usb[k].getName();
                Ui.pick(this, "Picture", names, k -> setPhoto(usb[k]));
            } else Ui.confirm(this, "Remove the photo?", "Field boundaries are kept; they are drawn on a plain sheet until a new photo is added.", () -> {
                File pf = photoFile();
                if (pf != null && pf.delete()) Ui.toast(this, "Photo removed.");
                render();
            });
        });
    }

    /** The bundled sample farm picture, to try the map before a real bird's-eye photo is available. */
    private void useSample() {
        File raw = new File(Paths.images(this), "map_sample_" + System.currentTimeMillis() + ".tmp");
        try (InputStream in = getAssets().open("maps/sample_farm.jpg")) {
            IO.copy(in, raw);
            setPhoto(raw);
        } catch (Exception e) {
            Ui.toast(this, "Photo error: " + e.getMessage());
        } finally {
            if (raw.isFile() && !raw.delete()) raw.deleteOnExit();
        }
    }

    private void setView3d(boolean on) {
        if (on && drawFor != null) { Ui.toast(this, "Finish or cancel the drawing first."); return; }
        view3d = on;
        Prefs.sp(this).edit().putBoolean("map_3d", on).apply();
        render();
    }

    private TextView segment(String text, boolean on, View.OnClickListener l) {
        TextView t = Ui.chip(this, text, on ? Ui.GREEN : Ui.SURFACE, on ? Ui.WHITE : Ui.TEXT);
        t.setBackground(on ? Ui.round(Ui.GREEN, dp(14)) : Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
        t.setOnClickListener(l);
        return t;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || farm == null) return;
        try {
            if (req == Photo.REQ_CAMERA) {
                File raw = new File(Prefs.get(this, "pending_photo", ""));
                if (raw.isFile()) { setPhoto(raw); raw.delete(); }
            } else if (req == Photo.REQ_GALLERY && data != null && data.getData() != null) {
                File raw = new File(Paths.images(this), "map_" + System.currentTimeMillis() + ".tmp");
                InputStream in = getContentResolver().openInputStream(data.getData());
                if (in == null) return;
                IO.copy(in, raw);
                setPhoto(raw);
                raw.delete();
            }
        } catch (Exception e) {
            Ui.toast(this, "Photo error: " + e.getMessage());
        }
    }

    /** Stores the farm photo at up to 2048 px (enough detail to draw field corners) in GPI/Maps. */
    private void setPhoto(File src) {
        Bitmap b = ImageTools.load(src.getAbsolutePath(), 2048);
        if (b == null) { Ui.toast(this, "This file could not be read as an image."); return; }
        try {
            ImageTools.saveJpeg(b, photoFile(), 90);
            Db.get(this).audit("map.photo", farm.s("name") + " · " + b.getWidth() + "×" + b.getHeight());
            boolean anyDrawn = Db.get(this).num("SELECT COUNT(*) FROM field_locations WHERE parent_id=? AND boundary_json LIKE '%\"image\"%'", farm.l("id")) > 0;
            Ui.toast(this, anyDrawn ? "Photo saved. Check that the field outlines still match it; redraw any that moved." : "Photo saved. Now draw the fields on it.");
        } catch (Exception e) {
            Ui.toast(this, "Not saved: " + e.getMessage());
        }
        render();
    }

    // ------------------------------------------------------------------ export

    /**
     * GeoJSON of the drawn fields with their layer values. Coordinates are photo coordinates (x right, y up, 0..1),
     * not degrees: in QGIS, georeference the farm photo and apply the same transform to place the fields on a map.
     */
    private void exportGeoJson(List<Row> fields) {
        try {
            Db db = Db.get(this);
            JSONArray feats = new JSONArray();
            for (Row fl : fields) {
                float[] p = boundary(fl.s("boundary_json"));
                if (p == null) continue;
                JSONArray ring = new JSONArray();
                for (int i = 0; i <= p.length / 2; i++) {
                    int k = i % (p.length / 2);
                    ring.put(new JSONArray().put(Math.round(p[2 * k] * 10000) / 10000.0).put(Math.round((1 - p[2 * k + 1]) * 10000) / 10000.0));
                }
                long id = fl.l("id");
                Row s = db.row("SELECT started_at, risk_level, damage_percent FROM screening_records WHERE field_id IN " + com.gpi.app.core.Locations.UNDER + " ORDER BY started_at DESC LIMIT 1", id);
                Row pr = db.row("SELECT pr.risk_level, p.scientific_name FROM prediction_records pr LEFT JOIN pests p ON p.id=pr.pest_id WHERE pr.field_id IN " + com.gpi.app.core.Locations.UNDER + " ORDER BY pr.created_at DESC LIMIT 1", id);
                JSONObject props = new JSONObject().put("id", id).put("name", fl.s("name")).put("type", fl.s("type")).put("crop", fl.has("cname") ? fl.s("cname") : null)
                        .put("area_ha", fl.has("area_ha") ? fl.d("area_ha") : null)
                        .put("last_screening", s == null ? null : Ui.date(s.l("started_at"))).put("pest_pressure", s == null ? null : s.s("risk_level"))
                        .put("damage_percent", s == null || !s.has("damage_percent") ? null : s.d("damage_percent"))
                        .put("forecast", pr == null ? null : pr.s("risk_level")).put("forecast_organism", pr == null ? null : pr.s("scientific_name"))
                        .put("treatments", db.num("SELECT COUNT(*) FROM treatments WHERE field_id IN " + com.gpi.app.core.Locations.UNDER + "", id));
                feats.put(new JSONObject().put("type", "Feature").put("properties", props)
                        .put("geometry", new JSONObject().put("type", "Polygon").put("coordinates", new JSONArray().put(ring))));
            }
            if (feats.length() == 0) { Ui.toast(this, "Draw at least one field first."); return; }
            JSONObject fc = new JSONObject().put("type", "FeatureCollection").put("name", "GPI farm map · " + farm.s("name"))
                    .put("coordinates_note", "Photo coordinates of " + (photoFile() == null ? "" : photoFile().getName()) + " (x right, y up, 0..1); not degrees")
                    .put("features", feats);
            File f = new File(Paths.exports(this), "gpi_farm_" + farm.l("id") + "_" + System.currentTimeMillis() + ".geojson");
            FileOutputStream out = new FileOutputStream(f);
            out.write(fc.toString(1).getBytes("UTF-8"));
            out.close();
            db.audit("export.geojson", f.getName() + " · " + feats.length() + " fields");
            Ui.info(this, "GIS layer exported", feats.length() + " fields saved to:\n" + f.getAbsolutePath()
                    + "\n\nCoordinates are positions on the farm photo. Open the photo and this layer together in QGIS; georeference the photo to place both on a real map.");
        } catch (Exception e) {
            Ui.toast(this, "Export failed: " + e.getMessage());
        }
    }
}

package com.gpi.app.logic;

import android.content.Context;

import com.gpi.app.core.Db;
import com.gpi.app.core.I18n;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.license.LicenseManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Works out the crop and the variety for one identification, and says where each value came from.
 *
 * Crop, in this order: the user's choice; for a photo (camera or gallery), the CropClassifier's best crop answer,
 * always (user decision, DEC-54): at the model's 'Likely' level ({@link #LIKELY} confidence and {@link #MARGIN} ahead
 * of the second answer, 96.5% right on held-out photos) it is shown with its percentage, below it also marked
 * "please check"; without a photo, the only crop the licenses cover, then the crop used last time.
 * Variety, in this order: the user's choice; the only licensed variety of that crop; the variety used last time
 * for that crop. A photo is never used to name a variety: varieties of one crop look the same on a photo, so a
 * guess would be wrong far more often than right.
 */
public final class CropContext {
    private CropContext() {}

    /** Below this the crop model's answer is not shown at all. */
    public static final float MIN_CONF = 0.5f;
    /** The model's 'Likely' level (cnn.py --likely / --margin): only then is the crop taken from the photo. */
    public static final float LIKELY = 0.8f, MARGIN = 0.2f;
    static final String K_CROP = "last_crop_id", K_VARIETY = "last_variety_id";

    public static final class Result {
        public Row crop, variety;
        /** Where the crop and variety came from, ready to show next to the name (null when not set). */
        public String cropSource, varietySource;
        /** A remark on the photo (no crop seen, unknown plant, or AI disagrees with the chosen crop), or null. */
        public String note;
        /** The crop model's top answer, for display: title and confidence (null when no model ran). */
        public String aiTitle;
        public float aiConf;
        /** True when the crop is the photo's answer below Likely ("please check"): it narrows the list but is no evidence by itself. */
        public boolean cropUnsure;
    }

    public static Result resolve(Context c, Row chosenCrop, Row chosenVariety, String cropsJson, boolean validated, String part) {
        Db db = Db.get(c);
        Result r = new Result();
        String topLabel = null;
        float second = 0;
        try {
            if (cropsJson != null) {
                JSONArray a = new JSONArray(cropsJson);
                if (a.length() > 0) {
                    JSONObject o = a.getJSONObject(0);
                    topLabel = o.optString("label");
                    r.aiTitle = o.optString("title", topLabel);
                    r.aiConf = (float) o.optDouble("conf", 0);
                    if (a.length() > 1) second = (float) a.getJSONObject(1).optDouble("conf", 0);
                }
            }
        } catch (Exception ignored) { topLabel = null; }
        Row aiCrop = null;
        boolean likely = r.aiConf >= LIKELY && r.aiConf - second >= MARGIN;
        if (topLabel != null && r.aiConf >= MIN_CONF) {
            if ("not_a_plant".equals(topLabel)) r.note = I18n.tr(c, "The photo may not show a plant. Retake it close to the affected leaf or stem.");
            else if ("other_plant".equals(topLabel)) r.note = I18n.tr(c, "The plant does not look like one of the main crops the crop model knows. Check the crop.");
        }
        // a photo always gives a crop: the best answer that is one of the crops (DEC-54)
        float cropConf = 0;
        try {
            if (cropsJson != null) {
                JSONArray a = new JSONArray(cropsJson);
                for (int i = 0; i < a.length() && aiCrop == null; i++) {
                    JSONObject o = a.getJSONObject(i);
                    String lab = o.optString("label");
                    if ("not_a_plant".equals(lab) || "other_plant".equals(lab)) continue;
                    aiCrop = db.row("SELECT * FROM crops WHERE code=?", lab);
                    if (aiCrop != null) cropConf = (float) o.optDouble("conf", 0);
                }
            }
        } catch (Exception ignored) { aiCrop = null; }
        boolean sure = aiCrop != null && likely && aiCrop.s("code").equals(topLabel);
        String aiTag = aiCrop == null ? null
                : I18n.tr(c, "AI") + " " + Math.round(cropConf * 100) + "% " + I18n.tr(c, "from photo")
                  + (sure ? "" : " · " + I18n.tr(c, "please check"))
                  + (validated ? "" : " · " + I18n.tr(c, "not field-validated"));

        // ---- crop ----
        if (chosenCrop != null) {
            r.crop = chosenCrop;
            r.cropSource = I18n.tr(c, "chosen by you");
            if (aiCrop != null && sure && aiCrop.l("id") != chosenCrop.l("id"))
                r.note = I18n.tr(c, "The photo looks more like") + " " + aiCrop.s("name") + " (" + Math.round(r.aiConf * 100) + "%). " + I18n.tr(c, "Check the crop.");
        } else if (aiCrop != null) {
            r.crop = aiCrop;
            r.cropSource = aiTag;
            r.cropUnsure = !sure;
        } else {
            Set<Long> lic = LicenseManager.licensedCropIds(c, part);
            if (lic.size() == 1) {
                r.crop = db.row("SELECT * FROM crops WHERE id=?", lic.iterator().next());
                if (r.crop != null) r.cropSource = I18n.tr(c, "your only licensed crop");
            }
            if (r.crop == null) {
                long last = lastId(c, K_CROP);
                if (last > 0) {
                    r.crop = db.row("SELECT * FROM crops WHERE id=?", last);
                    if (r.crop != null) r.cropSource = I18n.tr(c, "used last time");
                }
            }
        }

        // ---- variety (never from the photo) ----
        if (chosenVariety != null && (r.crop == null || chosenVariety.l("crop_id") == r.crop.l("id"))) {
            r.variety = chosenVariety;
            r.varietySource = I18n.tr(c, "chosen by you");
        } else if (r.crop != null) {
            long cropId = r.crop.l("id");
            Set<Long> licV = LicenseManager.licensedVarietyIds(c, part);
            List<Long> mine = new ArrayList<>();
            for (Row v : db.rows("SELECT id FROM varieties WHERE crop_id=?", cropId))
                if (licV.contains(v.l("id"))) mine.add(v.l("id"));
            if (mine.size() == 1) {
                r.variety = db.row("SELECT * FROM varieties WHERE id=?", mine.get(0));
                if (r.variety != null) r.varietySource = I18n.tr(c, "your only licensed") + " " + r.crop.s("name") + " " + I18n.tr(c, "variety");
            }
            if (r.variety == null) {
                long last = lastId(c, K_VARIETY);
                if (last > 0) {
                    Row v = db.row("SELECT * FROM varieties WHERE id=? AND crop_id=?", last, cropId);
                    if (v != null) { r.variety = v; r.varietySource = I18n.tr(c, "used last time"); }
                }
            }
        }
        return r;
    }

    /** Remembers the crop and variety the user confirmed, for the next identification. */
    public static void remember(Context c, Row crop, Row variety) {
        if (crop != null) Prefs.put(c, K_CROP, String.valueOf(crop.l("id")));
        if (variety != null) Prefs.put(c, K_VARIETY, String.valueOf(variety.l("id")));
    }

    private static long lastId(Context c, String key) {
        try { return Long.parseLong(Prefs.get(c, key, "0")); } catch (Exception e) { return 0; }
    }
}

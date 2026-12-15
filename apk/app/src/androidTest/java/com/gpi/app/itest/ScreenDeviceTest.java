package com.gpi.app.itest;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.gpi.app.core.Db;
import com.gpi.app.core.I18n;
import com.gpi.app.core.Lock;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Opens every screen in English and in Chinese (GPI-DOC-05 TS-SCREENS): each must open without an error and show
 * text. The screens read the test database (the shared Db is opened on TestContext first, with one farm, field and
 * screening), not the user's. The language setting is switched for the test and put back afterwards. With
 * {@code -e shots 1} a screenshot of each screen is saved in the test folder (cache/devtest/shots); runs of two or more English words on a Chinese
 * screen are reported for review (names of organisms, products and sources are data and stay as they are).
 */
public abstract class ScreenDeviceTest {
    private static final Pattern ENGLISH = Pattern.compile("[A-Za-z][a-z]+(?:[ '\\-][A-Za-z][a-z]+)+");
    /** A whole text in English letters only, such as a one-word tag ("Invasive") or "30 days". */
    private static final Pattern ALL_ENGLISH = Pattern.compile("[^\\p{IsHan}]*[A-Za-z]{3,}[^\\p{IsHan}]*");
    private String savedLang, savedTheme;
    private int turned;
    private TestContext c;
    private long pest, crop, variety, farm, field, screening;

    @Before public void setUp() {
        Context t = GpiTestRunner.target();
        assertFalse("Turn off the app lock (Settings) before running the screen tests", Lock.enabled(t));
        savedLang = I18n.lang(t);
        savedTheme = I18n.theme(t);
        String theme = GpiTestRunner.arg("theme");             // -e theme dark|contrast: walk the screens in that theme
        if (theme != null) com.gpi.app.core.Prefs.put(t, "theme", theme);
        c = TestContext.fresh();
        Db db = Db.get(c);                               // every screen now uses the test database
        pest = db.num("SELECT id FROM pests WHERE code='SPODFR'");
        crop = db.num("SELECT id FROM crops WHERE code='RICE'");
        if (crop == 0) crop = db.num("SELECT MIN(id) FROM crops");
        variety = db.num("SELECT MIN(id) FROM varieties WHERE crop_id=?", crop);
        db.exec("INSERT INTO field_locations(type, name, created_at) VALUES('farm', 'Test farm', 0)");
        farm = db.num("SELECT MAX(id) FROM field_locations");
        db.exec("INSERT INTO field_locations(parent_id, type, name, area_ha, crop_id, created_at) VALUES(?, 'field', 'Test field', 1.5, ?, 0)", farm, crop);
        field = db.num("SELECT MAX(id) FROM field_locations");
        db.exec("INSERT INTO field_locations(parent_id, type, name, area_ha, crop_id, created_at) VALUES(?, 'plot', 'Test plot', 0.5, ?, 0)", field, crop);
        long plot = db.num("SELECT MAX(id) FROM field_locations");
        long now = System.currentTimeMillis();
        db.exec("INSERT INTO screening_records(uuid, field_id, crop_id, variety_id, stage, started_at, completed_at, damage_percent, infestation_level, risk_level, assessment, recorded_by) "
                + "VALUES('devtest-1', ?, ?, ?, 'Tillering', ?, ?, 12.5, 2, 'Moderate', 'Monitor', 'Test')", plot, crop, variety, now, now);   // on a plot: Farms, Map and the detail show it
        screening = db.num("SELECT MAX(id) FROM screening_records");
    }

    @After public void tearDown() {
        I18n.setLang(GpiTestRunner.target(), savedLang);
        com.gpi.app.core.Prefs.put(GpiTestRunner.target(), "theme", savedTheme);
        Db.reset();
    }

    private Intent screen(String name, Object... extras) throws Exception {
        Intent in = new Intent(GpiTestRunner.target(), Class.forName("com.gpi.app." + name));
        in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        for (int i = 0; i < extras.length; i += 2) {
            Object v = extras[i + 1];
            if (v instanceof Long) in.putExtra((String) extras[i], (Long) v);
            else in.putExtra((String) extras[i], (String) v);
        }
        return in;
    }

    private List<Object[]> screens() throws Exception {
        List<Object[]> s = new ArrayList<>();
        String[] plain = {"MainActivity", "TodayActivity", "MoreActivity", "PestsActivity", "DiseasesActivity", "WeedsActivity",
                "FieldAnalysisActivity", "CropListActivity", "IdentifyActivity", "InferenceHistoryActivity", "ScreeningActivity",
                "ScreeningHistoryActivity", "ControlActivity", "PredictionActivity", "SensorActivity", "FarmsActivity",
                "AlertsActivity", "ReportsActivity", "KnowledgeActivity", "LicenseActivity", "NotesActivity", "SelfStudyActivity",
                "ModelsActivity", "DataActivity", "SettingsActivity", "AboutActivity"};
        for (String p : plain) s.add(new Object[]{p, screen(p)});
        s.add(new Object[]{"PestListActivity", screen("PestListActivity", "crop_id", crop)});
        s.add(new Object[]{"PestDetailActivity", screen("PestDetailActivity", "id", pest, "crop_id", crop)});
        s.add(new Object[]{"CropDetailActivity", screen("CropDetailActivity", "id", crop)});
        s.add(new Object[]{"VarietyActivity", screen("VarietyActivity", "crop_id", crop)});
        s.add(new Object[]{"TreatmentsActivity", screen("TreatmentsActivity", "pest_id", pest, "crop_id", crop)});
        s.add(new Object[]{"ScreeningDetailActivity", screen("ScreeningDetailActivity", "id", screening)});
        s.add(new Object[]{"MapActivity", screen("MapActivity", "farm_id", farm)});
        s.add(new Object[]{"SensorActivity-devices", screen("SensorActivity", "mode", "devices")});
        s.add(new Object[]{"LicenseActivity-info", screen("LicenseActivity", "mode", "info")});
        s.add(new Object[]{"LearnActivity-help", screen("LearnActivity", "mode", "help")});
        return s;
    }

    private static void texts(View v, Set<String> out) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (t != null && t.toString().trim().length() > 0) out.add(t.toString());
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) texts(g.getChildAt(i), out);
        }
    }

    private void walk(String lang) throws Exception {
        GpiTestRunner r = GpiTestRunner.instance();
        I18n.setLang(GpiTestRunner.target(), lang);
        File shots = new File(c.getCacheDir().getParentFile(), "shots");
        //noinspection ResultOfMethodCallIgnored
        shots.mkdirs();
        int english = 0;
        turned = 0;
        for (Object[] s : screens()) {
            String name = (String) s[0];
            long t0 = System.currentTimeMillis();
            final Activity a = r.startActivitySync((Intent) s[1]);
            r.waitForIdleSync();
            Thread.sleep(700);                             // background loads (lists, counts) finish
            r.waitForIdleSync();
            if (GpiTestRunner.arg("landscape") != null) {
                // -e landscape 1: the screen is turned while it is open, as when the phone is turned. It must handle
                // the turn itself (configChanges): same screen, not rebuilt, in landscape (BioGuard USA-010)
                r.runOnMainSync(() -> a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
                r.waitForIdleSync();
                Thread.sleep(800);
                r.waitForIdleSync();
                final int[] o = new int[1];
                r.runOnMainSync(() -> o[0] = a.getResources().getConfiguration().orientation);
                if (o[0] == android.content.res.Configuration.ORIENTATION_LANDSCAPE) turned++;
                else r.note("not turned: " + name);
                assertFalse(name + " was closed by the turn", a.isFinishing() || a.isDestroyed());
            }
            final Set<String> seen = new LinkedHashSet<>();
            r.runOnMainSync(() -> texts(a.getWindow().getDecorView(), seen));
            assertFalse(name + " closed itself", a.isFinishing());
            assertTrue(name + " shows no text", seen.size() > 2);
            Bitmap shot = null;
            if (GpiTestRunner.arg("shots") != null) {
                // the screen's own views drawn in software: no system screenshot service and no GPU read-back, which
                // failed on the LDPlayer emulator (GPI-DOC-05 §4.3)
                final Bitmap[] b = new Bitmap[1];
                r.runOnMainSync(() -> {
                    View v = a.getWindow().getDecorView();
                    if (v.getWidth() > 0 && v.getHeight() > 0) {
                        b[0] = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
                        v.draw(new android.graphics.Canvas(b[0]));
                    }
                });
                shot = b[0];
            }
            if (shot != null) try (FileOutputStream o = new FileOutputStream(new File(shots, lang + "_" + name + ".png"))) {
                shot.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
            if ("zh".equals(lang)) for (String t : seen) {
                Matcher m = ENGLISH.matcher(t);
                boolean found = false;
                while (m.find()) { r.note("EN " + name + " | " + m.group() + " | in: " + t.replace('\n', ' ')); english++; found = true; }
                if (!found && ALL_ENGLISH.matcher(t).matches()) { r.note("EN " + name + " | " + t + " | in: " + t); english++; }
            }
            r.runOnMainSync(a::finish);
            r.waitForIdleSync();
            // let the closed screen's window and graphics go before the next one opens: on the LDPlayer emulator, quick
            // open/close hung the main thread in the GPU driver (HardwareRenderer.nDestroy, GPI-DOC-05 §4.3)
            Thread.sleep(1000);
            r.note("screen " + lang + " " + name + " " + (System.currentTimeMillis() - t0) + " ms");
        }
        r.note(lang + ": " + screens().size() + " screens opened" + ("zh".equals(lang) ? ", " + english + " English runs to review" : "")
                + (GpiTestRunner.arg("landscape") != null ? ", " + turned + " turned to landscape" : ""));
    }

    /** English: every screen opens and shows text. */
    public static class English extends ScreenDeviceTest {
        @Test public void everyScreen() throws Exception { walkAndRestore("en"); }
    }

    /** Chinese: every screen opens; English runs are listed for review. */
    public static class Chinese extends ScreenDeviceTest {
        @Test public void everyScreen() throws Exception { walkAndRestore("zh"); }
    }

    void walkAndRestore(String lang) throws Exception {
        walk(lang);
        I18n.setLang(GpiTestRunner.target(), savedLang);
        assertEquals(savedLang, I18n.lang(GpiTestRunner.target()));
    }
}

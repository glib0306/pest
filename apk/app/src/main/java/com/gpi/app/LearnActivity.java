package com.gpi.app;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.VideoView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Ui;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Offline learning materials (BioGuard SRS EDU-002/003/007/010): PDF documents and videos kept in GPI/Learning,
 * opened with Android's own PDF renderer and video player. The page or position reached is remembered, and an item
 * counts as completed at its last page or at 95% of the video. Extra: name (file name in GPI/Learning).
 */
public class LearnActivity extends BaseActivity {
    static final String[] PDF = {"pdf"}, VIDEO = {"mp4", "3gp", "webm", "mkv"};
    /** Share of a video watched that counts as completed. */
    static final double DONE_SHARE = 0.95;

    private File file;
    private PdfRenderer pdf;
    private ParcelFileDescriptor fd;
    private int page;
    private ImageView pageView;
    private TextView pageLabel;
    private VideoView video;

    public static File folder(android.content.Context c) { return Paths.dir(c, "Learning"); }

    /** The user guide shipped in the app (assets/help), for help without internet (BioGuard OFF-007). */
    static final String HELP_ASSET = "help/GPI User Guide.pdf";

    /**
     * The user guide in the Learning folder, copied from the app when it is missing or differs from the copy in the
     * app (after an update). Null if it cannot be copied.
     */
    public static File helpFile(android.content.Context c) {
        File f = new File(folder(c), new File(HELP_ASSET).getName());
        try {
            long size;
            try (android.content.res.AssetFileDescriptor d = c.getAssets().openFd(HELP_ASSET)) { size = d.getLength(); }
            catch (java.io.IOException compressed) { size = -1; }
            if (!f.exists() || size < 0 || f.length() != size) {
                try (java.io.InputStream in = c.getAssets().open(HELP_ASSET)) { com.gpi.app.core.IO.copy(in, f); }
            }
            return f;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static boolean isPdf(String name) { return Arrays.asList(PDF).contains(ext(name)); }
    static boolean isVideo(String name) { return Arrays.asList(VIDEO).contains(ext(name)); }

    /** Learning files, by name. */
    public static List<File> files(android.content.Context c) {
        List<File> out = new ArrayList<>();
        File[] fs = folder(c).listFiles();
        if (fs != null) for (File f : fs) if (f.isFile() && (isPdf(f.getName()) || isVideo(f.getName()))) out.add(f);
        java.util.Collections.sort(out, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return out;
    }

    /** Progress 0..1 saved for a file. */
    public static double progress(android.content.Context c, String name) {
        try { return Double.parseDouble(Prefs.get(c, "learn_p_" + name, "0")); } catch (Exception e) { return 0; }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String name = getIntent().getStringExtra("name");
        if ("help".equals(getIntent().getStringExtra("mode"))) {
            File h = helpFile(this);
            name = h == null ? null : h.getName();
        }
        file = name == null ? null : new File(folder(this), new File(name).getName());
        setupShell(file == null ? "Learning" : file.getName(), NAV_NONE);
        if (file == null || !file.exists()) { Ui.toast(this, "File not found"); finish(); return; }
        Db.get(this).audit("learn_open", file.getName());
        if (isPdf(file.getName())) openPdf(); else openVideo();
    }

    // ---------- PDF ----------

    private void openPdf() {
        try {
            fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
            pdf = new PdfRenderer(fd);
        } catch (Exception e) {
            Ui.toast(this, "This PDF cannot be opened (damaged or password-protected).");
            finish();
            return;
        }
        LinearLayout root = Ui.v(this);
        ScrollView sv = new ScrollView(this);
        pageView = new ImageView(this);
        pageView.setAdjustViewBounds(true);
        pageView.setBackgroundColor(Color.WHITE);
        sv.addView(pageView);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = Ui.h(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(10), dp(6), dp(10), dp(6));
        bar.addView(Ui.button(this, "‹  Previous", false, v -> showPage(page - 1)), Ui.weight(1));
        pageLabel = Ui.text(this, "", 14, Ui.TEXT, true);
        pageLabel.setGravity(Gravity.CENTER);
        bar.addView(pageLabel, Ui.weight(1));
        bar.addView(Ui.button(this, "Next  ›", true, v -> showPage(page + 1)), Ui.weight(1));
        root.addView(bar, Ui.match());
        content.addView(root);
        int saved = Prefs.sp(this).getInt("learn_page_" + file.getName(), 0);
        showPage(saved);
    }

    private void showPage(int i) {
        if (pdf == null) return;
        int n = pdf.getPageCount();
        if (n == 0) return;
        page = Math.max(0, Math.min(n - 1, i));
        PdfRenderer.Page p = pdf.openPage(page);
        int w = Math.min(2000, getResources().getDisplayMetrics().widthPixels * 2);
        int h = (int) ((long) w * p.getHeight() / Math.max(1, p.getWidth()));
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.WHITE);
        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        p.close();
        pageView.setImageBitmap(bmp);
        pageLabel.setText(String.format(Locale.ROOT, "%d / %d", page + 1, n));
        Prefs.sp(this).edit().putInt("learn_page_" + file.getName(), page).apply();
        save(n <= 1 ? 1 : page / (double) (n - 1));
    }

    // ---------- video ----------

    private void openVideo() {
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(Color.BLACK);
        video = new VideoView(this);
        box.addView(video, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        content.addView(box);
        MediaController mc = new MediaController(this);
        mc.setAnchorView(video);
        video.setMediaController(mc);
        video.setVideoPath(file.getAbsolutePath());
        video.setOnPreparedListener(mp -> {
            video.seekTo(Prefs.sp(this).getInt("learn_pos_" + file.getName(), 0));
            video.start();
        });
        video.setOnCompletionListener(mp -> savePosition(true));
        video.setOnErrorListener((mp, what, extra) -> { Ui.toast(this, "This video format cannot be played on this phone."); return true; });
    }

    private void savePosition(boolean ended) {
        if (video == null) return;
        int d = video.getDuration();
        int pos = ended ? 0 : video.getCurrentPosition();
        Prefs.sp(this).edit().putInt("learn_pos_" + file.getName(), pos).apply();
        if (d > 0) save(ended ? 1 : video.getCurrentPosition() / (double) d);
    }

    // ---------- progress ----------

    /** Keeps the furthest point reached; marks completion once. */
    private void save(double share) {
        double old = progress(this, file.getName());
        if (share >= DONE_SHARE) share = 1;
        if (share <= old) return;
        Prefs.put(this, "learn_p_" + file.getName(), String.valueOf(share));
        if (share >= 1 && old < 1) Db.get(this).audit("learn_complete", file.getName());
    }

    @Override
    protected void onPause() {
        if (video != null) savePosition(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        try { if (pdf != null) pdf.close(); if (fd != null) fd.close(); } catch (Exception ignored) {}
        super.onDestroy();
    }
}

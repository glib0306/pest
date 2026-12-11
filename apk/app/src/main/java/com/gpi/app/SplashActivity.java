package com.gpi.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.gpi.app.core.Db;

/**
 * Launch screen: shows the GPI splash artwork while the local database is opened (and, after an
 * update, merged with the bundled reference data) on a background thread. It stays at least
 * MIN_MS, then opens the home screen; a tap skips the wait once the database is ready.
 */
public class SplashActivity extends Activity {
    private static final long MIN_MS = 1500;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean ready;
    private boolean left;
    private long shownAt;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        FrameLayout root = new FrameLayout(this);
        ImageView back = new ImageView(this);                    // blurred copy fills the screen around the artwork
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        back.setImageResource(R.drawable.splash_bg);
        root.addView(back, new FrameLayout.LayoutParams(-1, -1));
        ImageView art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setAdjustViewBounds(true);
        art.setImageResource(R.drawable.splash);
        art.setContentDescription("GPI — Green Protection Intelligence");
        root.addView(art, new FrameLayout.LayoutParams(-1, -1));
        root.setOnClickListener(v -> { if (ready) next(); });
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        setContentView(root);
        art.setAlpha(0f);
        art.animate().alpha(1f).setDuration(350).start();
        shownAt = SystemClock.uptimeMillis();

        new Thread(() -> {
            try { Db.get(getApplicationContext()).getWritableDatabase(); } catch (RuntimeException ignored) { /* the home screen reports database errors */ }
            ready = true;
            long wait = Math.max(0, MIN_MS - (SystemClock.uptimeMillis() - shownAt));
            main.postDelayed(this::next, wait);
        }, "gpi-open-db").start();
    }

    private void next() {
        if (left || isFinishing()) return;
        left = true;
        startActivity(new Intent(this, MainActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    public void onBackPressed() { /* not while the database is opening */ }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
